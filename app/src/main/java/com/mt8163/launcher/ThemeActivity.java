package com.mt8163.launcher;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;

/** One launcher-wide preference; Android selects the matching static resources. */
public abstract class ThemeActivity extends Activity {
    private static final String PREFS="launcher_appearance";
    private static final String LIGHT="light_theme";
    private boolean appliedLight;

    private static SharedPreferences preferences(Context context) {
        Context app=context.getApplicationContext();
        return (app==null?context:app).getSharedPreferences(PREFS,MODE_PRIVATE);
    }

    static boolean isLight(Context context) {
        return preferences(context).getBoolean(LIGHT,false);
    }

    final void selectTheme(boolean light) {
        if(isLight(this)==light) return;
        preferences(this).edit().putBoolean(LIGHT,light).apply();
        recreate();
    }

    @Override protected void attachBaseContext(Context base) {
        appliedLight=isLight(base);
        super.attachBaseContext(base);
        Configuration config=new Configuration();
        config.uiMode=(base.getResources().getConfiguration().uiMode&~Configuration.UI_MODE_NIGHT_MASK)
                |(appliedLight?Configuration.UI_MODE_NIGHT_NO:Configuration.UI_MODE_NIGHT_YES);
        applyOverrideConfiguration(config);
    }

    @Override protected void onResume() {
        super.onResume();
        if(appliedLight!=isLight(this)) recreate();
    }
}
