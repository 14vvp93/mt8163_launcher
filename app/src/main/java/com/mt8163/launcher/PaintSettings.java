package com.mt8163.launcher;

import android.content.Context;
import android.content.SharedPreferences;

/** Shared live paint override. The shader uses linear RGB; UI uses sRGB. */
final class PaintSettings {
    static final int DEFAULT_RGB=0x404452;
    private static final String KEY="body_rgb_v19";
    private static SharedPreferences prefs;
    private static int rgb=-1;
    private static volatile float[] linear;

    private PaintSettings() {}
    static synchronized void load(Context c) {
        if(prefs!=null) return;
        prefs=c.getApplicationContext().getSharedPreferences("car_appearance",Context.MODE_PRIVATE);
        int saved=prefs.getInt(KEY,-1);
        set(saved>=0 && saved<=0xffffff?saved:-1);
    }
    static synchronized int rgb() { return rgb; }
    static float[] linearColor() { return linear; }
    static synchronized void set(int value) {
        rgb=value;
        linear=value<0?null:new float[]{decode((value>>16)&255),decode((value>>8)&255),decode(value&255),1};
    }
    static synchronized void save() { if(prefs!=null) prefs.edit().putInt(KEY,rgb).apply(); }
    private static float decode(int x) {
        float s=x/255f;
        return s<=.04045f?s/12.92f:(float)Math.pow((s+.055f)/1.055f,2.4);
    }
}
