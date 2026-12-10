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

    // Angles of the original major ticks, measured on the dashboard artwork.
    // Both dials use the same centre height and radial text corridor.
    private static final float[] SPEED_ANGLES={-122.5f,-92.5f,-70f,-46f,-23.2f,0f,24f,45.8f,66.5f,86.5f,105.8f,124.5f};
    private static final float[] RPM_ANGLES={-122.5f,-89.2f,-59.2f,-30.2f,0.2f,29f,59f,89.5f,121.2f};
    private static final float DIAL_Y=235f, LABEL_INNER=85f, LABEL_OUTER=130f;
    private static final float LABEL_GAP=3f;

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

        // The source artwork has a baked white flare between the 3 and its
        // scale mark. Clean just that patch, preserving adjacent marks and rim.
        // Sample the already cleaned dial so the overlapping feathered edges
        // cannot reintroduce fragments of the old numeral.
        image.getPixels(original,0,W,0,0,W,H);
        restore(image,original,982,107,1005,132,true);
        Paint tick=new Paint(Paint.ANTI_ALIAS_FLAG);
        tick.setColor(0xffe5e5e8);
        tick.setStrokeWidth(1.6f);
        canvas.drawLine(985.5f,109.5f,992f,121.5f,tick);

        // Fit each scale separately. Single-digit RPM labels can be larger.
        // Balance the actual ink between the inner ring and the outer ticks.
        Paint type=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
        type.setTypeface(LauncherTypography.BOLD_ITALIC);
        type.setTextAlign(Paint.Align.LEFT);
        Rect ink=new Rect();
        type.setShadowLayer(1.2f,0,0.6f,0xff000000);
        fitLabels(type,ink,SPEED_LABELS,SPEED_ANGLES,24f);
        drawLabels(canvas,type,ink,219f,SPEED_LABELS,SPEED_ANGLES,false);
        fitLabels(type,ink,RPM_LABELS,RPM_ANGLES,30f);
        drawLabels(canvas,type,ink,1059f,RPM_LABELS,RPM_ANGLES,true);
        type.setTextAlign(Paint.Align.CENTER);
        type.setTypeface(LauncherTypography.ITALIC);
        type.setTextSize(23f);
        type.setColor(0xfff5f6f8);
        canvas.drawText("RPM",1059f,284f,type);
    }
    private static float innerRadius(float r,float dx,float dy,float w,float h) {
        return (float)Math.hypot(Math.max(0f,Math.abs(dx*r)-w),
                Math.max(0f,Math.abs(dy*r)-h));
    }

    private static float outerRadius(float r,float dx,float dy,float w,float h) {
        return (float)Math.hypot(Math.abs(dx*r)+w,Math.abs(dy*r)+h);
    }

    // Balance the two radial gaps, using the actual italic glyph bounds.
    private static float labelRadius(Rect ink,float dx,float dy) {
        float w=ink.width()*.5f,h=ink.height()*.5f;
        float lo=LABEL_INNER,hi=LABEL_OUTER;
        for(int i=0;i<12;i++) {
            float r=(lo+hi)*.5f;
            if(innerRadius(r,dx,dy,w,h)+outerRadius(r,dx,dy,w,h)
                    <LABEL_INNER+LABEL_OUTER) lo=r;
            else hi=r;
        }
        return (lo+hi)*.5f;
    }

    private static void fitLabels(Paint p,Rect ink,int[][] labels,float[] angles,float size) {
        p.setTextSize(size);
        while(p.getTextSize()>18f && !labelsFit(p,ink,labels,angles))
            p.setTextSize(p.getTextSize()-.5f);
    }

    private static boolean labelsFit(Paint p,Rect ink,int[][] labels,float[] angles) {
        RectF previous=null;
        for(int i=0;i<labels.length;i++) {
            String value=Integer.toString(labels[i][0]);
            p.getTextBounds(value,0,value.length(),ink);
            double a=Math.toRadians(angles[i]);
            float dx=(float)Math.sin(a),dy=-(float)Math.cos(a);
            float r=labelRadius(ink,dx,dy);
            float w=ink.width()*.5f,h=ink.height()*.5f;
            if(innerRadius(r,dx,dy,w,h)<LABEL_INNER+LABEL_GAP
                    ||outerRadius(r,dx,dy,w,h)>LABEL_OUTER-LABEL_GAP) return false;
            float x=dx*r,y=dy*r;
            RectF current=new RectF(x-w-1f,y-h-1f,x+w+1f,y+h+1f);
            if(previous!=null && RectF.intersects(previous,current)) return false;
            previous=current;
        }
        return true;
    }

    private static void drawLabels(Canvas c,Paint p,Rect ink,float cx,
                                   int[][] labels,float[] angles,boolean rpm) {
        for(int i=0;i<labels.length;i++) {
            int number=labels[i][0];
            String value=Integer.toString(number);
            p.getTextBounds(value,0,value.length(),ink);
            double a=Math.toRadians(angles[i]);
            float dx=(float)Math.sin(a),dy=-(float)Math.cos(a);
            float r=labelRadius(ink,dx,dy);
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
