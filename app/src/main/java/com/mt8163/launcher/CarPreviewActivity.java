package com.mt8163.launcher;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.Switch;
import android.graphics.Color;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.Locale;

public final class CarPreviewActivity extends Activity {
    private CarPreviewView car;
    private boolean syncing, syncingPaint;
    private SeekBar hue,saturation,value;
    private TextView paintSample;
    private final float[] hsv=new float[3];

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_car_preview);
        car = findViewById(R.id.car_preview);
        setupPaint();
        panel(R.id.front_left, CarState.Panel.FRONT_LEFT);
        panel(R.id.front_right, CarState.Panel.FRONT_RIGHT);
        panel(R.id.rear_left, CarState.Panel.REAR_LEFT);
        panel(R.id.rear_right, CarState.Panel.REAR_RIGHT);
        panel(R.id.trunk, CarState.Panel.TRUNK);
        lamp(R.id.headlights, "headlights");
        lamp(R.id.parking, "parking");
        lamp(R.id.brake_light, "brake");
        lamp(R.id.hazards, "hazards");
        lamp(R.id.high_beam, "high_beam");
        lamp(R.id.reverse_light, "reverse");
        SeekBar speedBar=findViewById(R.id.demo_speed);
        speedBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar,int progress,boolean fromUser) {
                ((TextView)findViewById(R.id.demo_speed_label)).setText("Обертання коліс: "+progress+" км/год");
                if(fromUser) car.setWheelSpeedKph(progress);
            }
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {}
        });
        findViewById(R.id.demo_speed_zero).setOnClickListener(v -> { car.setWheelSpeedKph(0); speedBar.setProgress(0); });
        lamp(R.id.front_fog, "front_fog");
        lamp(R.id.rear_fog, "rear_fog");
        lamp(R.id.turn_left, "turn_left");
        lamp(R.id.turn_right, "turn_right");
        findViewById(R.id.close_preview).setOnClickListener(v -> finish());
        findViewById(R.id.reset_preview).setOnClickListener(v -> {
            for(int id : new int[]{R.id.front_left,R.id.front_right,R.id.rear_left,
                    R.id.rear_right,R.id.trunk,R.id.headlights,R.id.parking,R.id.hazards,
                    R.id.high_beam,R.id.front_fog,R.id.rear_fog,R.id.turn_left,R.id.turn_right,R.id.reverse_light,R.id.brake_light}) {
                ((CompoundButton)findViewById(id)).setChecked(false);
            }
        });
    }

    private void setupPaint() {
        hue=findViewById(R.id.paint_hue);
        saturation=findViewById(R.id.paint_saturation);
        value=findViewById(R.id.paint_value);
        paintSample=findViewById(R.id.paint_sample);
        SeekBar.OnSeekBarChangeListener listener=new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar,int progress,boolean fromUser) {
                if(!fromUser || syncingPaint) return;
                hsv[0]=hue.getProgress();
                hsv[1]=saturation.getProgress()/100f;
                hsv[2]=value.getProgress()/100f;
                PaintSettings.set(Color.HSVToColor(hsv)&0xffffff);
                showPaint();
                car.requestRender();
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) { PaintSettings.save(); }
        };
        for(SeekBar bar:new SeekBar[]{hue,saturation,value}) bar.setOnSeekBarChangeListener(listener);
        findViewById(R.id.paint_black).setOnClickListener(v -> selectPaint(getColor(R.color.paint_black)&0xffffff));
        findViewById(R.id.paint_silver).setOnClickListener(v -> selectPaint(getColor(R.color.paint_silver)&0xffffff));
        findViewById(R.id.paint_white).setOnClickListener(v -> selectPaint(getColor(R.color.paint_white)&0xffffff));
        findViewById(R.id.paint_blue).setOnClickListener(v -> selectPaint(getColor(R.color.paint_blue)&0xffffff));
        findViewById(R.id.paint_red).setOnClickListener(v -> selectPaint(getColor(R.color.paint_red)&0xffffff));
        findViewById(R.id.paint_green).setOnClickListener(v -> selectPaint(getColor(R.color.paint_green)&0xffffff));
        findViewById(R.id.paint_reset).setOnClickListener(v -> selectPaint(-1));
        showPaint();
    }

    private void selectPaint(int rgb) {
        PaintSettings.set(rgb); PaintSettings.save();
        showPaint(); car.requestRender();
    }

    private void showPaint() {
        int custom=PaintSettings.rgb(), rgb=custom<0?PaintSettings.DEFAULT_RGB:custom;
        syncingPaint=true;
        Color.colorToHSV(0xff000000|rgb,hsv);
        hue.setProgress(Math.round(hsv[0])%360);
        saturation.setProgress(Math.round(hsv[1]*100));
        value.setProgress(Math.round(hsv[2]*100));
        syncingPaint=false;
        paintSample.setBackgroundColor(0xff000000|rgb);
        paintSample.setText((custom<0?"Базовий · ":"")+String.format(Locale.US,"#%06X",rgb));
        paintSample.setTextColor(hsv[2]>.65f&&hsv[1]<.5f?Color.BLACK:Color.WHITE);
    }

    private void panel(int id, CarState.Panel panel) {
        Switch control=findViewById(id);
        control.setSwitchTypeface(LauncherTypography.ITALIC);
        control.setOnCheckedChangeListener((v,checked) -> { if(!syncing) car.setPanel(panel,checked); });
    }

    private void lamp(int id, String lamp) {
        Switch control=findViewById(id);
        control.setSwitchTypeface(LauncherTypography.ITALIC);
        control.setOnCheckedChangeListener((v,checked) -> { if(!syncing) car.setLamp(lamp,checked); });
    }

    private void checked(int id,boolean on) { ((CompoundButton)findViewById(id)).setChecked(on); }

    private void syncControls() {
        CarState s=CarPreviewView.sharedState();
        syncing=true;
        try {
            checked(R.id.front_left,s.isOpen(CarState.Panel.FRONT_LEFT));
            checked(R.id.front_right,s.isOpen(CarState.Panel.FRONT_RIGHT));
            checked(R.id.rear_left,s.isOpen(CarState.Panel.REAR_LEFT));
            checked(R.id.rear_right,s.isOpen(CarState.Panel.REAR_RIGHT));
            checked(R.id.trunk,s.isOpen(CarState.Panel.TRUNK));
            checked(R.id.headlights,s.areHeadlightsOn());
            checked(R.id.parking,s.areParkingLightsOn());
            checked(R.id.brake_light,s.isBrakeOn());
            checked(R.id.high_beam,s.isHighBeamOn());
            checked(R.id.reverse_light,s.isReverseOn());
            ((SeekBar)findViewById(R.id.demo_speed)).setProgress(s.getWheelSpeedKph());
            ((TextView)findViewById(R.id.demo_speed_label)).setText("Обертання коліс: "+s.getWheelSpeedKph()+" км/год");
            checked(R.id.front_fog,s.isFrontFogOn());
            checked(R.id.rear_fog,s.isRearFogOn());
            checked(R.id.turn_left,s.isTurnLeftOn());
            checked(R.id.turn_right,s.isTurnRightOn());
            checked(R.id.hazards,s.areHazardsOn());
        } finally { syncing=false; }
    }

    @Override protected void onResume() {
        super.onResume();
        syncControls();
        showPaint();
        car.onResume();
        car.requestRender();
        immersive();
    }

    @Override protected void onPause() {
        PaintSettings.save();
        car.onPause();
        super.onPause();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if(focused) immersive();
    }

    private void immersive() {
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }
}
