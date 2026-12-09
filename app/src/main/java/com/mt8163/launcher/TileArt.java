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

    private static final int[] LABELS={R.string.phone,R.string.bluetooth,R.string.navigation,
        R.string.music,R.string.apps,R.string.settings};

    // Normalize the original symbols by their visible bounds, not the source crop.
    private static synchronized Bitmap glyph(Resources res,int index) {
        if(foreground[index]!=null) return foreground[index];
        Bitmap src=load(res,ART[index]);
        int w=src.getWidth(),h=src.getHeight();
        int[] pixels=new int[w*h],out=new int[w*h];
        src.getPixels(pixels,0,w,0,0,w,h);
        int l=w,t=h,r=-1,b=-1;
        int left=Math.round(w*.26f),right=Math.round(w*.75f);
        for(int y=30;y<98&&y<h;y++) {
            int a=pixels[y*w+left],z=pixels[y*w+right];
            for(int x=left+1;x<right;x++) {
                int pixel=pixels[y*w+x],base=mix(a,z,(x-left)/(float)(right-left));
                int dr=Color.red(pixel)-Color.red(base),dg=Color.green(pixel)-Color.green(base),
                    db=Color.blue(pixel)-Color.blue(base);
                int delta=Math.max(dr,Math.max(dg,db));
                if(delta<=25) continue;
                int alpha=Math.min(255,(delta-25)*255/65);
                int peak=Math.max(unblend(Color.red(pixel),Color.red(base),alpha),
                    Math.max(unblend(Color.green(pixel),Color.green(base),alpha),
                             unblend(Color.blue(pixel),Color.blue(base),alpha)));
                int silver=155+Math.round(100f*peak/255f);
                out[y*w+x]=Color.argb(alpha,silver,silver,silver);
                if(alpha>=70) {
                    l=Math.min(l,x); r=Math.max(r,x);
                    t=Math.min(t,y); b=Math.max(b,y);
                }
            }
        }
        src.recycle();
        Bitmap result=Bitmap.createBitmap(209,161,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(result);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
        if(r>=l&&b>=t) {
            l=Math.max(0,l-1); t=Math.max(0,t-1);
            r=Math.min(w-1,r+1); b=Math.min(h-1,b+1);
            Bitmap symbol=Bitmap.createBitmap(out,w,h,Bitmap.Config.ARGB_8888);
            android.graphics.Rect bounds=new android.graphics.Rect(l,t,r+1,b+1);
            float scale=60f/Math.max(bounds.width(),bounds.height());
            float iw=bounds.width()*scale,ih=bounds.height()*scale;
            canvas.drawBitmap(symbol,bounds,new android.graphics.RectF(
                104.5f-iw/2f,64f-ih/2f,104.5f+iw/2f,64f+ih/2f),p);
            symbol.recycle();
        }
        // Common optical centre, font and baseline; never reuse baked text.
        p.setTypeface(android.graphics.Typeface.create("sans-serif-condensed",
                android.graphics.Typeface.ITALIC));
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(22f);
        p.setColor(0xfff1f1f1);
        float widest=0;
        for(int id:LABELS) widest=Math.max(widest,p.measureText(res.getString(id)));
        if(widest>176f) p.setTextSize(22f*176f/widest);
        canvas.drawText(res.getString(LABELS[index]),104.5f,120f,p);
        foreground[index]=result;
        return result;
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
