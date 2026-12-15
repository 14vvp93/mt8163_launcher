package com.mt8163.launcher;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.media.audiofx.Visualizer;
import android.util.AttributeSet;
import android.view.View;

/** Real output-mix FFT, automatically active while music plays in the visible widget. */
public final class MediaSpectrumView extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] bars=new float[24], peaks=new float[24];
    private final float[] magnitudes=new float[24];
    private final int[] bandEdges=new int[25];
    private int fftSize, fftRate;
    private float reference=.10f;
    private LinearGradient gradient;
    private Visualizer visualizer;
    private boolean playing,unavailable,permissionRequested,audioPermission;
    private long retryAt;
    private static final long RETRY_MS=10000L;
    private int accent=0xfff52c45;

    public MediaSpectrumView(Context context,AttributeSet attrs) {
        super(context,attrs);
        setContentDescription("Спектроаналізатор музики");
    }
    void requestAudioPermission() {
        if(!permitted()&&!permissionRequested&&getContext() instanceof Activity) {
            permissionRequested=true;
            ((Activity)getContext()).requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},480);
        }
    }
    private boolean permitted() {
        return getContext().checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED;
    }
    void setAccent(int color) { if(accent==color) return; accent=color; updateGradient(); invalidate(); }
    private void updateGradient() {
        if(getHeight()==0) return;
        // Red base matches the dashboard, the album color is a small top accent.
        int tip=android.graphics.Color.rgb((android.graphics.Color.red(accent)+255)/2,
                (android.graphics.Color.green(accent)+105)/2,
                (android.graphics.Color.blue(accent)+125)/2);
        gradient=new LinearGradient(0,getHeight(),0,0,
                new int[]{0xff87152a,0xffff3049,tip},new float[]{0f,.64f,1f},Shader.TileMode.CLAMP);
    }
    @Override protected void onSizeChanged(int w,int h,int oldw,int oldh) {
        super.onSizeChanged(w,h,oldw,oldh); updateGradient();
    }
    // Android supplies FFT sample rate in milliHz. Logarithmic bands preserve
    // bass and vocals instead of assigning nearly every bar to high frequencies.
    private void prepareBands(int size,int rate) {
        if(fftSize==size&&fftRate==rate) return;
        fftSize=size; fftRate=rate;
        float hzPerBin=(rate>0?rate/1000f:44100f)/size;
        int bins=size/2;
        double low=Math.max(45,hzPerBin),high=Math.min(13500,hzPerBin*(bins-1));
        high=Math.max(low,high);
        for(int i=0;i<=bars.length;i++)
            bandEdges[i]=Math.max(1,Math.min(bins-1,(int)Math.round(low*Math.pow(high/low,i/(double)bars.length)/hzPerBin)));
    }
    private void analyze(byte[] data,int rate) {
        if(data.length<8) return;
        prepareBands(data.length,rate);
        float max=0f;
        for(int i=0;i<bars.length;i++) {
            int lo=bandEdges[i],hi=Math.min(data.length/2,Math.max(lo+1,bandEdges[i+1]));
            float power=0f;
            for(int k=lo;k<hi;k++) {
                float re=data[2*k],im=data[2*k+1];
                power=Math.max(power,re*re+im*im);
            }
            // Mild noise gate and extra sensitivity to quieter upper bands.
            float m=Math.max(0f,(float)Math.sqrt(power)-1.5f)/128f;
            magnitudes[i]=m*(1f+.45f*i/(bars.length-1));
            max=Math.max(max,magnitudes[i]);
        }
        reference=Math.max(.055f,Math.max(max,reference*.965f));
        for(int i=0;i<bars.length;i++) {
            float normalized=Math.min(1f,magnitudes[i]/reference);
            float target=(float)Math.pow(normalized,.62);
            bars[i]+=(target-bars[i])*(target>bars[i]?.88f:.48f);
            peaks[i]=Math.max(bars[i],peaks[i]-.045f);
        }
        invalidate();
    }
    void setPlayback(boolean active) {
        boolean granted=permitted();
        if(playing==active&&audioPermission==granted) {
            if(active&&granted&&unavailable&&android.os.SystemClock.elapsedRealtime()>=retryAt) {
                unavailable=false;
                sync();
            }
            return;
        }
        playing=active;
        audioPermission=granted;
        unavailable=false;
        sync();
    }
    private void sync() {
        if(!playing||!audioPermission) {
            release();
            invalidate();
            return;
        }
        if(visualizer!=null||unavailable) return;
        try {
            visualizer=new Visualizer(0);
            int[] range=Visualizer.getCaptureSizeRange();
            int size=Math.max(range[0],Math.min(1024,range[1]));
            if(visualizer.setCaptureSize(size)!=Visualizer.SUCCESS)
                throw new IllegalStateException("FFT capture size");
            if(visualizer.setDataCaptureListener(new Visualizer.OnDataCaptureListener() {
                @Override public void onWaveFormDataCapture(Visualizer source,byte[] data,int rate) {}
                @Override public void onFftDataCapture(Visualizer source,byte[] data,int rate) {
                    if(source!=visualizer||!playing||data==null) return;
                    analyze(data,rate);
                }
            },Math.min(20000,Visualizer.getMaxCaptureRate()),false,true)!=Visualizer.SUCCESS)
                throw new IllegalStateException("FFT listener");
            if(visualizer.setEnabled(true)!=Visualizer.SUCCESS)
                throw new IllegalStateException("FFT enable");
        } catch(RuntimeException e) {
            unavailable=true;
            retryAt=android.os.SystemClock.elapsedRealtime()+RETRY_MS;
            android.util.Log.w("MediaSpectrum","Visualizer unavailable; retrying during playback",e);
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
        // Keep the last FFT bars, peaks and normalization for pause/resume.
    }
    @Override protected void onDetachedFromWindow() {
        playing=false; release(); super.onDetachedFromWindow();
    }
    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w=getWidth(),h=getHeight();
        if(!permitted()||unavailable) {
            paint.setShader(null);
            paint.setColor(getContext().getColor(R.color.spectrum_label));
            paint.setTextSize(12*getResources().getDisplayMetrics().density);
            paint.setTypeface(LauncherTypography.ITALIC);
            paint.setTextAlign(Paint.Align.CENTER);
            String label=!permitted()?"Потрібен дозвіл на аудіо":"Аудіоефект недоступний";
            c.drawText(label,w*.5f,h*.5f-(paint.ascent()+paint.descent())*.5f,paint);
            return;
        }
        float cell=w/bars.length,base=h-2f,room=Math.max(1f,h-5f);
        paint.setShader(null);
        paint.setColor(getContext().getColor(R.color.spectrum_baseline));
        c.drawRect(0,base,w,base+1f,paint);
        paint.setShader(gradient);
        for(int i=0;i<bars.length;i++) {
            float bh=Math.max(1f,bars[i]*room);
            float x=i*cell+cell*.18f;
            c.drawRoundRect(x,base-bh,x+cell*.64f,base,cell*.12f,cell*.12f,paint);
        }
        paint.setShader(null);
        paint.setColor(getContext().getColor(R.color.spectrum_peak));
        for(int i=0;i<bars.length;i++) if(peaks[i]>.06f) {
            float x=i*cell+cell*.18f,y=base-peaks[i]*room;
            c.drawRect(x,y,x+cell*.64f,y+1.3f,paint);
        }
    }
}
