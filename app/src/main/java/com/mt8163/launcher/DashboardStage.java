package com.mt8163.launcher;

import android.content.res.Resources;
import android.graphics.*;

/**
 * Composite the original dashboard with a pre-rendered photographic-style city stage.
 * Preserve the original gauge surrounds, upper trim and native layout.
 * Clean the baked status icons and redraw the instrument numerals once at startup.
 * Coordinates are in the original 1280 x 414 dashboard image.
 */
final class DashboardStage {
    private DashboardStage() {}
    private static final int W=1280,H=414;

    // Original raster coordinates, measured on dashboard.webp (1280 x 414).
    // Each patch encloses only the obsolete symbol or numeral, not the dial ticks.
    private static final int[][] SPEED_LABELS={
        {0,124,287,115,274,134,300},
        {20,113,238,96,225,130,251},
        {40,122,198,105,185,139,211},
        {60,140,161,124,148,157,174},
        {80,176,135,158,122,194,148},
        {100,219,121,197,107,241,145},
        {120,262,134,240,121,284,147},
        {140,297,159,276,146,319,172},
        {160,317,192,295,179,339,205},
        {180,329,229,308,216,350,242},
        {200,324,266,301,253,347,279},
        {220,307,301,284,288,330,314}
    };
    private static final int[][] RPM_LABELS={
        {0,964,288,953,271,978,304},
        {1,949,233,938,216,960,250},
        {2,964,178,952,161,977,195},
        {3,1006,139,987,122,1023,159},
        {4,1058,124,1046,107,1071,141},
        {5,1112,140,1100,123,1125,157},
        {6,1153,180,1141,163,1166,197},
        {7,1169,232,1157,215,1182,249},
        {8,1157,288,1145,271,1170,305}
    };

    // Shared calibration for both needles, major marks and numerals.
    private static final float DIAL_Y=235f, LABEL_INNER=85f, LABEL_OUTER=123f;
    private static final float LABEL_GAP=3f;
    static float speedAngle(float speed) {
        float v=Math.max(0f,Math.min(220f,speed));
        return v<=100f?-120f+v*1.2f:v-100f;
    }
    static float rpmAngle(float rpm) { return dialAngle(rpm,8000f); }
    private static float dialAngle(float value,float max) {
        return -120f+240f*Math.max(0f,Math.min(max,value))/max;
    }
    private static float[] angles(int[][] labels,boolean rpm) {
        float[] result=new float[labels.length];
        for(int i=0;i<labels.length;i++)
            result[i]=rpm?rpmAngle(labels[i][0]*1000f):speedAngle(labels[i][0]);
        return result;
    }

    private static void cleanInstruments(Bitmap image,Canvas canvas) {
        int[] original=new int[W*H];
        image.getPixels(original,0,W,0,0,W,H);

        // Remove only the baked top navigation/status icons. Retain the Mazda
        // emblem, original panel bevel and red edge glow. Temperature remains in telemetry.
        restore(image,original,47,11,250,49,false);
        restore(image,original,1028,10,1127,49,false);
        restore(image,original,1141,11,1235,49,false);

        // Replace the baked Cyrillic speed unit without touching its red separator.
        restore(image,original,186,264,252,291,true);
        restore(image,original,1028,264,1090,291,true);
        for(int[] n:SPEED_LABELS) restore(image,original,n[3],n[4],n[5],n[6],true);
        for(int[] n:RPM_LABELS) restore(image,original,n[3],n[4],n[5],n[6],true);

        // Remove the old raster ticks only within the upper scale band.
        // Preserve the outer chrome surround, lower indicator area and inner ring.
        cleanTickBand(image,219f);
        cleanTickBand(image,1059f);
        drawTicks(canvas,219f,false);
        drawTicks(canvas,1059f,true);
        float[] speedAngles=angles(SPEED_LABELS,false);
        float[] rpmAngles=angles(RPM_LABELS,true);

        // Fit each scale separately. Single-digit RPM labels can be larger.
        // Balance the actual ink between the inner ring and the outer ticks.
        Paint type=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
        type.setTypeface(LauncherTypography.BOLD_ITALIC);
        type.setTextAlign(Paint.Align.LEFT);
        Rect ink=new Rect();
        // Crisp antialiased numerals, without a soft raster shadow.
        // Slightly condensed speed numerals allow larger glyphs without crowding
        // the three-digit labels at the top of the dial.
        fitSpeedLabels(type,ink,speedAngles);
        drawLabels(canvas,type,ink,219f,SPEED_LABELS,speedAngles,false,132f);
        type.setTextScaleX(1f);
        fitLabels(type,ink,RPM_LABELS,rpmAngles,30f,LABEL_OUTER);
        drawLabels(canvas,type,ink,1059f,RPM_LABELS,rpmAngles,true,LABEL_OUTER);
        type.setTextAlign(Paint.Align.CENTER);
        type.setTypeface(LauncherTypography.ITALIC);
        type.setTextSize(23f);
        type.setColor(0xfff5f6f8);
        canvas.drawText("RPM",1059f,284f,type);
    }
    private static void cleanTickBand(Bitmap image,float cx) {
        // Interpolate radially across the old tick strip, with a feathered edge.
        // Sampling inside/outside the strip retains the dial's red ambient glow.
        int left=(int)cx-152,top=(int)DIAL_Y-152,size=305;
        int[] pixels=new int[size*size];
        image.getPixels(pixels,0,size,left,top,size,size);
        int[] clean=pixels.clone();
        for(int y=0;y<size;y++) for(int x=0;x<size;x++) {
            float dx=left+x-cx,dy=top+y-DIAL_Y;
            float r=(float)Math.hypot(dx,dy);
            float innerEdge=cx<640f?110f:115f;
            if(r<innerEdge||r>151f) continue;
            float a=Math.abs((float)Math.toDegrees(Math.atan2(dx,-dy)));
            if(a>138f) continue;
            float sampleRadius=innerEdge-2f;
            int ix=Math.round(152+dx*sampleRadius/r),iy=Math.round(152+dy*sampleRadius/r);
            int ox=Math.round(152+dx*152f/r),oy=Math.round(152+dy*152f/r);
            int inner=darkSample(pixels[iy*size+ix]);
            int outer=darkSample(pixels[oy*size+ox]);
            int value=mix(inner,outer,(r-innerEdge)/(151f-innerEdge));
            float feather=Math.min(1f,Math.min(Math.min(r-innerEdge,151f-r)/2f,(138f-a)/3f));
            clean[y*size+x]=mix(pixels[y*size+x],value,feather);
        }
        image.setPixels(clean,0,size,left,top,size,size);
    }

