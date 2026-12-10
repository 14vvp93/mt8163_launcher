package com.mt8163.launcher;

import android.graphics.Typeface;

/** Shared typefaces for Canvas-rendered launcher labels and switch text. */
final class LauncherTypography {
    private static final String FAMILY="sans-serif-condensed";
    static final Typeface ITALIC=Typeface.create(FAMILY,Typeface.ITALIC);
    static final Typeface BOLD_ITALIC=Typeface.create(FAMILY,Typeface.BOLD_ITALIC);
    private LauncherTypography() {}
}
