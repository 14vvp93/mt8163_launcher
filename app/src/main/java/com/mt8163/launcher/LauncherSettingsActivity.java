package com.mt8163.launcher;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.RadioGroup;
import android.widget.Toast;

public final class LauncherSettingsActivity extends ThemeActivity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_launcher_settings);
        CityLayout.attach(findViewById(R.id.city_screen),findViewById(R.id.city_design));
        findViewById(R.id.settings_home).setOnClickListener(v -> {
            Intent home=new Intent(this,MainActivity.class);
            home.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(home);
            finish();
        });
        findViewById(R.id.theme_city).setOnClickListener(v -> selectCityTheme());
        RadioGroup themes=findViewById(R.id.theme_options);
        int value=mode(this);
        themes.check(value==AUTO?R.id.theme_auto:value==LIGHT?R.id.theme_light:R.id.theme_dark);
        themes.setOnCheckedChangeListener((group,id) -> {
            if(id==R.id.theme_auto) selectMode(AUTO);
            else if(id==R.id.theme_light) selectMode(LIGHT);
            else if(id==R.id.theme_dark) selectMode(DARK);
        });
        findViewById(R.id.settings_back).setOnClickListener(v -> finish());
        findViewById(R.id.system_settings).setOnClickListener(v -> {
            try { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
            catch(ActivityNotFoundException | SecurityException e) {
                Toast.makeText(this,R.string.app_unavailable,Toast.LENGTH_SHORT).show();
            }
        });
        immersive();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if(focused) immersive();
    }

    private void immersive() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
            |View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            |View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }
}
