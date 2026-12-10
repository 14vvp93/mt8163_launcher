package com.mt8163.launcher;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Looper;

/** GPS-only speed, in km/h. No network, history, or background location. */
final class GpsSpeed implements LocationListener {
    private static final long MAX_AGE_MS=5000L;
    private final Context context;
    private final LocationManager manager;
    private boolean started;
    private long fixTime=-1L;
    private int speed=-1;

    GpsSpeed(Context context) {
        this.context=context.getApplicationContext();
        manager=(LocationManager)this.context.getSystemService(Context.LOCATION_SERVICE);
    }

    boolean providerEnabled() {
        try {
            return manager!=null&&manager.isProviderEnabled(LocationManager.GPS_PROVIDER);
        } catch(RuntimeException unavailable) { return false; }
    }

    void start() {
        if(started||manager==null||
                context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED) return;
        clear();
        try {
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER,1000L,0f,this,Looper.getMainLooper());
            started=true;
        } catch(SecurityException|IllegalArgumentException unavailable) { clear(); }
    }

    void stop() {
        if(started) {
            try { manager.removeUpdates(this); }
            catch(SecurityException ignored) {}
        }
        started=false;
        clear();
    }

    int kmh(long now) {
        return started&&fixTime>=0L&&now>=fixTime&&now-fixTime<=MAX_AGE_MS?speed:-1;
    }

    private void clear() { speed=-1; fixTime=-1L; }

    @Override public void onLocationChanged(Location fix) {
        if(!started||!LocationManager.GPS_PROVIDER.equals(fix.getProvider())) return;
        if(!fix.hasSpeed()||Float.isNaN(fix.getSpeed())||Float.isInfinite(fix.getSpeed())||fix.getSpeed()<0f) {
            clear(); return;
        }
        long stamp=fix.getElapsedRealtimeNanos()/1000000L;
        if(stamp<=0L||stamp<fixTime) return;
        speed=Math.round(fix.getSpeed()*3.6f);
        fixTime=stamp;
    }

    @Override public void onProviderDisabled(String provider) { clear(); }
    @Override public void onProviderEnabled(String provider) { clear(); }
    @Override public void onStatusChanged(String provider,int status,Bundle extras) {
        if(status!=android.location.LocationProvider.AVAILABLE) clear();
    }
}
