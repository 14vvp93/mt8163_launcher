package com.mt8163.launcher;

import android.content.Context;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/** Asset-driven GLES 2.0 preview. No model geometry in Java. */
public final class CarPreviewView extends GLSurfaceView {
    private final Scene scene;
    private float lastX;

    public CarPreviewView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setEGLContextClientVersion(2);
        setEGLConfigChooser(8, 8, 8, 8, 16, 0);
        scene = new Scene(context);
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
            switch (lamp) {
                case "headlights": scene.state.setHeadlights(on); break;
                case "parking": scene.state.setParkingLights(on); break;
                case "plate": scene.state.setPlateLights(on); break;
                case "hazards": scene.state.setHazards(on, SystemClock.elapsedRealtime()); break;
                default: throw new IllegalArgumentException(lamp);
            }
        });
        requestRender();
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lastX = event.getX();
                return true;
            case MotionEvent.ACTION_MOVE:
                float dx = event.getX() - lastX;
                lastX = event.getX();
                final float delta = dx * 360f / Math.max(1, getWidth());
                queueEvent(() -> scene.yaw = (scene.yaw + delta) % 360f);
                requestRender();
                return true;
            case MotionEvent.ACTION_UP:
                performClick();
                return true;
            case MotionEvent.ACTION_CANCEL:
                return true;
            default: return true;
        }
    }

    @Override public boolean performClick() { return super.performClick(); }

    private static final class Mesh {
        final float[] color;
        final FloatBuffer vertices;
        final int count;
        Mesh(float[] color, List<Float> data) {
            this.color = color;
            count = data.size() / 6;
            vertices = ByteBuffer.allocateDirect(data.size() * 4)
                    .order(ByteOrder.nativeOrder()).asFloatBuffer();
            for (Float value : data) vertices.put(value);
            vertices.position(0);
        }
    }

    private static final class Group {
        final String name;
        final float[] pivot, axis;
        final float angle;
        final CarState.Panel panel;
        final List<Mesh> meshes = new ArrayList<>();
        float progress;
        Group(JSONObject json) throws Exception {
            name = json.getString("name");
            pivot = vector(json.getJSONArray("pivot"));
            axis = vector(json.getJSONArray("axis"));
            angle = (float) json.getDouble("angle");
            CarState.Panel candidate;
            try { candidate = CarState.Panel.valueOf(name); }
            catch (IllegalArgumentException e) { candidate = null; }
            panel = candidate;
            Map<String, List<Float>> merged = new LinkedHashMap<>();
            Map<String, float[]> colors = new LinkedHashMap<>();
            JSONArray input = json.getJSONArray("meshes");
            for (int i = 0; i < input.length(); i++) {
                JSONObject mesh = input.getJSONObject(i);
                JSONArray color = mesh.getJSONArray("color");
                String key = color.toString();
                if (!merged.containsKey(key)) {
                    merged.put(key, new ArrayList<>());
                    colors.put(key, vector(color));
                }
                List<Float> out = merged.get(key);
                JSONArray v = mesh.getJSONArray("vertices");
                for (int j = 0; j < v.length(); j += 9) {
                    float[] p = new float[9];
                    for (int k = 0; k < 9; k++) p[k] = (float) v.getDouble(j + k);
                    float ax=p[3]-p[0], ay=p[4]-p[1], az=p[5]-p[2];
                    float bx=p[6]-p[0], by=p[7]-p[1], bz=p[8]-p[2];
                    float nx=ay*bz-az*by, ny=az*bx-ax*bz, nz=ax*by-ay*bx;
                    float length=(float)Math.sqrt(nx*nx+ny*ny+nz*nz);
                    if (length < 0.000001f) continue;
                    for (int k=0; k<9; k+=3) {
                        out.add(p[k]); out.add(p[k+1]); out.add(p[k+2]);
                        out.add(nx/length); out.add(ny/length); out.add(nz/length);
                    }
                }
            }
            for (String key : merged.keySet()) meshes.add(new Mesh(colors.get(key), merged.get(key)));
        }
    }

    private static float[] vector(JSONArray values) throws Exception {
        return new float[]{(float)values.getDouble(0), (float)values.getDouble(1), (float)values.getDouble(2)};
    }

    private final class Scene implements Renderer {
        final CarState state = new CarState();
        final List<Group> groups = new ArrayList<>();
        final float[] projection = new float[16], camera = new float[16],
                model = new float[16], viewModel = new float[16], mvp = new float[16];
        float yaw = -35f;
        long previousFrame;
        int program, position, normal, matrixUniform, modelUniform, colorUniform, emissiveUniform;

        Scene(Context context) {
            try (InputStream in = context.getAssets().open("car/mazda_bk_demo.json");
                 ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buf = new byte[8192]; int n;
                while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
                JSONArray json = new JSONObject(out.toString("UTF-8")).getJSONArray("groups");
                for (int i=0; i<json.length(); i++) groups.add(new Group(json.getJSONObject(i)));
            } catch (Exception e) {
                throw new IllegalStateException("Invalid car model", e);
            }
        }

        @Override public void onSurfaceCreated(GL10 gl, EGLConfig config) {
            GLES20.glClearColor(.035f,.035f,.045f,1);
            GLES20.glEnable(GLES20.GL_DEPTH_TEST);
            program = GLES20.glCreateProgram();
            int vs = shader(GLES20.GL_VERTEX_SHADER,
                "attribute vec3 aPosition; attribute vec3 aNormal; uniform mat4 uMvp; uniform mat4 uModel;"
                + "varying vec3 vNormal; void main(){vNormal=mat3(uModel)*aNormal; gl_Position=uMvp*vec4(aPosition,1.0);}");
            int fs = shader(GLES20.GL_FRAGMENT_SHADER,
                "precision mediump float; varying vec3 vNormal; uniform vec3 uColor; uniform float uEmissive;"
                + "void main(){float d=abs(dot(normalize(vNormal),normalize(vec3(-0.35,0.8,0.6))));"
                + "gl_FragColor=vec4(uColor*mix(0.45+0.55*d,1.0,uEmissive),1.0);}");
            GLES20.glAttachShader(program,vs);
            GLES20.glAttachShader(program,fs);
            GLES20.glLinkProgram(program);
            int[] result = new int[1];
            GLES20.glGetProgramiv(program,GLES20.GL_LINK_STATUS,result,0);
            if(result[0]==0) throw new IllegalStateException(GLES20.glGetProgramInfoLog(program));
            GLES20.glDeleteShader(vs); GLES20.glDeleteShader(fs);
            position=GLES20.glGetAttribLocation(program,"aPosition");
            normal=GLES20.glGetAttribLocation(program,"aNormal");
            matrixUniform=GLES20.glGetUniformLocation(program,"uMvp");
            modelUniform=GLES20.glGetUniformLocation(program,"uModel");
            colorUniform=GLES20.glGetUniformLocation(program,"uColor");
            emissiveUniform=GLES20.glGetUniformLocation(program,"uEmissive");
            previousFrame=0;
        }

        @Override public void onSurfaceChanged(GL10 gl,int width,int height) {
            GLES20.glViewport(0,0,width,height);
            float aspect = (float)width / Math.max(1,height);
            float halfWidth = Math.max(2.95f,2.15f*aspect);
            Matrix.orthoM(projection,0,-halfWidth,halfWidth,-halfWidth/aspect,halfWidth/aspect,0.1f,30f);
            Matrix.setLookAtM(camera,0,0,3.0f,7.0f,0,.85f,0,0,1,0);
        }

        @Override public void onDrawFrame(GL10 gl) {
            long now=SystemClock.elapsedRealtime();
            float dt = previousFrame==0 ? .033f : Math.min(.05f,(now-previousFrame)/1000f);
            previousFrame=now;
            boolean animating=false;
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
            GLES20.glUseProgram(program);
            GLES20.glEnableVertexAttribArray(position);
            GLES20.glEnableVertexAttribArray(normal);
            for (Group g : groups) {
                boolean lamp = g.panel==null && !g.name.equals("body");
                if (lamp && !lit(g.name,now)) continue;
                if (g.panel != null) {
                    float target=state.isOpen(g.panel)?1f:0f;
                    float step=dt/.45f;
                    g.progress += Math.max(-step,Math.min(step,target-g.progress));
                    if (g.progress != target) animating=true;
                }
                Matrix.setIdentityM(model,0);
                Matrix.rotateM(model,0,yaw,0,1,0);
                if(g.panel!=null) {
                    float t=g.progress*g.progress*(3-2*g.progress);
                    Matrix.translateM(model,0,g.pivot[0],g.pivot[1],g.pivot[2]);
                    Matrix.rotateM(model,0,g.angle*t,g.axis[0],g.axis[1],g.axis[2]);
                    Matrix.translateM(model,0,-g.pivot[0],-g.pivot[1],-g.pivot[2]);
                }
                Matrix.multiplyMM(viewModel,0,camera,0,model,0);
                Matrix.multiplyMM(mvp,0,projection,0,viewModel,0);
                GLES20.glUniformMatrix4fv(matrixUniform,1,false,mvp,0);
                GLES20.glUniformMatrix4fv(modelUniform,1,false,model,0);
                GLES20.glUniform1f(emissiveUniform,lamp?1f:0f);
                for(Mesh m:g.meshes) {
                    GLES20.glUniform3fv(colorUniform,1,m.color,0);
                    m.vertices.position(0);
                    GLES20.glVertexAttribPointer(position,3,GLES20.GL_FLOAT,false,24,m.vertices);
                    m.vertices.position(3);
                    GLES20.glVertexAttribPointer(normal,3,GLES20.GL_FLOAT,false,24,m.vertices);
                    GLES20.glDrawArrays(GLES20.GL_TRIANGLES,0,m.count);
                }
            }
            GLES20.glDisableVertexAttribArray(position);
            GLES20.glDisableVertexAttribArray(normal);
            if(animating) postDelayed(CarPreviewView.this::requestRender,33);
            else if(state.areHazardsOn()) postDelayed(CarPreviewView.this::requestRender,100);
        }

        private boolean lit(String name,long now) {
            switch(name) {
                case "headlights": return state.areHeadlightsOn();
                case "parking": return state.areParkingLightsOn();
                case "plate": return state.arePlateLightsOn();
                case "hazards": return state.areHazardLampsLit(now);
                default: return false;
            }
        }
    }

    private static int shader(int type,String source) {
        int id=GLES20.glCreateShader(type);
        GLES20.glShaderSource(id,source);
        GLES20.glCompileShader(id);
        int[] result=new int[1];
        GLES20.glGetShaderiv(id,GLES20.GL_COMPILE_STATUS,result,0);
        if(result[0]==0) throw new IllegalStateException(GLES20.glGetShaderInfoLog(id));
        return id;
    }
}
