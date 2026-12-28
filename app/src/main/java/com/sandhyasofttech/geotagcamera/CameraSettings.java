package com.sandhyasofttech.geotagcamera;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.camera.core.ImageCapture;

public class CameraSettings {

    public static final String HIGH_QUALITY = "high_quality";
    public static final String GRID = "grid_lines";
    public static final String SAVE_ORIGINAL = "save_original";
    public static final String WATERMARK = "watermark";
    public static final String GPS_TAGGING = "gps_tagging";
    private static final String FLASH = "flash_mode";

    private final SharedPreferences prefs;

    public CameraSettings(Context context) {
        prefs = context.getApplicationContext()
                .getSharedPreferences("geotag_settings", Context.MODE_PRIVATE);
    }

    public boolean get(String key) {
        return prefs.getBoolean(key, !GRID.equals(key));
    }

    public void set(String key, boolean value) {
        prefs.edit().putBoolean(key, value).apply();
    }

    public int getFlashMode() {
        return prefs.getInt(FLASH, ImageCapture.FLASH_MODE_OFF);
    }

    public void setFlashMode(int mode) {
        prefs.edit().putInt(FLASH, mode).apply();
    }
}