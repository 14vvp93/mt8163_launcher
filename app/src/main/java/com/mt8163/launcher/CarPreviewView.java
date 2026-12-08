package com.mt8163.launcher;

import android.content.Context;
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
    private boolean dragging;
    private static final CarState SHARED_STATE = new CarState();
    static CarState sharedState() { return SHARED_STATE; }
    private volatile boolean homeMode;
    private final Runnable nextFrame=this::requestRender;

    @Override public void onPause() {
        removeCallbacks(nextFrame);
        super.onPause();
        removeCallbacks(nextFrame);
    }

    public CarPreviewView(Context context, AttributeSet attrs) {
        super(context, attrs);
        PaintSettings.load(context);
        setEGLContextClientVersion(2);
        setEGLConfigChooser(CarPreviewView::chooseConfig);
        scene = new Scene(context.getApplicationContext());
        setRenderer(scene);
        setRenderMode(RENDERMODE_WHEN_DIRTY);
        // Only the visible screen needs a GL context on the MT8163.
        setPreserveEGLContextOnPause(false);
    }

    /** Prefer 2x MSAA on mobile; preserve a non-MSAA fallback for MT8163. */
    private static EGLConfig chooseConfig(EGL10 egl, EGLDisplay display) {
        for (int samples : new int[]{2,0}) {
            for (int depth : new int[]{24,16}) {
                int[] spec = {EGL10.EGL_RED_SIZE,8,EGL10.EGL_GREEN_SIZE,8,
                        EGL10.EGL_BLUE_SIZE,8,EGL10.EGL_ALPHA_SIZE,8,EGL10.EGL_DEPTH_SIZE,depth,
                        0x3040,4,0x3032,samples>0?1:0,0x3031,samples,EGL10.EGL_NONE};
                int[] count = new int[1];
                EGLConfig[] configs = new EGLConfig[1];
                if (egl.eglChooseConfig(display,spec,configs,1,count) && count[0]>0)
                    return configs[0];
            }
        }
        throw new IllegalStateException("No GLES2 EGL configuration");
    }

    void setHomeMode() {
        homeMode=true;
        // Transparent, premultiplied RGBA surface above the original dashboard artwork.
        setZOrderOnTop(true);
        getHolder().setFormat(android.graphics.PixelFormat.RGBA_8888);
    }

    public void setPanel(CarState.Panel panel, boolean open) {
        SHARED_STATE.setOpen(panel, open);
        requestRender();
    }
    public void setLamp(String lamp, boolean on) {
        {
            switch(lamp) {
                case "headlights": scene.state.setHeadlights(on); break;
                case "parking": scene.state.setParkingLights(on); break;
                case "plate": scene.state.setPlateLights(on); break;
                case "hazards": scene.state.setHazards(on,SystemClock.elapsedRealtime()); break;
                case "high_beam": scene.state.setHighBeam(on); break;
                case "front_fog": scene.state.setFrontFog(on); break;
                case "rear_fog": scene.state.setRearFog(on); break;
                case "turn_left": scene.state.setTurnLeft(on,SystemClock.elapsedRealtime()); break;
                case "turn_right": scene.state.setTurnRight(on,SystemClock.elapsedRealtime()); break;
                default: throw new IllegalArgumentException(lamp);
            }
        }
        requestRender();
    }
    @Override public boolean onTouchEvent(MotionEvent event) {
        switch(event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lastX=downX=event.getX(); downY=event.getY(); dragging=false; return true;
            case MotionEvent.ACTION_MOVE:
                if(!dragging && Math.hypot(event.getX()-downX,event.getY()-downY) > android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop()) dragging=true;
                if(dragging) {
                    SHARED_STATE.rotate((event.getX()-lastX)*360f/Math.max(1,getWidth()));
                    requestRender();
                }
                lastX=event.getX(); return true;
            case MotionEvent.ACTION_UP:
                if(!dragging) performClick(); return true;
            case MotionEvent.ACTION_CANCEL: dragging=false; return true;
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
        final float metal, rough, coat, coatRough;
        final String name;
        final boolean blend, textured, halo, bodyPaint, windowGlass;
        Material(JSONObject j, JSONObject lights, JSONObject paint) throws Exception {
            String materialName=j.optString("name");
            halo=materialName.endsWith("_HALO");
            name=halo?materialName.substring(0,materialName.length()-5):materialName;
            JSONObject p=j.optJSONObject("pbrMetallicRoughness");
            if(p==null) p=new JSONObject();
            bodyPaint = "carpaint".equalsIgnoreCase(materialName);
            windowGlass = "windowglass".equalsIgnoreCase(materialName);
            boolean tyre = "tire".equalsIgnoreCase(materialName) || "Tyre rubber".equalsIgnoreCase(materialName);
            if(bodyPaint && paint != null) p = paint;
            JSONArray c=p.optJSONArray("baseColorFactor");
            color=windowGlass?new float[]{.025f,.030f,.035f,.42f}:tyre?new float[]{.024f,.025f,.027f,1}:c==null?new float[]{1,1,1,1}:vec(c,4);
            metal=tyre||windowGlass?0f:(float)p.optDouble("metallicFactor",0);
            rough=windowGlass?.12f:tyre?.88f:(float)p.optDouble("roughnessFactor",.6);
            blend="BLEND".equals(j.optString("alphaMode"));
            textured=p.has("baseColorTexture");
            JSONObject ext=j.optJSONObject("extensions");
            JSONObject cc=bodyPaint&&paint!=null?paint:ext==null?null:ext.optJSONObject("KHR_materials_clearcoat");
            coat=tyre||windowGlass||cc==null?0:(float)cc.optDouble("clearcoatFactor",0);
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
        final float[] model=new float[16], mvp=new float[16];
        float progress;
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

    private static final class Mesh {
        final Group group;
        final Material material;
        final int vbo, ibo, count;
        final float[] center=new float[4], worldCenter=new float[4];
        float depth;
        Mesh(Group group,Material mat,FloatBuffer data,ShortBuffer indices,float[] c) {
            this.group=group; material=mat; count=indices.remaining();
            System.arraycopy(c,0,center,0,3); center[3]=1;
            int[] id=new int[2];
            GLES20.glGenBuffers(2,id,0);
            vbo=id[0]; ibo=id[1];
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER,vbo);
            GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER,data.remaining()*4,data,GLES20.GL_STATIC_DRAW);
            GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER,ibo);
            GLES20.glBufferData(GLES20.GL_ELEMENT_ARRAY_BUFFER,count*2,indices,GLES20.GL_STATIC_DRAW);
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

    /** Only the validated, tightly packed GLB format produced for this project. */
    private static final class Glb {
        final JSONObject json;
        final ByteBuffer data;
        final int bin;
        Glb(byte[] bytes) throws Exception {
            data=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
            if(data.getInt(0)!=0x46546c67 || data.getInt(4)!=2 || data.getInt(8)!=bytes.length
                    || data.getInt(16)!=0x4e4f534a) throw new IllegalArgumentException("Invalid GLB");
            int len=data.getInt(12);
            json=new JSONObject(new String(bytes,20,len,"UTF-8"));
            if(data.getInt(24+len)!=0x004e4942) throw new IllegalArgumentException("Missing BIN");
            bin=28+len;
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
            return BitmapFactory.decodeByteArray(data.array(),bin+v.optInt("byteOffset"),v.getInt("byteLength"));
        }
        Mesh mesh(JSONObject primitive,Group group,Material mat) throws Exception {
            JSONObject a=primitive.getJSONObject("attributes");
            JSONObject pos=accessor(a.getInt("POSITION")), norm=accessor(a.getInt("NORMAL"));
            int n=pos.getInt("count");
            if(n>65535 || norm.getInt("count")!=n) throw new IllegalArgumentException("Vertex count");
            int po=offset(pos), no=offset(norm);
            int uv=a.has("TEXCOORD_0")?offset(accessor(a.getInt("TEXCOORD_0"))):-1;
            FloatBuffer vertices=ByteBuffer.allocateDirect(n*32).order(ByteOrder.nativeOrder()).asFloatBuffer();
            float[] center=new float[3];
            for(int i=0;i<n;i++) {
                for(int k=0;k<3;k++) { float v=f(po+i*12+k*4); vertices.put(v); center[k]+=v/n; }
                for(int k=0;k<3;k++) vertices.put(f(no+i*12+k*4));
                vertices.put(uv<0?0:f(uv+i*8)); vertices.put(uv<0?0:f(uv+i*8+4));
            }
            vertices.flip();
            JSONObject idx=accessor(primitive.getInt("indices"));
            int count=idx.getInt("count"), off=offset(idx), type=idx.getInt("componentType");
            if(type!=5125 && type!=5123) throw new IllegalArgumentException("Index type");
            ShortBuffer indices=ByteBuffer.allocateDirect(count*2).order(ByteOrder.nativeOrder()).asShortBuffer();
            for(int i=0;i<count;i++) {
                int v=type==5125?data.getInt(off+i*4):data.getShort(off+i*2)&65535;
                if(v<0 || v>=n) throw new IllegalArgumentException("Invalid index");
                indices.put((short)v);
            }
            indices.flip();
            return new Mesh(group,mat,vertices,indices,center);
        }
    }

    private final class Scene implements Renderer {
        final Context context;
        final CarState state=SHARED_STATE;
        final List<Group> groups=new ArrayList<>();
        final List<Mesh> opaque=new ArrayList<>(), transparent=new ArrayList<>(), halos=new ArrayList<>();
        final Mesh[] struts=new Mesh[4];
        Group hatch;
        Mesh groundShadow;
        final float[] projection=new float[16], camera=new float[16], vp=new float[16];
        final float[] zero=new float[3];
        float yaw=-35;
        long previousFrame;
        boolean wasMoving;
        int program, position, normal, uv, matrixUniform, modelUniform,
            colorUniform, glowUniform, metalUniform, roughUniform, coatUniform,
            textureUniform, studioUniform, texturedUniform, haloUniform, paintUniform, glassUniform, shadowUniform, texture, studio;
        Scene(Context context) { this.context=context; }

        @Override public void onSurfaceCreated(GL10 gl,EGLConfig config) {
            GLES20.glClearColor(homeMode?0:.035f,homeMode?0:.035f,homeMode?0:.045f,homeMode?0:1);
            GLES20.glEnable(GLES20.GL_DEPTH_TEST);
            GLES20.glDisable(GLES20.GL_CULL_FACE);
            program=GLES20.glCreateProgram();
            int vs, fs;
            try {
                vs=shader(GLES20.GL_VERTEX_SHADER,new String(read(context,"car/car.vert"),"UTF-8"));
                fs=shader(GLES20.GL_FRAGMENT_SHADER,new String(read(context,"car/car.frag"),"UTF-8"));
            } catch(Exception e) { throw new IllegalStateException("Cannot load car shaders",e); }
            GLES20.glAttachShader(program,vs); GLES20.glAttachShader(program,fs); GLES20.glLinkProgram(program);
            int[] status=new int[1];
            GLES20.glGetProgramiv(program,GLES20.GL_LINK_STATUS,status,0);
            if(status[0]==0) throw new IllegalStateException(GLES20.glGetProgramInfoLog(program));
            GLES20.glDeleteShader(vs); GLES20.glDeleteShader(fs);
            position=GLES20.glGetAttribLocation(program,"aPosition");
            normal=GLES20.glGetAttribLocation(program,"aNormal");
            uv=GLES20.glGetAttribLocation(program,"aUv");
            matrixUniform=uniform("uMvp"); modelUniform=uniform("uModel"); colorUniform=uniform("uColor");
            glowUniform=uniform("uGlow"); metalUniform=uniform("uMetal"); roughUniform=uniform("uRough");
            textureUniform=uniform("uTexture"); studioUniform=uniform("uStudio");
            texturedUniform=uniform("uTextured"); coatUniform=uniform("uCoat");
            haloUniform=uniform("uHalo"); paintUniform=uniform("uBodyPaint"); glassUniform=uniform("uWindowGlass"); shadowUniform=uniform("uGroundShadow");
            groups.clear(); opaque.clear(); transparent.clear(); halos.clear(); hatch=null; groundShadow=null;
            try {
                Glb g=new Glb(read(context,"car/mazda_bk.glb"));
                JSONObject settings=new JSONObject(new String(read(context,"car/mazda_states.json"),"UTF-8"));
                JSONObject panels=settings.getJSONObject("panels"), lights=settings.getJSONObject("lights");
                JSONArray materials=g.json.getJSONArray("materials"), nodes=g.json.getJSONArray("nodes"), meshes=g.json.getJSONArray("meshes");
                Material[] mats=new Material[materials.length()];
                for(int i=0;i<mats.length;i++) mats[i]=new Material(materials.getJSONObject(i),lights,settings.optJSONObject("paint"));
                texture=uploadTexture(UaPlateTexture.create(),false);
                byte[] env=read(context,"car/studio.png");
                studio=uploadTexture(BitmapFactory.decodeByteArray(env,0,env.length),true);
                JSONArray children=nodes.getJSONObject(0).getJSONArray("children");
                for(int i=0;i<children.length();i++) {
                    JSONObject node=nodes.getJSONObject(children.getInt(i));
                    Group group=new Group(node,panels); groups.add(group);
                    if(group.panel!=null && state.isOpen(group.panel)) group.progress=1f;
                    if(group.panel==CarState.Panel.TRUNK) hatch=group;
                    JSONArray kids=node.getJSONArray("children");
                    for(int k=0;k<kids.length();k++) {
                        JSONObject mesh=meshes.getJSONObject(nodes.getJSONObject(kids.getInt(k)).getInt("mesh"));
                        JSONArray primitives=mesh.getJSONArray("primitives");
                        for(int j=0;j<primitives.length();j++) {
                            JSONObject p=primitives.getJSONObject(j); Material m=mats[p.getInt("material")];
                            (m.halo?halos:m.blend?transparent:opaque).add(g.mesh(p,group,m));
                        }
                    }
                }
                if(homeMode) {
                    JSONObject bodyNode=new JSONObject("{\"name\":\"BODY\",\"translation\":[0,0,0]}");
                    Material shadowMat=new Material(new JSONObject("{\"name\":\"GROUND_SHADOW\"}"),lights,null);
                    groundShadow=shadowMesh(new Group(bodyNode,panels),shadowMat);
                }
                if(hatch!=null) {
                    JSONObject bodyNode=new JSONObject("{\"name\":\"BODY\",\"translation\":[0,0,0]}");
                    Material barrel=new Material(new JSONObject("{\"name\":\"strut\",\"pbrMetallicRoughness\":{\"baseColorFactor\":[0.018,0.02,0.022,1],\"roughnessFactor\":0.55}}"),lights,null);
                    Material rod=new Material(new JSONObject("{\"name\":\"strutRod\",\"pbrMetallicRoughness\":{\"baseColorFactor\":[0.52,0.55,0.58,1],\"metallicFactor\":0.85,\"roughnessFactor\":0.19}}"),lights,null);
                    for(int i=0;i<4;i++) struts[i]=cylinder(new Group(bodyNode,panels),i%2==0?barrel:rod,i%2==0?.013f:.006f);
                }
                GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER,0);
                GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER,0);
            } catch(Exception e) { throw new IllegalStateException("Cannot load Mazda GLB",e); }
            previousFrame=0;
            wasMoving=false;
            int error=GLES20.glGetError();
            if(error!=GLES20.GL_NO_ERROR) throw new IllegalStateException("GL initialization error "+error);
        }
        private Mesh shadowMesh(Group group, Material material) {
            FloatBuffer v=ByteBuffer.allocateDirect(4*32).order(ByteOrder.nativeOrder()).asFloatBuffer();
            ShortBuffer idx=ByteBuffer.allocateDirect(6*2).order(ByteOrder.nativeOrder()).asShortBuffer();
            for(int i=0;i<4;i++) {
                float u=(i&1)==0?0:1, w=i<2?0:1;
                v.put((2*u-1)*2.33f).put(.012f).put((2*w-1)*1.02f);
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
        private void strutPart(Mesh m,float x,float y,float z,float angle,float start,float length,long now) {
            Matrix.setIdentityM(m.group.model,0);
            Matrix.rotateM(m.group.model,0,yaw-90,0,1,0);
            Matrix.translateM(m.group.model,0,x,y,z);
            Matrix.rotateM(m.group.model,0,angle,0,0,1);
            Matrix.translateM(m.group.model,0,0,start,0);
            Matrix.scaleM(m.group.model,0,1,length,1);
            Matrix.multiplyMM(m.group.mvp,0,vp,0,m.group.model,0);
            draw(m,now);
        }
        private void drawStruts(long now) {
            if(hatch==null || hatch.progress<.045f) return;
            float t=hatch.progress*hatch.progress*(3-2*hatch.progress);
            double a=Math.toRadians(hatch.angle*t);
            // Mount at hatch edge; fixed end at the rear body pillar.
            float x=-1.91f,y=.88f;
            float ex=hatch.pivot[0]+(float)(-.26*Math.cos(a)+.22*Math.sin(a));
            float ey=hatch.pivot[1]+(float)(-.26*Math.sin(a)-.22*Math.cos(a));
            float dx=ex-x,dy=ey-y,len=(float)Math.hypot(dx,dy);
            float angle=(float)Math.toDegrees(Math.atan2(-dx,dy));
            float barrel=Math.min(.27f,len*.92f);
            for(int i=0;i<2;i++) {
                float z=i==0?-.56f:.56f;
                strutPart(struts[i*2],x,y,z,angle,0,barrel,now);
                strutPart(struts[i*2+1],x,y,z,angle,barrel*.85f,len-barrel*.85f,now);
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
            // Platform centre (640,363), 110 pixels/metre, pitch atan(1.05/7).
            // Centre of the ground projects onto the centre of the ellipse at every yaw.
            float half=homeMode?580f/(2f*110f):Math.max(2.9f,1.75f*aspect);
            float target=homeMode?.763f:.8f;
            Matrix.orthoM(projection,0,-half,half,-half/aspect,half/aspect,.1f,30f);
            Matrix.setLookAtM(camera,0,0,target+1.05f,7,0,target,0,0,1,0);
            Matrix.multiplyMM(vp,0,projection,0,camera,0);
        }
        @Override public void onDrawFrame(GL10 gl) {
            long now=SystemClock.elapsedRealtime();
            yaw=state.getYaw();
            float dt=previousFrame==0||!wasMoving?0f:Math.min(.45f,(now-previousFrame)/1000f);
            previousFrame=now;
            boolean moving=false;
            GLES20.glClearColor(homeMode?0:.035f,homeMode?0:.035f,homeMode?0:.045f,homeMode?0:1);
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT|GLES20.GL_DEPTH_BUFFER_BIT);
            GLES20.glUseProgram(program);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,texture);
            GLES20.glUniform1i(textureUniform,0);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE1);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,studio);
            GLES20.glUniform1i(studioUniform,1);
            GLES20.glEnableVertexAttribArray(position); GLES20.glEnableVertexAttribArray(normal); GLES20.glEnableVertexAttribArray(uv);
            for(Group g:groups) {
                if(g.panel!=null) {
                    float target=state.isOpen(g.panel)?1:0;
                    float step=dt/g.duration;
                    g.progress+=Math.max(-step,Math.min(step,target-g.progress));
                    if(Math.abs(target-g.progress)<.0001f) g.progress=target;
                    moving|=g.progress!=target;
                }
                Matrix.setIdentityM(g.model,0);
                // Source coordinates: +X front, Y up. Rotate into frontal camera orientation.
                Matrix.rotateM(g.model,0,yaw-90,0,1,0);
                Matrix.translateM(g.model,0,g.pivot[0],g.pivot[1],g.pivot[2]);
                if(g.panel!=null) {
                    float t=g.progress*g.progress*(3-2*g.progress);
                    Matrix.rotateM(g.model,0,g.angle*t,g.axis[0],g.axis[1],g.axis[2]);
                }
                Matrix.multiplyMM(g.mvp,0,vp,0,g.model,0);
            }
            GLES20.glDisable(GLES20.GL_BLEND); GLES20.glDepthMask(true);
            if(homeMode) drawGroundShadow(now);
            for(Mesh mesh:opaque) draw(mesh,now);
            drawStruts(now);
            for(Mesh mesh:transparent) {
                Matrix.multiplyMV(mesh.worldCenter,0,mesh.group.model,0,mesh.center,0);
                mesh.depth=camera[2]*mesh.worldCenter[0]+camera[6]*mesh.worldCenter[1]+camera[10]*mesh.worldCenter[2]+camera[14];
            }
            Collections.sort(transparent,(a,b)->Float.compare(a.depth,b.depth));
            GLES20.glEnable(GLES20.GL_BLEND); GLES20.glBlendFuncSeparate(GLES20.GL_SRC_ALPHA,GLES20.GL_ONE_MINUS_SRC_ALPHA,GLES20.GL_ONE,GLES20.GL_ONE_MINUS_SRC_ALPHA);
            GLES20.glDepthMask(false);
            for(Mesh mesh:transparent) draw(mesh,now);
            // Additive local light spill: no framebuffer, blur or extra textures.
            GLES20.glBlendFuncSeparate(GLES20.GL_SRC_ALPHA,GLES20.GL_ONE,GLES20.GL_ONE,GLES20.GL_ONE);
            for(Mesh mesh:halos) draw(mesh,now);
            GLES20.glDepthMask(true); GLES20.glDisable(GLES20.GL_BLEND);
            GLES20.glDisableVertexAttribArray(position); GLES20.glDisableVertexAttribArray(normal); GLES20.glDisableVertexAttribArray(uv);
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER,0); GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER,0);
            wasMoving=moving;
            removeCallbacks(nextFrame);
            if(moving) postDelayed(nextFrame,16);
            else if(state.isBlinking()) postDelayed(nextFrame,state.nextBlinkDelay(SystemClock.elapsedRealtime()));
        }
        private void draw(Mesh m,long now) {
            Material mat=m.material;
            GLES20.glUniformMatrix4fv(matrixUniform,1,false,m.group.mvp,0);
            GLES20.glUniformMatrix4fv(modelUniform,1,false,m.group.model,0);
            boolean lampOn=lit(mat.name,now);
            if(mat.halo && !lampOn) return;
            GLES20.glUniform1f(shadowUniform,"GROUND_SHADOW".equals(mat.name)?1f:0f);
            GLES20.glUniform1f(haloUniform,mat.halo?1f:0f);
            GLES20.glUniform1f(paintUniform,mat.bodyPaint?1f:0f);
            GLES20.glUniform1f(glassUniform,mat.windowGlass?1f:0f);
            float[] override=mat.bodyPaint?PaintSettings.linearColor():null;
            GLES20.glUniform4fv(colorUniform,1,override!=null?override:lampOn?mat.onColor:mat.color,0);
            GLES20.glUniform3fv(glowUniform,1,lampOn?mat.glow:zero,0);
            GLES20.glUniform2f(coatUniform,mat.coat,mat.coatRough);
            GLES20.glUniform1f(metalUniform,mat.metal); GLES20.glUniform1f(roughUniform,mat.rough);
            GLES20.glUniform1f(texturedUniform,mat.textured?1:0);
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER,m.vbo);
            GLES20.glVertexAttribPointer(position,3,GLES20.GL_FLOAT,false,32,0);
            GLES20.glVertexAttribPointer(normal,3,GLES20.GL_FLOAT,false,32,12);
            GLES20.glVertexAttribPointer(uv,2,GLES20.GL_FLOAT,false,32,24);
            GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER,m.ibo);
            GLES20.glDrawElements(GLES20.GL_TRIANGLES,m.count,GLES20.GL_UNSIGNED_SHORT,0);
        }
        private boolean lit(String name,long now) {
            switch(name) {
                case "HEADLIGHTS": return state.areHeadlightsOn();
                case "PARKING_FRONT": case "PARKING_REAR": return state.areParkingLightsOn();
                case "PLATE_LIGHT": return state.areParkingLightsOn();
                case "HIGH_BEAM": return state.isHighBeamOn();
                case "FOG_FRONT": return state.isFrontFogOn();
                case "FOG_REAR": return state.isRearFogOn();
                case "TURN_LEFT": return state.isLeftTurnLit(now);
                case "TURN_RIGHT": return state.isRightTurnLit(now);
                case "HAZARDS": return state.areHazardLampsLit(now);
                default: return false;
            }
        }
    }
    private static int shader(int type,String source) {
        int id=GLES20.glCreateShader(type);
        GLES20.glShaderSource(id,source); GLES20.glCompileShader(id);
        int[] status=new int[1]; GLES20.glGetShaderiv(id,GLES20.GL_COMPILE_STATUS,status,0);
        if(status[0]==0) throw new IllegalStateException(GLES20.glGetShaderInfoLog(id));
        return id;
    }
}
