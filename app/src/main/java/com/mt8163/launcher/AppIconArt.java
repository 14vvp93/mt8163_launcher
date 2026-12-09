package com.mt8163.launcher;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/** Remove the opaque black matte found on some older head-unit application icons. */
final class AppIconArt {
    private static final int SIZE=128;
    private AppIconArt() {}

    static Bitmap render(Drawable source) {
        if(source==null) return null;
        Bitmap bitmap=Bitmap.createBitmap(SIZE,SIZE,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(bitmap);
        Rect previous=new Rect(source.getBounds());
        int w=source.getIntrinsicWidth(),h=source.getIntrinsicHeight();
        if(w<=0 || h<=0) w=h=SIZE;
        float scale=SIZE/(float)Math.max(w,h);
        int width=Math.max(1,Math.round(w*scale)),height=Math.max(1,Math.round(h*scale));
        source.setBounds((SIZE-width)/2,(SIZE-height)/2,(SIZE+width)/2,(SIZE+height)/2);
        source.draw(canvas);
        source.setBounds(previous);

        int[] pixels=new int[SIZE*SIZE];
        bitmap.getPixels(pixels,0,SIZE,0,0,SIZE,SIZE);
        // Only remove a square dark matte. Transparent or deliberately colored icons are untouched.
        if(!dark(pixels[0]) || !dark(pixels[SIZE-1])
            || !dark(pixels[SIZE*(SIZE-1)]) || !dark(pixels[pixels.length-1])) return bitmap;
        int[] queue=new int[pixels.length];
        int head=0,tail=0;
        // Start from the edges, never from black pixels inside the symbol.
        for(int i=0;i<SIZE;i++) {
            tail=enqueue(pixels,queue,tail,i);
            tail=enqueue(pixels,queue,tail,(SIZE-1)*SIZE+i);
            tail=enqueue(pixels,queue,tail,i*SIZE);
            tail=enqueue(pixels,queue,tail,i*SIZE+SIZE-1);
        }
        while(head<tail) {
            int i=queue[head++],x=i%SIZE,y=i/SIZE;
            if(x>0) tail=enqueue(pixels,queue,tail,i-1);
            if(x<SIZE-1) tail=enqueue(pixels,queue,tail,i+1);
            if(y>0) tail=enqueue(pixels,queue,tail,i-SIZE);
            if(y<SIZE-1) tail=enqueue(pixels,queue,tail,i+SIZE);
        }
        // If the entire icon is very dark, retain its original artwork.
        if(tail>pixels.length*.92f) return bitmap;
        bitmap.setPixels(pixels,0,SIZE,0,0,SIZE,SIZE);
        return bitmap;
    }

    private static boolean dark(int c) {
        if(Color.alpha(c)<200) return false;
        int r=Color.red(c),g=Color.green(c),b=Color.blue(c);
        return Math.max(r,Math.max(g,b))<=32 && Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b))<=16;
    }
    private static int enqueue(int[] pixels,int[] queue,int tail,int i) {
        if(dark(pixels[i])) {
            pixels[i]=Color.TRANSPARENT;
            queue[tail++]=i;
        }
        return tail;
    }
}
