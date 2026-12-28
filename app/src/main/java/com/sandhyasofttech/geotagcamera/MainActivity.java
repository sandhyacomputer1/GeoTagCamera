//package com.sandhyasofttech.geotagcamera;
//
//import android.os.Bundle;
//import android.view.View;
//
//import androidx.annotation.NonNull;
//import androidx.annotation.Nullable;
//import androidx.appcompat.app.AppCompatActivity;
//import androidx.core.graphics.Insets;
//import androidx.core.view.ViewCompat;
//import androidx.core.view.WindowCompat;
//import androidx.core.view.WindowInsetsCompat;
//import androidx.fragment.app.Fragment;
//import androidx.fragment.app.FragmentManager;
//import androidx.fragment.app.FragmentTransaction;
//import androidx.lifecycle.Lifecycle;
//
//public class MainActivity extends AppCompatActivity {
//
//    private static final String KEY_SELECTED = "selected_tag";
//    private static final String TAG_GALLERY = "gallery";
//    private static final String TAG_CAMERA = "camera";
//    private static final String TAG_MAP = "map";
//
//    private View bottomBar;
//    private View barGallery;
//    private View barMap;
//    private String currentTag = TAG_CAMERA;
//
//    @Override
//    protected void onCreate(Bundle savedInstanceState) {
//        super.onCreate(savedInstanceState);
//        setContentView(R.layout.activity_main);
//
//        bottomBar = findViewById(R.id.bottomBarHolder);
//        barGallery = findViewById(R.id.barGallery);
//        barMap = findViewById(R.id.barMap);
//
//        barGallery.setOnClickListener(v -> showFragment(TAG_GALLERY));
//        barMap.setOnClickListener(v -> showFragment(TAG_MAP));
//        findViewById(R.id.barCamera).setOnClickListener(v -> showFragment(TAG_CAMERA));
//
//        applyInsets();
//        connectCameraButtons();
//        // Status bar is navy on every screen, so always use light icons.
//        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
//                .setAppearanceLightStatusBars(false);
//
//        showFragment(savedInstanceState == null
//                ? TAG_CAMERA
//                : savedInstanceState.getString(KEY_SELECTED, TAG_CAMERA));
//    }
//
//    /** Gallery and Map buttons on the camera screen. */
//    private void connectCameraButtons() {
//        getSupportFragmentManager().registerFragmentLifecycleCallbacks(
//                new FragmentManager.FragmentLifecycleCallbacks() {
//                    @Override
//                    public void onFragmentViewCreated(@NonNull FragmentManager manager,
//                                                      @NonNull Fragment fragment,
//                                                      @NonNull View view,
//                                                      @Nullable Bundle state) {
//                        if (!(fragment instanceof CameraFragment)) return;
//                        view.findViewById(R.id.btnGallery)
//                                .setOnClickListener(v -> showFragment(TAG_GALLERY));
//                        view.findViewById(R.id.btnMap)
//                                .setOnClickListener(v -> showFragment(TAG_MAP));
//                    }
//                }, false);
//    }
//
//    private void applyInsets() {
//        ViewCompat.setOnApplyWindowInsetsListener(bottomBar, (view, insets) -> {
//            view.setPadding(0, 0, 0,
//                    insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom);
//            return insets;
//        });
//        ViewCompat.setOnApplyWindowInsetsListener(
//                findViewById(R.id.fragmentContainer), (view, insets) -> {
//                    Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
//                    int bottom = bottomBar.getVisibility() == View.VISIBLE
//                            ? 0 : bars.bottom;
//                    return new WindowInsetsCompat.Builder(insets)
//                            .setInsets(WindowInsetsCompat.Type.systemBars(),
//                                    Insets.of(bars.left, bars.top, bars.right, bottom))
//                            .build();
//                });
//    }
//
//    private void showFragment(String targetTag) {
//        FragmentManager manager = getSupportFragmentManager();
//        if (manager.isStateSaved()) return;
//        currentTag = targetTag;
//
//        // The camera screen has its own bar with the capture button.
//        bottomBar.setVisibility(
//                TAG_CAMERA.equals(targetTag) ? View.GONE : View.VISIBLE);
//        barGallery.setSelected(TAG_GALLERY.equals(targetTag));
//        barMap.setSelected(TAG_MAP.equals(targetTag));
//
//        FragmentTransaction transaction = manager.beginTransaction()
//                .setReorderingAllowed(true);
//        for (String tag : new String[]{TAG_GALLERY, TAG_CAMERA, TAG_MAP}) {
//            Fragment other = manager.findFragmentByTag(tag);
//            if (other != null && !tag.equals(targetTag)) {
//                transaction.hide(other)
//                        .setMaxLifecycle(other, Lifecycle.State.STARTED);
//            }
//        }
//
//        Fragment target = manager.findFragmentByTag(targetTag);
//        if (target == null) {
//            target = createFragment(targetTag);
//            transaction.add(R.id.fragmentContainer, target, targetTag);
//        } else {
//            transaction.show(target);
//        }
//        transaction.setMaxLifecycle(target, Lifecycle.State.RESUMED);
//        transaction.commitNow();
//
//        ViewCompat.requestApplyInsets(findViewById(R.id.fragmentContainer));
//    }
//
//    private Fragment createFragment(String tag) {
//        switch (tag) {
//            case TAG_GALLERY:
//                return new GalleryFragment();
//            case TAG_MAP:
//                return new MapFragment();
//            default:
//                return new CameraFragment();
//        }
//    }
//
//    @Override
//    protected void onSaveInstanceState(@NonNull Bundle outState) {
//        super.onSaveInstanceState(outState);
//        outState.putString(KEY_SELECTED, currentTag);
//    }
//}






