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

    // Actual open dashboard edge profiles measured in BODY merged interior 0
    // of V8. X is forward, Y up, Z outboard. Each side has its own contour.
    private static final float[][] DASH_LEFT={
        {0.7653f,0.34f,0.58f},
        {0.7749f,0.3502f,0.58f},
        {0.7313f,0.4252f,0.58f},
        {0.7f,0.4925f,0.58f},
        {0.6891f,0.5159f,0.58f},
        {0.5807f,0.6796f,0.58f},
        {0.5772f,0.6847f,0.58f},
        {0.5409f,0.7318f,0.58f},
        {0.5363f,0.7379f,0.58f},
        {0.5331f,0.7541f,0.58f},
        {0.5323f,0.7581f,0.58f},
        {0.5382f,0.7896f,0.58f},
        {0.5392f,0.7948f,0.58f},
        {0.5571f,0.84f,0.58f},
        {0.559f,0.8451f,0.58f},
        {0.5898f,0.8985f,0.58f},
        {0.5936f,0.9069f,0.58f},
        {0.6232f,0.94f,0.58f},
        {0.633f,0.951f,0.58f},
        {0.6399f,0.961f,0.58f},
        {0.6494f,0.965f,0.58f},
        {0.6663f,0.965f,0.6f},
        {0.7f,0.9768f,0.6004f},
        {0.7f,0.9677f,0.6478f},
        {0.7f,0.9831f,0.6515f},
        {0.7f,0.9979f,0.6512f},
        {0.7f,1.0238f,0.654f},
        {0.7f,1.0439f,0.6611f},
        {0.7f,1.0615f,0.6658f},
        {0.7f,1.086f,0.6633f}
    };
    private static final float[][] DASH_RIGHT={
        {0.778f,0.34f,0.58f},
        {0.7811f,0.3424f,0.58f},
        {0.7632f,0.3922f,0.58f},
        {0.7126f,0.4861f,0.58f},
        {0.7f,0.5034f,0.58f},
        {0.6566f,0.5629f,0.58f},
        {0.5811f,0.6618f,0.58f},
        {0.5593f,0.6933f,0.58f},
        {0.53f,0.7317f,0.58f},
        {0.5269f,0.7442f,0.58f},
        {0.5246f,0.7557f,0.58f},
        {0.5263f,0.7743f,0.58f},
        {0.5298f,0.7944f,0.58f},
        {0.5404f,0.819f,0.58f},
        {0.5513f,0.8423f,0.58f},
        {0.5733f,0.8652f,0.58f},
        {0.5897f,0.8815f,0.58f},
        {0.6112f,0.8991f,0.58f},
        {0.6329f,0.9124f,0.58f},
        {0.6579f,0.9282f,0.58f},
        {0.6841f,0.9392f,0.58f},
        {0.7f,0.9456f,0.58f},
        {0.7112f,0.9501f,0.58f},
        {0.7475f,0.9573f,0.58f},
        {0.79f,0.9575f,0.58f},
        {0.79f,0.9818f,0.6396f},
        {0.79f,0.965f,0.6026f},
        {0.7707f,0.965f,0.6072f},
        {0.7356f,0.965f,0.6078f},
        {0.7197f,0.965f,0.6165f},
        {0.7065f,0.965f,0.6333f},
        {0.7f,0.965f,0.634f},
        {0.7f,0.9793f,0.6402f},
        {0.7f,0.9907f,0.641f},
        {0.7f,1.0149f,0.6536f},
        {0.7f,1.0434f,0.6564f},
        {0.7f,1.0615f,0.6658f},
        {0.7f,1.086f,0.6633f}
    };

    // Stitch the cabin-facing open edge to a moulded end cap and a hidden
    // return. The cap follows the existing rim instead of a flat rectangle.
    // Slight inboard overlap hides sub-millimetre gaps in the source mesh.
    private static void dashEnd(Batch trim,Batch dark,int side,float[][] edge) {
        float[][][] section=new float[edge.length][4][];
        for(int i=0;i<edge.length;i++) {
            float x=edge[i][0],y=edge[i][1],z=edge[i][2];
            float upper=Math.max(0f,Math.min(1f,(y-.94f)/.146f));
            float outer=.685f-.013f*upper;
            float front=.94f-.21f*upper;
            // Match the original edge; the narrow rolled shoulder goes
            // outwards and forward, never towards the steering wheel.
            section[i][0]=p(x-.002f,y,side*(z-.003f));
            section[i][1]=p(x+.012f,y,side*Math.max(z,outer-.015f));
            section[i][2]=p(Math.max(x+.018f,front),y,side*outer);
            section[i][3]=p(Math.max(x+.022f,front),y,side*.52f);
        }
        for(int i=0;i<edge.length-1;i++) {
            trim.quad(section[i][0],section[i+1][0],section[i+1][1],section[i][1]);
            trim.quad(section[i][1],section[i+1][1],section[i+1][2],section[i][2]);
            dark.quad(section[i][2],section[i+1][2],section[i+1][3],section[i][3]);
        }
        int last=edge.length-1;
        // Close top and bottom of the cap, with a dark lower return.
        trim.quad(section[last][0],section[last][1],section[last][2],section[last][3]);
        dark.quad(section[0][0],section[0][3],section[0][2],section[0][1]);
        // The lower sill edge in the GLB extends rearwards to X=.5426.
        // Fill the space beneath the original dash without crossing the door.
        dark.quad(p(.5426f,.34f,side*.6625f),section[0][0],
                  section[0][2],p(.5426f,.34f,side*.685f));
    }

    private static void footwellClosure(Batch trim,Batch dark) {
        dashEnd(trim,dark,-1,DASH_LEFT);
        dashEnd(trim,dark,1,DASH_RIGHT);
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
        footwellClosure(trim,dark);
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
