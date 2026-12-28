//package com.sandhyasofttech.geotagcamera;
//
//import android.Manifest;
//import android.content.ActivityNotFoundException;
//import android.content.Context;
//import android.content.Intent;
//import android.content.pm.PackageManager;
//import android.graphics.Bitmap;
//import android.location.Location;
//import android.net.Uri;
//import android.os.Build;
//import android.os.Bundle;
//import android.os.Handler;
//import android.os.Looper;
//import android.provider.Settings;
//import android.view.Gravity;
//import android.view.OrientationEventListener;
//import android.view.Surface;
//import android.view.View;
//import android.widget.FrameLayout;
//import android.widget.ImageButton;
//import android.widget.ImageView;
//import android.widget.TextView;
//import android.widget.Toast;
//
//import androidx.activity.result.ActivityResultLauncher;
//import androidx.activity.result.contract.ActivityResultContracts;
//import androidx.annotation.NonNull;
//import androidx.annotation.Nullable;
//import androidx.annotation.StringRes;
//import androidx.appcompat.app.AlertDialog;
//import androidx.camera.core.Camera;
//import androidx.camera.core.CameraInfoUnavailableException;
//import androidx.camera.core.CameraSelector;
//import androidx.camera.core.CameraState;
//import androidx.camera.core.ImageCapture;
//import androidx.camera.core.ImageCaptureException;
//import androidx.camera.core.Preview;
//import androidx.camera.lifecycle.ProcessCameraProvider;
//import androidx.camera.view.PreviewView;
//import androidx.core.content.ContextCompat;
//import androidx.fragment.app.Fragment;
//import androidx.lifecycle.LiveData;
//
//import com.google.android.material.dialog.MaterialAlertDialogBuilder;
//import com.google.common.util.concurrent.ListenableFuture;
//
//import java.io.IOException;
//import java.util.concurrent.ExecutionException;
//import java.util.concurrent.ExecutorService;
//import java.util.concurrent.Executors;
//
//public class CameraFragment extends Fragment {
//
//    private static final String KEY_ASKED = "camera_permission_asked";
//    private static final String KEY_LENS = "lens_facing";
//
//    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();
//    private final LocationController locationController = new LocationController(this);
//    private final Handler handler = new Handler(Looper.getMainLooper());
//
//    private PreviewView previewView;
//    private GridOverlayView gridOverlay;
//    private TextView txtCameraMessage;
//    private TextView txtWatermark;
//    private TextView txtGpsStatus;
//    private ImageButton btnFlash;
//    private ImageButton btnSwitchCamera;
//    private ImageButton btnCapture;
//    private ImageView imgThumbnail;
//
//    private CameraSettings settings;
//    private ProcessCameraProvider cameraProvider;
//    private Camera camera;
//    private ImageCapture imageCapture;
//    private LiveData<CameraState> cameraState;
//    private OrientationEventListener orientationListener;
//    private AlertDialog dialog;
//    private Uri latestPhoto;
//
//    private boolean permissionAsked;
//    private boolean capturing;
//    private boolean boundHighQuality;
//    private int lensFacing = CameraSelector.LENS_FACING_BACK;
//    private int flashMode = ImageCapture.FLASH_MODE_OFF;
//    private int targetRotation = Surface.ROTATION_0;
//
//    private final Runnable watermarkTicker = new Runnable() {
//        @Override
//        public void run() {
//            if (txtWatermark == null) return;
//            txtWatermark.setText(WatermarkGenerator.buildText(requireContext(),
//                    System.currentTimeMillis(), currentLocation(), null));
//            handler.postDelayed(this, 1000);
//        }
//    };
//
//    private final ActivityResultLauncher<String> cameraPermissionLauncher =
//            registerForActivityResult(new ActivityResultContracts.RequestPermission(),
//                    granted -> {
//                        // When granted, onResume() starts the camera.
//                        if (!granted && !shouldShowRequestPermissionRationale(
//                                Manifest.permission.CAMERA)) {
//                            showSettingsDialog(R.string.camera_permission_title,
//                                    R.string.camera_denied_settings);
//                        }
//                    });
//
//    private final ActivityResultLauncher<String> storagePermissionLauncher =
//            registerForActivityResult(new ActivityResultContracts.RequestPermission(),
//                    granted -> {
//                        if (granted) {
//                            toast(R.string.storage_allowed);
//                        } else if (!shouldShowRequestPermissionRationale(
//                                Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
//                            showSettingsDialog(R.string.storage_permission_title,
//                                    R.string.storage_denied_settings);
//                        } else {
//                            toast(R.string.storage_needed);
//                        }
//                    });
//
//    public CameraFragment() {
//        super(R.layout.fragment_camera);
//    }
//
//    @Override
//    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
//        super.onViewCreated(view, savedInstanceState);
//        settings = new CameraSettings(requireContext());
//        flashMode = settings.getFlashMode();
//        if (savedInstanceState != null) {
//            permissionAsked = savedInstanceState.getBoolean(KEY_ASKED);
//            lensFacing = savedInstanceState.getInt(KEY_LENS, lensFacing);
//        }
//        setUpPreview(view.findViewById(R.id.previewContainer));
//
//        txtGpsStatus = view.findViewById(R.id.txtGpsStatus);
//        txtWatermark = view.findViewById(R.id.txtWatermark);
//        btnFlash = view.findViewById(R.id.btnFlash);
//        btnSwitchCamera = view.findViewById(R.id.btnSwitchCamera);
//        btnCapture = view.findViewById(R.id.btnCapture);
//        imgThumbnail = view.findViewById(R.id.imgThumbnail);
//        locationController.attach(txtGpsStatus);
//
//        btnFlash.setOnClickListener(v -> cycleFlash());
//        btnSwitchCamera.setOnClickListener(v -> switchCamera());
//        btnCapture.setOnClickListener(v -> onCaptureClicked());
//        imgThumbnail.setOnClickListener(v -> openLatestPhoto());
//        view.findViewById(R.id.btnSettings).setOnClickListener(v -> openSettings());
//        getChildFragmentManager().setFragmentResultListener(SettingsBottomSheet.RESULT,
//                getViewLifecycleOwner(), (key, result) -> applySettings());
//
//        setCaptureEnabled(!capturing);
//        updateFlashButton();
//        applyOverlaySettings();
//
//        // The screen is locked to portrait, so follow the sensor for photo rotation.
//        orientationListener = new OrientationEventListener(requireContext()) {
//            @Override
//            public void onOrientationChanged(int degrees) {
//                if (degrees == ORIENTATION_UNKNOWN) return;
//                if (degrees >= 45 && degrees < 135) {
//                    targetRotation = Surface.ROTATION_270;
//                } else if (degrees >= 135 && degrees < 225) {
//                    targetRotation = Surface.ROTATION_180;
//                } else if (degrees >= 225 && degrees < 315) {
//                    targetRotation = Surface.ROTATION_90;
//                } else {
//                    targetRotation = Surface.ROTATION_0;
//                }
//                if (imageCapture != null) imageCapture.setTargetRotation(targetRotation);
//            }
//        };
//    }
//
//    private void setUpPreview(FrameLayout container) {
//        previewView = new PreviewView(requireContext());
//        previewView.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);
//        container.addView(previewView, new FrameLayout.LayoutParams(
//                FrameLayout.LayoutParams.MATCH_PARENT,
//                FrameLayout.LayoutParams.MATCH_PARENT));
//
//        gridOverlay = new GridOverlayView(requireContext());
//        container.addView(gridOverlay, new FrameLayout.LayoutParams(
//                FrameLayout.LayoutParams.MATCH_PARENT,
//                FrameLayout.LayoutParams.MATCH_PARENT));
//
//        txtCameraMessage = new TextView(requireContext());
//        txtCameraMessage.setGravity(Gravity.CENTER);
//        txtCameraMessage.setTextSize(16);
//        txtCameraMessage.setTextColor(
//                ContextCompat.getColor(requireContext(), R.color.gt_white));
//        int padding = Math.round(32 * getResources().getDisplayMetrics().density);
//        txtCameraMessage.setPadding(padding, padding, padding, padding);
//        txtCameraMessage.setVisibility(View.GONE);
//        container.addView(txtCameraMessage, new FrameLayout.LayoutParams(
//                FrameLayout.LayoutParams.MATCH_PARENT,
//                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
//    }
//
//    @Override
//    public void onResume() {
//        super.onResume();
//        orientationListener.enable();
//        handler.post(watermarkTicker);
//        refreshThumbnail();
//        if (hasPermission(Manifest.permission.CAMERA)) {
//            hideMessage();
//            startCamera();
//            applyLocationSetting();
//        } else {
//            showMessage(R.string.camera_permission_needed);
//            txtCameraMessage.setOnClickListener(v -> requestCameraPermission());
//            if (!permissionAsked) {
//                requestCameraPermission();
//            }
//        }
//    }
//
//    @Override
//    public void onPause() {
//        handler.removeCallbacks(watermarkTicker);
//        orientationListener.disable();
//        locationController.stop();
//        stopCamera();
//        super.onPause();
//    }
//
//    private void openSettings() {
//        if (getChildFragmentManager().isStateSaved() || getChildFragmentManager()
//                .findFragmentByTag(SettingsBottomSheet.TAG) != null) {
//            return;
//        }
//        new SettingsBottomSheet()
//                .show(getChildFragmentManager(), SettingsBottomSheet.TAG);
//    }
//
//    private void applySettings() {
//        flashMode = settings.getFlashMode();
//        applyOverlaySettings();
//        if (camera != null && !capturing
//                && boundHighQuality != settings.get(CameraSettings.HIGH_QUALITY)) {
//            if (!bindCamera()) showMessage(R.string.camera_unavailable);
//        } else {
//            updateFlashButton();
//        }
//        if (isResumed() && hasPermission(Manifest.permission.CAMERA)) {
//            applyLocationSetting();
//        }
//    }
//
//    private void applyOverlaySettings() {
//        gridOverlay.setVisibility(
//                settings.get(CameraSettings.GRID) ? View.VISIBLE : View.GONE);
//        txtWatermark.setVisibility(
//                settings.get(CameraSettings.WATERMARK) ? View.VISIBLE : View.INVISIBLE);
//    }
//
//    private void applyLocationSetting() {
//        boolean tagging = settings.get(CameraSettings.GPS_TAGGING);
//        txtGpsStatus.setEnabled(tagging);
//        if (tagging) {
//            locationController.start();
//        } else {
//            locationController.stop();
//            txtGpsStatus.setText(R.string.gps_tagging_off);
//        }
//    }
//
//    @Nullable
//    private Location currentLocation() {
//        return settings.get(CameraSettings.GPS_TAGGING)
//                ? locationController.getLatest() : null;
//    }
//
//    private boolean hasPermission(String permission) {
//        return ContextCompat.checkSelfPermission(requireContext(), permission)
//                == PackageManager.PERMISSION_GRANTED;
//    }
//
//    private void requestCameraPermission() {
//        permissionAsked = true;
//        if (shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) {
//            showDialog(R.string.camera_permission_title, R.string.camera_rationale,
//                    R.string.continue_label,
//                    () -> cameraPermissionLauncher.launch(Manifest.permission.CAMERA));
//        } else {
//            cameraPermissionLauncher.launch(Manifest.permission.CAMERA);
//        }
//    }
//
//    private void showSettingsDialog(@StringRes int title, @StringRes int message) {
//        showDialog(title, message, R.string.open_settings, () ->
//                startActivity(new Intent(
//                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
//                        Uri.fromParts("package", requireContext().getPackageName(), null))));
//    }
//
//    private void showDialog(@StringRes int title, @StringRes int message,
//                            @StringRes int positive, Runnable action) {
//        if (dialog != null) dialog.dismiss();
//        dialog = new MaterialAlertDialogBuilder(requireContext())
//                .setTitle(title)
//                .setMessage(message)
//                .setPositiveButton(positive, (d, which) -> action.run())
//                .setNegativeButton(R.string.not_now, null)
//                .show();
//    }
//
//    private void startCamera() {
//        ListenableFuture<ProcessCameraProvider> future =
//                ProcessCameraProvider.getInstance(requireContext());
//        future.addListener(() -> {
//            // The user may have left the screen while the camera was loading.
//            if (getView() == null || !isResumed()) return;
//            try {
//                cameraProvider = future.get();
//                if (!bindCamera()) showMessage(R.string.camera_unavailable);
//            } catch (ExecutionException e) {
//                showMessage(R.string.camera_unavailable);
//            } catch (InterruptedException e) {
//                Thread.currentThread().interrupt();
//                showMessage(R.string.camera_unavailable);
//            }
//        }, ContextCompat.getMainExecutor(requireContext()));
//    }
//
//    /** Binds preview and capture for the chosen lens. Returns false on failure. */
//    private boolean bindCamera() {
//        try {
//            boolean hasBack = cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA);
//            boolean hasFront = cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA);
//            if (!hasBack && !hasFront) return false;
//
//            if (lensFacing == CameraSelector.LENS_FACING_BACK && !hasBack) {
//                lensFacing = CameraSelector.LENS_FACING_FRONT;
//            } else if (lensFacing == CameraSelector.LENS_FACING_FRONT && !hasFront) {
//                lensFacing = CameraSelector.LENS_FACING_BACK;
//            }
//            CameraSelector selector = new CameraSelector.Builder()
//                    .requireLensFacing(lensFacing)
//                    .build();
//
//            Preview preview = new Preview.Builder().build();
//            preview.setSurfaceProvider(previewView.getSurfaceProvider());
//            boundHighQuality = settings.get(CameraSettings.HIGH_QUALITY);
//            imageCapture = new ImageCapture.Builder()
//                    .setCaptureMode(boundHighQuality
//                            ? ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
//                            : ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
//                    .setJpegQuality(boundHighQuality ? 100 : 85)
//                    .setTargetRotation(targetRotation)
//                    .build();
//
//            cameraProvider.unbindAll();
//            camera = cameraProvider.bindToLifecycle(
//                    getViewLifecycleOwner(), selector, preview, imageCapture);
//
//            btnSwitchCamera.setEnabled(hasBack && hasFront);
//            btnSwitchCamera.setAlpha(hasBack && hasFront ? 1f : 0.4f);
//            updateFlashButton();
//            observeCameraState();
//            return true;
//        } catch (CameraInfoUnavailableException | IllegalArgumentException
//                 | IllegalStateException e) {
//            camera = null;
//            imageCapture = null;
//            return false;
//        }
//    }
//
//    private void switchCamera() {
//        if (cameraProvider == null || camera == null || capturing) return;
//        int previous = lensFacing;
//        lensFacing = previous == CameraSelector.LENS_FACING_BACK
//                ? CameraSelector.LENS_FACING_FRONT
//                : CameraSelector.LENS_FACING_BACK;
//        if (!bindCamera()) {
//            lensFacing = previous;
//            if (!bindCamera()) showMessage(R.string.camera_unavailable);
//            toast(R.string.switch_failed);
//        }
//    }
//
//    private void onCaptureClicked() {
//        if (capturing || imageCapture == null) return;
//        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
//                && !hasPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
//            storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE);
//            return;
//        }
//        takePhoto();
//    }
//
//    private void takePhoto() {
//        Context appContext = requireContext().getApplicationContext();
//        long requestTime = System.currentTimeMillis();
//        long[] captureTime = {requestTime};
//        Location location = currentLocation(); // fixed for this photo
//        boolean watermark = settings.get(CameraSettings.WATERMARK);
//        boolean keepOriginal = settings.get(CameraSettings.SAVE_ORIGINAL);
//        ImageCapture.OutputFileOptions options;
//        try {
//            options = PhotoStorage.newOutputOptions(appContext, requestTime, location);
//        } catch (IOException e) {
//            toast(R.string.photo_save_failed);
//            return;
//        }
//
//        capturing = true;
//        setCaptureEnabled(false);
//        imageCapture.takePicture(options, ContextCompat.getMainExecutor(appContext),
//                new ImageCapture.OnImageSavedCallback() {
//                    @Override
//                    public void onCaptureStarted() {
//                        captureTime[0] = System.currentTimeMillis();
//                        if (previewView == null) return;
//                        previewView.setAlpha(0.2f);
//                        previewView.animate().alpha(1f).setDuration(200).start();
//                    }
//
//                    @Override
//                    public void onImageSaved(
//                            @NonNull ImageCapture.OutputFileResults results) {
//                        finishCapture();
//                        refreshThumbnail();
//                        Uri original = results.getSavedUri();
//                        if (!watermark) {
//                            showToast(appContext, R.string.photo_saved);
//                            return;
//                        }
//                        if (original == null) {
//                            showToast(appContext, R.string.watermark_failed);
//                            return;
//                        }
//                        WatermarkGenerator.createAsync(appContext, original,
//                                captureTime[0], location, keepOriginal, success -> {
//                                    showToast(appContext, success
//                                            ? R.string.photo_saved
//                                            : R.string.watermark_failed);
//                                    refreshThumbnail();
//                                });
//                    }
//
//                    @Override
//                    public void onError(@NonNull ImageCaptureException exception) {
//                        finishCapture();
//                        showToast(appContext, exception.getImageCaptureError()
//                                == ImageCapture.ERROR_FILE_IO
//                                ? R.string.photo_save_failed
//                                : R.string.photo_capture_failed);
//                    }
//                });
//    }
//
//    private void finishCapture() {
//        capturing = false;
//        if (getView() != null) setCaptureEnabled(true);
//    }
//
//    private void setCaptureEnabled(boolean enabled) {
//        btnCapture.setEnabled(enabled);
//        btnCapture.setAlpha(enabled ? 1f : 0.5f);
//    }
//
//    private void refreshThumbnail() {
//        if (getView() == null) return;
//        Context appContext = requireContext().getApplicationContext();
//        int size = Math.round(52 * getResources().getDisplayMetrics().density);
//        ioExecutor.execute(() -> {
//            Uri uri = PhotoStorage.findLatest(appContext);
//            Bitmap bitmap = null;
//            if (uri != null) {
//                try {
//                    bitmap = PhotoStorage.loadThumbnail(appContext, uri, size);
//                } catch (IOException | SecurityException e) {
//                    bitmap = null; // Keep the empty placeholder.
//                }
//            }
//            Bitmap thumbnail = bitmap;
//            ContextCompat.getMainExecutor(appContext).execute(() -> {
//                if (getView() == null) return;
//                latestPhoto = uri;
//                imgThumbnail.setImageBitmap(thumbnail);
//            });
//        });
//    }
//
//    private void openLatestPhoto() {
//        if (latestPhoto == null) {
//            toast(R.string.empty_title);
//            return;
//        }
//        try {
//            startActivity(new Intent(Intent.ACTION_VIEW)
//                    .setDataAndType(latestPhoto, "image/jpeg")
//                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
//        } catch (ActivityNotFoundException e) {
//            toast(R.string.no_viewer);
//        }
//    }
//
//    private boolean hasFlash() {
//        return camera != null && camera.getCameraInfo().hasFlashUnit();
//    }
//
//    private void cycleFlash() {
//        if (!hasFlash()) {
//            toast(R.string.flash_unavailable);
//            return;
//        }
//        if (flashMode == ImageCapture.FLASH_MODE_OFF) {
//            flashMode = ImageCapture.FLASH_MODE_ON;
//            toast(R.string.flash_on);
//        } else if (flashMode == ImageCapture.FLASH_MODE_ON) {
//            flashMode = ImageCapture.FLASH_MODE_AUTO;
//            toast(R.string.flash_auto);
//        } else {
//            flashMode = ImageCapture.FLASH_MODE_OFF;
//            toast(R.string.flash_off);
//        }
//        settings.setFlashMode(flashMode);
//        updateFlashButton();
//    }
//
//    private void updateFlashButton() {
//        boolean available = hasFlash();
//        int icon = R.drawable.ic_flash_off;
//        int description = R.string.flash_off;
//        if (available && flashMode == ImageCapture.FLASH_MODE_ON) {
//            icon = R.drawable.ic_flash;
//            description = R.string.flash_on;
//        } else if (available && flashMode == ImageCapture.FLASH_MODE_AUTO) {
//            icon = R.drawable.ic_flash_auto;
//            description = R.string.flash_auto;
//        }
//        btnFlash.setImageResource(icon);
//        btnFlash.setContentDescription(getString(description));
//        btnFlash.setAlpha(available ? 1f : 0.4f);
//        if (available && imageCapture != null) imageCapture.setFlashMode(flashMode);
//    }
//
//    private void observeCameraState() {
//        if (cameraState != null) cameraState.removeObservers(getViewLifecycleOwner());
//        cameraState = camera.getCameraInfo().getCameraState();
//        cameraState.observe(getViewLifecycleOwner(), state -> {
//            if (state.getType() == CameraState.Type.OPEN) {
//                hideMessage();
//            } else if (state.getError() != null
//                    && state.getError().getType() == CameraState.ErrorType.CRITICAL) {
//                showMessage(R.string.camera_unavailable);
//            }
//        });
//    }
//
//    private void stopCamera() {
//        if (cameraProvider != null) cameraProvider.unbindAll();
//        camera = null;
//        imageCapture = null;
//    }
//
//    private void showMessage(@StringRes int message) {
//        txtCameraMessage.setOnClickListener(null);
//        txtCameraMessage.setText(message);
//        txtCameraMessage.setVisibility(View.VISIBLE);
//    }
//
//    private void hideMessage() {
//        txtCameraMessage.setVisibility(View.GONE);
//    }
//
//    private void toast(@StringRes int message) {
//        showToast(requireContext(), message);
//    }
//
//    private static void showToast(Context context, @StringRes int message) {
//        Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
//    }
//
//    @Override
//    public void onSaveInstanceState(@NonNull Bundle outState) {
//        super.onSaveInstanceState(outState);
//        outState.putBoolean(KEY_ASKED, permissionAsked);
//        outState.putInt(KEY_LENS, lensFacing);
//    }
//
//    @Override
//    public void onDestroyView() {
//        if (dialog != null) dialog.dismiss();
//        dialog = null;
//        locationController.detach();
//        cameraState = null;
//        orientationListener = null;
//        previewView = null;
//        gridOverlay = null;
//        txtCameraMessage = null;
//        txtWatermark = null;
//        txtGpsStatus = null;
//        btnFlash = null;
//        btnSwitchCamera = null;
//        btnCapture = null;
//        imgThumbnail = null;
//        super.onDestroyView();
//    }
//
//    @Override
//    public void onDestroy() {
//        ioExecutor.shutdown();
//        super.onDestroy();
//    }
//}



