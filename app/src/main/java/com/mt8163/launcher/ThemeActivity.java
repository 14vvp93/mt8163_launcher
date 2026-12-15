package com.mt8163.launcher;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.Configuration;

/** City theme: independent design and light/dark/system appearance preferences. */
public abstract class ThemeActivity extends Activity {
    static final int AUTO=0, LIGHT=1, DARK=2;
    private static final String PREFS="launcher_appearance";
    private static final String MODE="theme_mode";
    private static final String DESIGN="theme_design";
    private boolean appliedLight, recreating, listening;
    private final BroadcastReceiver configurationChanged=new BroadcastReceiver() {
        @Override public void onReceive(Context context,Intent intent) { refreshAppearance(); }
    };

    private static SharedPreferences preferences(Context context) {
        Context app=context.getApplicationContext();
        return (app==null?context:app).getSharedPreferences(PREFS,MODE_PRIVATE);
    }

    static int mode(Context context) {
        SharedPreferences prefs=preferences(context);
        int value=prefs.getInt(MODE,prefs.getBoolean("light_theme",false)?LIGHT:DARK);
        return value==AUTO||value==LIGHT||value==DARK?value:DARK;
    }

    static boolean isLight(Context context) {
        int value=mode(context);
        if(value!=AUTO) return value==LIGHT;
        Context app=context.getApplicationContext();
        int night=(app==null?context:app).getResources().getConfiguration().uiMode
                &Configuration.UI_MODE_NIGHT_MASK;
        return night==Configuration.UI_MODE_NIGHT_NO;
    }

    final void selectCityTheme() {
        preferences(this).edit().putString(DESIGN,"misto").apply();
    }

    final void selectMode(int value) {
        if(value!=AUTO&&value!=LIGHT&&value!=DARK) return;
        if(mode(this)==value) return;
        preferences(this).edit().putInt(MODE,value).apply();
        refreshAppearance();
    }

    private void refreshAppearance() {
        if(!recreating&&!isFinishing()&&appliedLight!=isLight(this)) {
            recreating=true;
            recreate();
        }
    }

    @Override protected void attachBaseContext(Context base) {
        appliedLight=isLight(base);
        super.attachBaseContext(base);
        Configuration config=new Configuration();
        config.uiMode=(base.getResources().getConfiguration().uiMode&~Configuration.UI_MODE_NIGHT_MASK)
                |(appliedLight?Configuration.UI_MODE_NIGHT_NO:Configuration.UI_MODE_NIGHT_YES);
        applyOverrideConfiguration(config);
    }

    @Override protected void onStart() {
        super.onStart();
        registerReceiver(configurationChanged,new IntentFilter(Intent.ACTION_CONFIGURATION_CHANGED));
        listening=true;
    }

    @Override protected void onResume() {
        super.onResume();
        refreshAppearance();
    }

    @Override protected void onStop() {
        if(listening) {
            unregisterReceiver(configurationChanged);
            listening=false;
        }
        super.onStop();
    }
}
