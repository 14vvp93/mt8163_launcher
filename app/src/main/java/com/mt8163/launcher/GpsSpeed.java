package com.mt8163.launcher;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.GnssStatus;
import android.os.Handler;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

/** GPS-only speed, in km/h. No network or background location. */
final class GpsSpeed implements LocationListener {
    private static final String TAG="GpsSpeed";
    private static final long MAX_AGE_MS=5000L, CHECK_MS=5000L, NO_FIX_MS=120000L;
    private static final long MIN_SAMPLE_MS=3000L, MAX_SAMPLE_MS=12000L;
    private static final float MAX_ACCURACY_M=35f, MAX_SPEED_ACCURACY_MPS=3f;
    private final Context context;
    private final LocationManager manager;
    private boolean active, started, gnssRegistered;
    private int satellites=-1;
    private long satelliteStamp=-1L;
    private final GnssStatus.Callback gnssCallback=new GnssStatus.Callback() {
        @Override public void onSatelliteStatusChanged(GnssStatus status) {
            if(!active||!started||!gnssRegistered) return;
            int used=0;
            for(int i=0;i<status.getSatelliteCount();i++) if(status.usedInFix(i)) used++;
            satellites=used;
            satelliteStamp=SystemClock.elapsedRealtime();
        }
        @Override public void onStopped() { clearSatellites(); }
    };
    private long nextCheck, lastCallback, lastStamp=-1L, fixTime=-1L;
    private long sampleTime=-1L;
    private Location sample;
    private int speed=-1;
    private String state="";

    GpsSpeed(Context context) {
        this.context=context.getApplicationContext();
        manager=(LocationManager)this.context.getSystemService(Context.LOCATION_SERVICE);
    }

    boolean providerEnabled() {
        try {
            return manager!=null&&manager.isProviderEnabled(LocationManager.GPS_PROVIDER);
        } catch(RuntimeException unavailable) { return false; }
    }

    private boolean permitted() {
        return context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED;
    }

    void start() {
        if(active) return;
        active=true;
        check(SystemClock.elapsedRealtime());
    }

    private void check(long now) {
        nextCheck=now+CHECK_MS;
        if(!permitted()) {
            unregister();
            report("Fine location permission missing");
            return;
        }
        if(!providerEnabled()) {
            unregister();
            report("GPS provider unavailable or disabled");
            return;
        }
        if(started&&now-lastCallback<NO_FIX_MS) {
            registerGnss();
            return;
        }
        if(started) {
            Log.w(TAG,"No GPS updates; reconnecting");
            unregister();
        }
        try {
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER,1000L,0f,this,Looper.getMainLooper());
            started=true;
            lastCallback=now;
            registerGnss();
            report("Waiting for GPS fix");
        } catch(RuntimeException unavailable) {
            report("GPS subscription failed: "+unavailable.getClass().getSimpleName());
        }
    }

    private void registerGnss() {
        if(gnssRegistered) return;
        try {
            gnssRegistered=manager.registerGnssStatusCallback(gnssCallback,new Handler(Looper.getMainLooper()));
        } catch(RuntimeException unavailable) {
            Log.w(TAG,"GNSS satellite status unavailable",unavailable);
        }
    }

    private void clearSatellites() {
        satellites=-1;
        satelliteStamp=-1L;
    }

    int satellites(long now) {
        return active&&started&&satelliteStamp>=0&&now>=satelliteStamp
                &&now-satelliteStamp<=MAX_AGE_MS?satellites:-1;
    }

    private void unregister() {
        if(gnssRegistered) {
            try { manager.unregisterGnssStatusCallback(gnssCallback); }
            catch(RuntimeException unavailable) { Log.w(TAG,"GNSS unsubscribe failed",unavailable); }
            gnssRegistered=false;
        }
        if(started) {
            try { manager.removeUpdates(this); }
            catch(RuntimeException unavailable) { Log.w(TAG,"GPS unsubscribe failed",unavailable); }
        }
        started=false;
        clear();
    }

    void stop() {
        active=false;
        unregister();
        state="";
    }

    int kmh(long now) {
        if(active&&now>=nextCheck) check(now);
        return started&&fixTime>=0L&&now>=fixTime&&now-fixTime<=MAX_AGE_MS?speed:-1;
    }

    private void clear() {
        clearSatellites();
        speed=-1;
        fixTime=-1L;
        lastStamp=-1L;
        sample=null;
        sampleTime=-1L;
    }

    private void report(String message) {
        if(!message.equals(state)) {
            state=message;
            Log.i(TAG,message);
        }
    }

    private void publish(float metresPerSecond,long stamp,String source) {
        speed=Math.round(metresPerSecond*3.6f);
        fixTime=stamp;
        report(source);
    }

    private void remember(Location fix,long stamp) {
        sample=new Location(fix);
        sampleTime=stamp;
    }

    @Override public void onLocationChanged(Location fix) {
        if(!active||!started||fix==null||!LocationManager.GPS_PROVIDER.equals(fix.getProvider())) return;
        long now=SystemClock.elapsedRealtime();
        lastCallback=now;
        long stamp=fix.getElapsedRealtimeNanos()/1000000L;
        if(stamp<=0L||stamp>now+1000L) stamp=now;
        stamp=Math.min(stamp,now);
        if(now-stamp>MAX_AGE_MS||stamp<=lastStamp) return;
        lastStamp=stamp;

        boolean accurate=fix.hasAccuracy()&&fix.getAccuracy()>0f&&fix.getAccuracy()<=MAX_ACCURACY_M;
        float nativeSpeed=fix.getSpeed();
        // Older GPS drivers may omit speed accuracy; do not reject those fixes.
        boolean speedAccurate=!fix.hasSpeedAccuracy()||
                (fix.getSpeedAccuracyMetersPerSecond()>=0f&&fix.getSpeedAccuracyMetersPerSecond()<=MAX_SPEED_ACCURACY_MPS);
        if(fix.hasSpeed()&&speedAccurate&&Float.isFinite(nativeSpeed)&&nativeSpeed>=0f) {
            publish(nativeSpeed,stamp,"Native GPS speed");
            if(accurate) remember(fix,stamp);
            else sample=null;
            return;
        }

        if(!accurate) {
            sample=null;
            report("GPS fix without speed or usable accuracy");
            return;
        }
        if(sample==null||stamp-sampleTime>MAX_SAMPLE_MS) {
            remember(fix,stamp);
            report("Collecting GPS positions for speed");
            return;
        }
        long dt=stamp-sampleTime;
        if(dt<MIN_SAMPLE_MS) return;
        float distance=sample.distanceTo(fix);
        float uncertainty=(float)Math.hypot(sample.getAccuracy(),fix.getAccuracy());
        // Displacement below the combined accuracy is indistinguishable from GPS drift.
        if(!Float.isNaN(distance)&&!Float.isInfinite(distance)) {
            float metresPerSecond=distance<=Math.max(3f,uncertainty)?0f:distance*1000f/dt;
            publish(metresPerSecond,stamp,"GPS position-derived speed");
        }
        remember(fix,stamp);
    }

    @Override public void onProviderDisabled(String provider) {
        if(LocationManager.GPS_PROVIDER.equals(provider)) {
            clear();
            nextCheck=0L;
        }
    }

    @Override public void onProviderEnabled(String provider) {
        if(LocationManager.GPS_PROVIDER.equals(provider)) {
            clear();
            nextCheck=0L;
        }
    }

    @Override public void onStatusChanged(String provider,int status,Bundle extras) {
        if(LocationManager.GPS_PROVIDER.equals(provider)&&status!=android.location.LocationProvider.AVAILABLE) clear();
    }
}
