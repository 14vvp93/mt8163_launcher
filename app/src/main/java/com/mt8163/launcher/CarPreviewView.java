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
import javax.microedition.khronos.opengles.GL10;

/** Dedicated GLB V2 viewer: indexed meshes, one texture, independently animated hinges. */
public final class CarPreviewView extends GLSurfaceView {
    private final Scene scene;
    private float lastX;

    public CarPreviewView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setEGLContextClientVersion(2);
        setEGLConfigChooser(8,8,8,8,16,0);
        scene = new Scene(context.getApplicationContext());
        setRenderer(scene);
        setRenderMode(RENDERMODE_WHEN_DIRTY);
        setPreserveEGLContextOnPause(true);
    }

    public void setPanel(CarState.Panel panel, boolean open) {
        queueEvent(() -> scene.state.setOpen(panel, open));
        requestRender();
    }
    public void setLamp(String lamp, boolean on) {
        queueEvent(() -> {
            switch(lamp) {
                case "headlights": scene.state.setHeadlights(on); break;
                case "parking": scene.state.setParkingLights(on); break;
                case "plate": scene.state.setPlateLights(on); break;
                case "hazards": scene.state.setHazards(on,SystemClock.elapsedRealtime()); break;
                default: throw new IllegalArgumentException(lamp);
            }
        });
        requestRender();
    }
    @Override public boolean onTouchEvent(MotionEvent event) {
        switch(event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: lastX=event.getX(); return true;
            case MotionEvent.ACTION_MOVE:
                final float d=(event.getX()-lastX)*360f/Math.max(1,getWidth());
                lastX=event.getX();
                queueEvent(() -> scene.yaw=(scene.yaw+d)%360f);
                requestRender(); return true;
            case MotionEvent.ACTION_UP: performClick(); return true;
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
        final float[] color, glow;
        final float metal, rough;
        final String name;
        final boolean blend, textured;
        Material(JSONObject j) throws Exception {
            name=j.optString("name");
            JSONObject p=j.optJSONObject("pbrMetallicRoughness");
            if(p==null) p=new JSONObject();
            JSONArray c=p.optJSONArray("baseColorFactor");
            color=c==null?new float[]{1,1,1,1}:vec(c,4);
            metal=(float)p.optDouble("metallicFactor",0);
            rough=(float)p.optDouble("roughnessFactor",.6);
            blend="BLEND".equals(j.optString("alphaMode"));
            textured=p.has("baseColorTexture");
            switch(name) {
                case "HEADLIGHTS": glow=new float[]{1,.94f,.78f}; break;
                case "PARKING_FRONT": glow=new float[]{1,.82f,.52f}; break;
                case "PARKING_REAR": glow=new float[]{1,.025f,.012f}; break;
                case "HAZARDS": glow=new float[]{1,.32f,.015f}; break;
                case "PLATE_LIGHT": glow=new float[]{1,.95f,.8f}; break;
                default: glow=new float[3];
            }
        }
    }

    private static final class Group {
        final CarState.Panel panel;
        final float[] pivot, axis;
        final float angle;
        final float[] model=new float[16], mvp=new float[16];
        float progress;
        Group(JSONObject node, JSONObject config) throws Exception {
            String name=node.getString("name");
            panel="BODY".equals(name)?null:CarState.Panel.valueOf(name);
            pivot=vec(node.getJSONArray("translation"),3);
            if(panel==null) { axis=new float[]{0,1,0}; angle=0; }
            else {
                JSONObject p=config.getJSONObject(name);
                axis=vec(p.getJSONArray("axis"),3);
                angle=(float)p.getDouble("open_angle_deg");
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
        final CarState state=new CarState();
        final List<Group> groups=new ArrayList<>();
        final List<Mesh> opaque=new ArrayList<>(), transparent=new ArrayList<>();
        final float[] projection=new float[16], camera=new float[16], vp=new float[16];
        final float[] zero=new float[3];
        float yaw=-35;
        long previousFrame;
        int program, position, normal, uv, matrixUniform, modelUniform,
            colorUniform, glowUniform, metalUniform, roughUniform, textureUniform, texturedUniform, texture;
        Scene(Context context) { this.context=context; }

        @Override public void onSurfaceCreated(GL10 gl,EGLConfig config) {
            GLES20.glClearColor(.035f,.035f,.045f,1);
            GLES20.glEnable(GLES20.GL_DEPTH_TEST);
            GLES20.glDisable(GLES20.GL_CULL_FACE);
            program=GLES20.glCreateProgram();
            int vs=shader(GLES20.GL_VERTEX_SHADER,
                "attribute vec3 aPosition; attribute vec3 aNormal; attribute vec2 aUv;"
                +"uniform mat4 uMvp; uniform mat4 uModel; varying mediump vec3 vNormal; varying mediump vec3 vPos; varying mediump vec2 vUv;"
                +"void main(){vec4 p=uModel*vec4(aPosition,1.0); vPos=p.xyz;"
                +"vNormal=(uModel*vec4(aNormal,0.0)).xyz; vUv=aUv; gl_Position=uMvp*vec4(aPosition,1.0);}");
            int fs=shader(GLES20.GL_FRAGMENT_SHADER,
                "precision mediump float; varying mediump vec3 vNormal; varying mediump vec3 vPos; varying mediump vec2 vUv;"
                +"uniform vec4 uColor; uniform vec3 uGlow; uniform float uMetal; uniform float uRough;"
                +"uniform sampler2D uTexture; uniform float uTextured;"
                +"void main(){vec4 c=uColor; if(uTextured>0.5)c*=texture2D(uTexture,vUv);"
                +"vec3 n=normalize(vNormal); if(!gl_FrontFacing)n=-n;"
                +"vec3 l=normalize(vec3(-0.5,0.9,0.7)); vec3 v=normalize(vec3(0.0,3.0,7.0)-vPos);"
                +"float d=max(0.0,dot(n,l)); float fill=max(0.0,dot(n,normalize(vec3(0.7,0.4,-0.8))));"
                +"float spec=pow(max(0.0,dot(n,normalize(l+v))),mix(60.0,5.0,uRough));"
                +"vec3 base=c.rgb*(0.48+0.50*d+0.18*fill)+vec3(spec*(0.12+0.38*uMetal));"
                +"vec3 outColor=pow(max(vec3(0.0),base+uGlow),vec3(0.4545));"
                +"gl_FragColor=vec4(clamp(outColor,0.0,1.0),max(c.a,0.85*max(uGlow.r,max(uGlow.g,uGlow.b))));}");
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
            textureUniform=uniform("uTexture"); texturedUniform=uniform("uTextured");
            groups.clear(); opaque.clear(); transparent.clear();
            try {
                Glb g=new Glb(read(context,"car/mazda_bk.glb"));
                JSONObject panels=new JSONObject(new String(read(context,"car/mazda_states.json"),"UTF-8")).getJSONObject("panels");
                JSONArray materials=g.json.getJSONArray("materials"), nodes=g.json.getJSONArray("nodes"), meshes=g.json.getJSONArray("meshes");
                Material[] mats=new Material[materials.length()];
                for(int i=0;i<mats.length;i++) mats[i]=new Material(materials.getJSONObject(i));
                Bitmap b=g.bitmap();
                if(b==null) throw new IllegalArgumentException("Missing plate texture");
                int[] ids=new int[1]; GLES20.glGenTextures(1,ids,0); texture=ids[0];
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,texture);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_WRAP_S,GLES20.GL_CLAMP_TO_EDGE);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_WRAP_T,GLES20.GL_CLAMP_TO_EDGE);
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D,0,b,0); b.recycle();
                JSONArray children=nodes.getJSONObject(0).getJSONArray("children");
                for(int i=0;i<children.length();i++) {
                    JSONObject node=nodes.getJSONObject(children.getInt(i));
                    Group group=new Group(node,panels); groups.add(group);
                    JSONArray kids=node.getJSONArray("children");
                    for(int k=0;k<kids.length();k++) {
                        JSONObject mesh=meshes.getJSONObject(nodes.getJSONObject(kids.getInt(k)).getInt("mesh"));
                        JSONArray primitives=mesh.getJSONArray("primitives");
                        for(int j=0;j<primitives.length();j++) {
                            JSONObject p=primitives.getJSONObject(j); Material m=mats[p.getInt("material")];
                            (m.blend?transparent:opaque).add(g.mesh(p,group,m));
                        }
                    }
                }
                GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER,0);
                GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER,0);
            } catch(Exception e) { throw new IllegalStateException("Cannot load Mazda GLB",e); }
            previousFrame=0;
        }
        private int uniform(String name) { return GLES20.glGetUniformLocation(program,name); }
        @Override public void onSurfaceChanged(GL10 gl,int width,int height) {
            GLES20.glViewport(0,0,width,height);
            float aspect=(float)width/Math.max(1,height);
            float half=Math.max(2.9f,1.75f*aspect);
            Matrix.orthoM(projection,0,-half,half,-half/aspect,half/aspect,.1f,30f);
            Matrix.setLookAtM(camera,0,0,3,7,0,.8f,0,0,1,0);
            Matrix.multiplyMM(vp,0,projection,0,camera,0);
        }
        @Override public void onDrawFrame(GL10 gl) {
            long now=SystemClock.elapsedRealtime();
            float dt=previousFrame==0?.033f:Math.min(.05f,(now-previousFrame)/1000f);
            previousFrame=now;
            boolean moving=false;
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT|GLES20.GL_DEPTH_BUFFER_BIT);
            GLES20.glUseProgram(program);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,texture);
            GLES20.glUniform1i(textureUniform,0);
            GLES20.glEnableVertexAttribArray(position); GLES20.glEnableVertexAttribArray(normal); GLES20.glEnableVertexAttribArray(uv);
            for(Group g:groups) {
                if(g.panel!=null) {
                    float target=state.isOpen(g.panel)?1:0;
                    float step=dt/.45f;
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
            for(Mesh mesh:opaque) draw(mesh,now);
            for(Mesh mesh:transparent) {
                Matrix.multiplyMV(mesh.worldCenter,0,mesh.group.model,0,mesh.center,0);
                mesh.depth=camera[2]*mesh.worldCenter[0]+camera[6]*mesh.worldCenter[1]+camera[10]*mesh.worldCenter[2]+camera[14];
            }
            Collections.sort(transparent,(a,b)->Float.compare(a.depth,b.depth));
            GLES20.glEnable(GLES20.GL_BLEND); GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA,GLES20.GL_ONE_MINUS_SRC_ALPHA);
            GLES20.glDepthMask(false);
            for(Mesh mesh:transparent) draw(mesh,now);
            GLES20.glDepthMask(true); GLES20.glDisable(GLES20.GL_BLEND);
            GLES20.glDisableVertexAttribArray(position); GLES20.glDisableVertexAttribArray(normal); GLES20.glDisableVertexAttribArray(uv);
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER,0); GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER,0);
            if(moving) postDelayed(CarPreviewView.this::requestRender,33);
            else if(state.areHazardsOn()) postDelayed(CarPreviewView.this::requestRender,50);
        }
        private void draw(Mesh m,long now) {
            Material mat=m.material;
            GLES20.glUniformMatrix4fv(matrixUniform,1,false,m.group.mvp,0);
            GLES20.glUniformMatrix4fv(modelUniform,1,false,m.group.model,0);
            GLES20.glUniform4fv(colorUniform,1,mat.color,0);
            GLES20.glUniform3fv(glowUniform,1,lit(mat.name,now)?mat.glow:zero,0);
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
                case "PLATE_LIGHT": return state.arePlateLightsOn();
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
