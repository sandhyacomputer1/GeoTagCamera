package com.sandhyasofttech.geotagcamera;
import android.app.Application;

public class GeoTagApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        ThemeManager.applySavedTheme(this);
    }
}