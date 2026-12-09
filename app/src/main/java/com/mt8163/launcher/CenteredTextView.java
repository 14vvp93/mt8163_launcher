package com.mt8163.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.text.TextPaint;
import android.util.AttributeSet;
import android.widget.TextView;

/** Center visible glyphs, including italic overhang, within the dashboard trim. */
public final class CenteredTextView extends TextView {
    private final Rect inkBounds = new Rect();
    private final TextPaint ink = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);

    public CenteredTextView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override protected void onDraw(Canvas canvas) {
        String value = getText().toString();
        if (value.isEmpty()) return;
        ink.set(getPaint());
        ink.setColor(getCurrentTextColor());
        ink.setTextAlign(Paint.Align.LEFT);
        ink.getTextBounds(value, 0, value.length(), inkBounds);
        if (inkBounds.isEmpty()) return;
        float scale = Math.min(1f, Math.min(
                Math.max(1f, getWidth() - 4f) / inkBounds.width(),
                Math.max(1f, getHeight() - 4f) / inkBounds.height()));
        int save = canvas.save();
        canvas.translate(getWidth() * .5f, getHeight() * .5f);
        canvas.scale(scale, scale);
        canvas.drawText(value, -inkBounds.exactCenterX(), -inkBounds.exactCenterY(), ink);
        canvas.restoreToCount(save);
    }
}
