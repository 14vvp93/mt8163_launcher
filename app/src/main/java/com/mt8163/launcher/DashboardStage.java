package com.mt8163.launcher;

import android.content.res.Resources;
import android.graphics.*;
import java.util.Random;

/**
 * Reconstruct a continuous central city stage instead of a car-shaped patch.
 * Keep the original framing, city outside the silhouette and visible neon rim.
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
        {3,1006,139,990,122,1022,156},
        {4,1058,124,1046,107,1071,141},
        {5,1112,140,1100,123,1125,157},
        {6,1153,180,1141,163,1166,197},
        {7,1169,232,1157,215,1182,249},
        {8,1157,288,1145,271,1170,305}
    };

    private static void cleanInstruments(Bitmap image,Canvas canvas) {
        int[] original=new int[W*H];
        image.getPixels(original,0,W,0,0,W,H);

        // Remove only the baked top navigation/status icons. Retain the Mazda
        // emblem, original panel bevel and red edge glow. Temperature remains in telemetry.
        restore(image,original,47,11,250,49,false);
        restore(image,original,1028,10,1127,49,false);
        restore(image,original,1141,11,1235,49,false);

        for(int[] n:SPEED_LABELS) restore(image,original,n[3],n[4],n[5],n[6],true);
        for(int[] n:RPM_LABELS) restore(image,original,n[3],n[4],n[5],n[6],true);

        // Redraw labels with a consistent weight and baseline, at native resolution.
        Paint type=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
        type.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD_ITALIC));
        type.setTextAlign(Paint.Align.CENTER);
        type.setTextSize(23f);
        type.setColor(0xfff5f6f8);
        type.setShadowLayer(1.2f,0,0.6f,0xff000000);
        for(int[] n:SPEED_LABELS) numeral(canvas,type,n);
        type.setTextSize(30f);
        for(int[] n:RPM_LABELS) {
            type.setColor(n[0]>=7?0xffff283b:0xfff5f6f8);
            numeral(canvas,type,n);
        }
    }
    private static void numeral(Canvas c,Paint p,int[] n) {
        c.drawText(Integer.toString(n[0]),n[1],n[2]-(p.ascent()+p.descent())*.5f,p);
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
        Bitmap source=BitmapFactory.decodeResource(resources,R.drawable.dashboard);
        Bitmap result=Bitmap.createBitmap(W,H,Bitmap.Config.ARGB_8888);
        Canvas out=new Canvas(result);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        out.drawBitmap(source,null,new Rect(0,0,W,H),p);
        cleanInstruments(result,out);
        source.recycle();

        Bitmap patch=Bitmap.createBitmap(W,H,Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(patch);
        Random rng=new Random(8163);
        // Reset paint opacity before each major layer: window/halo alpha must
        // never leak into the next bitmap or sky gradient.
        p.setColor(Color.WHITE);
        // Twilight sky and wet pavement matching the source artwork's horizon.
        p.setShader(new LinearGradient(0,122,0,278,new int[]{
            0xff141824,0xff22243b,0xff702239,0xffcf3440,0xff35121c},
            new float[]{0,.23f,.52f,.77f,1},Shader.TileMode.CLAMP));
        c.drawRect(370,115,910,280,p);
        p.setShader(new LinearGradient(0,262,0,414,new int[]{
            0xff20121a,0xff35151f,0xff15121b,0xff0c0c13},
            new float[]{0,.17f,.60f,1},Shader.TileMode.CLAMP));
        c.drawRect(370,262,910,414,p);
        p.setShader(null);

        // Continuous skyline, varied roof heights, shaded facades and window
        // clusters. Avoid a solid near-black silhouette through the glass player.
        for(int layer=0;layer<3;layer++) {
            int x=370;
            while(x<910) {
                int width=13+rng.nextInt(26);
                int top=layer==0?190+rng.nextInt(49):layer==1?171+rng.nextInt(57):158+rng.nextInt(77);
                int left=layer==0?0xff382238:layer==1?0xff242133:0xff191b2a;
                int right=layer==0?0xff251c2c:layer==1?0xff191827:0xff131523;
                p.setColor(Color.WHITE);
                p.setShader(new LinearGradient(x,0,x+width,0,left,right,Shader.TileMode.CLAMP));
                c.drawRect(x,top,x+width,267,p);
                p.setShader(null);
                p.setColor(layer==2?0xff303044:0xff442b40);
                c.drawRect(x,top,x+width,top+1.2f,p);
                if(layer>0&&rng.nextBoolean()) {
                    p.setColor(left);
                    c.drawRect(x+width*.28f,top-5,x+width*.72f,top,p);
                    if(rng.nextInt(3)==0) {
                        p.setColor(0xffe63245);
                        c.drawRect(x+width*.48f,top-11,x+width*.52f,top-4,p);
                        c.drawCircle(x+width*.5f,top-11,1.25f,p);
                    }
                }
                for(int wy=top+6;wy<260;wy+=6) {
                    for(int wx=x+3;wx<x+width-2;wx+=5) {
                        if(rng.nextInt(layer==2?4:5)>1) continue;
                        p.setColor(rng.nextInt(4)==0?0xb5a4c4e0:
                            layer==2?0xc0ffba82:0x80e29179);
                        c.drawRect(wx,wy,wx+1.8f,wy+2.2f,p);
                    }
                }
                x+=width+3+rng.nextInt(5);
            }
        }
        // Red horizon and wet-pavement reflections, no retained car-shaped shadow.
        p.setColor(Color.WHITE);
        p.setShader(new LinearGradient(0,254,0,284,new int[]{
            0x00fb171d,0x9aee2834,0x00b40812},null,Shader.TileMode.CLAMP));
        c.drawRect(370,254,910,284,p);
        p.setShader(null);
        p.setColor(0x88ff4957);
        c.drawRect(370,265,910,266.5f,p);
        p.setColor(Color.WHITE);
        for(int i=0;i<230;i++) {
            float x=375+rng.nextFloat()*530, y=268+rng.nextFloat()*129;
            float w=.5f+rng.nextFloat()*3, h=3+rng.nextFloat()*22;
            int color=rng.nextInt(4)==0?0x44ffc6a0:0x40f82c44;
            p.setShader(new LinearGradient(x,y,x,y+h,color,color&0x00ffffff,Shader.TileMode.CLAMP));
            c.drawRect(x,y,x+w,y+h,p);
        }
        p.setShader(null);
        // Restore hidden portions of the existing elliptical platform; the mask leaves
        // the actual original front arc untouched wherever it is already visible.
        RectF ring=new RectF(357,319,923,407);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(11);p.setColor(0x45fd101b);p.setMaskFilter(new BlurMaskFilter(6,BlurMaskFilter.Blur.NORMAL));
        c.drawOval(ring,p);
        p.setMaskFilter(null);p.setStrokeWidth(4.2f);p.setColor(0xb8f61728);c.drawOval(ring,p);
        p.setStrokeWidth(1.4f);p.setColor(0xfffd6570);c.drawOval(ring,p);
        p.setStyle(Paint.Style.FILL);

        // Feather a full continuous centre region, not the old silhouette.
        // Keep the upper dashboard trim, both gauges and the front neon rim.
        Bitmap mask=Bitmap.createBitmap(W,H,Bitmap.Config.ARGB_8888);
        Canvas mc=new Canvas(mask);
        Path shape=new Path();
        shape.moveTo(394,153);
        shape.lineTo(768,153);
        shape.lineTo(785,138); shape.lineTo(798,141); shape.lineTo(803,153);
        shape.lineTo(886,153); shape.quadTo(892,153,892,168);
        shape.lineTo(892,386); shape.quadTo(892,400,878,402);
        shape.lineTo(405,402); shape.quadTo(390,400,390,385);
        shape.lineTo(390,166); shape.quadTo(390,153,394,153); shape.close();
        p.setColor(Color.WHITE);
        p.setMaskFilter(new BlurMaskFilter(12,BlurMaskFilter.Blur.NORMAL));
        mc.drawPath(shape,p); p.setMaskFilter(null);
        mc.drawPath(shape,p);
        p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        c.drawBitmap(mask,0,0,p); p.setXfermode(null);
        p.setColor(Color.WHITE);
        out.drawBitmap(patch,0,0,p);
        mask.recycle(); patch.recycle();
        return result;
    }
}
