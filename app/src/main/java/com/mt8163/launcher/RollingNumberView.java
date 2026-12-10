package com.mt8163.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.text.TextPaint;
import android.util.AttributeSet;
import android.widget.TextView;

/** Short odometer-style digit roll. No timers or allocations in the drawing loop. */
public final class RollingNumberView extends TextView {
    private static final long DURATION=90L;
    private final TextPaint ink=new TextPaint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
    private int latest=-1,shown=-1,destination=-1;
    private String oldDigits="",newDigits="";
    private long start;
    private boolean rolling;

    public RollingNumberView(Context context,AttributeSet attrs) {
        super(context,attrs);
    }

    void setValue(int value) {
        if(value==latest) return;
        latest=value;
        // Keep the accessible text current even while its digits are rolling.
        setText(Integer.toString(value));
        if(shown<0||!isShown()||!isAttachedToWindow()) {
            finishAnimation();
        } else if(!rolling) {
            begin(SystemClock.uptimeMillis());
        }
    }

    private void begin(long now) {
        if(shown==latest) { rolling=false; invalidate(); return; }
        destination=latest;
        oldDigits=Integer.toString(shown);
        newDigits=Integer.toString(destination);
        start=now;
        rolling=true;
        invalidate();
    }

    void finishAnimation() {
        rolling=false;
        shown=destination=latest;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        if(!rolling) { super.onDraw(canvas); return; }
        long now=SystemClock.uptimeMillis();
        float t=Math.min(1f,(now-start)/(float)DURATION);
        if(t>=1f) {
            shown=destination;
            if(shown==latest) {
                rolling=false;
                super.onDraw(canvas);
                return;
            }
            // Coalesce incoming telemetry: never queue a chain of stale numbers.
            begin(now);
            t=0f;
        }
        if(getLayout()==null) { super.onDraw(canvas); postInvalidateOnAnimation(); return; }
        float p=t*t*(3f-2f*t);
        ink.set(getPaint());
        ink.setColor(getCurrentTextColor());
        ink.setTextAlign(Paint.Align.LEFT);
        int alpha=ink.getAlpha();
        float advance=ink.measureText("0");
        float centre=(getPaddingLeft()+getWidth()-getPaddingRight())*.5f;
        float oldRight=centre+oldDigits.length()*advance*.5f;
        float newRight=centre+newDigits.length()*advance*.5f;
        float right=oldRight+(newRight-oldRight)*p;
        float baseline=getBaseline();
        float travel=Math.min(getHeight()*.62f,getTextSize()*.64f);
        float direction=destination>shown?1f:-1f;
        int count=Math.max(oldDigits.length(),newDigits.length());
        int save=canvas.save();
        canvas.clipRect(getPaddingLeft(),getPaddingTop(),
                getWidth()-getPaddingRight(),getHeight()-getPaddingBottom());
        for(int slot=0;slot<count;slot++) {
            int oi=oldDigits.length()-1-slot,ni=newDigits.length()-1-slot;
            float x=right-(slot+1)*advance;
            if(oi>=0&&ni>=0&&oldDigits.charAt(oi)==newDigits.charAt(ni)) {
                ink.setAlpha(alpha);
                canvas.drawText(newDigits,ni,ni+1,x,baseline,ink);
            } else {
                if(oi>=0&&p<1f) {
                    ink.setAlpha(Math.round(alpha*(1f-p)));
                    canvas.drawText(oldDigits,oi,oi+1,x,baseline-direction*travel*p,ink);
                }
                if(ni>=0&&p>0f) {
                    ink.setAlpha(Math.round(alpha*p));
                    canvas.drawText(newDigits,ni,ni+1,x,baseline+direction*travel*(1f-p),ink);
                }
            }
        }
        canvas.restoreToCount(save);
        // Limit animated redraws to about 30 fps on MT8163. When the value
        // stops changing, TextView returns to its ordinary static drawing.
        postInvalidateDelayed(33L);
    }

    @Override protected void onDetachedFromWindow() {
        finishAnimation();
        super.onDetachedFromWindow();
    }
}
