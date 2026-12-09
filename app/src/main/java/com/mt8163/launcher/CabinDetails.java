package com.mt8163.launcher;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;
import java.util.ArrayList;

/** Small static cabin accents in the GLB's metre coordinates (+X front, +Y up).
 *  Original seats, dashboard, door cards and cargo compartment are retained.
 *  All geometry is batched by material and uploaded once per GL context. */
final class CabinDetails {
    private CabinDetails() {}

    static final class Batch {
        final String name;
        final float[] color;
        final float metal,rough;
        final ArrayList<Float> v=new ArrayList<>();
        final ArrayList<Short> i=new ArrayList<>();
        Batch(String name,float r,float g,float b,float metal,float rough) {
            this.name=name; color=new float[]{r,g,b,1}; this.metal=metal; this.rough=rough;
        }
        void tri(float[] a,float[] b,float[] c) {
            float ux=b[0]-a[0],uy=b[1]-a[1],uz=b[2]-a[2];
            float vx=c[0]-a[0],vy=c[1]-a[1],vz=c[2]-a[2];
            float nx=uy*vz-uz*vy,ny=uz*vx-ux*vz,nz=ux*vy-uy*vx;
            float len=(float)Math.sqrt(nx*nx+ny*ny+nz*nz);
            if(len<.00000001f) return;
            nx/=len;ny/=len;nz/=len;
            for(float[] p:new float[][]{a,b,c}) {
                i.add((short)(v.size()/8));
                for(float f:p) v.add(f);
                v.add(nx);v.add(ny);v.add(nz);v.add(0f);v.add(0f);
            }
        }
        void quad(float[] a,float[] b,float[] c,float[] d) { tri(a,b,c);tri(a,c,d); }
        FloatBuffer vertices() {
            FloatBuffer out=ByteBuffer.allocateDirect(v.size()*4).order(ByteOrder.nativeOrder()).asFloatBuffer();
            for(float x:v) out.put(x);out.flip();return out;
        }
        ShortBuffer indices() {
            ShortBuffer out=ByteBuffer.allocateDirect(i.size()*2).order(ByteOrder.nativeOrder()).asShortBuffer();
            for(short x:i) out.put(x);out.flip();return out;
        }
    }

    private static float[] p(float x,float y,float z) { return new float[]{x,y,z}; }

    // Beveled cuboid, rather than featureless sharp-edged blocks.
    private static void box(Batch m,float x,float y,float z,float dx,float dy,float dz,float bevel) {
        float a=dx*.5f,b=dy*.5f,c=dz*.5f;
        float k=Math.min(bevel,Math.min(a,Math.min(b,c))*.8f);
        float[][][] ring=new float[4][8][];
        for(int j=0;j<4;j++) {
            float yy=y+(j==0?-b:j==1?-b+k:j==2?b-k:b);
            float u=a-(j==0||j==3?k*.65f:0),w=c-(j==0||j==3?k*.65f:0);
            float t=k*.65f;
            float[][] q={{u,w-t},{u-t,w},{-u+t,w},{-u,w-t},{-u,-w+t},{-u+t,-w},{u-t,-w},{u,-w+t}};
            for(int s=0;s<8;s++) ring[j][s]=p(x+q[s][0],yy,z+q[s][1]);
        }
        for(int s=0;s<8;s++) {
            int n=(s+1)%8;
            for(int j=0;j<3;j++) m.quad(ring[j][s],ring[j+1][s],ring[j+1][n],ring[j][n]);
            m.tri(p(x,y-b,z),ring[0][s],ring[0][n]);
            m.tri(p(x,y+b,z),ring[3][n],ring[3][s]);
        }
    }

    private static void knob(Batch m,float x,float y,float z,float rx,float ry,float rz) {
        int rings=6,segments=12;
        float[][][] a=new float[rings+1][segments][];
        for(int j=0;j<=rings;j++) {
            double t=-Math.PI/2+Math.PI*j/rings;
            for(int k=0;k<segments;k++) {
                double q=2*Math.PI*k/segments;
                a[j][k]=p(x+rx*(float)(Math.cos(t)*Math.cos(q)),y+ry*(float)Math.sin(t),z+rz*(float)(Math.cos(t)*Math.sin(q)));
            }
        }
        for(int j=0;j<rings;j++) for(int k=0;k<segments;k++) {
            int n=(k+1)%segments;
            m.quad(a[j][k],a[j+1][k],a[j+1][n],a[j][n]);
        }
    }