package com.sandhyasofttech.geotagcamera;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.location.Location;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;
import android.view.Gravity;
import android.view.OrientationEventListener;
import android.view.Surface;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraInfoUnavailableException;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.CameraState;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.LiveData;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.common.util.concurrent.ListenableFuture;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class CameraFragment extends Fragment {

    private static final String KEY_ASKED = "camera_permission_asked";
    private static final String KEY_LENS = "lens_facing";
    private static final int SHARE_PROMPT_MS = 6000;

    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();
    private final LocationController locationController = new LocationController(this);
    private final Handler handler = new Handler(Looper.getMainLooper());

    private PreviewView previewView;
    private GridOverlayView gridOverlay;
    private TextView txtCameraMessage;
    private TextView txtWatermark;
    private TextView txtGpsStatus;
    private ImageButton btnFlash;
    private ImageButton btnSwitchCamera;
    private ImageButton btnCapture;
    private ImageView imgThumbnail;

    private CameraSettings settings;
    private ProcessCameraProvider cameraProvider;
    private Camera camera;
    private ImageCapture imageCapture;
    private LiveData<CameraState> cameraState;
    private OrientationEventListener orientationListener;
    private AlertDialog dialog;
    private Uri latestPhoto;

    private boolean permissionAsked;
    private boolean capturing;
    private boolean boundHighQuality;
    private int lensFacing = CameraSelector.LENS_FACING_BACK;
    private int flashMode = ImageCapture.FLASH_MODE_OFF;
    private int targetRotation = Surface.ROTATION_0;

    private final Runnable watermarkTicker = new Runnable() {
        @Override
        public void run() {
            if (txtWatermark == null) return;
            txtWatermark.setText(WatermarkGenerator.buildText(requireContext(),
                    System.currentTimeMillis(), currentLocation(), null));
            handler.postDelayed(this, 1000);
        }
    };

    private final ActivityResultLauncher<String> cameraPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(),
                    granted -> {
                        // When granted, onResume() starts the camera.
                        if (!granted && !shouldShowRequestPermissionRationale(
                                Manifest.permission.CAMERA)) {
                            showSettingsDialog(R.string.camera_permission_title,
                                    R.string.camera_denied_settings);
                        }
                    });

    private final ActivityResultLauncher<String> storagePermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(),
                    granted -> {
                        if (granted) {
                            toast(R.string.storage_allowed);
                        } else if (!shouldShowRequestPermissionRationale(
                                Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
                            showSettingsDialog(R.string.storage_permission_title,
                                    R.string.storage_denied_settings);
                        } else {
                            toast(R.string.storage_needed);
                        }
                    });

    public CameraFragment() {
        super(R.layout.fragment_camera);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        settings = new CameraSettings(requireContext());
        flashMode = settings.getFlashMode();
        if (savedInstanceState != null) {
            permissionAsked = savedInstanceState.getBoolean(KEY_ASKED);
            lensFacing = savedInstanceState.getInt(KEY_LENS, lensFacing);
        }
        setUpPreview(view.findViewById(R.id.previewContainer));

        txtGpsStatus = view.findViewById(R.id.txtGpsStatus);
        txtWatermark = view.findViewById(R.id.txtWatermark);
        btnFlash = view.findViewById(R.id.btnFlash);
        btnSwitchCamera = view.findViewById(R.id.btnSwitchCamera);
        btnCapture = view.findViewById(R.id.btnCapture);
        imgThumbnail = view.findViewById(R.id.imgThumbnail);
        locationController.attach(txtGpsStatus);

        btnFlash.setOnClickListener(v -> cycleFlash());
        btnSwitchCamera.setOnClickListener(v -> switchCamera());
        btnCapture.setOnClickListener(v -> onCaptureClicked());
        imgThumbnail.setOnClickListener(v -> openLatestPhoto());
        view.findViewById(R.id.btnSettings).setOnClickListener(v -> openSettings());
        getChildFragmentManager().setFragmentResultListener(SettingsBottomSheet.RESULT,
                getViewLifecycleOwner(), (key, result) -> applySettings());

        setCaptureEnabled(!capturing);
        updateFlashButton();
        applyOverlaySettings();

        // The screen is locked to portrait, so follow the sensor for photo rotation.
        orientationListener = new OrientationEventListener(requireContext()) {
            @Override
            public void onOrientationChanged(int degrees) {
                if (degrees == ORIENTATION_UNKNOWN) return;
                if (degrees >= 45 && degrees < 135) {
                    targetRotation = Surface.ROTATION_270;
                } else if (degrees >= 135 && degrees < 225) {
                    targetRotation = Surface.ROTATION_180;
                } else if (degrees >= 225 && degrees < 315) {
                    targetRotation = Surface.ROTATION_90;
                } else {
                    targetRotation = Surface.ROTATION_0;
                }
                if (imageCapture != null) imageCapture.setTargetRotation(targetRotation);
            }
        };
    }

    private void setUpPreview(FrameLayout container) {
        previewView = new PreviewView(requireContext());
        previewView.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);
        container.addView(previewView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        gridOverlay = new GridOverlayView(requireContext());
        container.addView(gridOverlay, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        txtCameraMessage = new TextView(requireContext());
        txtCameraMessage.setGravity(Gravity.CENTER);
        txtCameraMessage.setTextSize(16);
        txtCameraMessage.setTextColor(
                ContextCompat.getColor(requireContext(), R.color.gt_white));
        int padding = Math.round(32 * getResources().getDisplayMetrics().density);
        txtCameraMessage.setPadding(padding, padding, padding, padding);
        txtCameraMessage.setVisibility(View.GONE);
        container.addView(txtCameraMessage, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
    }

    @Override
    public void onResume() {
        super.onResume();
        orientationListener.enable();
        handler.post(watermarkTicker);
        refreshThumbnail();
        if (hasPermission(Manifest.permission.CAMERA)) {
            hideMessage();
            startCamera();
            applyLocationSetting();
        } else {
            showMessage(R.string.camera_permission_needed);
            txtCameraMessage.setOnClickListener(v -> requestCameraPermission());
            if (!permissionAsked) {
                requestCameraPermission();
            }
        }
    }

    @Override
    public void onPause() {
        handler.removeCallbacks(watermarkTicker);
        orientationListener.disable();
        locationController.stop();
        stopCamera();
        super.onPause();
    }

    private void openSettings() {
        if (getChildFragmentManager().isStateSaved() || getChildFragmentManager()
                .findFragmentByTag(SettingsBottomSheet.TAG) != null) {
            return;
        }
        new SettingsBottomSheet()
                .show(getChildFragmentManager(), SettingsBottomSheet.TAG);
    }

    private void applySettings() {
        flashMode = settings.getFlashMode();
        applyOverlaySettings();
        if (camera != null && !capturing
                && boundHighQuality != settings.get(CameraSettings.HIGH_QUALITY)) {
            if (!bindCamera()) showMessage(R.string.camera_unavailable);
        } else {
            updateFlashButton();
        }
        if (isResumed() && hasPermission(Manifest.permission.CAMERA)) {
            applyLocationSetting();
        }
    }

    private void applyOverlaySettings() {
        gridOverlay.setVisibility(
                settings.get(CameraSettings.GRID) ? View.VISIBLE : View.GONE);
        txtWatermark.setVisibility(
                settings.get(CameraSettings.WATERMARK) ? View.VISIBLE : View.INVISIBLE);
    }

    private void applyLocationSetting() {
        boolean tagging = settings.get(CameraSettings.GPS_TAGGING);
        txtGpsStatus.setEnabled(tagging);
        if (tagging) {
            locationController.start();
        } else {
            locationController.stop();
            txtGpsStatus.setText(R.string.gps_tagging_off);
        }
    }

    @Nullable
    private Location currentLocation() {
        return settings.get(CameraSettings.GPS_TAGGING)
                ? locationController.getLatest() : null;
    }

    private boolean hasPermission(String permission) {
        return ContextCompat.checkSelfPermission(requireContext(), permission)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void requestCameraPermission() {
        permissionAsked = true;
        if (shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) {
            showDialog(R.string.camera_permission_title, R.string.camera_rationale,
                    R.string.continue_label,
                    () -> cameraPermissionLauncher.launch(Manifest.permission.CAMERA));
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA);
        }
    }

    private void showSettingsDialog(@StringRes int title, @StringRes int message) {
        showDialog(title, message, R.string.open_settings, () ->
                startActivity(new Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", requireContext().getPackageName(), null))));
    }

    private void showDialog(@StringRes int title, @StringRes int message,
                            @StringRes int positive, Runnable action) {
        if (dialog != null) dialog.dismiss();
        dialog = new MaterialAlertDialogBuilder(requireContext())
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton(positive, (d, which) -> action.run())
                .setNegativeButton(R.string.not_now, null)
                .show();
    }

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> future =
                ProcessCameraProvider.getInstance(requireContext());
        future.addListener(() -> {
            // The user may have left the screen while the camera was loading.
            if (getView() == null || !isResumed()) return;
            try {
                cameraProvider = future.get();
                if (!bindCamera()) showMessage(R.string.camera_unavailable);
            } catch (ExecutionException e) {
                showMessage(R.string.camera_unavailable);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                showMessage(R.string.camera_unavailable);
            }
        }, ContextCompat.getMainExecutor(requireContext()));
    }

    /** Binds preview and capture for the chosen lens. Returns false on failure. */
    private boolean bindCamera() {
        try {
            boolean hasBack = cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA);
            boolean hasFront = cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA);
            if (!hasBack && !hasFront) return false;

            if (lensFacing == CameraSelector.LENS_FACING_BACK && !hasBack) {
                lensFacing = CameraSelector.LENS_FACING_FRONT;
            } else if (lensFacing == CameraSelector.LENS_FACING_FRONT && !hasFront) {
                lensFacing = CameraSelector.LENS_FACING_BACK;
            }
            CameraSelector selector = new CameraSelector.Builder()
                    .requireLensFacing(lensFacing)
                    .build();

            Preview preview = new Preview.Builder().build();
            preview.setSurfaceProvider(previewView.getSurfaceProvider());
            boundHighQuality = settings.get(CameraSettings.HIGH_QUALITY);
            imageCapture = new ImageCapture.Builder()
                    .setCaptureMode(boundHighQuality
                            ? ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
                            : ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .setJpegQuality(boundHighQuality ? 100 : 85)
                    .setTargetRotation(targetRotation)
                    .build();

            cameraProvider.unbindAll();
            camera = cameraProvider.bindToLifecycle(
                    getViewLifecycleOwner(), selector, preview, imageCapture);

            btnSwitchCamera.setEnabled(hasBack && hasFront);
            btnSwitchCamera.setAlpha(hasBack && hasFront ? 1f : 0.4f);
            updateFlashButton();
            observeCameraState();
            return true;
        } catch (CameraInfoUnavailableException | IllegalArgumentException
                 | IllegalStateException e) {
            camera = null;
            imageCapture = null;
            return false;
        }
    }

    private void switchCamera() {
        if (cameraProvider == null || camera == null || capturing) return;
        int previous = lensFacing;
        lensFacing = previous == CameraSelector.LENS_FACING_BACK
                ? CameraSelector.LENS_FACING_FRONT
                : CameraSelector.LENS_FACING_BACK;
        if (!bindCamera()) {
            lensFacing = previous;
            if (!bindCamera()) showMessage(R.string.camera_unavailable);
            toast(R.string.switch_failed);
        }
    }

    private void onCaptureClicked() {
        if (capturing || imageCapture == null) return;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
                && !hasPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
            storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE);
            return;
        }
        takePhoto();
    }

    private void takePhoto() {
        Context appContext = requireContext().getApplicationContext();
        long requestTime = System.currentTimeMillis();
        long[] captureTime = {requestTime};
        Location location = currentLocation(); // fixed for this photo
        boolean watermark = settings.get(CameraSettings.WATERMARK);
        boolean keepOriginal = settings.get(CameraSettings.SAVE_ORIGINAL);
        ImageCapture.OutputFileOptions options;
        try {
            options = PhotoStorage.newOutputOptions(appContext, requestTime, location);
        } catch (IOException e) {
            toast(R.string.photo_save_failed);
            return;
        }

        capturing = true;
        setCaptureEnabled(false);
        imageCapture.takePicture(options, ContextCompat.getMainExecutor(appContext),
                new ImageCapture.OnImageSavedCallback() {
                    @Override
                    public void onCaptureStarted() {
                        captureTime[0] = System.currentTimeMillis();
                        if (previewView == null) return;
                        previewView.setAlpha(0.2f);
                        previewView.animate().alpha(1f).setDuration(200).start();
                    }

                    @Override
                    public void onImageSaved(
                            @NonNull ImageCapture.OutputFileResults results) {
                        finishCapture();
                        refreshThumbnail();
                        Uri original = results.getSavedUri();
                        if (!watermark) {
                            offerShare(appContext, R.string.photo_saved, original);
                            return;
                        }
                        if (original == null) {
                            showToast(appContext, R.string.watermark_failed);
                            return;
                        }
                        WatermarkGenerator.createAsync(appContext, original,
                                captureTime[0], location, keepOriginal, success -> {
                                    if (success) {
                                        offerWatermarkedShare(appContext, captureTime[0]);
                                    } else {
                                        // The original is kept when the copy fails.
                                        offerShare(appContext,
                                                R.string.watermark_failed, original);
                                    }
                                    refreshThumbnail();
                                });
                    }

                    @Override
                    public void onError(@NonNull ImageCaptureException exception) {
                        finishCapture();
                        showToast(appContext, exception.getImageCaptureError()
                                == ImageCapture.ERROR_FILE_IO
                                ? R.string.photo_save_failed
                                : R.string.photo_capture_failed);
                    }
                });
    }

    /** Finds the copy by the name PhotoStorage gave it, then offers to share it. */
    private void offerWatermarkedShare(Context appContext, long time) {
        if (getView() == null) {
            showToast(appContext, R.string.photo_saved);
            return;
        }
        String name = "GTC_" + new SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US)
                .format(new Date(time)) + "_WM.jpg";
        ioExecutor.execute(() -> {
            Uri collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
            Uri found = null;
            try (Cursor cursor = appContext.getContentResolver().query(collection,
                    new String[]{MediaStore.MediaColumns._ID},
                    MediaStore.MediaColumns.DISPLAY_NAME + " = ?",
                    new String[]{name}, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    found = ContentUris.withAppendedId(collection, cursor.getLong(0));
                }
            } catch (RuntimeException e) {
                found = null; // Saved, but without the share button.
            }
            Uri uri = found;
            ContextCompat.getMainExecutor(appContext).execute(() ->
                    offerShare(appContext, R.string.photo_saved, uri));
        });
    }

    private void offerShare(Context appContext, @StringRes int message,
                            @Nullable Uri uri) {
        // A plain toast if the user has already left the camera screen.
        if (uri == null || getView() == null || !isResumed()) {
            showToast(appContext, message);
            return;
        }
        Snackbar.make(requireView(), message, SHARE_PROMPT_MS)
                .setAnchorView(btnCapture)
                .setAction(R.string.viewer_share, v -> sharePhoto(uri))
                .show();
    }

    private void sharePhoto(Uri uri) {
        if (getContext() == null) return;
        Intent send = new Intent(Intent.ACTION_SEND)
                .setType("image/jpeg")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(ClipData.newRawUri(null, uri));
        try {
            startActivity(Intent.createChooser(send, getString(R.string.viewer_share)));
        } catch (ActivityNotFoundException | SecurityException e) {
            toast(R.string.viewer_share_failed);
        }
    }

    private void finishCapture() {
        capturing = false;
        if (getView() != null) setCaptureEnabled(true);
    }

    private void setCaptureEnabled(boolean enabled) {
        btnCapture.setEnabled(enabled);
        btnCapture.setAlpha(enabled ? 1f : 0.5f);
    }

    private void refreshThumbnail() {
        if (getView() == null) return;
        Context appContext = requireContext().getApplicationContext();
        int size = Math.round(52 * getResources().getDisplayMetrics().density);
        ioExecutor.execute(() -> {
            Uri uri = PhotoStorage.findLatest(appContext);
            Bitmap bitmap = null;
            if (uri != null) {
                try {
                    bitmap = PhotoStorage.loadThumbnail(appContext, uri, size);
                } catch (IOException | SecurityException e) {
                    bitmap = null; // Keep the empty placeholder.
                }
            }
            Bitmap thumbnail = bitmap;
            ContextCompat.getMainExecutor(appContext).execute(() -> {
                if (getView() == null) return;
                latestPhoto = uri;
                imgThumbnail.setImageBitmap(thumbnail);
            });
        });
    }

    private void openLatestPhoto() {
        if (latestPhoto == null) {
            toast(R.string.empty_title);
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(latestPhoto, "image/jpeg")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (ActivityNotFoundException e) {
            toast(R.string.no_viewer);
        }
    }

    private boolean hasFlash() {
        return camera != null && camera.getCameraInfo().hasFlashUnit();
    }

    private void cycleFlash() {
        if (!hasFlash()) {
            toast(R.string.flash_unavailable);
            return;
        }
        if (flashMode == ImageCapture.FLASH_MODE_OFF) {
            flashMode = ImageCapture.FLASH_MODE_ON;
            toast(R.string.flash_on);
        } else if (flashMode == ImageCapture.FLASH_MODE_ON) {
            flashMode = ImageCapture.FLASH_MODE_AUTO;
            toast(R.string.flash_auto);
        } else {
            flashMode = ImageCapture.FLASH_MODE_OFF;
            toast(R.string.flash_off);
        }
        settings.setFlashMode(flashMode);
        updateFlashButton();
    }

    private void updateFlashButton() {
        boolean available = hasFlash();
        int icon = R.drawable.ic_flash_off;
        int description = R.string.flash_off;
        if (available && flashMode == ImageCapture.FLASH_MODE_ON) {
            icon = R.drawable.ic_flash;
            description = R.string.flash_on;
        } else if (available && flashMode == ImageCapture.FLASH_MODE_AUTO) {
            icon = R.drawable.ic_flash_auto;
            description = R.string.flash_auto;
        }
        btnFlash.setImageResource(icon);
        btnFlash.setContentDescription(getString(description));
        btnFlash.setAlpha(available ? 1f : 0.4f);
        if (available && imageCapture != null) imageCapture.setFlashMode(flashMode);
    }

    private void observeCameraState() {
        if (cameraState != null) cameraState.removeObservers(getViewLifecycleOwner());
        cameraState = camera.getCameraInfo().getCameraState();
        cameraState.observe(getViewLifecycleOwner(), state -> {
            if (state.getType() == CameraState.Type.OPEN) {
                hideMessage();
            } else if (state.getError() != null
                    && state.getError().getType() == CameraState.ErrorType.CRITICAL) {
                showMessage(R.string.camera_unavailable);
            }
        });
    }

    private void stopCamera() {
        if (cameraProvider != null) cameraProvider.unbindAll();
        camera = null;
        imageCapture = null;
    }

    private void showMessage(@StringRes int message) {
        txtCameraMessage.setOnClickListener(null);
        txtCameraMessage.setText(message);
        txtCameraMessage.setVisibility(View.VISIBLE);
    }

    private void hideMessage() {
        txtCameraMessage.setVisibility(View.GONE);
    }

    private void toast(@StringRes int message) {
        showToast(requireContext(), message);
    }

    private static void showToast(Context context, @StringRes int message) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(KEY_ASKED, permissionAsked);
        outState.putInt(KEY_LENS, lensFacing);
    }

    @Override
    public void onDestroyView() {
        if (dialog != null) dialog.dismiss();
        dialog = null;
        locationController.detach();
        cameraState = null;
        orientationListener = null;
        previewView = null;
        gridOverlay = null;
        txtCameraMessage = null;
        txtWatermark = null;
        txtGpsStatus = null;
        btnFlash = null;
        btnSwitchCamera = null;
        btnCapture = null;
        imgThumbnail = null;
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        ioExecutor.shutdown();
        super.onDestroy();
    }
}