    private static void drawTicks(Canvas canvas,float cx,boolean rpm) {
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStrokeCap(Paint.Cap.BUTT);
        int count=rpm?32:44;
        for(int i=0;i<=count;i++) {
            boolean major=i%4==0, middle=i%2==0;
            double a=Math.toRadians(rpm?dialAngle(i,count):speedAngle(i*5f));
            float dx=(float)Math.sin(a),dy=-(float)Math.cos(a);
            float inner=rpm?(major?126f:middle?130f:133f):(major?135f:middle?138f:140f);
            p.setStrokeWidth(major?2.4f:middle?1.7f:1.3f);
            p.setColor(rpm&&i>=28?0xffff4050:major?0xfffafafa:0xffd8dce1);
            canvas.drawLine(cx+dx*inner,DIAL_Y+dy*inner,
                    cx+dx*(rpm?141f:145f),DIAL_Y+dy*(rpm?141f:145f),p);
        }
    }

    private static float innerRadius(float r,float dx,float dy,float w,float h) {
        return (float)Math.hypot(Math.max(0f,Math.abs(dx*r)-w),
                Math.max(0f,Math.abs(dy*r)-h));
    }

    private static float outerRadius(float r,float dx,float dy,float w,float h) {
        return (float)Math.hypot(Math.abs(dx*r)+w,Math.abs(dy*r)+h);
    }

    // Balance the two radial gaps, using the actual italic glyph bounds.
    private static float labelRadius(Rect ink,float dx,float dy,float outer) {
        float w=ink.width()*.5f,h=ink.height()*.5f;
        float inner=outer==132f?79f:LABEL_INNER;
        float lo=inner,hi=outer;
        for(int i=0;i<12;i++) {
            float r=(lo+hi)*.5f;
            if(innerRadius(r,dx,dy,w,h)+outerRadius(r,dx,dy,w,h)
                    <inner+outer) lo=r;
            else hi=r;
        }
        return (lo+hi)*.5f;
    }

    private static void fitSpeedLabels(Paint p,Rect ink,float[] angles) {
        // Prefer natural proportions; allow at most 5% horizontal correction.
        for(float size=31f;size>=18f;size-=.5f) {
            p.setTextSize(size);
            for(int width=100;width>=95;width--) {
                p.setTextScaleX(width/100f);
                if(labelsFit(p,ink,SPEED_LABELS,angles,132f)) return;
            }
        }
    }

    private static void fitLabels(Paint p,Rect ink,int[][] labels,float[] angles,float size,float outer) {
        p.setTextSize(size);
        while(p.getTextSize()>18f && !labelsFit(p,ink,labels,angles,outer))
            p.setTextSize(p.getTextSize()-.5f);
    }