package com.sandhyasofttech.geotagcamera;

import android.content.res.Configuration;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;
import androidx.lifecycle.Lifecycle;

public class MainActivity extends AppCompatActivity {

    private static final String KEY_SELECTED = "selected_tag";
    private static final String[] TAGS = {"gallery", "camera", "map"};
    private static final String TAG_GALLERY = TAGS[0];
    private static final String TAG_CAMERA = TAGS[1];
    private static final String TAG_MAP = TAGS[2];

    private View bottomBar;
    private View barGallery;
    private View barMap;
    private String currentTag = TAG_CAMERA;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        bottomBar = findViewById(R.id.bottomBarHolder);
        barGallery = findViewById(R.id.barGallery);
        barMap = findViewById(R.id.barMap);
        barGallery.setOnClickListener(v -> showFragment(TAG_GALLERY));
        barMap.setOnClickListener(v -> showFragment(TAG_MAP));
        findViewById(R.id.barCamera).setOnClickListener(v -> showFragment(TAG_CAMERA));

        updateSystemIcons();
        applyInsets();
        connectCameraButtons();

        showFragment(savedInstanceState == null
                ? TAG_CAMERA
                : savedInstanceState.getString(KEY_SELECTED, TAG_CAMERA));
    }

    /** Dark header icons in Light theme, white icons in Dark theme. */
    private void updateSystemIcons() {
        boolean night = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(
                getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(!night);
        controller.setAppearanceLightNavigationBars(!night);
    }

    /** Gallery and Map buttons on the camera screen. */
    private void connectCameraButtons() {
        getSupportFragmentManager().registerFragmentLifecycleCallbacks(
                new FragmentManager.FragmentLifecycleCallbacks() {
                    @Override
                    public void onFragmentViewCreated(@NonNull FragmentManager manager,
                                                      @NonNull Fragment fragment,
                                                      @NonNull View view,
                                                      @Nullable Bundle state) {
                        if (!(fragment instanceof CameraFragment)) return;
                        view.findViewById(R.id.btnGallery)
                                .setOnClickListener(v -> showFragment(TAG_GALLERY));
                        view.findViewById(R.id.btnMap)
                                .setOnClickListener(v -> showFragment(TAG_MAP));
                    }
                }, false);
    }

    private void applyInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(bottomBar, (view, insets) -> {
            view.setPadding(0, 0, 0,
                    insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom);
            return insets;
        });
        ViewCompat.setOnApplyWindowInsetsListener(
                findViewById(R.id.fragmentContainer), (view, insets) -> {
                    Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                    int bottom = bottomBar.getVisibility() == View.VISIBLE
                            ? 0 : bars.bottom;
                    return new WindowInsetsCompat.Builder(insets)
                            .setInsets(WindowInsetsCompat.Type.systemBars(),
                                    Insets.of(bars.left, bars.top, bars.right, bottom))
                            .build();
                });
    }

    private void showFragment(String targetTag) {
        FragmentManager manager = getSupportFragmentManager();
        if (manager.isStateSaved()) return;
        currentTag = targetTag;

        bottomBar.setVisibility(
                TAG_CAMERA.equals(targetTag) ? View.GONE : View.VISIBLE);
        barGallery.setSelected(TAG_GALLERY.equals(targetTag));
        barMap.setSelected(TAG_MAP.equals(targetTag));

        FragmentTransaction transaction = manager.beginTransaction()
                .setReorderingAllowed(true);
        for (String tag : TAGS) {
            Fragment other = manager.findFragmentByTag(tag);
            if (other != null && !tag.equals(targetTag)) {
                transaction.hide(other)
                        .setMaxLifecycle(other, Lifecycle.State.STARTED);
            }
        }

        Fragment target = manager.findFragmentByTag(targetTag);
        if (target == null) {
            target = TAG_GALLERY.equals(targetTag) ? new GalleryFragment()
                    : TAG_MAP.equals(targetTag) ? new MapFragment()
                    : new CameraFragment();
            transaction.add(R.id.fragmentContainer, target, targetTag);
        } else {
            transaction.show(target);
        }
        transaction.setMaxLifecycle(target, Lifecycle.State.RESUMED);
        transaction.commitNow();

        ViewCompat.requestApplyInsets(findViewById(R.id.fragmentContainer));
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(KEY_SELECTED, currentTag);
    }
}