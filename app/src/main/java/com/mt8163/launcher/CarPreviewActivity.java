package com.mt8163.launcher;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.widget.CompoundButton;

public final class CarPreviewActivity extends Activity {
    private CarPreviewView car;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_car_preview);
        car = findViewById(R.id.car_preview);
        panel(R.id.front_left, CarState.Panel.FRONT_LEFT);
        panel(R.id.front_right, CarState.Panel.FRONT_RIGHT);
        panel(R.id.rear_left, CarState.Panel.REAR_LEFT);
        panel(R.id.rear_right, CarState.Panel.REAR_RIGHT);
        panel(R.id.trunk, CarState.Panel.TRUNK);
        lamp(R.id.headlights, "headlights");
        lamp(R.id.parking, "parking");
        lamp(R.id.plate, "plate");
        lamp(R.id.hazards, "hazards");
        lamp(R.id.high_beam, "high_beam");
        lamp(R.id.front_fog, "front_fog");
        lamp(R.id.rear_fog, "rear_fog");
        lamp(R.id.turn_left, "turn_left");
        lamp(R.id.turn_right, "turn_right");
        findViewById(R.id.close_preview).setOnClickListener(v -> finish());
        findViewById(R.id.reset_preview).setOnClickListener(v -> {
            for(int id : new int[]{R.id.front_left,R.id.front_right,R.id.rear_left,
                    R.id.rear_right,R.id.trunk,R.id.headlights,R.id.parking,R.id.plate,R.id.hazards,
                    R.id.high_beam,R.id.front_fog,R.id.rear_fog,R.id.turn_left,R.id.turn_right}) {
                ((CompoundButton)findViewById(id)).setChecked(false);
            }
        });
    }

    private void panel(int id, CarState.Panel panel) {
        ((CompoundButton)findViewById(id)).setOnCheckedChangeListener((v,checked) -> car.setPanel(panel,checked));
    }

    private void lamp(int id, String lamp) {
        ((CompoundButton)findViewById(id)).setOnCheckedChangeListener((v,checked) -> car.setLamp(lamp,checked));
    }

    @Override protected void onResume() {
        super.onResume();
        car.onResume();
        car.requestRender();
        immersive();
    }

    @Override protected void onPause() {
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
