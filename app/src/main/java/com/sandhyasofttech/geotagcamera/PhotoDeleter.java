package com.sandhyasofttech.geotagcamera;

import android.Manifest;
import android.app.Activity;
import android.app.RecoverableSecurityException;
import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;

import androidx.activity.result.ActivityResultCaller;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.IntentSenderRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;

/** Deletes photos and handles Android's consent screens. Create it as a field. */
public final class PhotoDeleter {

    public interface Listener {
        void onDeleteFinished(boolean success);
    }

    private final Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ActivityResultLauncher<IntentSenderRequest> consentLauncher;
    private final ActivityResultLauncher<String> writeLauncher;
    private final List<Uri> pending = new ArrayList<>();
    private Context context;

    public PhotoDeleter(@NonNull ActivityResultCaller caller, @NonNull Listener listener) {
        this.listener = listener;
        consentLauncher = caller.registerForActivityResult(
                new ActivityResultContracts.StartIntentSenderForResult(), result -> {
                    if (result.getResultCode() != Activity.RESULT_OK) return;
                    // Android 11+ has already deleted. Android 10 only gave access.
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        listener.onDeleteFinished(true);
                    } else {
                        run();
                    }
                });
        writeLauncher = caller.registerForActivityResult(
                new ActivityResultContracts.RequestPermission(), granted -> {
                    if (granted) run();
                    else listener.onDeleteFinished(false);
                });
    }

    public void delete(@NonNull Context source, @NonNull List<Uri> uris) {
        context = source.getApplicationContext();
        pending.clear();
        pending.addAll(uris);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
                && ContextCompat.checkSelfPermission(context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            writeLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE);
        } else {
            run();
        }
    }

    private void run() {
        if (context == null) return;
        List<Uri> uris = new ArrayList<>(pending);
        ContentResolver resolver = context.getContentResolver();
        new Thread(() -> {
            List<Uri> denied = new ArrayList<>();
            RecoverableSecurityException recoverable = null;
            boolean failed = false;
            for (Uri uri : uris) {
                try {
                    resolver.delete(uri, null, null);
                } catch (SecurityException e) {
                    denied.add(uri);
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                            && e instanceof RecoverableSecurityException) {
                        recoverable = (RecoverableSecurityException) e;
                    }
                } catch (RuntimeException e) {
                    failed = true;
                }
            }
            RecoverableSecurityException consent = recoverable;
            boolean error = failed;
            handler.post(() -> finish(denied, consent, error));
        }).start();
    }

    private void finish(List<Uri> denied, RecoverableSecurityException consent,
                        boolean failed) {
        pending.clear();
        pending.addAll(denied);
        if (!denied.isEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            consentLauncher.launch(new IntentSenderRequest.Builder(MediaStore
                    .createDeleteRequest(context.getContentResolver(), denied)
                    .getIntentSender()).build());
        } else if (consent != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            consentLauncher.launch(new IntentSenderRequest.Builder(
                    consent.getUserAction().getActionIntent().getIntentSender()).build());
        } else {
            listener.onDeleteFinished(!failed && denied.isEmpty());
        }
    }
}