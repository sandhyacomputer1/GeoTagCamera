package com.sandhyasofttech.geotagcamera;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.animation.AnimationUtils;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.splashscreen.SplashScreen;

public class SplashActivity extends AppCompatActivity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable openMain = () -> {
        startActivity(new Intent(this, MainActivity.class));
        finish();
    };
    private long startTime;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        SplashScreen.installSplashScreen(this); // must be before super.onCreate
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);
        startTime = SystemClock.elapsedRealtime();

        findViewById(R.id.imgLogo).startAnimation(
                AnimationUtils.loadAnimation(this, R.anim.splash_logo_enter));
        findViewById(R.id.textGroup).startAnimation(
                AnimationUtils.loadAnimation(this, R.anim.splash_text_enter));
    }

    @Override
    protected void onStart() {
        super.onStart();
        long minimum = getResources().getInteger(R.integer.splash_min_duration_ms);
        long elapsed = SystemClock.elapsedRealtime() - startTime;
        handler.postDelayed(openMain, Math.max(0, minimum - elapsed));
    }

    @Override
    protected void onStop() {
        handler.removeCallbacks(openMain); // never navigate from the background
        super.onStop();
    }
}