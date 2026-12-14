package com.mt8163.launcher;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.GLUtils;
import android.opengl.Matrix;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.MotionEvent;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.egl.EGL10;
import javax.microedition.khronos.egl.EGLDisplay;
import javax.microedition.khronos.opengles.GL10;

/** V8 restored original exterior and optics; GLES2 reflections and soft light halos. */
public final class CarPreviewView extends GLSurfaceView {
    private final Scene scene;
    private float lastX, downX, downY;
    private volatile boolean dragging,returning;
    private long lastDragRequest;
    private final Runnable dragRender=() -> {
        if(this.widgetActive&&this.renderResumed) {
            lastDragRequest=SystemClock.uptimeMillis();
            requestRender();
        }
    };
    private static final long HOME_ROTATE_HOLD=1000L;
    private long homeDownTime;
    private boolean homeHoldEligible,homeMoved,homeRotationUnlocked;
    private static final CarState SHARED_STATE = new CarState();
    static CarState sharedState() { return SHARED_STATE; }
    private volatile boolean homeMode;
    private volatile boolean widgetActive=true,renderResumed=true;
    private final Runnable nextFrame=() -> {
        if(widgetActive&&renderResumed) requestRender();
    };
    private volatile int frameInterval=33;
    private static final long RETURN_DELAY=2500L, RETURN_DURATION=850L;
    private long returnStart;
    private float returnYaw, returnDelta;
    private final Runnable returnStep=new Runnable() {
        @Override public void run() {
            float t=Math.min(1f,(SystemClock.elapsedRealtime()-returnStart)/(float)RETURN_DURATION);
            float eased=t*t*(3f-2f*t);
            SHARED_STATE.setYaw(t>=1f?CarState.DEFAULT_YAW:returnYaw+returnDelta*eased);
            requestRender();
            if(t<1f) postDelayed(this,frameInterval);
            else returning=false;
        }
    };
    private final Runnable beginReturn=() -> {
        returnYaw=SHARED_STATE.getYaw();
        returnDelta=CarState.homeDelta(returnYaw);
        if(Math.abs(returnDelta)<.05f) return;
        returning=true;
        returnStart=SystemClock.elapsedRealtime();
        returnStep.run();
    };
    private void cancelReturn() {
        returning=false;
        removeCallbacks(beginReturn);
        removeCallbacks(returnStep);
    }
    private void scheduleReturn() {
        cancelReturn();
        if(homeMode&&widgetActive&&renderResumed&&Math.abs(CarState.homeDelta(SHARED_STATE.getYaw()))>=.05f)
            postDelayed(beginReturn,RETURN_DELAY);
    }
    // Visibility changes within the home screen must not pause EGL or reload the GLB.
    void setWidgetActive(boolean active) {
        if(widgetActive==active) return;
        widgetActive=active;
        if(active) {
            scheduleReturn();
            if(renderResumed) requestRender();
        } else {
            cancelReturn();
            removeCallbacks(nextFrame);
            removeCallbacks(dragRender);
            homeHoldEligible=false; homeRotationUnlocked=false; dragging=false;
        }
    }

    @Override public void onResume() {
        renderResumed=true;
        super.onResume();
        scheduleReturn();
    }

    @Override public void onPause() {
        renderResumed=false;
        cancelReturn();
        homeHoldEligible=false; homeRotationUnlocked=false; dragging=false;
        removeCallbacks(nextFrame);
        removeCallbacks(dragRender);
        super.onPause();
        removeCallbacks(nextFrame);
    }

    public CarPreviewView(Context context, AttributeSet attrs) {
        super(context, attrs);
        PaintSettings.load(context);
        setEGLContextClientVersion(2);
        // The home surface is small; the standalone editor keeps 4x MSAA.
        final boolean homeSurface=getId()==R.id.car_demo;
        setEGLConfigChooser((egl,display)->chooseConfig(egl,display,homeSurface));
        scene = new Scene(context.getApplicationContext());
        setRenderer(scene);
        setRenderMode(RENDERMODE_WHEN_DIRTY);
        // Standalone editor releases GL resources on pause.
        setPreserveEGLContextOnPause(false);
    }

    /** Prefer 2x MSAA on the home widget, 4x in the editor. */
    private static EGLConfig chooseConfig(EGL10 egl, EGLDisplay display,boolean home) {
        for (int samples : home?new int[]{2,0,4}:new int[]{4,2,0}) {
            for (int depth : new int[]{24,16}) {
                int[] spec = {EGL10.EGL_RED_SIZE,8,EGL10.EGL_GREEN_SIZE,8,
                        EGL10.EGL_BLUE_SIZE,8,EGL10.EGL_ALPHA_SIZE,8,EGL10.EGL_DEPTH_SIZE,depth,
                        EGL10.EGL_SURFACE_TYPE,EGL10.EGL_WINDOW_BIT,
                        0x3040,4,0x3032,samples>0?1:0,0x3031,samples,EGL10.EGL_NONE};
                int[] count = new int[1];
                if (!egl.eglChooseConfig(display,spec,null,0,count) || count[0]==0) continue;
                EGLConfig[] configs = new EGLConfig[count[0]];
                if (!egl.eglChooseConfig(display,spec,configs,configs.length,count)) continue;
                int[] actual = new int[1];
                for (int i=0;i<count[0];i++) {
                    EGLConfig config=configs[i];
                    if (!egl.eglGetConfigAttrib(display,config,0x3032,actual)
                            || actual[0]!=(samples>0?1:0)) continue;
                    if (!egl.eglGetConfigAttrib(display,config,0x3031,actual)
                            || actual[0]!=samples) continue;
                    return config;
                }
            }
        }
        throw new IllegalStateException("No GLES2 EGL configuration");
    }

    void setHomeMode() {
        homeMode=true;
        // Keep uploaded model between the launcher and ordinary application screens.
        setPreserveEGLContextOnPause(true);
        // Transparent, premultiplied RGBA surface above the original dashboard artwork.
        setZOrderOnTop(true);
        getHolder().setFormat(android.graphics.PixelFormat.RGBA_8888);
    }

    public void setWheelSpeedKph(int value) { SHARED_STATE.setWheelSpeedKph(value,SystemClock.elapsedRealtime()); requestRender(); }

    public void setPanel(CarState.Panel panel, boolean open) {
        SHARED_STATE.setOpen(panel, open);
        requestRender();
    }
    public void setLamp(String lamp, boolean on) {
        {
            switch(lamp) {
                case "headlights": scene.state.setHeadlights(on); break;
                case "parking": scene.state.setParkingLights(on); break;
                case "brake": scene.state.setBrake(on); break;
                case "plate": scene.state.setPlateLights(on); break;
                case "hazards": scene.state.setHazards(on,SystemClock.elapsedRealtime()); break;
                case "high_beam": scene.state.setHighBeam(on); break;
                case "reverse": scene.state.setReverse(on,SystemClock.elapsedRealtime()); break;
                case "front_fog": scene.state.setFrontFog(on); break;
                case "rear_fog": scene.state.setRearFog(on); break;
                case "turn_left": scene.state.setTurnLeft(on,SystemClock.elapsedRealtime()); break;
                case "turn_right": scene.state.setTurnRight(on,SystemClock.elapsedRealtime()); break;
                default: throw new IllegalArgumentException(lamp);
            }
        }
        requestRender();
    }
    // MainActivity consults this before intercepting a horizontal gesture.
    // No delayed task: the event timestamps determine whether the hold is complete.
    boolean canRotateHome(long eventTime) {
        return homeMode&&(homeRotationUnlocked||
                (homeHoldEligible&&eventTime-homeDownTime>=HOME_ROTATE_HOLD));
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        switch(event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                cancelReturn();
                removeCallbacks(dragRender);
                lastDragRequest=0L;
                lastX=downX=event.getX(); downY=event.getY();
                dragging=false;
                homeDownTime=event.getEventTime();
                homeHoldEligible=homeMode;
                homeMoved=false; homeRotationUnlocked=false;
                return true;
            case MotionEvent.ACTION_MOVE:
                boolean moved=Math.hypot(event.getX()-downX,event.getY()-downY)>
                        android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop();
                if(homeMode&&!homeRotationUnlocked) {
                    if(canRotateHome(event.getEventTime())) homeRotationUnlocked=true;
                    else {
                        if(moved) { homeHoldEligible=false; homeMoved=true; }
                        lastX=event.getX();
                        return true;
                    }
                }
                if(!dragging&&moved) dragging=true;
                if(dragging) {
                    SHARED_STATE.rotate((event.getX()-lastX)*360f/Math.max(1,getWidth()));
                    // Coalesce rapid touch events to the measured render budget.
                    long delay=frameInterval-(SystemClock.uptimeMillis()-lastDragRequest);
                    removeCallbacks(dragRender);
                    if(delay<=0) dragRender.run();
                    else postDelayed(dragRender,delay);
                }
                lastX=event.getX(); return true;
            case MotionEvent.ACTION_UP:
                removeCallbacks(dragRender);
                if(dragging) dragRender.run();
                if(dragging||homeMoved||(homeMode&&event.getEventTime()-homeDownTime>=HOME_ROTATE_HOLD))
                    scheduleReturn();
                else { scheduleReturn(); performClick(); }
                dragging=false; homeHoldEligible=false; homeRotationUnlocked=false;
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                if(!homeMode) return true;
                homeMoved=true;
                // fall through: a second pointer cancels the home rotation gesture
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(dragRender);
                if(dragging) dragRender.run();
                dragging=false; homeHoldEligible=false; homeRotationUnlocked=false;
                scheduleReturn(); return true;
            default: return true;
        }
    }
    @Override public boolean performClick() { super.performClick(); return true; }

