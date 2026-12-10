package com.mt8163.launcher;

import android.app.Activity;
import android.content.Intent;
import android.content.ActivityNotFoundException;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public final class MainActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm", new Locale("uk", "UA"));
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("EEE, dd MMM yyyy", new Locale("uk", "UA"));
    private View speedNeedle, rpmNeedle;
    private View highBeamIndicator,leftTurnIndicator,rightTurnIndicator;
    private final CarState lampState=CarPreviewView.sharedState();
    private int indicatorMask=-1;
    private CarPreviewView car;
    private MediaWidget media;
    private TelemetryWidget telemetry;
    private View mediaPanel;
    private TextView centreSwitch;
    private boolean mediaMode, resumed, glRunning;
    private TextView clock, date, speed, rpm;
    private long lastDemoTick;
    private double demoSeconds;
    private long telemetrySecond=-1;
    private long displayedMinute = -1;
    private int previousSpeed = -1, previousRpm = -1;

    private final Runnable demoTick = new Runnable() {
        @Override public void run() {
            // Instrument-only demo; never updates CarState wheel speed.
            long tick=SystemClock.elapsedRealtime();
            double dt=lastDemoTick==0?0:Math.max(0,tick-lastDemoTick)/1000.0;
            lastDemoTick=tick;
            demoSeconds+=dt;
            double nextSpeed=60.0*(1.0-Math.cos(2.0*Math.PI*demoSeconds/32.0));
            int kmh=(int)Math.round(nextSpeed);
            int rev=750+Math.round(kmh*22.5f);
            updateGauges(kmh, rev);
            updateDemoTelemetry();
            updateLightIndicators(tick);
            long now = System.currentTimeMillis();
            long minute = now / 60000;
            if (minute != displayedMinute) {
                Date current = new Date(now);
                clock.setText(timeFormat.format(current));
                date.setText(dateFormat.format(current));
                displayedMinute = minute;
            }
            handler.postDelayed(this, 50);
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        TileArt.installDesktop(this);
        telemetry=new TelemetryWidget(this);
        FrameLayout screen = findViewById(R.id.screen);
        View design = findViewById(R.id.design);
        car=findViewById(R.id.car_demo);
        car.setHomeMode();
        mediaPanel=findViewById(R.id.media_panel);
        centreSwitch=findViewById(R.id.centre_switch);
        media=new MediaWidget(this,mediaPanel);
        mediaMode=getPreferences(MODE_PRIVATE).getBoolean("media_mode",false);
        centreSwitch.setOnClickListener(v -> {
            mediaMode=!mediaMode;
            getPreferences(MODE_PRIVATE).edit().putBoolean("media_mode",mediaMode).apply();
            updateCentre();
        });
        if(mediaMode) { car.onPause(); car.setVisibility(View.GONE); }
        updateCentre();
        ((android.widget.ImageView)findViewById(R.id.dashboard)).setImageBitmap(DashboardStage.create(getResources()));
        screen.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            float density = getResources().getDisplayMetrics().density;
            float scale = Math.min((r - l) / (1280f * density), (b - t) / (720f * density));
            design.setPivotX(0);
            design.setPivotY(0);
            design.setScaleX(scale);
            design.setScaleY(scale);
            design.setTranslationX(((r - l) - 1280f * density * scale) / 2f);
            design.setTranslationY(((b - t) - 720f * density * scale) / 2f);
            // SurfaceView stays outside the scaled design so its physical surface matches its viewport.
            float unit=density*scale;
            FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)car.getLayoutParams();
            p.width=Math.max(1,Math.round(580*unit)); p.height=Math.max(1,Math.round(268*unit));
            p.leftMargin=Math.round(design.getTranslationX()+350*unit);
            p.topMargin=Math.round(design.getTranslationY()+146*unit);
            car.setLayoutParams(p);
        });
        speedNeedle = findViewById(R.id.speed_needle);
        rpmNeedle = findViewById(R.id.rpm_needle);
        float density = getResources().getDisplayMetrics().density;
        for (View needle : new View[]{speedNeedle, rpmNeedle}) {
            needle.setPivotX(12 * density);
            needle.setPivotY(142 * density);
        }
        clock = findViewById(R.id.clock);
        date = findViewById(R.id.date);
        speed = findViewById(R.id.speed);
        rpm = findViewById(R.id.rpm);
        highBeamIndicator=findViewById(R.id.indicator_high_beam);
        leftTurnIndicator=findViewById(R.id.indicator_turn_left);
        rightTurnIndicator=findViewById(R.id.indicator_turn_right);
        updateLightIndicators(SystemClock.elapsedRealtime());
        car.setOnClickListener(v -> open(new Intent(this, CarPreviewActivity.class)));
        findViewById(R.id.demo_badge).setOnClickListener(v -> open(new Intent(this, CarPreviewActivity.class)));
        findViewById(R.id.phone).setOnClickListener(v -> open(new Intent(Intent.ACTION_DIAL)));
        findViewById(R.id.bluetooth).setOnClickListener(v -> open(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)));
        findViewById(R.id.navigation).setOnClickListener(v -> open(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q="))));
        findViewById(R.id.music).setOnClickListener(v -> open(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC)));
        findViewById(R.id.apps).setOnClickListener(v -> open(new Intent(this, AppsActivity.class)));
        findViewById(R.id.settings).setOnClickListener(v -> open(new Intent(Settings.ACTION_SETTINGS)));
        immersive();
        // Warm once in the worker after the home layout has been created.
        AppMenuCache.get(this).warm();
    }

    private void updateCentre() {
        centreSwitch.setText(mediaMode?"‹ Авто":"Медіа ›");
        if(mediaMode) {
            if(glRunning) { car.onPause(); glRunning=false; }
            car.setVisibility(View.GONE);
            mediaPanel.setVisibility(View.VISIBLE);
            if(resumed) media.start();
        } else {
            media.stop();
            mediaPanel.setVisibility(View.GONE);
            car.setVisibility(View.VISIBLE);
            if(resumed&&!glRunning) {
                car.onResume(); glRunning=true; car.requestRender();
            }
        }
    }

    // Synthetic DEMO readings only. Keep the future real-data setters separate.
    // Use elapsed visible demo time and the existing tick, with no extra timer.
    private void updateDemoTelemetry() {
        long second=(long)demoSeconds;
        if(second==telemetrySecond) return;
        long previous=telemetrySecond;
        telemetrySecond=second;
        if(previous<0||second/5!=previous/5)
            telemetry.setCoolantC(87f+4f*demoWave(second/5*5,80));
        if(previous<0||second/2!=previous/2)
            telemetry.setVoltageV(13.9f+.3f*demoWave(second/2*2,18));
        if(previous<0||second/10!=previous/10)
            telemetry.setRangeKm(Math.round(420f-10f*demoWave(second/10*10,120)));
        if(previous<0||second/15!=previous/15)
            telemetry.setOutsideC(17f+2f*demoWave(second/15*15,180));
    }

    private static float demoWave(long seconds,int period) {
        return (float)Math.sin(2.0*Math.PI*(seconds%period)/period);
    }

    // Same monotonic clock and blink phase as the shared Mazda lamps.
    // No independent demo sequence: the existing lighting controls remain authoritative.
    private void updateLightIndicators(long now) {
        int mask;
        synchronized(lampState) {
            mask=(lampState.isHighBeamOn()?1:0)
                    |(lampState.isLeftTurnLit(now)?2:0)
                    |(lampState.isRightTurnLit(now)?4:0);
        }
        if(mask==indicatorMask) return;
        indicatorMask=mask;
        highBeamIndicator.setVisibility((mask&1)!=0?View.VISIBLE:View.INVISIBLE);
        leftTurnIndicator.setVisibility((mask&2)!=0?View.VISIBLE:View.INVISIBLE);
        rightTurnIndicator.setVisibility((mask&4)!=0?View.VISIBLE:View.INVISIBLE);
    }

    private void updateGauges(int kmh, int rev) {
        if (kmh != previousSpeed) {
            speed.setText(Integer.toString(kmh));
            // 100 km/h is upright on the reference dial.
            speedNeedle.setRotation(kmh <= 100 ? -120f + kmh * 1.2f : (kmh - 100) * 1.05f);
            previousSpeed = kmh;
        }
        if (rev != previousRpm) {
            rpm.setText(Integer.toString(rev));
            rpmNeedle.setRotation(-120f + rev * 0.03f);
            previousRpm = rev;
        }
    }

    private void immersive() {
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) immersive();
    }

    @Override protected void onResume() {
        super.onResume();
        resumed=true;
        updateCentre();
        immersive();
        displayedMinute = -1;
        lastDemoTick=0;
        handler.removeCallbacks(demoTick);
        demoTick.run();
    }

    @Override protected void onPause() {
        handler.removeCallbacks(demoTick);
        lastDemoTick=0;
        resumed=false;
        media.stop();
        if(glRunning) { car.onPause(); glRunning=false; }
        super.onPause();
    }

    private void open(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, R.string.app_unavailable, Toast.LENGTH_SHORT).show();
        }
    }

}
