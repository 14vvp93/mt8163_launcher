package com.mt8163.launcher;

import android.app.Activity;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.Gravity;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.StateListDrawable;
import android.widget.ImageView;

/** Reuse the original dashboard artwork rather than approximate its neon with a new shape. */
final class TileArt {
    private static Bitmap normal, pressed;
    private static final int[] IDS={R.id.phone,R.id.bluetooth,R.id.navigation,R.id.music,R.id.apps,R.id.settings};
    private static final int[] ART={R.drawable.button_phone,R.drawable.button_bluetooth,R.drawable.button_navigation,
        R.drawable.button_music,R.drawable.button_apps,R.drawable.button_settings};
    private static final Bitmap[] foreground=new Bitmap[ART.length];

    private TileArt() {}

    private static Bitmap load(Resources res,int id) {
        BitmapFactory.Options opts=new BitmapFactory.Options();
        opts.inScaled=false;
        return BitmapFactory.decodeResource(res,id,opts);
    }

    private static int mix(int a,int b,float t) {
        return Color.rgb(Math.round(Color.red(a)+(Color.red(b)-Color.red(a))*t),
                Math.round(Color.green(a)+(Color.green(b)-Color.green(a))*t),
                Math.round(Color.blue(a)+(Color.blue(b)-Color.blue(a))*t));
    }

