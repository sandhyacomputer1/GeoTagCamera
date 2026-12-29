package com.sandhyasofttech.geotagcamera;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.OrientationEventListener;
import android.view.Surface;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.IntentSenderRequest;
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
import androidx.core.location.LocationManagerCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.LiveData;

import com.google.android.gms.common.api.ResolvableApiException;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.LocationSettingsRequest;
import com.google.android.gms.location.Priority;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.common.util.concurrent.ListenableFuture;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class CameraFragment extends Fragment {

    private static final String KEY_ASKED = "camera_permission_asked";
    private static final String KEY_LENS = "lens_facing";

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
    private AlertDialog locationDialog;
    private PhotoRepository previewRepository;
    private boolean locationPrompted;

    private boolean permissionAsked;
    private boolean capturing;
    private boolean boundHighQuality;
    private int lensFacing = CameraSelector.LENS_FACING_FRONT; // selfie first
    private int flashMode = ImageCapture.FLASH_MODE_OFF;
    private int targetRotation = Surface.ROTATION_0;

    private final Runnable watermarkTicker = new Runnable() {
        @Override
        public void run() {
            if (txtWatermark == null) return;
            CharSequence text = WatermarkGenerator.buildText(requireContext(),
                    System.currentTimeMillis(), currentLocation(), null);
            // Setting the same card again would redraw the screen for nothing
            if (txtWatermark.getTag() != text) {
                txtWatermark.setTag(text);
                txtWatermark.setText(text);
            }
            updateLocationPrompt();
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

    // The GPS status updates by itself, so the result is not needed.
    private final ActivityResultLauncher<IntentSenderRequest> locationSettingsLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.StartIntentSenderForResult(), result -> { });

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
        setUpDoubleTap(view.findViewById(R.id.previewContainer));
        previewRepository = new PhotoRepository(requireContext());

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

        getChildFragmentManager().setFragmentResultListener(
                CapturePreviewDialog.RESULT_RETAKE, getViewLifecycleOwner(),
                (key, result) -> refreshThumbnail());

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

    @SuppressLint("ClickableViewAccessibility") // the switch button does the same
    private void setUpDoubleTap(View container) {
        GestureDetector detector = new GestureDetector(requireContext(),
                new GestureDetector.SimpleOnGestureListener() {
                    @Override
                    public boolean onDown(@NonNull MotionEvent e) {
                        return true;
                    }

                    @Override
                    public boolean onDoubleTap(@NonNull MotionEvent e) {
                        switchCamera();
                        return true;
                    }
                });
        container.setOnTouchListener((v, event) -> detector.onTouchEvent(event));
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!isHidden()) startSession();
    }

    @Override
    public void onPause() {
        stopSession();
        super.onPause();
    }

    /** Runs the camera only while the Camera tab is visible. */
    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (hidden) {
            stopSession();
        } else {
            locationPrompted = false; // ask again about location
            if (isResumed()) startSession();
        }
    }

    private void startSession() {
        if (getView() == null) return;
        orientationListener.enable();
        handler.removeCallbacks(watermarkTicker);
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

    private void stopSession() {
        handler.removeCallbacks(watermarkTicker);
        if (orientationListener != null) orientationListener.disable();
        locationController.stop();
        stopCamera();
    }

    /** Shows one popup when location is off, and nothing when it is on. */
    private void updateLocationPrompt() {
        if (!isResumed() || !settings.get(CameraSettings.GPS_TAGGING)
                || !hasPermission(Manifest.permission.CAMERA)
                || (!hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                && !hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION))) {
            return;
        }
        LocationManager manager = (LocationManager) requireContext()
                .getSystemService(Context.LOCATION_SERVICE);
        if (manager == null || LocationManagerCompat.isLocationEnabled(manager)) {
            locationPrompted = false;
            if (locationDialog != null) locationDialog.dismiss();
            locationDialog = null;
        } else if (!locationPrompted) {
            locationPrompted = true;
            askToTurnOnLocation();
        }
    }

    private void askToTurnOnLocation() {
        LocationRequest request =
                new LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5_000).build();
        LocationServices.getSettingsClient(requireContext())
                .checkLocationSettings(new LocationSettingsRequest.Builder()
                        .addLocationRequest(request)
                        .setAlwaysShow(true)
                        .build())
                .addOnFailureListener(e -> {
                    if (getView() == null || !isResumed() || isHidden()) return;
                    if (e instanceof ResolvableApiException) {
                        // Google's popup turns location on without leaving the app.
                        locationSettingsLauncher.launch(new IntentSenderRequest.Builder(
                                ((ResolvableApiException) e).getResolution()
                                        .getIntentSender()).build());
                    } else {
                        showLocationDialog();
                    }
                });
    }

    private void showLocationDialog() {
        locationDialog = new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.location_off_title)
                .setMessage(R.string.location_off_message)
                .setPositiveButton(R.string.open_settings, (d, which) -> startActivity(
                        new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)))
                .setNegativeButton(R.string.not_now, null)
                .show();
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
            if (getView() == null || !isResumed() || isHidden()) return;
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
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .setJpegQuality(boundHighQuality ? 95 : 85)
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
                        refreshThumbnail();
                        // With a watermark, stay busy until the preview is ready.
                        if (!watermark || results.getSavedUri() == null) finishCapture();
                        Uri original = results.getSavedUri();
                        if (!watermark) {
                            showPreview(original, null);
                            return;
                        }
                        if (original == null) {
                            showToast(appContext, R.string.watermark_failed);
                            return;
                        }
                        WatermarkGenerator.createAsync(appContext, original,
                                captureTime[0], location, keepOriginal, success -> {
                                    if (success) {
                                        offerWatermarkedPreview(appContext, captureTime[0],
                                                keepOriginal ? original : null);
                                    } else {
                                        // The original is kept when the copy fails.
                                        finishCapture();
                                        showToast(appContext, R.string.watermark_failed);
                                        showPreview(original, null);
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

    /** Finds the copy by the name PhotoStorage gave it, then shows its preview. */
    private void offerWatermarkedPreview(Context appContext, long time,
                                         @Nullable Uri original) {
        if (getView() == null) {
            finishCapture();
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
                found = null; // Saved, but without the preview.
            }
            Uri uri = found;
            ContextCompat.getMainExecutor(appContext).execute(() -> {
                finishCapture();
                if (uri == null || !isResumed() || isHidden()) {
                    showToast(appContext, R.string.photo_saved);
                } else {
                    showPreview(uri, original);
                }
            });
        });
    }

    /** Opens the large view, unless the user has already left the camera screen. */
    private void showPreview(@Nullable Uri shown, @Nullable Uri original) {
        if (shown == null || getView() == null || !isResumed() || isHidden()) return;
        if (getChildFragmentManager().isStateSaved() || getChildFragmentManager()
                .findFragmentByTag(CapturePreviewDialog.TAG) != null) {
            return;
        }
        CapturePreviewDialog.create(shown, original)
                .show(getChildFragmentManager(), CapturePreviewDialog.TAG);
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

    /** Opens the last photo inside the app, with Share and Delete. */
    private void openLatestPhoto() {
        Uri latest = latestPhoto;
        if (latest == null) {
            toast(R.string.empty_title);
            return;
        }
        boolean[] opened = {false};
        // The repository finds the original that belongs to a watermarked copy.
        previewRepository.load(new PhotoRepository.Callback() {
            @Override
            public void onLoaded(@NonNull List<PhotoModel> photos) {
                if (opened[0]) return;
                opened[0] = true;
                for (PhotoModel photo : photos) {
                    if (latest.equals(photo.getDisplayUri())) {
                        showLatest(latest,
                                photo.hasBothVersions() ? photo.getOriginalUri() : null);
                        return;
                    }
                }
                showLatest(latest, null);
            }

            @Override
            public void onError(@NonNull PhotoRepository.Error error) {
                if (getView() != null) toast(R.string.viewer_missing);
            }
        });
    }

    private void showLatest(Uri shown, @Nullable Uri original) {
        if (getView() == null || !isResumed() || isHidden()
                || getChildFragmentManager().isStateSaved() || getChildFragmentManager()
                .findFragmentByTag(CapturePreviewDialog.TAG) != null) {
            return;
        }
        CapturePreviewDialog.createForDelete(shown, original)
                .show(getChildFragmentManager(), CapturePreviewDialog.TAG);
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
        if (locationDialog != null) locationDialog.dismiss();
        locationDialog = null;
        previewRepository.close();
        previewRepository = null;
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