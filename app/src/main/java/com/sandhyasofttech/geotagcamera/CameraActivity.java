package com.sandhyasofttech.geotagcamera;

import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

public class CameraActivity extends AppCompatActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_camera);
        findViewById(R.id.btnLight).setOnClickListener(
                v -> ThemeManager.saveTheme(this, ThemeManager.LIGHT));
        findViewById(R.id.btnDark).setOnClickListener(
                v -> ThemeManager.saveTheme(this, ThemeManager.DARK));
        findViewById(R.id.btnSystem).setOnClickListener(
                v -> ThemeManager.saveTheme(this, ThemeManager.SYSTEM));
    }
}