    // Reconstruct only the symbol/label area. All surrounding metallic and neon pixels stay intact.
    private static Bitmap clean(Bitmap src,int left,int right,int top,int bottom) {
        int w=src.getWidth(),h=src.getHeight();
        int[] pixels=new int[w*h];
        src.getPixels(pixels,0,w,0,0,w,h);
        for(int y=top;y<=bottom;y++) {
            int a=pixels[y*w+left],b=pixels[y*w+right];
            for(int x=left+1;x<right;x++) {
                pixels[y*w+x]=mix(a,b,(x-left)/(float)(right-left));
            }
        }
        return Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888);
    }

    private static Path outline() {
        Path rim=new Path();
        rim.moveTo(35,13);
        rim.lineTo(183,13);
        rim.cubicTo(200,13,207,23,205,40);
        rim.lineTo(195,125);
        rim.cubicTo(194,140,186,145,170,145);
        rim.lineTo(23,145);
        rim.cubicTo(7,145,0,138,2,122);
        rim.lineTo(13,34);
        rim.cubicTo(15,20,23,13,35,13);
        rim.close();
        return rim;
    }

    // The source WebP has an opaque black rectangle. Keep its graphite face
    // opaque, but recover the exterior light as transparent pixels over any background.
    private static Bitmap transparentPlate(Bitmap source,Path rim) {
        int w=source.getWidth(),h=source.getHeight();
        Bitmap mask=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        Canvas mc=new Canvas(mask);
        mc.scale(w/209f,h/161f);
        Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
        pen.setColor(Color.WHITE);
        mc.drawPath(rim,pen);
        int[] inside=new int[w*h], halo=new int[w*h], pixels=new int[w*h];
        mask.getPixels(inside,0,w,0,0,w,h);
        mask.eraseColor(Color.TRANSPARENT);
        pen.setStyle(Paint.Style.STROKE);
        pen.setStrokeJoin(Paint.Join.ROUND);
        pen.setStrokeWidth(20);
        mc.drawPath(rim,pen);
        mask.getPixels(halo,0,w,0,0,w,h);
        source.getPixels(pixels,0,w,0,0,w,h);
        for(int i=0;i<pixels.length;i++) {
            int coverage=Color.alpha(inside[i]);
            if(coverage==255) continue;
            int c=pixels[i],red=Color.red(c),green=Color.green(c),blue=Color.blue(c);
            int peak=Math.max(red,Math.max(green,blue));
            // The glow was baked over black: reconstruct its alpha without
            // removing dark graphite inside the actual tile.
            int light=peak<=4?0:Math.round(peak*Color.alpha(halo[i])/255f);
            int alpha=coverage+Math.round((255-coverage)*light/255f);
            if(alpha==0) pixels[i]=Color.TRANSPARENT;
            else pixels[i]=Color.argb(alpha,Math.min(255,Math.round(red*255f/alpha)),
                    Math.min(255,Math.round(green*255f/alpha)),
                    Math.min(255,Math.round(blue*255f/alpha)));
        }
        mask.recycle();
        return Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888);
    }

    private static synchronized void prepare(Resources res) {
        if(normal!=null) return;
        Bitmap a=load(res,R.drawable.button_apps);
        Bitmap cleaned=clean(a,40,169,30,128);
        Path rim=outline();
        normal=transparentPlate(cleaned,rim);
        cleaned.recycle();
        // One silhouette, one size; only the red light differs.
        pressed=normal.copy(Bitmap.Config.ARGB_8888,true);
        Canvas canvas=new Canvas(pressed);
        canvas.scale(normal.getWidth()/209f,normal.getHeight()/161f);
        Paint glow=new Paint(Paint.ANTI_ALIAS_FLAG);
        glow.setStyle(Paint.Style.STROKE);
        glow.setStrokeJoin(Paint.Join.ROUND);
        float[] widths={18,13,9,6,3.6f,1.5f};
        int[] colors={0x12FF0019,0x22FF0019,0x46FF0924,0x88FF1429,0xFFFF273A,0xFFFFE3DF};
        for(int i=0;i<widths.length;i++) {
            glow.setStrokeWidth(widths[i]); glow.setColor(colors[i]); canvas.drawPath(rim,glow);
        }
        a.recycle();
    }

    private static BitmapDrawable drawable(Resources res,Bitmap bitmap) {
        BitmapDrawable d=new BitmapDrawable(res,bitmap);
        d.setGravity(Gravity.FILL);
        d.setFilterBitmap(true);
        return d;
    }

    static StateListDrawable background(Resources res) {
        prepare(res);
        StateListDrawable d=new StateListDrawable();
        d.setEnterFadeDuration(0);
        d.setExitFadeDuration(100);
        d.addState(new int[]{android.R.attr.state_pressed},drawable(res,pressed));
        d.addState(new int[]{android.R.attr.state_focused},drawable(res,pressed));
        d.addState(new int[]{android.R.attr.state_selected},drawable(res,pressed));
        d.addState(new int[]{},drawable(res,normal));
        return d;
    }

    // Retain the original shapes and italic lettering in a unified silver-grey palette.
    private static synchronized Bitmap glyph(Resources res,int index) {
        if(foreground[index]!=null) return foreground[index];
        Bitmap src=load(res,ART[index]);
        int w=src.getWidth(),h=src.getHeight();
        int[] pixels=new int[w*h],out=new int[w*h];
        src.getPixels(pixels,0,w,0,0,w,h);
        // The icon and text occupy different horizontal ranges in the original images.
        for(int y=30;y<=128 && y<h;y++) {
            int left=y<98?48:19;
            int right=y<98?w-43:w-17;
            if(index==0) { left=y<98?65:60; right=y<98?w-45:w-40; }
            // Settings has the widest label; leave its full width in the mask.
            int bgLeft=y<98?left:Math.max(left,24);
            int bgRight=y<98?right:Math.min(right,w-24);
            if(index==0) { bgLeft=left; bgRight=right; }
            int a=pixels[y*w+bgLeft],b=pixels[y*w+bgRight];
            for(int x=left+1;x<right;x++) {
                int pixel=pixels[y*w+x],base=mix(a,b,Math.max(0,Math.min(1,(x-bgLeft)/(float)(bgRight-bgLeft))));
                int dr=Color.red(pixel)-Color.red(base),dg=Color.green(pixel)-Color.green(base),db=Color.blue(pixel)-Color.blue(base);
                int delta=Math.max(dr,Math.max(dg,db));
                // Avoid carrying over the dark plate or faint compression noise.
                if(delta<=25) continue;
                int alpha=Math.min(255,(delta-25)*255/65);
                int rr=unblend(Color.red(pixel),Color.red(base),alpha);
                int gg=unblend(Color.green(pixel),Color.green(base),alpha);
                int bb=unblend(Color.blue(pixel),Color.blue(base),alpha);
                // Use the dominant recovered channel rather than luminance so
                // originally blue/red/green symbols do not become dull grey.
                int peak=Math.max(rr,Math.max(gg,bb));
                int silver=155+Math.round(100f*peak/255f);
                out[y*w+x]=Color.argb(alpha,silver,silver,silver);
            }
        }
        src.recycle();
        foreground[index]=Bitmap.createBitmap(out,w,h,Bitmap.Config.ARGB_8888);
        return foreground[index];
    }

    private static int unblend(int color,int base,int alpha) {
        return Math.max(0,Math.min(255,base+Math.round((color-base)*255f/alpha)));
    }

    static void installDesktop(Activity activity) {
        Resources res=activity.getResources();
        prepare(res);
        for(int i=0;i<IDS.length;i++) {
            ImageView view=activity.findViewById(IDS[i]);
            view.setBackground(background(res));
            view.setImageDrawable(drawable(res,glyph(res,i)));
            view.setForeground(null);
            view.setPadding(0,0,0,0);
        }
    }
}