    // Measured cabin-facing dashboard profile from the original interior mesh.
    private static float dashX(float y) {
        if(y<.65f) return .672f-(y-.55f)*.79f;
        if(y<.75f) return .593f-(y-.65f)*.71f;
        if(y<.85f) return .522f+(y-.75f)*.32f;
        return .554f+(y-.85f)*.46f;
    }
    private static float[] dashPoint(float y,float z,float depth) { return p(dashX(y)-depth,y,z); }
    private static void panel(Batch m,float y0,float y1,float z0,float z1,float depth) {
        int rows=4;
        for(int j=0;j<rows;j++) {
            float a=y0+(y1-y0)*j/rows,b=y0+(y1-y0)*(j+1)/rows;
            m.quad(dashPoint(a,z0,depth),dashPoint(a,z1,depth),dashPoint(b,z1,depth),dashPoint(b,z0,depth));
        }
    }
    private static void dial(Batch m,float y,float z,float outer,float inner,float depth) {
        for(int k=0;k<24;k++) {
            double a=2*Math.PI*k/24,b=2*Math.PI*(k+1)/24;
            m.quad(dashPoint(y+outer*(float)Math.sin(a),z+outer*(float)Math.cos(a),depth),
                    dashPoint(y+outer*(float)Math.sin(b),z+outer*(float)Math.cos(b),depth),
                    dashPoint(y+inner*(float)Math.sin(b),z+inner*(float)Math.cos(b),depth),
                    dashPoint(y+inner*(float)Math.sin(a),z+inner*(float)Math.cos(a),depth));
        }
    }

    static Batch[] create() {
        Batch trim=new Batch("CABIN_plastic",.036f,.038f,.043f,0,.77f);
        Batch dark=new Batch("CABIN_recess",.012f,.014f,.017f,0,.86f);
        Batch satin=new Batch("CABIN_satin",.28f,.30f,.32f,.55f,.38f);
        Batch amber=new Batch("CABIN_amber",.65f,.16f,.035f,0,.65f);
        Batch red=new Batch("CABIN_buckle",.44f,.018f,.022f,0,.55f);

        // Centre stack: twin air vents, radio display, buttons and three climate dials.
        panel(trim,.615f,.855f,-.148f,.148f,.015f);
        for(int s:new int[]{-1,1}) {
            float z=s*.075f;
            panel(dark,.797f,.841f,z-.059f,z+.059f,.020f);
            for(int k=0;k<4;k++) {
                float y=.802f+k*.010f;
                panel(trim,y,y+.0035f,z-.055f,z+.055f,.024f);
            }
            panel(satin,.810f,.825f,z-.008f,z+.008f,.027f);
        }
        panel(dark,.739f,.785f,-.118f,.118f,.021f);
        panel(amber,.757f,.764f,-.066f,.066f,.026f);
        for(int k=0;k<7;k++) {
            float z=-.098f+k*.032f;
            panel(satin,.744f,.750f,z-.010f,z+.010f,.026f);
        }
        for(int s=-1;s<=1;s++) {
            float z=s*.080f;
            dial(dark,.675f,z,.032f,0,.023f);
            dial(satin,.675f,z,.031f,.026f,.027f);
            panel(amber,.684f,.694f,z-.0025f,z+.0025f,.030f);
        }
        // Centre tunnel, shift boot/lever, handbrake and cup holders.
        box(trim,.045f,.352f,0,.78f,.15f,.165f,.035f);
        box(dark,.215f,.435f,0,.15f,.035f,.125f,.014f);
        knob(dark,.215f,.462f,0,.048f,.043f,.045f);
        box(satin,.215f,.508f,0,.019f,.083f,.019f,.006f);
        knob(trim,.215f,.556f,0,.035f,.032f,.035f);
        knob(satin,.215f,.576f,0,.022f,.009f,.022f);
        box(dark,-.17f,.444f,-.040f,.20f,.040f,.041f,.012f);
        box(trim,-.28f,.457f,0,.20f,.052f,.144f,.018f);
        for(int s:new int[]{-1,1}) {
            // Red release tabs are visible between the seats, not outside the cabin.
            for(float x:new float[]{-.22f,-.96f}) {
                box(dark,x,.453f,s*.105f,.042f,.106f,.030f,.006f);
                box(red,x,.510f,s*.105f,.034f,.015f,.024f,.003f);
            }
        }
        return new Batch[]{trim,dark,satin,amber,red};
    }
}
