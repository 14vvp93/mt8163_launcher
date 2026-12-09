package com.mt8163.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.ActivityNotFoundException;
import android.content.pm.ResolveInfo;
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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public final class MainActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm", new Locale("uk", "UA"));
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("EEE, dd MMM yyyy", new Locale("uk", "UA"));
    private View speedNeedle, rpmNeedle;
    private CarPreviewView car;
    private TextView clock, date, speed, rpm, odometer;
    private long lastDemoTick;
    private double demoSeconds, demoKm;
    private int previousTenths=-1;
    private double demoSpeed;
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
            demoKm+=(demoSpeed+nextSpeed)*0.5*dt/3600.0;
            demoSpeed=nextSpeed;
            int kmh=(int)Math.round(demoSpeed);
            int rev=750+Math.round(kmh*22.5f);
            updateGauges(kmh, rev);
            int tenths=(int)(demoKm*10);
            if(tenths!=previousTenths) {
                odometer.setText(String.format(Locale.US,"ODO  %06d.%d km",tenths/10,tenths%10));
                previousTenths=tenths;
            }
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
        FrameLayout screen = findViewById(R.id.screen);
        View design = findViewById(R.id.design);
        car=findViewById(R.id.car_demo);
        car.setHomeMode();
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
        odometer = findViewById(R.id.odometer);
        car.setOnClickListener(v -> open(new Intent(this, CarPreviewActivity.class)));
        findViewById(R.id.demo_badge).setOnClickListener(v -> open(new Intent(this, CarPreviewActivity.class)));
        findViewById(R.id.phone).setOnClickListener(v -> open(new Intent(Intent.ACTION_DIAL)));
        findViewById(R.id.bluetooth).setOnClickListener(v -> open(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)));
        findViewById(R.id.navigation).setOnClickListener(v -> open(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q="))));
        findViewById(R.id.music).setOnClickListener(v -> open(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC)));
        findViewById(R.id.apps).setOnClickListener(v -> showApps());
        findViewById(R.id.settings).setOnClickListener(v -> open(new Intent(Settings.ACTION_SETTINGS)));
        immersive();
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
        car.onResume(); car.requestRender();
        immersive();
        displayedMinute = -1;
        lastDemoTick=0;
        handler.removeCallbacks(demoTick);
        demoTick.run();
    }

    @Override protected void onPause() {
        handler.removeCallbacks(demoTick);
        lastDemoTick=0;
        car.onPause();
        super.onPause();
    }

    private void open(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, R.string.app_unavailable, Toast.LENGTH_SHORT).show();
        }
    }

    private void showApps() {
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> apps = new ArrayList<>(getPackageManager().queryIntentActivities(launcher, 0));
        apps.removeIf(app -> getPackageName().equals(app.activityInfo.packageName));
        apps.sort(Comparator.comparing(app -> app.loadLabel(getPackageManager()).toString(), String.CASE_INSENSITIVE_ORDER));
        CharSequence[] names = new CharSequence[apps.size()];
        for (int i = 0; i < apps.size(); i++) names[i] = apps.get(i).loadLabel(getPackageManager());
        new AlertDialog.Builder(this).setTitle(R.string.apps).setItems(names, (dialog, which) -> {
            ResolveInfo app = apps.get(which);
            Intent intent = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            intent.setClassName(app.activityInfo.packageName, app.activityInfo.name);
            open(intent);
        }).setNegativeButton(android.R.string.cancel, null).show();
    }
}
