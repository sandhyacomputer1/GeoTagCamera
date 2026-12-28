package com.sandhyasofttech.geotagcamera;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.bumptech.glide.Glide;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class PhotoViewerActivity extends AppCompatActivity {

    public static final String EXTRA_PHOTO_ID = "photo_id";
    private static final String KEY_ORIGINAL = "show_original";

    private final PhotoDeleter deleter = new PhotoDeleter(this, success -> {
        toast(success ? R.string.viewer_deleted : R.string.viewer_delete_failed);
        if (success) finish();
    });

    private PhotoRepository repository;
    private PhotoModel photo;
    private boolean showOriginal;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_photo_viewer);
        showOriginal = savedInstanceState != null
                && savedInstanceState.getBoolean(KEY_ORIGINAL);

        boolean night = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(
                getWindow(), getWindow().getDecorView());
        bars.setAppearanceLightStatusBars(!night);
        bars.setAppearanceLightNavigationBars(!night);

        repository = new PhotoRepository(this);
        ((MaterialToolbar) findViewById(R.id.toolbarViewer))
                .setNavigationOnClickListener(v -> finish());
        findViewById(R.id.btnShare).setOnClickListener(v -> share());
        findViewById(R.id.btnDelete).setOnClickListener(v -> confirmDelete());
        findViewById(R.id.btnVersion).setOnClickListener(v -> {
            showOriginal = !showOriginal;
            show();
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        long id = getIntent().getLongExtra(EXTRA_PHOTO_ID, -1);
        repository.load(new PhotoRepository.Callback() {
            @Override
            public void onLoaded(@NonNull List<PhotoModel> photos) {
                for (PhotoModel item : photos) {
                    if (item.getId() == id) {
                        photo = item;
                        show();
                        return;
                    }
                }
                toast(R.string.viewer_missing);
                finish();
            }

            @Override
            public void onError(@NonNull PhotoRepository.Error error) {
                toast(R.string.viewer_missing);
                finish();
            }
        });
    }

    private Uri currentUri() {
        return showOriginal && photo.getOriginalUri() != null
                ? photo.getOriginalUri() : photo.getDisplayUri();
    }

    private void show() {
        if (photo == null) return;
        Glide.with(this).load(currentUri()).error(R.drawable.ic_photo)
                .into((ImageView) findViewById(R.id.imgViewer));

        ((TextView) findViewById(R.id.txtDate)).setText(DateFormat
                .getDateTimeInstance(DateFormat.FULL, DateFormat.SHORT)
                .format(new Date(photo.getCapturedAtMillis())));
        ((TextView) findViewById(R.id.txtCoordinates)).setText(photo.hasLocation()
                ? String.format(Locale.US, "%.6f, %.6f",
                photo.getLatitude(), photo.getLongitude())
                : getString(R.string.viewer_no_gps));
        ((TextView) findViewById(R.id.txtAddress)).setText(photo.getAddress() != null
                ? photo.getAddress() : getString(R.string.viewer_no_address));

        MaterialButton version = findViewById(R.id.btnVersion);
        version.setVisibility(photo.hasBothVersions() ? View.VISIBLE : View.GONE);
        version.setText(showOriginal
                ? R.string.viewer_show_watermarked : R.string.viewer_show_original);
    }

    private void share() {
        if (photo == null) return;
        Uri uri = currentUri();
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

    private void confirmDelete() {
        if (photo == null) return;
        List<Uri> uris = new ArrayList<>();
        if (photo.getOriginalUri() != null) uris.add(photo.getOriginalUri());
        if (photo.getWatermarkedUri() != null) uris.add(photo.getWatermarkedUri());
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.viewer_delete_title)
                .setMessage(photo.hasBothVersions()
                        ? R.string.viewer_delete_both : R.string.viewer_delete_message)
                .setPositiveButton(R.string.viewer_delete,
                        (dialog, which) -> deleter.delete(this, uris))
                .setNegativeButton(R.string.viewer_cancel, null)
                .show();
    }

    private void toast(int message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(KEY_ORIGINAL, showOriginal);
    }

    @Override
    protected void onDestroy() {
        repository.close();
        super.onDestroy();
    }
}