    private static boolean labelsFit(Paint p,Rect ink,int[][] labels,float[] angles,float outer) {
        RectF[] placed=new RectF[labels.length];
        for(int i=0;i<labels.length;i++) {
            String value=Integer.toString(labels[i][0]);
            p.getTextBounds(value,0,value.length(),ink);
            double a=Math.toRadians(angles[i]);
            float dx=(float)Math.sin(a),dy=-(float)Math.cos(a);
            float r=labelRadius(ink,dx,dy,outer);
            float w=ink.width()*.5f,h=ink.height()*.5f;
            if(innerRadius(r,dx,dy,w,h)<(outer==132f?79f:LABEL_INNER)+LABEL_GAP
                    ||outerRadius(r,dx,dy,w,h)>outer-LABEL_GAP) return false;
            float x=dx*r,y=dy*r;
            RectF current=new RectF(x-w-1f,y-h-1f,x+w+1f,y+h+1f);
            for(int j=0;j<i;j++) if(RectF.intersects(placed[j],current)) return false;
            placed[i]=current;
        }
        return true;
    }

    private static void drawLabels(Canvas c,Paint p,Rect ink,float cx,
                                   int[][] labels,float[] angles,boolean rpm,float outer) {
        for(int i=0;i<labels.length;i++) {
            int number=labels[i][0];
            String value=Integer.toString(number);
            p.getTextBounds(value,0,value.length(),ink);
            double a=Math.toRadians(angles[i]);
            float dx=(float)Math.sin(a),dy=-(float)Math.cos(a);
            float r=labelRadius(ink,dx,dy,outer);
            p.setColor(rpm&&number>=7?0xffff283b:0xfff5f6f8);
            c.drawText(value,cx+dx*r-ink.exactCenterX(),
                    DIAL_Y+dy*r-ink.exactCenterY(),p);
        }
    }

    // Reconstruct the original dark surface from neighbouring pixels, with a
    // feathered edge. For instrument patches, reject bright tick/label samples.
    // This runs only while preparing the desktop bitmap, never per GL frame.
    private static void restore(Bitmap image,int[] original,int l,int t,int r,int b,boolean gauge) {
        int w=r-l,h=b-t;
        int[] pixels=new int[w*h];
        for(int y=t;y<b;y++) for(int x=l;x<r;x++) {
            float u=(x-l+1f)/(w+1f),v=(y-t+1f)/(h+1f);
            int horizontal=mix(original[y*W+l-1],original[y*W+r],u);
            int vertical=mix(original[(t-1)*W+x],original[b*W+x],v);
            int clean=gauge?mix(darkSample(horizontal),darkSample(vertical),.5f):vertical;
            float a=Math.min(1f,Math.min(Math.min(x-l+1,r-x),Math.min(y-t+1,b-y))/3f);
            pixels[(y-t)*w+x-l]=mix(original[y*W+x],clean,a);
        }
        image.setPixels(pixels,0,w,l,t,w,h);
    }
    private static int darkSample(int c) {
        int r=Color.red(c),g=Color.green(c),b=Color.blue(c);
        int peak=Math.max(r,Math.max(g,b));
        if(peak<=34) return c;
        return Color.rgb(r*34/peak,g*34/peak,b*34/peak);
    }
    private static int mix(int a,int b,float f) {
        return Color.rgb(
            Math.round(Color.red(a)+(Color.red(b)-Color.red(a))*f),
            Math.round(Color.green(a)+(Color.green(b)-Color.green(a))*f),
            Math.round(Color.blue(a)+(Color.blue(b)-Color.blue(a))*f));
    }

    static Bitmap create(Resources resources) {
        BitmapFactory.Options options=new BitmapFactory.Options();
        options.inScaled=false;
        Bitmap source=BitmapFactory.decodeResource(resources,R.drawable.dashboard,options);
        Bitmap result=Bitmap.createBitmap(W,H,Bitmap.Config.ARGB_8888);
        Canvas out=new Canvas(result);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        out.drawBitmap(source,null,new Rect(0,0,W,H),p);
        cleanInstruments(result,out);
        source.recycle();

        // The 600 x 306 WebP already contains the feathered mask and neon
        // ellipse. One bitmap composite replaces all procedural buildings,
        // floor gradients, random windows and temporary full-screen masks.
        Bitmap city=BitmapFactory.decodeResource(resources,R.drawable.city_stage);
        if(city==null) throw new IllegalStateException("Missing city stage");
        out.drawBitmap(city,null,new Rect(340,108,940,414),p);
        city.recycle();
        return result;
    }
}
