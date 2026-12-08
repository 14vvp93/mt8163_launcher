package com.mt8163.launcher;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/** Original vector recreation of a Ukrainian type 1 plate (2015 style).
 *  520 x 112 proportions, 70 mm glyphs, CA 5039 IT; no external font or network.
 *  Glyph shapes approximate the lettering diagrams in MVS Order No. 166, annexes 3/4.
 *  Power-of-two texture for GLES2; the existing plate UVs map the whole image. */
final class UaPlateTexture {
    private UaPlateTexture() {}

    static Bitmap create() {
        Bitmap image=Bitmap.createBitmap(1024,256,Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(image);
        c.scale(1024f/520f,256f/112f);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        c.drawColor(Color.rgb(25,26,28));
        p.setColor(Color.rgb(241,242,241));
        c.drawRoundRect(new RectF(1.8f,1.8f,518.2f,110.2f),5,5,p);

        Path clip=new Path();
        clip.addRoundRect(new RectF(2.5f,2.5f,517.5f,109.5f),4,4,Path.Direction.CW);
        c.save(); c.clipPath(clip);
        p.setColor(Color.rgb(19,62,147));
        c.drawRect(0,0,48,112,p);
        p.setColor(Color.rgb(43,139,219));
        c.drawRect(9,20,39,30,p);
        p.setColor(Color.rgb(255,213,0));
        c.drawRect(9,30,39,40,p);
        p.setColor(Color.rgb(248,248,248));
        p.setTypeface(android.graphics.Typeface.create("sans-serif",android.graphics.Typeface.NORMAL));
        p.setTextSize(25);
        p.setTextAlign(Paint.Align.CENTER);
        c.drawText("UA",24,91,p);
        c.restore();

        // Narrow raised rim. Subtle inner highlight instead of a thick holder.
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.2f);
        p.setColor(Color.rgb(41,43,45));
        c.drawRoundRect(new RectF(2,2,518,110),5,5,p);
        p.setStrokeWidth(.65f);
        p.setColor(Color.rgb(197,200,202));
        c.drawRoundRect(new RectF(4,4,516,108),4,4,p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.rgb(16,17,18));

        char[] chars={'C','A','5','0','3','9','I','T'};
        float[] widths={50,52,39,39,39,39,11,52};
        float[] gaps={12,26,12,12,12,26,14};
        float total=0;
        for(float w:widths) total+=w;
        for(float gap:gaps) total+=gap;
        float x=48+(472-total)/2;
        for(int i=0;i<chars.length;i++) {
            c.save(); c.translate(x,21);
            glyph(c,p,chars[i]);
            c.restore();
            x+=widths[i]+(i<gaps.length?gaps[i]:0);
        }
        return image;
    }

    private static void glyph(Canvas c,Paint p,char ch) {
        Path s=new Path();
        // Filled outlines based on the 70 mm road-plate glyph diagrams.
        switch(ch) {
            case 'A':
                s.setFillType(Path.FillType.EVEN_ODD);
                s.moveTo(0,70); s.lineTo(20,0); s.lineTo(31,0);
                s.lineTo(52,70); s.lineTo(40,70); s.lineTo(35.5f,54);
                s.lineTo(16.5f,54); s.lineTo(12,70); s.close();
                s.moveTo(19.5f,43); s.lineTo(26,20); s.lineTo(32.5f,43); s.close();
                break;
            case 'C':
                s.moveTo(50,18); s.lineTo(39,18);
                s.cubicTo(35,12,31,10,25,10);
                s.cubicTo(16,10,10,21,10,35);
                s.cubicTo(10,49,16,60,25,60);
                s.cubicTo(31,60,35,58,39,52);
                s.lineTo(50,52);
                s.cubicTo(46,63,37,70,25,70);
                s.cubicTo(10,70,0,54,0,35);
                s.cubicTo(0,16,10,0,25,0);
                s.cubicTo(37,0,46,7,50,18); s.close();
                break;
            case '0':
                s.setFillType(Path.FillType.EVEN_ODD);
                s.addRoundRect(new RectF(0,0,39,70),19.5f,19.5f,Path.Direction.CW);
                s.addRoundRect(new RectF(10,10,29,60),9.5f,9.5f,Path.Direction.CW);
                break;
            case '5':
                s.moveTo(4,0); s.lineTo(34,0); s.lineTo(34,10);
                s.lineTo(14,10); s.lineTo(14,28);
                s.cubicTo(29,24,39,35,39,49);
                s.cubicTo(39,61,31,70,19,70);
                s.cubicTo(9,70,3,65,0,58); s.lineTo(9,53);
                s.cubicTo(12,59,15,60,19,60);
                s.cubicTo(25,60,29,55,29,48);
                s.cubicTo(29,40,23,36,16,36); s.lineTo(4,36); s.close();
                break;
            case '3':
                s.moveTo(3,0); s.lineTo(38,0); s.lineTo(38,9);
                s.lineTo(25,28);
                s.cubicTo(34,30,39,37,39,49);
                s.cubicTo(39,61,30,70,19,70);
                s.cubicTo(10,70,3,65,0,58); s.lineTo(9,53);
                s.cubicTo(12,58,15,60,19,60);
                s.cubicTo(25,60,29,55,29,48);
                s.cubicTo(29,41,25,37,18,37);
                s.lineTo(13,37); s.lineTo(13,28); s.lineTo(26,10);
                s.lineTo(3,10); s.close();
                break;
            case '9':
                s.setFillType(Path.FillType.EVEN_ODD);
                s.moveTo(13,70);
                s.cubicTo(28,54,39,36,39,21);
                s.cubicTo(39,8,31,0,19.5f,0);
                s.cubicTo(8,0,0,9,0,21);
                s.cubicTo(0,33,8,42,19,42);
                s.cubicTo(21,42,23,42,25,41);
                s.cubicTo(20,50,12,61,0,70); s.close();
                s.addOval(new RectF(10,10,29,32),Path.Direction.CW);
                break;
            case 'I':
                s.addRect(0,0,11,70,Path.Direction.CW); break;
            case 'T':
                s.addRect(0,0,52,10,Path.Direction.CW);
                s.addRect(20.5f,10,31.5f,70,Path.Direction.CW); break;
            default: throw new IllegalArgumentException("Plate glyph "+ch);
        }
        c.drawPath(s,p);
    }
}
