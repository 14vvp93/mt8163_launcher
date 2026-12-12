package com.mt8163.launcher;

import android.app.Activity;
import android.widget.TextView;
import java.util.Locale;

/** Dashboard values, independent of the future CANBUS/MCU/OBD data provider.
 * Call setters on the main thread; null means no valid reading. */
final class TelemetryWidget {
    private final TextView coolant, voltage, range, outside;

    TelemetryWidget(Activity activity) {
        coolant=activity.findViewById(R.id.telemetry_coolant);
        voltage=activity.findViewById(R.id.telemetry_voltage);
        range=activity.findViewById(R.id.telemetry_range);
        outside=activity.findViewById(R.id.telemetry_outside);
        clear();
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
        String description=label+": "+value;
        if(!description.contentEquals(view.getContentDescription()==null?"":view.getContentDescription()))
            view.setContentDescription(description);
    }
}
