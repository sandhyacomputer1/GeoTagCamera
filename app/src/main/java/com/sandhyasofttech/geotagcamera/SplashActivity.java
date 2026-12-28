package com.sandhyasofttech.geotagcamera;

import android.animation.Animator;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.OvershootInterpolator;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.splashscreen.SplashScreen;

import java.util.ArrayList;
import java.util.List;

public class SplashActivity extends AppCompatActivity {
    private static final long ANIMATION_MS = 2400;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<Animator> loops = new ArrayList<>();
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

        animateLogo(findViewById(R.id.imgLogo), findViewById(R.id.logoShadow));
        animateRing(findViewById(R.id.ringOne), 700);
        animateRing(findViewById(R.id.ringTwo), 1500);
        slideUp(findViewById(R.id.textGroup), 450);
        slideUp(findViewById(R.id.footerGroup), 750);
    }

    /** 3D flip-in, then a gentle turn and float. */
    private void animateLogo(View logo, View shadow) {
        float density = getResources().getDisplayMetrics().density;
        logo.setCameraDistance(8000 * density);
        logo.setRotationY(-180f);
        logo.setScaleX(0.3f);
        logo.setScaleY(0.3f);
        logo.setAlpha(0f);
        logo.animate()
                .rotationY(0f).scaleX(1f).scaleY(1f).alpha(1f)
                .setDuration(1100)
                .setInterpolator(new OvershootInterpolator(1.1f))
                .withEndAction(() -> {
                    loop(logo, 1400, PropertyValuesHolder.ofFloat(View.ROTATION_Y, 0f, 18f, 0f, -18f, 0f),
                            PropertyValuesHolder.ofFloat(View.TRANSLATION_Y,
                                    0f, -10 * density, 0f, -10 * density, 0f));
                    loop(shadow, 1400, PropertyValuesHolder.ofFloat(View.SCALE_X,
                                    1f, 0.75f, 1f, 0.75f, 1f),
                            PropertyValuesHolder.ofFloat(View.ALPHA, 1f, 0.6f, 1f, 0.6f, 1f));
                })
                .start();
    }

    private void loop(View view, long halfDuration, PropertyValuesHolder... values) {
        ObjectAnimator animator = ObjectAnimator.ofPropertyValuesHolder(view, values);
        animator.setDuration(halfDuration * 2);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.setInterpolator(new LinearInterpolator());
        animator.start();
        loops.add(animator);
    }

    /** Location ripple on a tilted ground plane under the logo. */
    private void animateRing(View ring, long delay) {
        ring.setRotationX(72f);
        ObjectAnimator animator = ObjectAnimator.ofPropertyValuesHolder(ring,
                PropertyValuesHolder.ofFloat(View.SCALE_X, 0.3f, 1.4f),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.3f, 1.4f),
                PropertyValuesHolder.ofFloat(View.ALPHA, 0.9f, 0f));
        animator.setStartDelay(delay);
        animator.setDuration(1600);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.setInterpolator(new AccelerateDecelerateInterpolator());
        animator.start();
        loops.add(animator);
    }

    private void slideUp(View view, long delay) {
        view.setAlpha(0f);
        view.setTranslationY(32 * getResources().getDisplayMetrics().density);
        view.animate().alpha(1f).translationY(0f)
                .setStartDelay(delay)
                .setDuration(600)
                .setInterpolator(new DecelerateInterpolator())
                .start();
    }

    @Override
    protected void onStart() {
        super.onStart();
        long minimum = Math.max(ANIMATION_MS,
                getResources().getInteger(R.integer.splash_min_duration_ms));
        long elapsed = SystemClock.elapsedRealtime() - startTime;
        handler.postDelayed(openMain, Math.max(0, minimum - elapsed));
    }

    @Override
    protected void onStop() {
        handler.removeCallbacks(openMain); // never navigate from the background
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        for (Animator animator : loops) animator.cancel();
        loops.clear();
        super.onDestroy();
    }
}