package com.sandhyasofttech.geotagcamera;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.core.location.LocationManagerCompat;
import androidx.fragment.app.Fragment;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public class LocationController {

    private static final String PREFS = "geotag_settings";
    private static final String KEY_PROMPTED = "location_prompted";
    private static final String KEY_REQUESTED = "location_requested";
    private static final long NO_FIX_TIMEOUT_MS = 30_000;
    private static final long MAX_AGE_NANOS = 60_000_000_000L;

    private final Fragment fragment;
    private final ActivityResultLauncher<String[]> permissionLauncher;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable noFix = () -> {
        latest = null;
        show(R.string.gps_unavailable);
    };

    private TextView status;
    private FusedLocationProviderClient client;
    private Location latest;
    private AlertDialog dialog;
    private boolean running;
    private boolean receiverRegistered;

    private final LocationCallback callback = new LocationCallback() {
        @Override
        public void onLocationResult(@NonNull LocationResult result) {
            Location location = result.getLastLocation();
            if (!running || location == null) return;
            latest = location;
            showFound(location);
            handler.removeCallbacks(noFix);
            handler.postDelayed(noFix, NO_FIX_TIMEOUT_MS);
        }
    };

    private final BroadcastReceiver settingsReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (fragment.isResumed()) start();
        }
    };

    /** Create as a field of the fragment so the launcher is registered in time. */
    public LocationController(Fragment fragment) {
        this.fragment = fragment;
        permissionLauncher = fragment.registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(),
                result -> {
                    if (fragment.isResumed()) start();
                });
    }

    public void attach(TextView statusView) {
        status = statusView;
        client = LocationServices.getFusedLocationProviderClient(
                fragment.requireContext());
        status.setOnClickListener(v -> onStatusClicked());
    }

    public void start() {
        if (status == null) return;
        stop();
        running = true;
        registerReceiver();

        if (!hasPermission()) {
            latest = null;
            show(R.string.gps_denied);
            if (!prefs().getBoolean(KEY_PROMPTED, false)) showRationale();
        } else if (!isLocationEnabled()) {
            latest = null;
            show(R.string.gps_disabled);
        } else {
            requestUpdates();
        }
    }

    public void stop() {
        running = false;
        handler.removeCallbacks(noFix);
        if (client != null) client.removeLocationUpdates(callback);
        if (receiverRegistered) {
            fragment.requireContext().unregisterReceiver(settingsReceiver);
            receiverRegistered = false;
        }
    }

    public void detach() {
        if (dialog != null) dialog.dismiss();
        dialog = null;
        status = null;
    }

    /** A recent fix, or null. Never returns an old or made-up position. */
    @Nullable
    public Location getLatest() {
        if (latest == null || !hasPermission() || !isLocationEnabled()) return null;
        long age = SystemClock.elapsedRealtimeNanos() - latest.getElapsedRealtimeNanos();
        return age <= MAX_AGE_NANOS ? new Location(latest) : null;
    }

    @SuppressLint("MissingPermission") // checked in start()
    private void requestUpdates() {
        if (getLatest() != null) showFound(latest);
        else show(R.string.gps_searching);

        LocationRequest request =
                new LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5_000)
                        .setMinUpdateIntervalMillis(2_000)
                        .setMaxUpdateAgeMillis(10_000)
                        .build();

        client.requestLocationUpdates(request, callback, Looper.getMainLooper())
                .addOnFailureListener(e -> {
                    if (running) show(R.string.gps_unavailable);
                });
        handler.postDelayed(noFix, NO_FIX_TIMEOUT_MS);
    }

    private void onStatusClicked() {
        if (!hasPermission()) {
            boolean blocked = prefs().getBoolean(KEY_REQUESTED, false)
                    && !fragment.shouldShowRequestPermissionRationale(
                            Manifest.permission.ACCESS_FINE_LOCATION)
                    && !fragment.shouldShowRequestPermissionRationale(
                            Manifest.permission.ACCESS_COARSE_LOCATION);
            if (blocked) showSettingsDialog();
            else requestPermission();
        } else if (!isLocationEnabled()) {
            fragment.startActivity(
                    new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
        } else if (!isGranted(Manifest.permission.ACCESS_FINE_LOCATION)) {
            requestPermission(); // offer the upgrade to precise location
        }
    }

    private void requestPermission() {
        prefs().edit().putBoolean(KEY_REQUESTED, true).apply();
        permissionLauncher.launch(new String[]{
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION});
    }

    private void showRationale() {
        prefs().edit().putBoolean(KEY_PROMPTED, true).apply();
        showDialog(R.string.location_rationale, R.string.continue_label,
                this::requestPermission);
    }

    private void showSettingsDialog() {
        showDialog(R.string.location_denied_settings, R.string.open_settings, () ->
                fragment.startActivity(new Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package",
                                fragment.requireContext().getPackageName(), null))));
    }

    private void showDialog(@StringRes int message, @StringRes int positive,
                            Runnable action) {
        if (dialog != null) dialog.dismiss();
        dialog = new MaterialAlertDialogBuilder(fragment.requireContext())
                .setTitle(R.string.location_permission_title)
                .setMessage(message)
                .setPositiveButton(positive, (d, which) -> action.run())
                .setNegativeButton(R.string.not_now, null)
                .show();
    }

    private void registerReceiver() {
        ContextCompat.registerReceiver(fragment.requireContext(), settingsReceiver,
                new IntentFilter(LocationManager.MODE_CHANGED_ACTION),
                ContextCompat.RECEIVER_NOT_EXPORTED);
        receiverRegistered = true;
    }

    private void showFound(Location location) {
        if (status == null) return;
        int text = isGranted(Manifest.permission.ACCESS_FINE_LOCATION)
                ? R.string.gps_found
                : R.string.gps_found_approx;
        status.setText(fragment.getString(text, Math.round(location.getAccuracy())));
    }

    private void show(@StringRes int text) {
        if (status != null) status.setText(text);
    }

    private boolean isGranted(String permission) {
        return ContextCompat.checkSelfPermission(fragment.requireContext(), permission)
                == PackageManager.PERMISSION_GRANTED;
    }

    private boolean hasPermission() {
        return isGranted(Manifest.permission.ACCESS_FINE_LOCATION)
                || isGranted(Manifest.permission.ACCESS_COARSE_LOCATION);
    }

    private boolean isLocationEnabled() {
        LocationManager manager = (LocationManager) fragment.requireContext()
                .getSystemService(Context.LOCATION_SERVICE);
        return manager != null && LocationManagerCompat.isLocationEnabled(manager);
    }

    private SharedPreferences prefs() {
        return fragment.requireContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}