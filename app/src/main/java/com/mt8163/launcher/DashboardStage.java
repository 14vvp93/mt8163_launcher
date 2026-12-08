package com.mt8163.launcher;

import android.content.res.Resources;
import android.graphics.*;
import java.util.Random;

/**
 * Rebuild only the pixels obscured by the baked Mazda in dashboard.webp.
 * Keep the original gauges, framing, city outside the silhouette and visible neon rim.
 * Coordinates are in the original 1280 x 414 dashboard image.
 */
final class DashboardStage {
    private DashboardStage() {}
    private static final int W=1280,H=414;

    static Bitmap create(Resources resources) {
        Bitmap source=BitmapFactory.decodeResource(resources,R.drawable.dashboard);
        Bitmap result=Bitmap.createBitmap(W,H,Bitmap.Config.ARGB_8888);
        Canvas out=new Canvas(result);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        out.drawBitmap(source,null,new Rect(0,0,W,H),p);
        source.recycle();

        Bitmap patch=Bitmap.createBitmap(W,H,Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(patch);
        Random rng=new Random(8163);
        // Twilight sky and wet pavement matching the source artwork's horizon.
        p.setShader(new LinearGradient(0,122,0,278,new int[]{
            0xff10111a,0xff131a2e,0xff53142d,0xffa31c29,0xff190a12},
            new float[]{0,.23f,.52f,.77f,1},Shader.TileMode.CLAMP));
        c.drawRect(370,115,910,280,p);
        p.setShader(new LinearGradient(0,262,0,414,new int[]{
            0xff09080d,0xff251018,0xff0d0b10,0xff08080b},
            new float[]{0,.17f,.60f,1},Shader.TileMode.CLAMP));
        c.drawRect(370,262,910,414,p);
        p.setShader(null);

        // Layered skyline, with lights and a few red aircraft beacons.
        for(int layer=0;layer<2;layer++) {
            int x=370;
            while(x<910) {
                int width=12+rng.nextInt(26), top=layer==0?176+rng.nextInt(64):145+rng.nextInt(85);
                p.setColor(layer==0?0xff1c111e:0xff0b0b12);
                c.drawRect(x,top,x+width,267,p);
                if(layer==1 && rng.nextBoolean()) {
                    c.drawRect(x+width*.31f,top-4,x+width*.68f,top,p);
                    if(rng.nextInt(3)==0) {
                        p.setColor(0xffdd2930); c.drawCircle(x+width*.5f,top-5,1.1f,p);
                    }
                }
                for(int wy=top+8;wy<256;wy+=6) {
                    for(int wx=x+4;wx<x+width-3;wx+=5) {
                        if(rng.nextInt(layer==0?5:4)!=0) continue;
                        p.setColor(layer==0?0x536c4750:(rng.nextBoolean()?0xb8e6ae7f:0x8b9cbbdb));
                        c.drawRect(wx,wy,wx+1.7f,wy+2.3f,p);
                    }
                }
                x+=width+2+rng.nextInt(5);
            }
        }
        // Subtle red light at the horizon and stretched reflections on the wet floor.
        p.setShader(new LinearGradient(0,257,0,281,new int[]{0x00fb171d,0x66ee171d,0x00b40812},
                null,Shader.TileMode.CLAMP));
        c.drawRect(370,257,910,281,p);
        p.setShader(null);
        for(int i=0;i<125;i++) {
            float x=375+rng.nextFloat()*530, y=268+rng.nextFloat()*125;
            float w=.4f+rng.nextFloat()*3, h=2+rng.nextFloat()*18;
            int color=rng.nextInt(4)==0?0x28ffc8a2:0x22eb1428;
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

        // Mask follows the original car's silhouette, antenna and baked floor shadow.
        // A small soft edge avoids a visible rectangular replacement boundary.
        Bitmap mask=Bitmap.createBitmap(W,H,Bitmap.Config.ARGB_8888);
        Canvas mc=new Canvas(mask);
        Path shape=new Path();
        shape.moveTo(394,291);shape.lineTo(400,265);shape.quadTo(410,245,444,238);
        shape.lineTo(510,223);shape.quadTo(536,190,573,176);
        shape.quadTo(622,160,697,165);shape.lineTo(759,165);
        shape.lineTo(782,120);shape.lineTo(792,122);shape.lineTo(779,165);
        shape.quadTo(828,168,844,196);shape.lineTo(862,230);
        shape.quadTo(879,248,880,284);shape.lineTo(885,333);
        shape.quadTo(888,369,859,389);shape.lineTo(832,398);
        shape.lineTo(695,401);shape.lineTo(580,400);shape.lineTo(440,398);
        shape.quadTo(399,387,396,357);shape.close();
        p.setColor(Color.WHITE);p.setMaskFilter(new BlurMaskFilter(5,BlurMaskFilter.Blur.NORMAL));
        mc.drawPath(shape,p);p.setMaskFilter(null);
        // Ensure the old model is fully absent, including along its outline.
        mc.drawPath(shape,p);
        p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        c.drawBitmap(mask,0,0,p);p.setXfermode(null);
        out.drawBitmap(patch,0,0,p);
        mask.recycle();patch.recycle();
        return result;
    }
}
