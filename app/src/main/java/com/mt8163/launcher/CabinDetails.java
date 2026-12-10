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

    // Boundary edges of the actual V8 BODY interior mesh, welded by position.
    // Include the upper return to the windscreen and the lower sill, not
    // just the rear-facing section at Z=.58. Coordinates in metres.
    private static final float[][] DASH_LEFT={
        {.76529f,.34f,.58f},
        {.77495f,.35017f,.58f},
        {.73132f,.42521f,.58f},
        {.7f,.49248f,.58f},
        {.6891f,.5159f,.58f},
        {.58066f,.67957f,.58f},
        {.57908f,.68185f,.58f},
        {.5786f,.68257f,.58f},
        {.57722f,.68471f,.58f},
        {.54095f,.73185f,.58f},
        {.53629f,.73789f,.58f},
        {.53308f,.75412f,.58f},
        {.53232f,.75808f,.58f},
        {.53823f,.7896f,.58f},
        {.53923f,.79479f,.58f},
        {.55713f,.84002f,.58f},
        {.55896f,.84511f,.58f},
        {.58982f,.89847f,.58f},
        {.59358f,.90692f,.58f},
        {.62317f,.94f,.58f},
        {.63301f,.95101f,.58f},
        {.63994f,.96099f,.58f},
        {.64944f,.965f,.58f},
        {.6402f,.965f,.57261f},
        {.66462f,.965f,.59214f},
        {.6663f,.965f,.6f},
        {.6905f,.97516f,.6f},
        {.69248f,.97552f,.6f},
        {.6997f,.97681f,.6f},
        {.7f,.97683f,.6f},
        {.7f,.97779f,.59163f},
        {.7f,.97679f,.60039f},
        {.7f,.96774f,.64777f},
        {.7f,.98315f,.65148f},
        {.7f,.99785f,.65119f},
        {.7f,1.02377f,.65399f},
        {.7f,1.04394f,.6611f},
        {.7f,1.04532f,.66171f},
        {.7f,1.05099f,.66422f},
        {.7f,1.05409f,.66468f},
        {.7f,1.0615f,.66578f},
        {.7f,1.07867f,.6645f},
        {.7f,1.08601f,.66332f},
        {.73979f,1.05744f,.67479f},
        {.79f,1.02282f,.6818f},
        {.84146f,.98734f,.68898f},
        {.89379f,.96167f,.65716f},
        {.92906f,.95728f,.58451f}
    };
    private static final float[][] DASH_RIGHT={
        {.77801f,.34f,.58f},
        {.78112f,.34235f,.58f},
        {.76324f,.3922f,.58f},
        {.71263f,.48608f,.58f},
        {.7f,.5034f,.58f},
        {.65665f,.56286f,.58f},
        {.58113f,.66179f,.58f},
        {.55931f,.69334f,.58f},
        {.52997f,.73166f,.58f},
        {.52686f,.74418f,.58f},
        {.52456f,.75568f,.58f},
        {.52634f,.77433f,.58f},
        {.52985f,.79438f,.58f},
        {.54045f,.81901f,.58f},
        {.55132f,.8423f,.58f},
        {.57334f,.86516f,.58f},
        {.58974f,.88151f,.58f},
        {.61125f,.89914f,.58f},
        {.63293f,.9124f,.58f},
        {.65793f,.92817f,.58f},
        {.68411f,.93924f,.58f},
        {.68599f,.94f,.58f},
        {.7f,.94564f,.58f},
        {.71119f,.95015f,.58f},
        {.74753f,.95732f,.58f},
        {.79f,.95751f,.58f},
        {.79f,.947f,.54225f},
        {.79f,.96192f,.59584f},
        {.79f,.98181f,.63961f},
        {.79f,.965f,.60261f},
        {.77071f,.965f,.60721f},
        {.73556f,.965f,.6078f},
        {.71968f,.965f,.61646f},
        {.70653f,.965f,.63335f},
        {.7f,.965f,.63401f},
        {.7f,.96773f,.63518f},
        {.7f,.97931f,.64015f},
        {.7f,.99073f,.64097f},
        {.7f,1.01492f,.65356f},
        {.7f,1.04336f,.65645f},
        {.7f,1.04472f,.65722f},
        {.7f,1.05158f,.66115f},
        {.7f,1.05481f,.66266f},
        {.7f,1.0615f,.66578f},
        {.7f,1.08601f,.66332f},
        {.73979f,1.05744f,.67479f},
        {.79f,1.02571f,.67376f},
        {.85367f,.98548f,.67245f},
        {.9426f,.95423f,.59106f}
    };
    private static final float[][] SILL_LEFT={
        {.54263f,.34f,.66246f},
        {.58064f,.34f,.65826f},
        {.69113f,.34f,.65653f},
        {.7f,.34f,.65138f},
        {.70944f,.34f,.6459f},
        {.73884f,.34f,.62637f},
        {.75288f,.34f,.59337f},
        {.79f,.34f,.55338f},
        {.79f,.30852f,.52114f},
        {.79f,.3407f,.55409f}
    };
    private static final float[][] SILL_RIGHT={
        {.54263f,.34f,.66246f},
        {.58064f,.34f,.65826f},
        {.69113f,.34f,.65653f},
        {.7f,.34f,.65185f},
        {.71091f,.34f,.64609f},
        {.74404f,.34f,.62468f},
        {.75664f,.34f,.59755f},
        {.78455f,.34f,.57463f}
    };

    private static float[] sidePoint(float[] v,int side) {
        return p(v[0],v[1],side*v[2]);
    }

    // Join the complete dash rim to a gently raised moulded side surface.
    // Use one material throughout, including the hidden returns.
    private static void dashEnd(Batch cap,int side,float[][] edge,float[][] sill) {
        float[] hub=p(.805f,.74f,side*.674f);
        float[] bottom=sidePoint(edge[0],side);
        float[] top=sidePoint(edge[edge.length-1],side);
        float[] frontBottom=sidePoint(sill[sill.length-1],side);
        for(int i=0;i<edge.length-1;i++)
            cap.tri(hub,sidePoint(edge[i],side),sidePoint(edge[i+1],side));
        cap.tri(hub,top,frontBottom);
        cap.tri(hub,frontBottom,bottom);
        // Close the forward return into the bulkhead, and attach the
        // underside to the original sill contour instead of leaving a slit.
        float[] innerTop=p(top[0],top[1],side*.50f);
        float[] innerBottom=p(frontBottom[0],frontBottom[1],side*.50f);
        cap.quad(top,innerTop,innerBottom,frontBottom);
        float[] floor=p(.70f,.339f,side*.60f);
        for(int i=0;i<sill.length-1;i++)
            cap.tri(floor,sidePoint(sill[i],side),sidePoint(sill[i+1],side));
        cap.tri(floor,frontBottom,bottom);
        cap.tri(floor,bottom,sidePoint(sill[0],side));
        cap.tri(frontBottom,innerBottom,bottom);
        if(side>0) cap.tri(p(.79f,.33626f,.56609f),
                           p(.79f,.35557f,.55169f),p(.79f,.34f,.56331f));
    }

    private static void footwellClosure(Batch cap) {
        dashEnd(cap,-1,DASH_LEFT,SILL_LEFT);
        dashEnd(cap,1,DASH_RIGHT,SILL_RIGHT);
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
        Batch trim=new Batch("CABIN_plastic",.0085f,.009f,.0095f,0,.83f);
        Batch dark=new Batch("CABIN_recess",.0045f,.005f,.0055f,0,.86f);
        Batch cap=new Batch("CABIN_dash_end",.0085f,.009f,.0095f,0,.83f);
        Batch satin=new Batch("CABIN_satin",.28f,.30f,.32f,.55f,.38f);
        Batch red=new Batch("CABIN_buckle",.44f,.018f,.022f,0,.55f);

        // Original dashboard, vents, instruments and steering wheel stay untouched.
        footwellClosure(cap);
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
        return new Batch[]{trim,dark,satin,red,cap};
    }
}
