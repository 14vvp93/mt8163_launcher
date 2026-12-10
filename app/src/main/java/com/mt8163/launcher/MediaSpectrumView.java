package com.mt8163.launcher;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.media.audiofx.Visualizer;
import android.util.AttributeSet;
import android.view.View;
import java.util.Arrays;

/** Optional, real output-mix FFT. No audio files, network or fake animation. */
public final class MediaSpectrumView extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] bars=new float[24];
    private Visualizer visualizer;
    private boolean requested,playing,unavailable;
    private int accent=0xfff52c45;

    public MediaSpectrumView(Context context,AttributeSet attrs) {
        super(context,attrs);
        setContentDescription("Візуалізатор музики. Натисніть для ввімкнення або вимкнення.");
        setOnClickListener(v -> {
            requested=!requested; unavailable=false;
            if(requested&&!permitted()&&getContext() instanceof Activity)
                ((Activity)getContext()).requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},480);
            sync();
        });
    }
    private boolean permitted() {
        return getContext().checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED;
    }
    void setAccent(int color) { accent=color; invalidate(); }
    void setPlayback(boolean active) {
        if(playing!=active) { playing=active; if(!active) unavailable=false; }
        sync();
    }
    private void sync() {
        if(!requested||!playing||!permitted()) {
            release();
            invalidate();
            return;
        }
        if(visualizer!=null||unavailable) return;
        try {
            visualizer=new Visualizer(0);
            int[] range=Visualizer.getCaptureSizeRange();
            int size=Math.max(range[0],Math.min(256,range[1]));
            if(visualizer.setCaptureSize(size)!=Visualizer.SUCCESS)
                throw new IllegalStateException("FFT capture size");
            if(visualizer.setDataCaptureListener(new Visualizer.OnDataCaptureListener() {
                @Override public void onWaveFormDataCapture(Visualizer source,byte[] data,int rate) {}
                @Override public void onFftDataCapture(Visualizer source,byte[] data,int rate) {
                    if(source!=visualizer||!playing||!requested||data==null) return;
                    int bins=data.length/2;
                    for(int i=0;i<bars.length;i++) {
                        int lo=1+i*(bins-1)/bars.length;
                        int hi=Math.min(bins,Math.max(lo+1,1+(i+1)*(bins-1)/bars.length));
                        float peak=0;
                        for(int k=lo;k<hi;k++) {
                            float re=data[2*k],im=data[2*k+1];
                            peak=Math.max(peak,(re*re+im*im)/8192f);
                        }
                        bars[i]=Math.max(Math.min(1f,(float)Math.sqrt(peak)),bars[i]*.72f);
                    }
                    invalidate();
                }
            },Math.min(10000,Visualizer.getMaxCaptureRate()),false,true)!=Visualizer.SUCCESS)
                throw new IllegalStateException("FFT listener");
            if(visualizer.setEnabled(true)!=Visualizer.SUCCESS)
                throw new IllegalStateException("FFT enable");
        } catch(RuntimeException e) {
            unavailable=true;
            release();
        }
        invalidate();
    }
    private void release() {
        Visualizer old=visualizer; visualizer=null;
        if(old!=null) {
            try { old.setEnabled(false); } catch(RuntimeException ignored) {}
            try { old.release(); } catch(RuntimeException ignored) {}
        }
        Arrays.fill(bars,0f);
    }
    @Override protected void onDetachedFromWindow() {
        playing=false; release(); super.onDetachedFromWindow();
    }
    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w=getWidth(),h=getHeight();
        if(visualizer==null) {
            paint.setColor(0xffaeb0ba);
            paint.setTextSize(12*getResources().getDisplayMetrics().density);
            paint.setTextAlign(Paint.Align.CENTER);
            String label=!requested?"Увімкнути візуалізатор":!permitted()?"Потрібен дозвіл на аудіо":
                    unavailable?"Аудіоефект недоступний":"Очікування відтворення";
            c.drawText(label,w*.5f,h*.5f-(paint.ascent()+paint.descent())*.5f,paint);
            return;
        }
        paint.setColor(accent);
        float cell=w/bars.length;
        for(int i=0;i<bars.length;i++) {
            float bh=Math.max(1f,bars[i]*(h-4));
            float x=i*cell+cell*.20f;
            c.drawRoundRect(x,(h-bh)*.5f,x+cell*.60f,(h+bh)*.5f,cell*.18f,cell*.18f,paint);
        }
    }
}