    private static float[] vec(JSONArray a,int n) throws Exception {
        float[] v=new float[n];
        for(int i=0;i<n;i++) v[i]=(float)a.getDouble(i);
        return v;
    }

    private static final class Material {
        final float[] color, onColor, glow;
        final float metal, rough, coat, coatRough, cabin;
        final String name;
        final boolean blend, textured, halo, bodyPaint, windowGlass, lampLens, optic, reflector;
        Material(JSONObject j, JSONObject lights, JSONObject paint) throws Exception {
            String materialName=j.optString("name");
            halo=materialName.endsWith("_HALO");
            name=halo?materialName.substring(0,materialName.length()-5):materialName;
            JSONObject p=j.optJSONObject("pbrMetallicRoughness");
            if(p==null) p=new JSONObject();
            bodyPaint = "carpaint".equalsIgnoreCase(materialName);
            cabin = "interior".equalsIgnoreCase(materialName)||materialName.equals("CABIN_dash_end")?1f:
                    materialName.equals("Door card - woven insert")?5f:
                    materialName.equals("Cargo carpet")?2f:
                    materialName.equals("Door card - charcoal grain")?4f:
                    materialName.startsWith("Door card")||materialName.startsWith("Cargo ")||materialName.startsWith("CABIN_")?3f:0f;
            windowGlass = "windowglass".equalsIgnoreCase(materialName);
            lampLens="clearglass".equalsIgnoreCase(materialName)
                    ||"redglass".equalsIgnoreCase(materialName)
                    ||materialName.startsWith("LAMP_LENS");
            reflector=materialName.equals("Lamp fluted reflector");
            optic=!halo && !name.equals("PLATE_LIGHT") && lights.has(name);
            boolean tyre = "tire".equalsIgnoreCase(materialName) || "Tyre rubber".equalsIgnoreCase(materialName);
            if(bodyPaint && paint != null) p = paint;
            JSONArray c=p.optJSONArray("baseColorFactor");
            color="redglass".equalsIgnoreCase(materialName)?new float[]{.45f,.012f,.018f,.34f}:
                    lampLens?new float[]{.72f,.78f,.84f,.13f}:windowGlass?new float[]{.007f,.009f,.012f,.22f}:tyre?new float[]{.024f,.025f,.027f,1}:c==null?new float[]{1,1,1,1}:vec(c,4);
            // Dark moulded plastic; retain only genuine metal handles/latches and red buckles.
            if(materialName.startsWith("Door card")&&!materialName.contains("satin")
                    ||materialName.equals("Cargo moulded liner")||materialName.equals("Cargo threshold rubber")) {
                float shade=materialName.contains("recessed")||materialName.contains("switches")?.0045f:.0085f;
                color[0]=shade; color[1]=shade+.0005f; color[2]=shade+.001f;
            }
            metal=tyre||windowGlass||lampLens||cabin==1f?0f:(float)p.optDouble("metallicFactor",0);
            rough=cabin==1f?.83f:lampLens?.065f:windowGlass?.10f:tyre?.88f:(float)p.optDouble("roughnessFactor",.6);
            blend=lampLens||"BLEND".equals(j.optString("alphaMode"));
            textured=p.has("baseColorTexture");
            JSONObject ext=j.optJSONObject("extensions");
            JSONObject cc=bodyPaint&&paint!=null?paint:ext==null?null:ext.optJSONObject("KHR_materials_clearcoat");
            coat=tyre||windowGlass||lampLens||cc==null?0:(float)cc.optDouble("clearcoatFactor",0);
            coatRough=cc==null?.2f:(float)cc.optDouble("clearcoatRoughnessFactor",.2);
            JSONObject lamp=lights.optJSONObject(name);
            onColor=color.clone();
            glow=new float[3];
            if(lamp!=null) {
                float[] rgb=vec(lamp.getJSONArray("on"),3);
                float strength=(float)lamp.getDouble("emissive_strength");
                for(int i=0;i<3;i++) glow[i]=rgb[i]*strength;
                color[3]=(float)lamp.getDouble("alpha_off");
                onColor[3]=(float)lamp.getDouble("alpha_on");
            }
        }
    }

    private static final class Group {
        final CarState.Panel panel;
        final float[] pivot, axis;
        final float angle, duration;
        final float[] model=new float[16], mvp=new float[16], mirrorMvp=new float[16];
        float progress;
        float matrixYaw=Float.NaN, matrixSpin=Float.NaN, matrixProgress=Float.NaN;
        boolean wheel;
        final java.util.LinkedHashMap<String,OpticBounds[]> optics=new java.util.LinkedHashMap<>();
        Group(JSONObject node, JSONObject config) throws Exception {
            String name=node.getString("name");
            panel="BODY".equals(name)?null:CarState.Panel.valueOf(name);
            pivot=vec(node.getJSONArray("translation"),3);
            if(panel==null) { axis=new float[]{0,1,0}; angle=0; duration=.45f; }
            else {
                JSONObject p=config.getJSONObject(name);
                axis=vec(p.getJSONArray("axis"),3);
                angle=(float)p.getDouble("open_angle_deg");
                duration=(float)p.optDouble("duration_ms",450)/1000f;
            }
        }
    }

    // Six local light regions: front, rear and side, for each side of the car.
    // Bounds are accumulated from referenced vertices, never from guessed lamp positions.
    private static final class OpticBounds {
        final float nx,nz,tx,tz;
        float minU=Float.POSITIVE_INFINITY,minY=Float.POSITIVE_INFINITY;
        float maxU=Float.NEGATIVE_INFINITY,maxY=Float.NEGATIVE_INFINITY,maxN=Float.NEGATIVE_INFINITY;
        OpticBounds(int region) {
            float side=(region&1)==0?-1f:1f;
            int end=region/2;
            nx=end==0?.90f:end==1?-.90f:0f;
            nz=end==2?side:side*.4358899f;
            tx=-nz; tz=nx;
        }
        static int region(float x,float z,Group g) {
            x+=g.pivot[0]; z+=g.pivot[2];
            return (x>1.45f?0:x< -1.45f?2:4)+(z<0?0:1);
        }
        void add(float x,float y,float z) {
            float u=tx*x+tz*z,d=nx*x+nz*z;
            minU=Math.min(minU,u); maxU=Math.max(maxU,u);
            minY=Math.min(minY,y); maxY=Math.max(maxY,y); maxN=Math.max(maxN,d);
        }
        boolean valid() { return maxU-minU>.002f && maxY-minY>.002f; }
        float u(float x,float z) { return (tx*x+tz*z-minU)/Math.max(.002f,maxU-minU); }
        float v(float y) { return (y-minY)/Math.max(.002f,maxY-minY); }
        void merge(OpticBounds other) {
            minU=Math.min(minU,other.minU); maxU=Math.max(maxU,other.maxU);
            minY=Math.min(minY,other.minY); maxY=Math.max(maxY,other.maxY);
            maxN=Math.max(maxN,other.maxN);
        }
    }

    private static final class IndicatorSource {
        final Group group;
        final String lamp;
        final float[] local;
        IndicatorSource(Group group,String lamp,float[] local) {
            this.group=group; this.lamp=lamp; this.local=local;
        }
    }

