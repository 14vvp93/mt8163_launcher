package com.mt8163.launcher;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.widget.ImageView;
import android.widget.TextView;
import java.util.Locale;

/** Dashboard values, independent of the future CANBUS/MCU/OBD data provider.
 * Call setters on the main thread; null means no valid reading. */
final class TelemetryWidget {
    private final TextView coolant, voltage, range, outside;

    TelemetryWidget(Activity activity) {
        ImageView panel=activity.findViewById(R.id.telemetry);
        panel.setImageBitmap(cleanPanel(activity));
        coolant=activity.findViewById(R.id.telemetry_coolant);
        voltage=activity.findViewById(R.id.telemetry_voltage);
        range=activity.findViewById(R.id.telemetry_range);
        outside=activity.findViewById(R.id.telemetry_outside);
        clear();
    }

    // Original 1280 x 85 artwork: replace only the text areas.
    // Preserve the symbols, metallic borders and red lighting.
    private static Bitmap cleanPanel(Activity activity) {
        BitmapFactory.Options options=new BitmapFactory.Options();
        options.inScaled=false;
        Bitmap source=BitmapFactory.decodeResource(activity.getResources(),R.drawable.telemetry,options);
        Bitmap result=source.copy(Bitmap.Config.ARGB_8888,true);
        source.recycle();
        if(result.getWidth()==1280&&result.getHeight()==85) {
            erase(result,174,12,293,62);
            erase(result,480,12,581,62);
            erase(result,789,12,894,62);
            erase(result,1095,12,1204,62);
            // Same condensed italic typeface as TileArt's desktop buttons.
            Canvas canvas=new Canvas(result);
            Paint label=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
            label.setTypeface(Typeface.create("sans-serif-condensed",Typeface.ITALIC));
            label.setTextSize(22f);
            label.setColor(0xfff1f1f1);
            canvas.drawText("Температура",178f,59f,label);
            canvas.drawText("Напруга",484f,59f,label);
            canvas.drawText("Запас ходу",793f,59f,label);
            canvas.drawText("На вулиці",1099f,59f,label);
        }
        return result;
    }

    private static void erase(Bitmap image,int left,int top,int right,int bottom) {
        int w=right-left,h=bottom-top;
        int[] patch=new int[w*h];
        for(int y=top;y<bottom;y++) {
            int a=image.getPixel(left-1,y),b=image.getPixel(right,y);
            for(int x=left;x<right;x++) {
                float t=(x-left+1f)/(w+1f);
                patch[(y-top)*w+x-left]=Color.rgb(
                        Math.round(Color.red(a)+(Color.red(b)-Color.red(a))*t),
                        Math.round(Color.green(a)+(Color.green(b)-Color.green(a))*t),
                        Math.round(Color.blue(a)+(Color.blue(b)-Color.blue(a))*t));
            }
        }
        image.setPixels(patch,0,w,left,top,w,h);
    }

    void setCoolantC(Float value) {
        set(coolant,"Температура двигуна",valid(value,-60,180)?Math.round(value)+" °C":"— °C");
    }
    void setVoltageV(Float value) {
        set(voltage,"Напруга",valid(value,0,32)?String.format(Locale.ROOT,"%.1f V",value):"— V");
    }
    void setRangeKm(Integer value) {
        set(range,"Запас ходу",value!=null&&value>=0&&value<=9999?value+" км":"— км");
    }
    void setOutsideC(Float value) {
        set(outside,"Температура на вулиці",valid(value,-80,80)?Math.round(value)+" °C":"— °C");
    }
    void clear() {
        setCoolantC(null); setVoltageV(null); setRangeKm(null); setOutsideC(null);
    }
    private static boolean valid(Float value,float min,float max) {
        return value!=null&&value>=min&&value<=max;
    }
    private static void set(TextView view,String label,String value) {
        if(!value.contentEquals(view.getText())) view.setText(value);
        view.setContentDescription(label+": "+value);
    }
}
