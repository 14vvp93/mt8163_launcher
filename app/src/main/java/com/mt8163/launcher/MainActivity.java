package com.mt8163.launcher;

import android.app.Activity;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.content.ActivityNotFoundException;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.View;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.animation.LinearInterpolator;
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
    private View mediaPanel,design,mediaSeek;
    private ValueAnimator centreAnimation;
    private boolean targetMediaMode;
    private boolean centreGesture,centreSwiping,centreBlocked;
    private float centreDownX,centreDownY;
    private long centreDownTime;
    private int touchSlop;
    private final int[] touchLocation=new int[2];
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
        design = findViewById(R.id.design);
        touchSlop=ViewConfiguration.get(this).getScaledTouchSlop();
        car=findViewById(R.id.car_demo);
        car.setHomeMode();
        mediaPanel=findViewById(R.id.media_panel);
        mediaSeek=findViewById(R.id.media_seek);
        centreSwitch=findViewById(R.id.centre_switch);
        media=new MediaWidget(this,mediaPanel);
        mediaMode=getPreferences(MODE_PRIVATE).getBoolean("media_mode",false);
        centreSwitch.setOnClickListener(v -> switchCentre(mediaMode?1:-1));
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

    // Route horizontal gestures only in the central widget viewport.
    // A seek-bar gesture and a deliberately unlocked car drag belong to the child.
    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        switch(event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                centreGesture=insideCentre(event);
                centreSwiping=false;
                centreBlocked=centreGesture&&centreAnimation!=null;
                if(centreBlocked) return true;
                if(centreGesture&&mediaMode&&insideSeek(event)) centreGesture=false;
                centreDownX=event.getRawX();
                centreDownY=event.getRawY();
                centreDownTime=event.getEventTime();
                return super.dispatchTouchEvent(event)||centreGesture;
            case MotionEvent.ACTION_MOVE:
                if(centreBlocked) return true;
                if(centreGesture) {
                    if(!centreSwiping&&!mediaMode&&car.canRotateHome(event.getEventTime())) {
                        centreGesture=false;
                        break;
                    }
                    float dx=event.getRawX()-centreDownX,dy=event.getRawY()-centreDownY;
                    if(!centreSwiping&&Math.abs(dx)>touchSlop&&Math.abs(dx)>Math.abs(dy)*1.2f) {
                        cancelChildTouch(event);
                        centreSwiping=true;
                    }
                    if(centreSwiping) return true;
                }
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                if(centreGesture||centreBlocked) {
                    if(!centreSwiping&&!centreBlocked) cancelChildTouch(event);
                    centreGesture=false; centreSwiping=false; centreBlocked=true;
                    return true;
                }
                break;
            case MotionEvent.ACTION_UP:
                if(centreBlocked||centreSwiping) {
                    if(centreSwiping) {
                        float dx=event.getRawX()-centreDownX,dy=event.getRawY()-centreDownY;
                        float density=getResources().getDisplayMetrics().density;
                        float unit=design.getScaleX()*density;
                        long duration=Math.max(1,event.getEventTime()-centreDownTime);
                        boolean enough=Math.abs(dx)>=70*unit||
                                (Math.abs(dx)>=30*unit&&Math.abs(dx)/duration>.45f*density);
                        if(enough&&Math.abs(dx)>Math.abs(dy)*1.2f) switchCentre(dx<0?-1:1);
                    }
                    centreGesture=false; centreSwiping=false; centreBlocked=false;
                    return true;
                }
                boolean wasCentre=centreGesture;
                centreGesture=false;
                return super.dispatchTouchEvent(event)||wasCentre;
            case MotionEvent.ACTION_CANCEL:
                boolean consumed=centreBlocked||centreSwiping;
                centreGesture=false; centreSwiping=false; centreBlocked=false;
                if(consumed) return true;
                break;
        }
        return super.dispatchTouchEvent(event)||centreGesture;
    }

    private boolean insideCentre(MotionEvent event) {
        if(design==null||design.getScaleX()<=0f||design.getWidth()==0) return false;
        design.getLocationOnScreen(touchLocation);
        float unit=getResources().getDisplayMetrics().density*design.getScaleX();
        float x=(event.getRawX()-touchLocation[0])/unit;
        float y=(event.getRawY()-touchLocation[1])/unit;
        return x>=350f&&x<=930f&&y>=146f&&y<=414f;
    }

    private boolean insideSeek(MotionEvent event) {
        mediaSeek.getLocationOnScreen(touchLocation);
        float scale=design.getScaleX();
        float x=event.getRawX()-touchLocation[0],y=event.getRawY()-touchLocation[1];
        return x>=0&&x<=mediaSeek.getWidth()*scale&&y>=0&&y<=mediaSeek.getHeight()*scale;
    }

    private void cancelChildTouch(MotionEvent event) {
        MotionEvent cancel=MotionEvent.obtain(event);
        cancel.setAction(MotionEvent.ACTION_CANCEL);
        super.dispatchTouchEvent(cancel);
        cancel.recycle();
    }

    private void switchCentre(final int direction) {
        if(!resumed||centreAnimation!=null) return;
        targetMediaMode=!mediaMode;
        final View outgoing=mediaMode?mediaPanel:car;
        final View incoming=mediaMode?car:mediaPanel;
        getPreferences(MODE_PRIVATE).edit().putBoolean("media_mode",targetMediaMode).apply();
        centreAnimation=ValueAnimator.ofFloat(0f,1f);
        centreAnimation.setDuration(320);
        centreAnimation.setInterpolator(new LinearInterpolator());
        centreAnimation.addUpdateListener(animation -> {
            float t=(float)animation.getAnimatedValue();
            if(t<.5f) {
                pose(outgoing,direction,ease(t*2f));
            } else {
                float remaining=1f-ease(t*2f-1f);
                if(mediaMode!=targetMediaMode) {
                    pose(incoming,-direction,1f);
                    mediaMode=targetMediaMode;
                    updateCentre();
                    resetPose(outgoing);
                }
                pose(incoming,-direction,remaining);
            }
        });
        centreAnimation.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                centreAnimation=null;
                finishCentreTransition();
            }
        });
        centreAnimation.start();
    }

    private static float ease(float value) { return value*value*(3f-2f*value); }

    private void pose(View widget,int direction,float amount) {
        // SurfaceView on Android 9 follows translation/scale but not reliable alpha.
        // Shrink its surface enough that even the shifted bounds stay within the centre.
        boolean gl=widget==car;
        float unit=gl?car.getWidth()/580f:getResources().getDisplayMetrics().density;
        widget.setTranslationX(direction*24f*unit*amount);
        float scale=1f-(gl?.10f:.06f)*amount;
        widget.setScaleX(scale);
        widget.setScaleY(scale);
        if(!gl) widget.setAlpha(1f-amount);
    }

    private void resetPose(View widget) {
        widget.setTranslationX(0f);
        widget.setScaleX(1f);
        widget.setScaleY(1f);
        if(widget!=car) widget.setAlpha(1f);
    }

    private void finishCentreTransition() {
        resetPose(car); resetPose(mediaPanel);
        if(mediaMode!=targetMediaMode) {
            mediaMode=targetMediaMode;
            updateCentre();
        }
    }

    private void cancelCentreTransition() {
        if(centreAnimation==null) return;
        centreAnimation.removeAllListeners();
        centreAnimation.cancel();
        centreAnimation=null;
        finishCentreTransition();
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
        cancelCentreTransition();
        centreGesture=false; centreSwiping=false; centreBlocked=false;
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