    private static final class Mesh {
        final Group group;
        final Material material;
        final int vbo, ibo, count;
        final int reflectionIbo, reflectionCount;
        final float[] center=new float[4], worldCenter=new float[4];
        float depth;
        // Conservative local bounds for reflection rejection. Geometry is unchanged.
        final float minX,minY,minZ,maxX,maxY,maxZ;
        boolean canReflect() {
            float[] m=group.model;
            float y=m[13]+m[1]*(m[1]>=0?minX:maxX)
                    +m[5]*(m[5]>=0?minY:maxY)+m[9]*(m[9]>=0?minZ:maxZ);
            // Shader fade is exactly zero at 0.48 m. Leave a margin for GPU precision.
            return !(y>=.50f);
        }
        Mesh(Group group,Material mat,FloatBuffer data,ShortBuffer indices,float[] c) {
            this(group,mat,data,indices,c,false);
        }
        Mesh(Group group,Material mat,FloatBuffer data,ShortBuffer indices,float[] c,boolean trimReflection) {
            this.group=group; material=mat; count=indices.remaining();
            System.arraycopy(c,0,center,0,3); center[3]=1;
            float lx=Float.POSITIVE_INFINITY,ly=lx,lz=lx;
            float hx=Float.NEGATIVE_INFINITY,hy=hx,hz=hx;
            for(int i=data.position();i+2<data.limit();i+=8) {
                float x=data.get(i),y=data.get(i+1),z=data.get(i+2);
                lx=Math.min(lx,x); ly=Math.min(ly,y); lz=Math.min(lz,z);
                hx=Math.max(hx,x); hy=Math.max(hy,y); hz=Math.max(hz,z);
            }
            minX=lx; minY=ly; minZ=lz; maxX=hx; maxY=hy; maxZ=hz;
            int[] id=new int[2];
            GLES20.glGenBuffers(2,id,0);
            vbo=id[0]; ibo=id[1];
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER,vbo);
            GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER,data.remaining()*4,data,GLES20.GL_STATIC_DRAW);
            GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER,ibo);
            GLES20.glBufferData(GLES20.GL_ELEMENT_ARRAY_BUFFER,count*2,indices,GLES20.GL_STATIC_DRAW);

            // Rigid body groups rotate only around Y. Triangles entirely above
            // the reflection shader's 0.48 m cutoff can never contribute.
            // Preserve all crossing triangles and the complete main-pass mesh.
            int kept=count, reflected=ibo;
            if(trimReflection && group.panel==null && !group.wheel
                    && !mat.blend && !mat.halo && mat.cabin==0f && count%3==0) {
                kept=0;
                int start=indices.position(), vertexStart=data.position();
                float cutoff=.50f-group.pivot[1];
                for(int i=0;i<count;i+=3)
                    if(reflectTriangle(data,indices,vertexStart,start+i,cutoff)) kept+=3;
                if(kept>0 && kept<=count*3L/4L) {
                    ShortBuffer filtered=ByteBuffer.allocateDirect(kept*2)
                            .order(ByteOrder.nativeOrder()).asShortBuffer();
                    for(int i=0;i<count;i+=3) {
                        int j=start+i;
                        if(reflectTriangle(data,indices,vertexStart,j,cutoff))
                            filtered.put(indices.get(j)).put(indices.get(j+1)).put(indices.get(j+2));
                    }
                    filtered.flip();
                    int[] extra=new int[1];
                    GLES20.glGenBuffers(1,extra,0);
                    reflected=extra[0];
                    GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER,reflected);
                    GLES20.glBufferData(GLES20.GL_ELEMENT_ARRAY_BUFFER,kept*2,filtered,GLES20.GL_STATIC_DRAW);
                } else if(kept>0) kept=count;
            }
            reflectionIbo=reflected;
            reflectionCount=kept;
        }

        private static boolean reflectTriangle(FloatBuffer v,ShortBuffer ix,int base,int i,float cutoff) {
            return v.get(base+(ix.get(i)&65535)*8+1)<cutoff
                    ||v.get(base+(ix.get(i+1)&65535)*8+1)<cutoff
                    ||v.get(base+(ix.get(i+2)&65535)*8+1)<cutoff;
        }
    }

    private static byte[] read(Context context,String name) throws Exception {
        try(InputStream in=context.getAssets().open(name);
            ByteArrayOutputStream out=new ByteArrayOutputStream()) {
            byte[] buf=new byte[16384]; int n;
            while((n=in.read(buf))!=-1) out.write(buf,0,n);
            return out.toByteArray();
        }
    }

    // The GLB is packaged uncompressed: map its APK range rather than making
    // multiple copies of the entire model on the Java heap.
    private static ByteBuffer modelData(Context context) throws Exception {
        String name="car/mazda_bk.glb";
        try(AssetFileDescriptor fd=context.getAssets().openFd(name);
                FileInputStream in=fd.createInputStream()) {
            return in.getChannel().map(FileChannel.MapMode.READ_ONLY,
                    fd.getStartOffset(),fd.getLength());
        } catch(IOException e) {
            // Compatibility fallback for an externally repackaged compressed APK.
            return ByteBuffer.wrap(read(context,name));
        }
    }

    /** Only the validated, tightly packed GLB format produced for this project. */
    private static final class Glb {
        final JSONObject json;
        final ByteBuffer data;
        final int bin;
        final boolean trimReflection;
        private ByteBuffer vertexScratch,indexScratch;
        Glb(ByteBuffer bytes,boolean trimReflection) throws Exception {
            this.trimReflection=trimReflection;
            data=bytes.order(ByteOrder.LITTLE_ENDIAN);
            if(data.limit()<28 || data.getInt(0)!=0x46546c67 || data.getInt(4)!=2
                    || data.getInt(8)!=data.limit() || data.getInt(16)!=0x4e4f534a)
                throw new IllegalArgumentException("Invalid GLB");
            int len=data.getInt(12);
            if(len<0 || len>data.limit()-28) throw new IllegalArgumentException("Invalid GLB JSON length");
            byte[] jsonBytes=new byte[len];
            ByteBuffer copy=data.duplicate();
            copy.position(20); copy.get(jsonBytes);
            json=new JSONObject(new String(jsonBytes,"UTF-8"));
            if(data.getInt(24+len)!=0x004e4942) throw new IllegalArgumentException("Missing BIN");
            bin=28+len;
        }
        private ByteBuffer scratch(ByteBuffer buffer,int bytes) {
            if(buffer==null||buffer.capacity()<bytes) {
                int size=4096;
                while(size<bytes) size*=2;
                buffer=ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder());
            }
            buffer.clear();
            buffer.limit(bytes);
            return buffer;
        }
        // glBufferData copies the supplied bytes before returning, so each
        // upload can reuse these staging buffers without keeping CPU meshes.
        FloatBuffer vertices(int count) {
            vertexScratch=scratch(vertexScratch,count*32);
            return vertexScratch.asFloatBuffer();
        }
        ShortBuffer indices(int count) {
            indexScratch=scratch(indexScratch,count*2);
            return indexScratch.asShortBuffer();
        }
        JSONObject accessor(int i) throws Exception { return json.getJSONArray("accessors").getJSONObject(i); }
        JSONObject view(int i) throws Exception { return json.getJSONArray("bufferViews").getJSONObject(i); }
        int offset(JSONObject a) throws Exception {
            return bin+view(a.getInt("bufferView")).optInt("byteOffset")+a.optInt("byteOffset");
        }
        float f(int offset) { return data.getFloat(offset); }
        Bitmap bitmap() throws Exception {
            JSONObject image=json.getJSONArray("images").getJSONObject(0);
            JSONObject v=view(image.getInt("bufferView"));
            byte[] encoded=new byte[v.getInt("byteLength")];
            ByteBuffer copy=data.duplicate();
            copy.position(bin+v.optInt("byteOffset")); copy.get(encoded);
            return BitmapFactory.decodeByteArray(encoded,0,encoded.length);
        }
        Mesh mesh(JSONObject primitive,Group group,Material mat) throws Exception { return mesh(primitive,group,mat,false); }
        Mesh mesh(JSONObject primitive,Group group,Material mat,boolean mirror) throws Exception {
            return mesh(primitive,group,mat,mirror,0);
        }
        // For shared redglass geometry: split passive lower bumper reflectors
        // from upper lamp covers using referenced triangle positions.
        Mesh mesh(JSONObject primitive,Group group,Material mat,boolean mirror,int rearFilter) throws Exception {
            JSONObject a=primitive.getJSONObject("attributes");
            JSONObject pos=accessor(a.getInt("POSITION")), norm=accessor(a.getInt("NORMAL"));
            int n=pos.getInt("count");
            if(n>65535 || norm.getInt("count")!=n) throw new IllegalArgumentException("Vertex count");
            int po=offset(pos), no=offset(norm);
            int uv=a.has("TEXCOORD_0")?offset(accessor(a.getInt("TEXCOORD_0"))):-1;
            JSONObject idx=accessor(primitive.getInt("indices"));
            int count=idx.getInt("count"), off=offset(idx), type=idx.getInt("componentType");
            if(type!=5125 && type!=5123) throw new IllegalArgumentException("Index type");
            ShortBuffer indices=indices(count);
            // V8 BODY interior: the first 4007 triangles are the connected
            // dashboard/floor shell. All remaining components are seats and headrests.
            // Use its otherwise unused UV.x as a material mask; no extra draw or VBO.
            boolean[] seat="interior".equalsIgnoreCase(mat.name)&&group.panel==null
                    &&uv<0&&n==4834&&count==26517?new boolean[n]:null;
            OpticBounds[] bounds=mat.optic?new OpticBounds[6]:null;
            for(int i=0;i<count;i++) {
                if(rearFilter!=0 && i%3==0) {
                    float x=0f,y=0f;
                    for(int k=0;k<3;k++) {
                        int id=type==5125?data.getInt(off+(i+k)*4):data.getShort(off+(i+k)*2)&65535;
                        if(id<0||id>=n) throw new IllegalArgumentException("Invalid index");
                        x+=f(po+id*12); y+=f(po+id*12+4);
                    }
                    boolean bumper=x/3f+group.pivot[0]<-1.52f && y/3f+group.pivot[1]<.64f;
                    if(bumper!=(rearFilter>0)) { i+=2; continue; }
                }
                int index=mirror?(i%3==1?i+1:i%3==2?i-1:i):i;
                int id=type==5125?data.getInt(off+index*4):data.getShort(off+index*2)&65535;
                if(id<0 || id>=n) throw new IllegalArgumentException("Invalid index");
                indices.put((short)id);
                if(seat!=null&&i>=4007*3) seat[id]=true;
                if(bounds!=null) {
                    float x=f(po+id*12),y=f(po+id*12+4),z=f(po+id*12+8)*(mirror?-1f:1f);
                    int region=OpticBounds.region(x,z,group);
                    if(bounds[region]==null) bounds[region]=new OpticBounds(region);
                    bounds[region].add(x,y,z);
                }
            }
            indices.flip();
            if(!indices.hasRemaining()) return null;
            if(bounds!=null) {
                OpticBounds[] combined=group.optics.get(mat.name);
                if(combined==null) { combined=new OpticBounds[6]; group.optics.put(mat.name,combined); }
                for(int k=0;k<6;k++) if(bounds[k]!=null&&bounds[k].valid()) {
                    if(combined[k]==null) combined[k]=new OpticBounds(k);
                    combined[k].merge(bounds[k]);
                }
            }
            FloatBuffer vertices=vertices(n);
            float[] center=new float[3];
            for(int i=0;i<n;i++) {
                float x=f(po+i*12),y=f(po+i*12+4),z=f(po+i*12+8)*(mirror?-1f:1f);
                vertices.put(x).put(y).put(z);
                center[0]+=x/n; center[1]+=y/n; center[2]+=z/n;
                for(int k=0;k<3;k++) vertices.put(f(no+i*12+k*4)*(mirror&&k==2?-1:1));
                OpticBounds bound=bounds==null?null:bounds[OpticBounds.region(x,z,group)];
                if(bound!=null&&bound.valid()) vertices.put(bound.u(x,z)).put(bound.v(y));
                else if(seat!=null) vertices.put(seat[i]?1f:0f).put(0f);
                else vertices.put(uv<0?0:f(uv+i*8)).put(uv<0?0:f(uv+i*8+4));
            }
            vertices.flip();
            return new Mesh(group,mat,vertices,indices,center,trimReflection);
        }
    }

    private final class Scene implements Renderer {
        final Context context;
        final CarState state=SHARED_STATE;
        final List<Group> groups=new ArrayList<>();
        final List<Mesh> opaque=new ArrayList<>(), transparent=new ArrayList<>(), halos=new ArrayList<>();
        final Mesh[] struts=new Mesh[4];
        final Group[] wheels=new Group[4];
        float wheelAngle;
        Group hatch;
        Mesh groundShadow;
        int shadowWheelsUniform;
        final float[] shadowWheels=new float[4];
        final float[] projection=new float[16], camera=new float[16], vp=new float[16];
        final float[] zero=new float[3];
        final float[] mirrorVp=new float[16];
        final FramePacer pacer=new FramePacer();
        final List<IndicatorSource> indicatorSources=new ArrayList<>();
        final float[] indicatorPoints=new float[24], indicatorWorld=new float[4];
        int indicatorCount;
        float[] framePaint;
        boolean previousContinuous;
        int draws,triangles,statFrames;
        long statGap,statSubmit,statDraws,statTriangles;
        boolean reflecting;
        boolean projectionDirty=true;
        Group lastDrawGroup;
        Material lastDrawMaterial;
        final float[] lastColor=new float[4],lastGlow=new float[3];
        boolean colorValid,glowValid;
        // Courtesy lighting and the one-shot welcome are renderer-only.
        // They never write to the shared vehicle/CANBUS lamp state.
        float cabinLight, parkingWelcome, headWelcome, neonLevel=1f;
        long welcomeStart=-1;
        final float[] welcomeGlow=new float[3], welcomeColor=new float[4];
        float yaw=-35;
        long previousFrame;
        boolean wasMoving;
        int program, position, normal, uv, matrixUniform, modelUniform,
            colorUniform, glowUniform, metalUniform, roughUniform, coatUniform,
            textureUniform, studioUniform, texturedUniform, haloUniform, paintUniform, glassUniform, shadowUniform, cabinUniform, cityUniform, cabinLightUniform, neonLevelUniform, opticsUniform, indicatorPointsUniform, indicatorCountUniform, texture, studio, city;
        int reflectionProgram,reflectionMatrix,reflectionModel,reflectionColor,
                reflectionGlow,reflectionPaint,reflectionNeon;
        Scene(Context context) { this.context=context; }

        @Override public void onSurfaceCreated(GL10 gl,EGLConfig config) {
            long loadStart=SystemClock.elapsedRealtime();
            GLES20.glClearColor(homeMode?0:.035f,homeMode?0:.035f,homeMode?0:.045f,homeMode?0:1);
            GLES20.glEnable(GLES20.GL_DEPTH_TEST);
            int[] samples=new int[1];
            GLES20.glGetIntegerv(0x80A9,samples,0); // GL_SAMPLES
            android.util.Log.i("CarPreview","Actual MSAA samples: "+samples[0]);
            GLES20.glDisable(GLES20.GL_CULL_FACE);
            try {
                String vs=new String(read(context,"car/car.vert"),"UTF-8");
                String fs=new String(read(context,"car/car.frag"),"UTF-8");
                program=linkProgram(vs,(homeMode?"#define HOME_VIEW 1\n":"")+fs);
                if(homeMode) {
                    reflectionProgram=linkProgram(vs,new String(read(context,"car/car_reflection.frag"),"UTF-8"));
                    reflectionMatrix=GLES20.glGetUniformLocation(reflectionProgram,"uMvp");
                    reflectionModel=GLES20.glGetUniformLocation(reflectionProgram,"uModel");
                    reflectionColor=GLES20.glGetUniformLocation(reflectionProgram,"uColor");
                    reflectionGlow=GLES20.glGetUniformLocation(reflectionProgram,"uGlow");
                    reflectionPaint=GLES20.glGetUniformLocation(reflectionProgram,"uBodyPaint");
                    reflectionNeon=GLES20.glGetUniformLocation(reflectionProgram,"uNeonLevel");
                }
            } catch(Exception e) { throw new IllegalStateException("Cannot load car shaders",e); }
            position=GLES20.glGetAttribLocation(program,"aPosition");
            normal=GLES20.glGetAttribLocation(program,"aNormal");
            uv=GLES20.glGetAttribLocation(program,"aUv");
            matrixUniform=uniform("uMvp"); modelUniform=uniform("uModel"); colorUniform=uniform("uColor");
            glowUniform=uniform("uGlow"); metalUniform=uniform("uMetal"); roughUniform=uniform("uRough");
            textureUniform=uniform("uTexture"); studioUniform=uniform("uStudio");
            texturedUniform=uniform("uTextured"); coatUniform=uniform("uCoat");
            haloUniform=uniform("uHalo"); paintUniform=uniform("uBodyPaint"); glassUniform=uniform("uWindowGlass"); shadowUniform=uniform("uGroundShadow"); cabinUniform=uniform("uCabin");
            shadowWheelsUniform=uniform("uShadowWheels");
            cityUniform=uniform("uCity");
            cabinLightUniform=uniform("uCabinLight"); neonLevelUniform=uniform("uNeonLevel");
            opticsUniform=uniform("uOptics");
            indicatorPointsUniform=uniform("uIndicatorPoints[0]");
            indicatorCountUniform=uniform("uIndicatorCount");
            groups.clear(); opaque.clear(); transparent.clear(); halos.clear(); indicatorSources.clear(); hatch=null; groundShadow=null;
            try {
                Glb g=new Glb(modelData(context),homeMode);
                JSONObject metadata=g.json.optJSONObject("extras");
                if(metadata!=null) android.util.Log.i("CarPreview","Prepared LOD: "+metadata.optJSONObject("homeLOD"));
                JSONObject settings=new JSONObject(new String(read(context,"car/mazda_states.json"),"UTF-8"));
                JSONObject panels=settings.getJSONObject("panels"), lights=settings.getJSONObject("lights");
                JSONArray materials=g.json.getJSONArray("materials"), nodes=g.json.getJSONArray("nodes"), meshes=g.json.getJSONArray("meshes");
                Material[] mats=new Material[materials.length()];
                for(int i=0;i<mats.length;i++) mats[i]=new Material(materials.getJSONObject(i),lights,settings.optJSONObject("paint"));
                byte[] plate=read(context,"car/plate.png");
                texture=uploadTexture(BitmapFactory.decodeByteArray(plate,0,plate.length),false);
                byte[] env=read(context,"car/studio.png");
                studio=uploadTexture(BitmapFactory.decodeByteArray(env,0,env.length),true);
                byte[] skyline=read(context,"car/city_reflection.png");
                city=uploadTexture(BitmapFactory.decodeByteArray(skyline,0,skyline.length),true);
                // Wheel centres measured from the tire vertex bounds, one per axle and side.
                JSONObject bodyTemplate=new JSONObject("{\"name\":\"BODY\",\"translation\":[0,0,0]}");
                for(int i=0;i<4;i++) {
                    wheels[i]=new Group(bodyTemplate,panels); wheels[i].wheel=true;
                    groups.add(wheels[i]);
                }
                for(int mi=0;mi<meshes.length();mi++) {
                    JSONObject mesh=meshes.getJSONObject(mi);
                    if(!mesh.getString("name").equals("BODY merged tire 0")) continue;
                    JSONObject p=mesh.getJSONArray("primitives").getJSONObject(0);
                    JSONObject a=g.accessor(p.getJSONObject("attributes").getInt("POSITION"));
                    int off=g.offset(a);
                    float[][] lo=new float[4][3],hi=new float[4][3];
                    for(int w=0;w<4;w++) for(int k=0;k<3;k++) { lo[w][k]=Float.POSITIVE_INFINITY; hi[w][k]=Float.NEGATIVE_INFINITY; }
                    for(int k=0;k<a.getInt("count");k++) {
                        float x=g.f(off+k*12),y=g.f(off+k*12+4),z=g.f(off+k*12+8);
                        int w=(x<0?2:0)+(z<0?1:0);
                        lo[w][0]=Math.min(lo[w][0],x); hi[w][0]=Math.max(hi[w][0],x);
                        lo[w][1]=Math.min(lo[w][1],y); hi[w][1]=Math.max(hi[w][1],y);
                        lo[w][2]=Math.min(lo[w][2],z); hi[w][2]=Math.max(hi[w][2],z);
                    }
                    for(int w=0;w<4;w++) for(int k=0;k<3;k++) {
                        if(!Float.isFinite(lo[w][k])) throw new IllegalStateException("Missing wheel");
                        wheels[w].pivot[k]=(lo[w][k]+hi[w][k])*.5f;
                    }
                }
                Material reverseMat=new Material(new JSONObject("{\"name\":\"REVERSE\",\"pbrMetallicRoughness\":{\"baseColorFactor\":[0.58,0.60,0.62,1],\"metallicFactor\":0.12,\"roughnessFactor\":0.22}}"),lights,null);
                Material bumperReflector=new Material(new JSONObject("{\"name\":\"BUMPER_REFLECTOR\",\"pbrMetallicRoughness\":{\"baseColorFactor\":[0.16,0.003,0.005,1],\"metallicFactor\":0.08,\"roughnessFactor\":0.24}}"),lights,null);
                JSONArray children=nodes.getJSONObject(0).getJSONArray("children");
                for(int i=0;i<children.length();i++) {
                    JSONObject node=nodes.getJSONObject(children.getInt(i));
                    Group group=new Group(node,panels); groups.add(group);
                    if(group.panel!=null && state.isOpen(group.panel)) group.progress=1f;
                    if(group.panel==CarState.Panel.TRUNK) hatch=group;
                    JSONArray kids=node.getJSONArray("children");
                    for(int k=0;k<kids.length();k++) {
                        JSONObject child=nodes.getJSONObject(kids.getInt(k));
                        int meshId=child.getInt("mesh");
                        JSONObject extra=child.optJSONObject("extras");
                        if(homeMode&&extra!=null) meshId=extra.optInt("homeMesh",meshId);
                        if(meshId<0) continue;
                        JSONObject mesh=meshes.getJSONObject(meshId);
                        JSONArray primitives=mesh.getJSONArray("primitives");
                        for(int j=0;j<primitives.length();j++) {
                            JSONObject p=primitives.getJSONObject(j); Material m=mats[p.getInt("material")];
                            if(m.halo && !m.name.equals("PLATE_LIGHT")) continue;
                            if(group.panel==null && !group.wheel && "redglass".equalsIgnoreCase(m.name)) {
                                Mesh passive=g.mesh(p,group,bumperReflector,false,1);
                                Mesh cover=g.mesh(p,group,m,false,-1);
                                if(passive!=null) opaque.add(passive);
                                if(cover!=null) transparent.add(cover);
                                continue;
                            }
                            if(group.panel==null && (m.name.equals("tire")||m.name.equals("material")||m.name.equals("chrome")||m.name.equals("brakedisk"))) {
                                splitWheels(g,p,group,m);
                            } else (m.halo?halos:m.blend?transparent:opaque).add(g.mesh(p,group,m));
                            if(group.panel==CarState.Panel.TRUNK && m.name.equals("FOG_REAR")) opaque.add(g.mesh(p,group,reverseMat,true));
                        }
                    }
                }
                // Rebuild local halos for every actual light section, including
                // the mirrored right reverse lamp and the fender repeaters.
                for(Group group:groups) buildOpticHalos(group,lights);
                // Small, material-batched interior details fixed to the original body.
                Group cabinGroup=null;
                for(Group group:groups) if(group.panel==null&&!group.wheel) { cabinGroup=group; break; }
                if(cabinGroup!=null) {
                    for(CabinDetails.Batch batch:CabinDetails.create()) {
                        JSONObject materialJson=new JSONObject();
                        materialJson.put("name",batch.name);
                        JSONObject pbr=new JSONObject();
                        JSONArray rgba=new JSONArray();
                        for(float channel:batch.color) rgba.put((double)channel);
                        pbr.put("baseColorFactor",rgba);
                        pbr.put("metallicFactor",(double)batch.metal);
                        pbr.put("roughnessFactor",(double)batch.rough);
                        materialJson.put("pbrMetallicRoughness",pbr);
                        Material material=new Material(materialJson,lights,null);
                        opaque.add(new Mesh(cabinGroup,material,batch.vertices(),batch.indices(),new float[]{0,.7f,0}));
                    }
                }
                if(homeMode) {
                    JSONObject bodyNode=new JSONObject("{\"name\":\"BODY\",\"translation\":[0,0,0]}");
                    Material shadowMat=new Material(new JSONObject("{\"name\":\"GROUND_SHADOW\"}"),lights,null);
                    // Axle and track positions from the actual tire bounds.
                    shadowWheels[0]=(wheels[0].pivot[0]+wheels[1].pivot[0])*.5f;
                    shadowWheels[1]=(wheels[2].pivot[0]+wheels[3].pivot[0])*.5f;
                    shadowWheels[2]=(wheels[0].pivot[2]+wheels[2].pivot[2])*.5f;
                    shadowWheels[3]=(wheels[1].pivot[2]+wheels[3].pivot[2])*.5f;
                    groundShadow=shadowMesh(new Group(bodyNode,panels),shadowMat);
                }
                if(hatch!=null) {
                    JSONObject bodyNode=new JSONObject("{\"name\":\"BODY\",\"translation\":[0,0,0]}");
                    Material barrel=new Material(new JSONObject("{\"name\":\"strut\",\"pbrMetallicRoughness\":{\"baseColorFactor\":[0.018,0.02,0.022,1],\"roughnessFactor\":0.55}}"),lights,null);
                    Material rod=new Material(new JSONObject("{\"name\":\"strutRod\",\"pbrMetallicRoughness\":{\"baseColorFactor\":[0.52,0.55,0.58,1],\"metallicFactor\":0.85,\"roughnessFactor\":0.19}}"),lights,null);
                    for(int i=0;i<4;i++) struts[i]=cylinder(new Group(bodyNode,panels),i%2==0?barrel:rod,i%2==0?.0095f:.004f);
                }
                batchOpaque();
                GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER,0);
                GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER,0);
                // All texture units and sampler bindings survive for this EGL context.
                GLES20.glUseProgram(program);
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,texture);
                GLES20.glUniform1i(textureUniform,0);
                GLES20.glActiveTexture(GLES20.GL_TEXTURE1);
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,studio);
                GLES20.glUniform1i(studioUniform,1);
                GLES20.glActiveTexture(GLES20.GL_TEXTURE2);
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,city);
                GLES20.glUniform1i(cityUniform,2);
            } catch(Exception e) { throw new IllegalStateException("Cannot load Mazda GLB",e); }
            projectionDirty=true;
            previousFrame=0;
            wasMoving=false;
            previousContinuous=false;
            resetStats();
            pacer.reset(); frameInterval=33;
            cabinLight=state.areCabinDoorsOpen()?1f:0f;
            int error=GLES20.glGetError();
            if(error!=GLES20.GL_NO_ERROR) throw new IllegalStateException("GL initialization error "+error);
            long saved=0;
            for(Mesh mesh:opaque) if(mesh.material.cabin==0f) saved+=(mesh.count-mesh.reflectionCount)/3;
            android.util.Log.i("CarPreview","GL ready in "+(SystemClock.elapsedRealtime()-loadStart)
                    +" ms; home="+homeMode+"; reflection triangles omitted="+saved);
        }
        private void batchOpaque() {
            // Keep opaque batches with the same transform and material together.
            // Transparent meshes keep their existing depth-sorted order.
            java.util.LinkedHashMap<Group,java.util.LinkedHashMap<Material,List<Mesh>>> batches=new java.util.LinkedHashMap<>();
            for(Mesh mesh:opaque)
                batches.computeIfAbsent(mesh.group,k->new java.util.LinkedHashMap<>())
                        .computeIfAbsent(mesh.material,k->new ArrayList<>()).add(mesh);
            opaque.clear();
            for(java.util.Map<Material,List<Mesh>> group:batches.values())
                for(List<Mesh> batch:group.values()) opaque.addAll(batch);
        }

        private void resetStats() {
            statFrames=0;
            statGap=statSubmit=statDraws=statTriangles=0L;
        }

        private void sampleStats(long gap,long submit) {
            if(gap<=0||gap>250) { resetStats(); return; }
            statFrames++;
            statGap+=gap; statSubmit+=submit; statDraws+=draws; statTriangles+=triangles;
            if(statGap>=2000L) {
                android.util.Log.i("CarPreview",String.format(java.util.Locale.ROOT,
                        "home=%b FPS=%.1f frame=%.1fms submit=%.1fms draws=%d tris=%d budget=%dms",
                        homeMode,1000.0*statFrames/statGap,(double)statGap/statFrames,
                        (double)statSubmit/statFrames,statDraws/statFrames,statTriangles/statFrames,frameInterval));
                resetStats();
            }
        }

        private void resetDrawCache() {
            lastDrawGroup=null;
            lastDrawMaterial=null;
            colorValid=glowValid=false;
        }

        private void buildOpticHalos(Group group,JSONObject lights) throws Exception {
            for(java.util.Map.Entry<String,OpticBounds[]> entry:group.optics.entrySet()) {
                OpticBounds[] sections=entry.getValue();
                int n=0;
                for(OpticBounds o:sections) if(o!=null&&o.valid()) n++;
                if(n==0) continue;
                Material mat=new Material(new JSONObject().put("name",entry.getKey()+"_HALO"),lights,null);
                FloatBuffer v=ByteBuffer.allocateDirect(n*4*32).order(ByteOrder.nativeOrder()).asFloatBuffer();
                ShortBuffer idx=ByteBuffer.allocateDirect(n*6*2).order(ByteOrder.nativeOrder()).asShortBuffer();
                int first=0;
                for(OpticBounds o:sections) {
                    if(o==null||!o.valid()) continue;
                    float u=(o.minU+o.maxU)*.5f,y=(o.minY+o.maxY)*.5f;
                    float w=Math.max(.035f,Math.min(.24f,(o.maxU-o.minU)*1.35f));
                    float h=Math.max(.032f,Math.min(.18f,(o.maxY-o.minY)*1.5f));
                    boolean amber=entry.getKey().equals("TURN_LEFT")||entry.getKey().equals("TURN_RIGHT")||entry.getKey().equals("HAZARDS");
                    if(amber) { w*=1.18f; h*=1.12f; }
                    float d=o.maxN+.022f;
                    if(amber) indicatorSources.add(new IndicatorSource(group,
                            entry.getKey(),new float[]{o.nx*d+o.tx*u,y,o.nz*d+o.tz*u,1f}));
                    for(int k=0;k<4;k++) {
                        float uu=(k&1)==0?0f:1f,vv=k<2?0f:1f;
                        float t=u+(2f*uu-1f)*w;
                        v.put(o.nx*d+o.tx*t).put(y+(2f*vv-1f)*h).put(o.nz*d+o.tz*t);
                        v.put(o.nx).put(0f).put(o.nz).put(uu).put(vv);
                    }
                    idx.put((short)first).put((short)(first+1)).put((short)(first+2));
                    idx.put((short)(first+2)).put((short)(first+1)).put((short)(first+3));
                    first+=4;
                }
                v.flip(); idx.flip();
                halos.add(new Mesh(group,mat,v,idx,new float[]{0,0,0}));
            }
            group.optics.clear();
        }
        // Partition indexed triangles at load time. Keep non-wheel chrome and trim fixed.
        private void splitWheels(Glb g,JSONObject p,Group body,Material mat) throws Exception {
            JSONObject a=p.getJSONObject("attributes");
            JSONObject pos=g.accessor(a.getInt("POSITION")),norm=g.accessor(a.getInt("NORMAL"));
            JSONObject ind=g.accessor(p.getInt("indices"));
            int po=g.offset(pos),no=g.offset(norm),io=g.offset(ind),type=ind.getInt("componentType");
            int count=ind.getInt("count"),n=pos.getInt("count");
            int[] ids=new int[count],bucket=new int[count/3],sizes=new int[5];
            for(int i=0;i<count;i++) ids[i]=type==5125?g.data.getInt(io+4*i):g.data.getShort(io+2*i)&65535;
            for(int i=0;i<count;i+=3) {
                int first=ids[i]; float x=g.f(po+12*first),z=g.f(po+12*first+8);
                int w=(x<0?2:0)+(z<0?1:0);
                float[] c=wheels[w].pivot;
                boolean match=true;
                float limit=mat.name.equals("tire")?.37f:.285f;
                for(int t=0;t<3;t++) {
                    int k=ids[i+t];float dx=g.f(po+k*12)-c[0],dy=g.f(po+k*12+4)-c[1],dz=g.f(po+k*12+8)-c[2];
                    if(dx*dx+dy*dy>limit*limit || Math.abs(dz)>.21f) match=false;
                }
                int dest=match?w:4;bucket[i/3]=dest;sizes[dest]+=3;
            }
            for(int dest=0;dest<5;dest++) {
                if(sizes[dest]==0) continue;
                int[] remap=new int[n];java.util.Arrays.fill(remap,-1);
                FloatBuffer v=g.vertices(Math.min(n,sizes[dest]));
                ShortBuffer idx=g.indices(sizes[dest]);
                float[] pivot=dest==4?body.pivot:wheels[dest].pivot;
                int unique=0;
                for(int i=0;i<count;i+=3) if(bucket[i/3]==dest) for(int t=0;t<3;t++) {
                    int k=ids[i+t];
                    if(remap[k]<0) {
                        remap[k]=unique++;
                        for(int q=0;q<3;q++) v.put(g.f(po+12*k+q*4)-pivot[q]);
                        for(int q=0;q<3;q++) v.put(g.f(no+12*k+q*4));
                        v.put(0).put(0);
                    }
                    idx.put((short)remap[k]);
                }
                v.flip();idx.flip();
                opaque.add(new Mesh(dest==4?body:wheels[dest],mat,v,idx,new float[]{0,0,0}));
            }
        }
        private Mesh shadowMesh(Group group, Material material) {
            FloatBuffer v=ByteBuffer.allocateDirect(4*32).order(ByteOrder.nativeOrder()).asFloatBuffer();
            ShortBuffer idx=ByteBuffer.allocateDirect(6*2).order(ByteOrder.nativeOrder()).asShortBuffer();
            for(int i=0;i<4;i++) {
                float u=(i&1)==0?0:1, w=i<2?0:1;
                v.put((2*u-1)*2.48f).put(.012f).put((2*w-1)*1.18f);
                v.put(0).put(1).put(0).put(u).put(w);
            }
            idx.put((short)0).put((short)1).put((short)2).put((short)2).put((short)1).put((short)3);
            v.flip(); idx.flip();
            return new Mesh(group,material,v,idx,new float[]{0,.012f,0});
        }
        private void drawGroundShadow(long now) {
            if(groundShadow==null) return;
            Group g=groundShadow.group;
            Matrix.setIdentityM(g.model,0);
            Matrix.rotateM(g.model,0,yaw-90,0,1,0);
            Matrix.multiplyMM(g.mvp,0,vp,0,g.model,0);
            GLES20.glEnable(GLES20.GL_BLEND);
            GLES20.glBlendFuncSeparate(GLES20.GL_SRC_ALPHA,GLES20.GL_ONE_MINUS_SRC_ALPHA,GLES20.GL_ONE,GLES20.GL_ONE_MINUS_SRC_ALPHA);
            GLES20.glDepthMask(false);
            GLES20.glUniform4fv(shadowWheelsUniform,1,shadowWheels,0);
            draw(groundShadow,now);
            GLES20.glDepthMask(true);
            GLES20.glDisable(GLES20.GL_BLEND);
        }
        // Unit-length cylinder along local Y; two sliding pieces per hatch support.
        private Mesh cylinder(Group group,Material material,float radius) {
            int sides=12;
            FloatBuffer v=ByteBuffer.allocateDirect(sides*2*32).order(ByteOrder.nativeOrder()).asFloatBuffer();
            ShortBuffer idx=ByteBuffer.allocateDirect(sides*6*2).order(ByteOrder.nativeOrder()).asShortBuffer();
            for(int i=0;i<sides;i++) {
                float a=(float)(i*2*Math.PI/sides), x=(float)Math.cos(a), z=(float)Math.sin(a);
                for(int y=0;y<2;y++) v.put(radius*x).put(y).put(radius*z).put(x).put(0).put(z).put(0).put(0);
                int p=i*2,q=((i+1)%sides)*2;
                idx.put((short)p).put((short)(p+1)).put((short)q);
                idx.put((short)q).put((short)(p+1)).put((short)(q+1));
            }
            v.flip(); idx.flip();
            return new Mesh(group,material,v,idx,new float[]{0,.5f,0});
        }
        private void strutPart(Mesh m,float x,float y,float z,float dx,float dy,float dz,float start,float length,long now) {
            float len=(float)Math.sqrt(dx*dx+dy*dy+dz*dz);
            if(len<.001f || length<=0) return;
            Matrix.setIdentityM(m.group.model,0);
            Matrix.rotateM(m.group.model,0,yaw-90,0,1,0);
            Matrix.translateM(m.group.model,0,x,y,z);
            float angle=(float)Math.toDegrees(Math.acos(Math.max(-1f,Math.min(1f,dy/len))));
            if(Math.abs(dx)+Math.abs(dz)>.0001f) Matrix.rotateM(m.group.model,0,angle,dz,0,-dx);
            else if(dy<0) Matrix.rotateM(m.group.model,0,180,1,0,0);
            Matrix.translateM(m.group.model,0,0,start,0);
            Matrix.scaleM(m.group.model,0,1,length,1);
            Matrix.multiplyMM(m.group.mvp,0,vp,0,m.group.model,0);
            draw(m,now);
        }
        private void drawStruts(long now) {
            // Struts are concealed in the hatch jambs when closed.
            if(hatch==null || hatch.progress<=.06f) return;
            float t=hatch.progress*hatch.progress*(3-2*hatch.progress);
            double a=Math.toRadians(hatch.angle*t);
            // BK hatchback BP4K-type: rod on body, fixed-length barrel on hatch.
            // Approximate anchors fitted to the V8 geometry; no sedan-type short supports.
            float x=-1.90f,y=.95f;
            float ex=hatch.pivot[0]+(float)(-.18*Math.cos(a)+.17*Math.sin(a));
            float ey=hatch.pivot[1]+(float)(-.18*Math.sin(a)-.17*Math.cos(a));
            for(int i=0;i<2;i++) {
                float sign=i==0?-1:1,z=sign*.60f,ez=sign*.56f;
                float dx=ex-x,dy=ey-y,dz=ez-z,len=(float)Math.sqrt(dx*dx+dy*dy+dz*dz);
                float barrel=.29f, exposed=Math.max(.008f,len-barrel);
                strutPart(struts[i*2+1],x,y,z,dx,dy,dz,0,exposed+.012f,now);
                strutPart(struts[i*2],x,y,z,dx,dy,dz,exposed,barrel,now);
            }
        }
        private int uploadTexture(Bitmap bitmap,boolean environment) {
            if(bitmap==null) throw new IllegalArgumentException("Invalid texture");
            int[] id=new int[1];
            GLES20.glGenTextures(1,id,0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,id[0]);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MIN_FILTER,
                    environment?GLES20.GL_LINEAR_MIPMAP_LINEAR:GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_WRAP_S,
                    environment?GLES20.GL_REPEAT:GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_WRAP_T,GLES20.GL_CLAMP_TO_EDGE);
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D,0,bitmap,0);
            if(environment) GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D);
            bitmap.recycle();
            return id[0];
        }
        private int uniform(String name) { return GLES20.glGetUniformLocation(program,name); }
        @Override public void onSurfaceChanged(GL10 gl,int width,int height) {
            GLES20.glViewport(0,0,width,height);
            float aspect=(float)width/Math.max(1,height);
            // Home rectangle: (350,146)-(930,414) in the 1280x720 artwork.
            // Platform centre (640,363), 121 pixels/metre, pitch atan(0.6555/7).
            // Centre of the ground projects onto the centre of the ellipse at every yaw.
            float zoom=1.10f;
            float half=(homeMode?580f/(2f*110f):Math.max(2.9f,1.75f*aspect))/zoom;
            float target=homeMode?0.75818f/zoom:.8f;
            Matrix.orthoM(projection,0,-half,half,-half/aspect,half/aspect,.1f,30f);
            Matrix.setLookAtM(camera,0,0,target+0.6555f,7,0,target,0,0,1,0);
            Matrix.multiplyMM(vp,0,projection,0,camera,0);
            System.arraycopy(vp,0,mirrorVp,0,16);
            // True mirror about the ground plane. The fragment shader fades the
            // reflection before the edge of the narrow desktop platform.
            Matrix.scaleM(mirrorVp,0,1f,-1f,1f);
            projectionDirty=true;
        }
        private float smooth(float a,float b,float value) {
            float t=Math.max(0f,Math.min(1f,(value-a)/(b-a)));
            return t*t*(3f-2f*t);
        }

        private boolean updateLighting(long now,float dt) {
            float target=state.areCabinDoorsOpen()?1f:0f;
            // Fade in over ~330 ms; fade out over ~700 ms.
            float step=Math.min(.10f,dt)/(target>cabinLight?.33f:.70f);
            cabinLight+=Math.max(-step,Math.min(step,target-cabinLight));
            if(Math.abs(target-cabinLight)<.001f) cabinLight=target;

            if(homeMode&&welcomeStart<0) welcomeStart=now;
            float t=homeMode?(now-welcomeStart)/1000f:2f;
            parkingWelcome=.78f*smooth(0f,.32f,t)*(1f-smooth(1.12f,1.70f,t));
            headWelcome=.55f*smooth(.34f,.70f,t)*(1f-smooth(1.0f,1.52f,t));
            neonLevel=.64f+.36f*smooth(0f,.62f,t)
                    +.24f*smooth(.25f,.72f,t)*(1f-smooth(.86f,1.70f,t));
            return cabinLight!=target || (homeMode&&t<1.70f);
        }

        @Override public void onDrawFrame(GL10 gl) {
            long now=SystemClock.elapsedRealtime();
            long frameGap=previousFrame==0?0:now-previousFrame;
            framePaint=PaintSettings.linearColor();
            yaw=state.getYaw();
            int speed=state.getWheelSpeedKph();
            wheelAngle=state.getWheelAngle(now);
            float dt=previousFrame==0||!wasMoving?0f:Math.min(.45f,(now-previousFrame)/1000f);
            previousFrame=now;
            boolean moving=updateLighting(now,dt);
            draws=triangles=0;
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT|GLES20.GL_DEPTH_BUFFER_BIT);
            GLES20.glUseProgram(program);
            GLES20.glUniform1f(cabinLightUniform,cabinLight);
            GLES20.glUniform1f(neonLevelUniform,neonLevel);
            GLES20.glEnableVertexAttribArray(position); GLES20.glEnableVertexAttribArray(normal);
            if(!homeMode) GLES20.glEnableVertexAttribArray(uv);
            resetDrawCache();
            boolean transformsChanged=projectionDirty;
            for(Group g:groups) {
                if(g.panel!=null) {
                    float target=state.isOpen(g.panel)?1:0;
                    float step=dt/g.duration;
                    g.progress+=Math.max(-step,Math.min(step,target-g.progress));
                    if(Math.abs(target-g.progress)<.0001f) g.progress=target;
                    moving|=g.progress!=target;
                }
                float spin=g.wheel?wheelAngle:0f;
                if(!projectionDirty&&g.matrixYaw==yaw&&g.matrixSpin==spin
                        &&g.matrixProgress==g.progress) continue;
                g.matrixYaw=yaw; g.matrixSpin=spin; g.matrixProgress=g.progress;
                transformsChanged=true;
                Matrix.setIdentityM(g.model,0);
                // Source coordinates: +X front, Y up. Rotate into frontal camera orientation.
                Matrix.rotateM(g.model,0,yaw-90,0,1,0);
                Matrix.translateM(g.model,0,g.pivot[0],g.pivot[1],g.pivot[2]);
                if(g.wheel) Matrix.rotateM(g.model,0,wheelAngle,0,0,1);
                if(g.panel!=null) {
                    float t=g.progress*g.progress*(3-2*g.progress);
                    Matrix.rotateM(g.model,0,g.angle*t,g.axis[0],g.axis[1],g.axis[2]);
                }
                Matrix.multiplyMM(g.mvp,0,vp,0,g.model,0);
                if(homeMode) Matrix.multiplyMM(g.mirrorMvp,0,mirrorVp,0,g.model,0);
            }
            projectionDirty=false;
            updateIndicatorSpill(now);
            GLES20.glDisable(GLES20.GL_BLEND); GLES20.glDepthMask(true);
            if(homeMode) {
                drawWetReflection(now);
                GLES20.glEnableVertexAttribArray(uv);
                drawGroundShadow(now);
            }
            for(Mesh mesh:opaque) draw(mesh,now);
            drawStruts(now);
            if(transformsChanged) {
                for(Mesh mesh:transparent) {
                    Matrix.multiplyMV(mesh.worldCenter,0,mesh.group.model,0,mesh.center,0);
                    mesh.depth=camera[2]*mesh.worldCenter[0]+camera[6]*mesh.worldCenter[1]+camera[10]*mesh.worldCenter[2]+camera[14];
                }
                Collections.sort(transparent,(a,b)->Float.compare(a.depth,b.depth));
            }
            GLES20.glEnable(GLES20.GL_BLEND); GLES20.glBlendFuncSeparate(GLES20.GL_SRC_ALPHA,GLES20.GL_ONE_MINUS_SRC_ALPHA,GLES20.GL_ONE,GLES20.GL_ONE_MINUS_SRC_ALPHA);
            GLES20.glDepthMask(false);
            for(Mesh mesh:transparent) draw(mesh,now);
            // Additive local light spill: no framebuffer, blur or extra textures.
            GLES20.glBlendFuncSeparate(GLES20.GL_SRC_ALPHA,GLES20.GL_ONE,GLES20.GL_ONE,GLES20.GL_ONE_MINUS_SRC_ALPHA);
            for(Mesh mesh:halos) draw(mesh,now);
            GLES20.glDepthMask(true); GLES20.glDisable(GLES20.GL_BLEND);
            GLES20.glDisableVertexAttribArray(position); GLES20.glDisableVertexAttribArray(normal); GLES20.glDisableVertexAttribArray(uv);
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER,0); GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER,0);
            wasMoving=moving;
            removeCallbacks(nextFrame);
            if(!widgetActive||!renderResumed) {
                previousContinuous=false;
                return;
            }
            long end=SystemClock.elapsedRealtime();
            boolean continuous=moving||speed>0;
            boolean animated=continuous||dragging||returning;
            if(animated&&previousContinuous) {
                pacer.sample(end-now,frameGap);
                sampleStats(frameGap,end-now);
            } else resetStats();
            frameInterval=pacer.interval();
            if(continuous) postDelayed(nextFrame,Math.max(1L,frameInterval-(end-now)));
            else if(state.isBlinking()) postDelayed(nextFrame,state.nextBlinkDelay(end));
            previousContinuous=animated;
        }
        // Ground-plane, depth-tested mirror of the existing exterior. No FBO,
        // extra geometry, blur texture or readback. Premultiplied output is
        // written once per visible reflected surface, then normal depth resets.
        private void updateIndicatorSpill(long now) {
            indicatorCount=0;
            if(state.isBlinking()) {
                for(IndicatorSource source:indicatorSources) {
                    if(indicatorCount>=6) break;
                    if(!lit(source.lamp,now)) continue;
                    Matrix.multiplyMV(indicatorWorld,0,source.group.model,0,source.local,0);
                    int k=indicatorCount++*4;
                    indicatorPoints[k]=indicatorWorld[0];
                    indicatorPoints[k+1]=indicatorWorld[1];
                    indicatorPoints[k+2]=indicatorWorld[2];
                    indicatorPoints[k+3]=1f;
                }
            }
            GLES20.glUniform1i(indicatorCountUniform,indicatorCount);
            if(indicatorCount>0) GLES20.glUniform4fv(indicatorPointsUniform,indicatorCount,indicatorPoints,0);
        }
        private void drawWetReflection(long now) {
            reflecting=true;
            GLES20.glUseProgram(reflectionProgram);
            GLES20.glUniform1f(reflectionNeon,neonLevel);
            for(Mesh mesh:opaque)
                if(mesh.material.cabin==0f && mesh.reflectionCount>0 && mesh.canReflect()) draw(mesh,now);
            // Windows are above the short ground-reflection fade distance.
            // Do not submit their geometry again.
            reflecting=false;
            // The main pass uses different MVPs and the full material uniforms.
            resetDrawCache();
            GLES20.glUseProgram(program);
            GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT);
        }

        private void draw(Mesh m,long now) {
            Material mat=m.material;
            boolean lampOn=lit(mat.name,now);
            float welcome=0f;
            if(!lampOn) {
                switch(mat.name) {
                    case "HEADLIGHTS": welcome=headWelcome; break;
                    case "PARKING_FRONT": case "PARKING_REAR":
                    case "PLATE_LIGHT": welcome=parkingWelcome; break;
                }
            }
            if(mat.halo && !lampOn && welcome<.003f) return;
            if(lastDrawGroup!=m.group) {
                GLES20.glUniformMatrix4fv(reflecting?reflectionMatrix:matrixUniform,1,false,reflecting?m.group.mirrorMvp:m.group.mvp,0);
                GLES20.glUniformMatrix4fv(reflecting?reflectionModel:modelUniform,1,false,m.group.model,0);
                lastDrawGroup=m.group;
            }
            float[] override=mat.bodyPaint?framePaint:null;
            float[] color=override!=null?override:lampOn?mat.onColor:mat.color;
            float[] glow=lampOn?mat.glow:zero;
            if(lampOn&&mat.name.equals("PARKING_REAR")&&state.isBrakeOn()) {
                for(int i=0;i<3;i++) welcomeGlow[i]=mat.glow[i]*3.6f;
                glow=welcomeGlow;
            }
            if(welcome>.003f) {
                for(int i=0;i<4;i++)
                    welcomeColor[i]=mat.color[i]+(mat.onColor[i]-mat.color[i])*welcome;
                for(int i=0;i<3;i++) welcomeGlow[i]=mat.glow[i]*welcome;
                color=welcomeColor;
                glow=welcomeGlow;
            }
            if(!colorValid||!java.util.Arrays.equals(lastColor,color)) {
                GLES20.glUniform4fv(reflecting?reflectionColor:colorUniform,1,color,0);
                System.arraycopy(color,0,lastColor,0,4);
                colorValid=true;
            }
            if(!glowValid||!java.util.Arrays.equals(lastGlow,glow)) {
                GLES20.glUniform3fv(reflecting?reflectionGlow:glowUniform,1,glow,0);
                System.arraycopy(glow,0,lastGlow,0,3);
                glowValid=true;
            }
            if(lastDrawMaterial!=mat) {
                if(reflecting) GLES20.glUniform1f(reflectionPaint,mat.bodyPaint?1f:0f);
                else {
                    GLES20.glUniform1f(paintUniform,mat.bodyPaint?1f:0f);
                    GLES20.glUniform1f(glassUniform,mat.windowGlass?1f:0f);
                    GLES20.glUniform1f(shadowUniform,"GROUND_SHADOW".equals(mat.name)?1f:0f);
                    GLES20.glUniform1f(haloUniform,mat.halo?1f:0f);
                    GLES20.glUniform1f(cabinUniform,mat.cabin);
                    GLES20.glUniform1f(opticsUniform,mat.name.equals("BUMPER_REFLECTOR")?4f:mat.lampLens?2f:mat.optic?1f:mat.reflector?3f:0f);
                    GLES20.glUniform2f(coatUniform,mat.coat,mat.coatRough);
                    GLES20.glUniform1f(metalUniform,mat.metal);
                    GLES20.glUniform1f(roughUniform,mat.rough);
                    GLES20.glUniform1f(texturedUniform,mat.textured?1:0);
                }
                lastDrawMaterial=mat;
            }
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER,m.vbo);
            GLES20.glVertexAttribPointer(position,3,GLES20.GL_FLOAT,false,32,0);
            GLES20.glVertexAttribPointer(normal,3,GLES20.GL_FLOAT,false,32,12);
            if(!reflecting) GLES20.glVertexAttribPointer(uv,2,GLES20.GL_FLOAT,false,32,24);
            GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER,reflecting?m.reflectionIbo:m.ibo);
            int indexCount=reflecting?m.reflectionCount:m.count;
            GLES20.glDrawElements(GLES20.GL_TRIANGLES,indexCount,GLES20.GL_UNSIGNED_SHORT,0);
            draws++;
            triangles+=indexCount/3;
        }
        private boolean lit(String name,long now) {
            switch(name) {
                case "HEADLIGHTS": return state.areHeadlightsOn();
                case "PARKING_FRONT": return state.areParkingLightsOn();
                case "PARKING_REAR": return state.areParkingLightsOn()||state.isBrakeOn();
                case "PLATE_LIGHT": return state.areParkingLightsOn();
                case "HIGH_BEAM": return state.isHighBeamOn();
                case "REVERSE": return state.isReverseOn();
                case "FOG_FRONT": return state.isFrontFogOn();
                case "FOG_REAR": return state.isRearFogOn();
                case "TURN_LEFT": return state.isLeftTurnLit(now);
                case "TURN_RIGHT": return state.isRightTurnLit(now);
                case "HAZARDS": return state.areHazardLampsLit(now);
                default: return false;
            }
        }
    }
    private static int linkProgram(String vertex,String fragment) {
        int program=GLES20.glCreateProgram();
        int vs=shader(GLES20.GL_VERTEX_SHADER,vertex);
        int fs=shader(GLES20.GL_FRAGMENT_SHADER,fragment);
        GLES20.glAttachShader(program,vs); GLES20.glAttachShader(program,fs);
        // Both shaders use the same locations for position and normal.
        GLES20.glBindAttribLocation(program,0,"aPosition");
        GLES20.glBindAttribLocation(program,1,"aNormal");
        GLES20.glBindAttribLocation(program,2,"aUv");
        GLES20.glLinkProgram(program);
        int[] status=new int[1];
        GLES20.glGetProgramiv(program,GLES20.GL_LINK_STATUS,status,0);
        if(status[0]==0) throw new IllegalStateException(GLES20.glGetProgramInfoLog(program));
        GLES20.glDeleteShader(vs); GLES20.glDeleteShader(fs);
        return program;
    }
    private static int shader(int type,String source) {
        int id=GLES20.glCreateShader(type);
        GLES20.glShaderSource(id,source); GLES20.glCompileShader(id);
        int[] status=new int[1]; GLES20.glGetShaderiv(id,GLES20.GL_COMPILE_STATUS,status,0);
        if(status[0]==0) throw new IllegalStateException(GLES20.glGetShaderInfoLog(id));
        return id;
    }
}
