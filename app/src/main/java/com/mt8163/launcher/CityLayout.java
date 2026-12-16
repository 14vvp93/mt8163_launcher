package com.mt8163.launcher;

import android.view.View;

/** Align static artwork and interactive children in one design coordinate space. */
final class CityLayout {
    private CityLayout() {}
    static void attach(View screen, View design) {
        screen.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            float density=screen.getResources().getDisplayMetrics().density;
            float w=1280f*density, h=720f*density;
            float scale=Math.min((r-l)/w,(b-t)/h);
            if(scale<=0f) return;
            design.setPivotX(0f);
            design.setPivotY(0f);
            design.setScaleX(scale);
            design.setScaleY(scale);
            design.setTranslationX(((r-l)-w*scale)/2f);
            design.setTranslationY(((b-t)-h*scale)/2f);
        });
    }
}
