package com.sandhyasofttech.geotagcamera;

import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.fragment.app.DialogFragment;

import com.bumptech.glide.Glide;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.List;

/** Full-screen view of the photo just taken, with Share and Retake. */
public class CapturePreviewDialog extends DialogFragment {

    public static final String TAG = "capture_preview";
    public static final String RESULT_RETAKE = "capture_retake";

    private static final String ARG_SHOWN = "shown";
    private static final String ARG_ORIGINAL = "original";
    private static final String ARG_DELETE = "delete_mode";

    private final PhotoDeleter deleter = new PhotoDeleter(this, this::onDeleteFinished);

    /** original is the second file to remove on Retake, or null. */
    @NonNull
    public static CapturePreviewDialog create(@NonNull Uri shown, @Nullable Uri original) {
        Bundle args = new Bundle();
        args.putParcelable(ARG_SHOWN, shown);
        args.putParcelable(ARG_ORIGINAL, original);
        CapturePreviewDialog dialog = new CapturePreviewDialog();
        dialog.setArguments(args);
        return dialog;
    }

    /** For an earlier photo: the second button says Delete instead of Retake. */
    @NonNull
    public static CapturePreviewDialog createForDelete(@NonNull Uri shown,
                                                       @Nullable Uri original) {
        CapturePreviewDialog dialog = create(shown, original);
        dialog.requireArguments().putBoolean(ARG_DELETE, true);
        return dialog;
    }

    private boolean isDeleteMode() {
        return requireArguments().getBoolean(ARG_DELETE);
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setStyle(STYLE_NO_FRAME, R.style.Theme_GeoTagCamera);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.dialog_capture_preview, parent, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        Glide.with(this).load(uri(ARG_SHOWN)).error(R.drawable.ic_photo)
                .into((ImageView) view.findViewById(R.id.imgCapture));
        view.findViewById(R.id.btnClosePreview).setOnClickListener(v -> dismiss());
        view.findViewById(R.id.btnShareCapture).setOnClickListener(v -> share());
        TextView remove = view.findViewById(R.id.btnRetake);
        if (isDeleteMode()) remove.setText(R.string.viewer_delete);
        remove.setOnClickListener(v -> confirmRetake());
    }

    @Override
    public void onStart() {
        super.onStart();
        Dialog dialog = getDialog();
        Window window = dialog == null ? null : dialog.getWindow();
        if (window == null) return;
        window.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT);
        boolean night = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        WindowInsetsControllerCompat bars =
                WindowCompat.getInsetsController(window, window.getDecorView());
        bars.setAppearanceLightStatusBars(!night);
        bars.setAppearanceLightNavigationBars(!night);
    }

    @Nullable
    private Uri uri(String key) {
        return requireArguments().getParcelable(key);
    }

    private void share() {
        Uri shown = uri(ARG_SHOWN);
        Intent send = new Intent(Intent.ACTION_SEND)
                .setType("image/jpeg")
                .putExtra(Intent.EXTRA_STREAM, shown)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(ClipData.newRawUri(null, shown));
        try {
            startActivity(Intent.createChooser(send, getString(R.string.viewer_share)));
        } catch (ActivityNotFoundException | SecurityException e) {
            toast(R.string.viewer_share_failed);
        }
    }

    private void confirmRetake() {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(isDeleteMode() ? R.string.viewer_delete_title
                        : R.string.capture_retake_title)
                .setMessage(!isDeleteMode() ? R.string.capture_retake_message
                        : uri(ARG_ORIGINAL) != null ? R.string.viewer_delete_both
                        : R.string.viewer_delete_message)
                .setPositiveButton(isDeleteMode() ? R.string.viewer_delete
                        : R.string.capture_retake, (d, which) -> {
                    List<Uri> uris = new ArrayList<>();
                    uris.add(uri(ARG_SHOWN));
                    Uri original = uri(ARG_ORIGINAL);
                    if (original != null) uris.add(original);
                    deleter.delete(requireContext(), uris);
                })
                .setNegativeButton(R.string.viewer_cancel, null)
                .show();
    }

    private void onDeleteFinished(boolean success) {
        if (!isAdded()) return;
        if (!success) {
            toast(R.string.viewer_delete_failed);
            return;
        }
        getParentFragmentManager().setFragmentResult(RESULT_RETAKE, Bundle.EMPTY);
        dismissAllowingStateLoss();
    }

    private void toast(@StringRes int message) {
        Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show();
    }
}