package com.mt8163.launcher;

import android.app.Activity;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Gravity;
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

    private static synchronized void prepare(Resources res) {
        if(normal!=null) return;
        Bitmap a=load(res,R.drawable.button_apps),b=load(res,R.drawable.button_phone);
        normal=clean(a,40,169,30,128);
        pressed=clean(b,58,184,30,128);
        a.recycle();b.recycle();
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
        d.addState(new int[]{android.R.attr.state_pressed},drawable(res,pressed));
        d.addState(new int[]{android.R.attr.state_focused},drawable(res,pressed));
        d.addState(new int[]{android.R.attr.state_selected},drawable(res,pressed));
        d.addState(new int[]{},drawable(res,normal));
        return d;
    }

    // Retain the original colored symbols and italic lettering as transparent artwork.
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
                out[y*w+x]=Color.argb(alpha,rr,gg,bb);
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
