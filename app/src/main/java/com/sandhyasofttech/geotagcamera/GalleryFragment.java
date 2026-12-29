package com.sandhyasofttech.geotagcamera;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.animation.AnimationUtils;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.WeekFields;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class GalleryFragment extends Fragment {

    private static final long SEARCH_DELAY_MS = 250;
    private static final int SHARE_LIMIT = 50;
    private static final String KEY_SELECTION = "gallery_selection";

    private final PhotoSelection selection = new PhotoSelection();
    private final PhotoDeleter deleter = new PhotoDeleter(this, this::onDeleteFinished);
    private final List<PhotoModel> visiblePhotos = new ArrayList<>();
    private final OnBackPressedCallback backCallback = new OnBackPressedCallback(false) {
        @Override
        public void handleOnBackPressed() {
            clearSelection();
        }
    };
    private MaterialToolbar toolbar;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable searchTask = () -> render(true);

    private PhotoRepository repository;
    private PhotoAdapter adapter;
    private RecyclerView recycler;
    private MaterialButtonToggleGroup chips;
    private EditText search;
    private View empty;
    private TextView emptyTitle;
    private TextView emptyMessage;
    private MaterialButton emptyAction;

    /** Null until the first load finishes. */
    private List<PhotoModel> allPhotos;
    private PhotoRepository.Error error;
    private boolean permanentlyDenied;
    /** Animate the grid the next time photos are shown. */
    private boolean animateNext;

    private final ActivityResultLauncher<String[]> permissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(),
                    result -> {
                        permanentlyDenied = !canReadImages()
                                && !shouldShowRequestPermissionRationale(readPermission());
                        if (getView() != null) reload();
                    });

    public GalleryFragment() {
        super(R.layout.fragment_gallery);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        recycler = view.findViewById(R.id.recyclerPhotos);
        recycler.setLayoutAnimation(AnimationUtils.loadLayoutAnimation(
                requireContext(), R.anim.gallery_layout_in));
        animateNext = true;
        toolbar = view.findViewById(R.id.toolbarGallery);
        toolbar.setNavigationOnClickListener(v -> clearSelection());
        toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.actionSelectAll) selectAll();
            else if (item.getItemId() == R.id.actionClear) clearSelection();
            else if (item.getItemId() == R.id.actionShare) shareSelected();
            else if (item.getItemId() == R.id.actionDelete) confirmDelete();
            else return false;
            return true;
        });
        if (savedInstanceState != null) {
            long[] saved = savedInstanceState.getLongArray(KEY_SELECTION);
            if (saved != null) {
                for (long id : saved) {
                    if (!selection.contains(id)) selection.toggle(id);
                }
            }
        }
        requireActivity().getOnBackPressedDispatcher()
                .addCallback(getViewLifecycleOwner(), backCallback);
        chips = view.findViewById(R.id.chipGroupFilter);
        search = view.findViewById(R.id.etSearch);
        empty = view.findViewById(R.id.layoutEmpty);
        emptyTitle = view.findViewById(R.id.txtEmptyTitle);
        emptyMessage = view.findViewById(R.id.txtEmptyMessage);
        emptyAction = view.findViewById(R.id.btnEmptyAction);

        repository = new PhotoRepository(requireContext());
        adapter = new PhotoAdapter(new PhotoAdapter.Listener() {
            @Override
            public void onPhotoClick(@NonNull PhotoModel photo) {
                if (selection.isActive()) toggle(photo);
                else openPhoto(photo);
            }

            @Override
            public void onPhotoLongClick(@NonNull PhotoModel photo) {
                toggle(photo);
            }
        });

        GridLayoutManager grid = (GridLayoutManager) recycler.getLayoutManager();
        grid.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override
            public int getSpanSize(int position) {
                return adapter.isHeader(position) ? grid.getSpanCount() : 1;
            }
        });
        recycler.setAdapter(adapter);
        updateSelectionUi();

        chips.addOnButtonCheckedListener((group, id, checked) -> {
            if (checked) {
                animateNext = true;
                render(true);
            }
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                handler.removeCallbacks(searchTask);
                handler.postDelayed(searchTask, SEARCH_DELAY_MS);
            }

            @Override
            public void afterTextChanged(Editable s) { }
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        repository.startObserving(this::reload);
        backCallback.setEnabled(selection.isActive());
        reload();
    }

    @Override
    public void onPause() {
        // The hidden Gallery must not catch Back on other screens.
        backCallback.setEnabled(false);
        repository.stopObserving();
        super.onPause();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        backCallback.setEnabled(!hidden && selection.isActive());
        if (!hidden) {
            playListAnimation();
            reload();
        }
    }

    @Override
    public void onDestroyView() {
        handler.removeCallbacks(searchTask);
        repository.close();
        recycler.setAdapter(null);
        repository = null;
        adapter = null;
        recycler = null;
        toolbar = null;
        chips = null;
        search = null;
        empty = null;
        emptyTitle = null;
        emptyMessage = null;
        emptyAction = null;
        allPhotos = null;
        super.onDestroyView();
    }

    private void playListAnimation() {
        if (recycler == null) return;
        recycler.scheduleLayoutAnimation();
        recycler.invalidate();
    }

    private void reload() {
        if (repository == null) return;
        repository.load(new PhotoRepository.Callback() {
            @Override
            public void onLoaded(@NonNull List<PhotoModel> photos) {
                allPhotos = photos;
                error = null;
                render(false);
            }

            @Override
            public void onError(@NonNull PhotoRepository.Error failure) {
                allPhotos = new ArrayList<>();
                error = failure;
                render(false);
            }
        });
    }

    /** Applies the chip and search text to the loaded photos. */
    private void render(boolean scrollToTop) {
        if (getView() == null || allPhotos == null) return;
        String query = search.getText().toString().trim().toLowerCase(Locale.getDefault());
        int chip = chips.getCheckedButtonId();

        ZoneId zone = ZoneId.systemDefault();
        LocalDate today = LocalDate.now(zone);
        LocalDate weekStart = today.with(WeekFields.of(Locale.getDefault()).dayOfWeek(), 1);
        LocalDate weekEnd = weekStart.plusDays(6);
        DateTimeFormatter dates = DateTimeFormatter.ofPattern(
                "dd/MM/yyyy dd-MM-yyyy d MMM yyyy d MMMM yyyy EEEE", Locale.getDefault());

        List<PhotoModel> shown = new ArrayList<>();
        for (PhotoModel photo : allPhotos) {
            LocalDate date = photo.getCaptureDate(zone);
            if (chip == R.id.chipToday && !date.equals(today)) continue;
            if (chip == R.id.chipWeek
                    && (date.isBefore(weekStart) || date.isAfter(weekEnd))) continue;
            if (!query.isEmpty() && !matches(photo, date.format(dates), query)) continue;
            shown.add(photo);
        }

        visiblePhotos.clear();
        visiblePhotos.addAll(shown);
        selection.retain(visibleIds());
        updateSelectionUi();

        // Stay at the top when a new photo arrives; otherwise keep the position.
        boolean toTop = scrollToTop || !recycler.canScrollVertically(-1);
        adapter.submitPhotos(shown, () -> {
            if (toTop && recycler != null) recycler.scrollToPosition(0);
            if (animateNext && !shown.isEmpty()) {
                animateNext = false;
                playListAnimation();
            }
        });
        updateEmptyState(shown.isEmpty(), !query.isEmpty() || chip != R.id.chipAll);
    }

    /** Every word must be found. Add Room fields to the text here later. */
    private boolean matches(PhotoModel photo, String dateText, String query) {
        StringBuilder text = new StringBuilder(dateText).append(' ')
                .append(photo.getDisplayName());
        for (String value : new String[]{photo.getAddress(), photo.getProjectName(),
                photo.getSiteName()}) {
            if (value != null) text.append(' ').append(value);
        }
        if (photo.hasLocation()) {
            text.append(' ').append(String.format(Locale.US, "%.6f, %.6f",
                    photo.getLatitude(), photo.getLongitude()));
        }
        String all = text.toString().toLowerCase(Locale.getDefault());
        for (String word : query.split("\\s+")) {
            if (!all.contains(word)) return false;
        }
        return true;
    }

    private void updateEmptyState(boolean isEmpty, boolean filtered) {
        empty.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        recycler.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
        if (!isEmpty) return;

        if (error == PhotoRepository.Error.PERMISSION_DENIED) {
            showEmpty(R.string.gallery_permission_title, R.string.gallery_permission_message);
            showPermissionButton(R.string.gallery_allow);
        } else if (error == PhotoRepository.Error.QUERY_FAILED) {
            showEmpty(R.string.gallery_error_title, R.string.gallery_error_message);
            showButton(R.string.gallery_retry, v -> reload());
        } else if (filtered && !allPhotos.isEmpty()) {
            showEmpty(R.string.gallery_no_match_title, R.string.gallery_no_match_message);
            emptyAction.setVisibility(View.GONE);
        } else {
            showEmpty(R.string.empty_title, R.string.empty_message);
            // Photos from an earlier install need permission to be seen.
            if (allPhotos.isEmpty() && !canReadImages()) {
                showPermissionButton(R.string.gallery_find_older);
            } else {
                emptyAction.setVisibility(View.GONE);
            }
        }
    }

    private void showEmpty(@StringRes int title, @StringRes int message) {
        emptyTitle.setText(title);
        emptyMessage.setText(message);
    }

    private void showPermissionButton(@StringRes int label) {
        if (permanentlyDenied) {
            emptyMessage.setText(R.string.gallery_permission_settings);
            showButton(R.string.open_settings, v -> startActivity(new Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", requireContext().getPackageName(), null))));
        } else {
            showButton(label, v -> requestImageAccess());
        }
    }

    private void showButton(@StringRes int label, View.OnClickListener listener) {
        emptyAction.setText(label);
        emptyAction.setOnClickListener(listener);
        emptyAction.setVisibility(View.VISIBLE);
    }

    private String readPermission() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                ? Manifest.permission.READ_MEDIA_IMAGES
                : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    private boolean canReadImages() {
        Context context = requireContext();
        return ContextCompat.checkSelfPermission(context, readPermission())
                == PackageManager.PERMISSION_GRANTED;
    }

    private void requestImageAccess() {
        List<String> permissions = new ArrayList<>();
        permissions.add(readPermission());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            permissions.add(Manifest.permission.ACCESS_MEDIA_LOCATION);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            permissions.add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED);
        }
        permissionLauncher.launch(permissions.toArray(new String[0]));
    }

    private void toggle(PhotoModel photo) {
        selection.toggle(photo.getId());
        updateSelectionUi();
    }

    private void selectAll() {
        selection.addAll(visibleIds());
        updateSelectionUi();
    }

    private void clearSelection() {
        selection.clear();
        updateSelectionUi();
    }

    private List<Long> visibleIds() {
        List<Long> ids = new ArrayList<>(visiblePhotos.size());
        for (PhotoModel photo : visiblePhotos) ids.add(photo.getId());
        return ids;
    }

    private void updateSelectionUi() {
        if (toolbar == null) return;
        boolean active = selection.isActive();
        adapter.setSelection(active, selection.getIds());
        backCallback.setEnabled(active && isResumed() && !isHidden());
        toolbar.getMenu().clear();
        if (active) {
            toolbar.setTitle(getString(R.string.gallery_selected, selection.size()));
            toolbar.setNavigationIcon(R.drawable.ic_close);
            toolbar.setNavigationContentDescription(R.string.gallery_clear);
            toolbar.inflateMenu(R.menu.menu_gallery_selection);
        } else {
            toolbar.setTitle(R.string.app_name);
            toolbar.setNavigationIcon(null);
        }
    }

    private void shareSelected() {
        if (selection.size() > SHARE_LIMIT) {
            toast(getString(R.string.gallery_share_limit, SHARE_LIMIT));
            return;
        }
        ArrayList<Uri> uris = new ArrayList<>();
        ClipData clip = null;
        for (PhotoModel photo : visiblePhotos) {
            if (!selection.contains(photo.getId())) continue;
            Uri uri = photo.getDisplayUri();
            uris.add(uri);
            if (clip == null) clip = ClipData.newRawUri(null, uri);
            else clip.addItem(new ClipData.Item(uri));
        }
        if (uris.isEmpty()) return;
        Intent send = new Intent(Intent.ACTION_SEND_MULTIPLE)
                .setType("image/jpeg")
                .putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(clip);
        try {
            startActivity(Intent.createChooser(send, getString(R.string.viewer_share)));
        } catch (ActivityNotFoundException | SecurityException e) {
            toast(getString(R.string.viewer_share_failed));
        }
    }

    private void confirmDelete() {
        List<Uri> uris = new ArrayList<>();
        for (PhotoModel photo : visiblePhotos) {
            if (!selection.contains(photo.getId())) continue;
            if (photo.getOriginalUri() != null) uris.add(photo.getOriginalUri());
            if (photo.getWatermarkedUri() != null) uris.add(photo.getWatermarkedUri());
        }
        if (uris.isEmpty()) return;
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.gallery_delete_title)
                .setMessage(getString(R.string.gallery_delete_message, selection.size()))
                .setPositiveButton(R.string.viewer_delete,
                        (dialog, which) -> deleter.delete(requireContext(), uris))
                .setNegativeButton(R.string.viewer_cancel, null)
                .show();
    }

    private void onDeleteFinished(boolean success) {
        if (getView() == null) return;
        toast(getString(success ? R.string.gallery_deleted
                : R.string.viewer_delete_failed));
        if (success) clearSelection();
        reload();
    }

    private void toast(String message) {
        Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putLongArray(KEY_SELECTION, selection.toArray());
    }

    private void openPhoto(PhotoModel photo) {
        startActivity(new Intent(requireContext(), PhotoViewerActivity.class)
                .putExtra(PhotoViewerActivity.EXTRA_PHOTO_ID, photo.getId()));
    }
}