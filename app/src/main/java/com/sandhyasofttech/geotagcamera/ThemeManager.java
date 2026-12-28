package com.sandhyasofttech.geotagcamera;

import android.app.UiModeManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import androidx.appcompat.app.AppCompatDelegate;

public final class ThemeManager {
    public static final int LIGHT = 0;
    public static final int DARK = 1;
    public static final int SYSTEM = 2;

    private static final String PREFS = "geotag_settings";
    private static final String KEY_THEME = "theme_mode";

    private ThemeManager() { }

    public static int getSavedTheme(Context context) {
        return prefs(context).getInt(KEY_THEME, SYSTEM);
    }

    public static void saveTheme(Context context, int theme) {
        prefs(context).edit().putInt(KEY_THEME, theme).apply();
        apply(context, theme);
    }

    public static void applySavedTheme(Context context) {
        apply(context, getSavedTheme(context));
    }

    private static void apply(Context context, int theme) {
        // Android 12+: the OS remembers this, so the system splash matches too.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            UiModeManager manager = context.getSystemService(UiModeManager.class);
            int mode = theme == LIGHT ? UiModeManager.MODE_NIGHT_NO
                    : theme == DARK ? UiModeManager.MODE_NIGHT_YES
                    : UiModeManager.MODE_NIGHT_AUTO; // no override: follow device
            manager.setApplicationNightMode(mode);
        }
        AppCompatDelegate.setDefaultNightMode(
                theme == LIGHT ? AppCompatDelegate.MODE_NIGHT_NO
                        : theme == DARK ? AppCompatDelegate.MODE_NIGHT_YES
                        : AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}