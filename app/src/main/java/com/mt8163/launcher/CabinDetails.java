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

    // Measured on the original V8 GLB: the central dashboard is already
    // closed (X=.53-.80 at Y=.30-.90 for |Z|<=.45). Only the outboard
    // recesses need a backing. Keep it forward of the original dashboard,
    // below the upper trim, and inside the door hinge line.
    private static void footwellClosure(Batch dark) {
        final float[] ys={.30f,.46f,.62f,.78f,.90f};
        final float[] in={.84f,.79f,.68f,.60f,.65f};
        final float[] out={.91f,.87f,.82f,.76f,.77f};
        for(int side:new int[]{-1,1}) {
            float[][][] liner=new float[ys.length][3][];
            for(int j=0;j<ys.length;j++) {
                float outer=j==ys.length-1?.60f:.65f;
                liner[j][0]=p(in[j],ys[j],side*.46f);
                liner[j][1]=p((in[j]+out[j])*.5f,ys[j],side*.56f);
                liner[j][2]=p(out[j],ys[j],side*outer);
            }
            for(int j=0;j<ys.length-1;j++) for(int k=0;k<2;k++)
                dark.quad(liner[j][k],liner[j+1][k],
                          liner[j+1][k+1],liner[j][k+1]);
            // Low inboard return, entirely ahead of the cabin opening.
            dark.quad(liner[0][2],liner[1][2],
                      p(.96f,.46f,side*.60f),p(.96f,.30f,side*.60f));
            dark.quad(liner[1][2],liner[2][2],
                      p(.92f,.62f,side*.60f),p(.96f,.46f,side*.60f));
        }
    }

    // A manual Mazda has three pedals. The original dashboard surface
    // slopes from X=.77 at Y=.40 to X=.64 at Y=.60. Keep these pads behind
    // that surface, in the measured left front footwell, not on the wheel.
    private static void pedals(Batch dark,Batch trim) {
        for(int i=0;i<3;i++) {
            float z=-.46f+i*.105f;
            float y=i==2?.395f:.445f;
            float x=i==2?.705f:.680f;
            float h=i==2?.105f:.072f;
            float w=i==2?.044f:.065f;
            box(dark,x+.026f,y+.025f,z,.042f,.105f,.020f,.005f);
            box(trim,x,y,z,.022f,h,w,.008f);
            // Thin rubber treads, inset from each edge of the pad.
            for(int k=-1;k<=1;k++)
                box(dark,x-.012f,y+k*h*.23f,z,.007f,.009f,w*.82f,.002f);
        }
    }

    // Keep the original dashboard and steering assembly: no overlapping overlays.
    static Batch[] create() {
        Batch trim=new Batch("CABIN_plastic",.036f,.038f,.043f,0,.77f);
        Batch dark=new Batch("CABIN_recess",.012f,.014f,.017f,0,.86f);
        Batch satin=new Batch("CABIN_satin",.28f,.30f,.32f,.55f,.38f);
        Batch red=new Batch("CABIN_buckle",.44f,.018f,.022f,0,.55f);

        // Original dashboard, vents, instruments and steering wheel stay untouched.
        footwellClosure(dark);
        pedals(dark,trim);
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
        return new Batch[]{trim,dark,satin,red};
    }
}
