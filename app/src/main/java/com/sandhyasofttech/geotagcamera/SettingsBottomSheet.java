package com.sandhyasofttech.geotagcamera;

import android.app.Dialog;
import android.content.res.Configuration;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.camera.core.ImageCapture;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.fragment.app.DialogFragment;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.materialswitch.MaterialSwitch;

/** Full-screen settings page. The class name is kept so CameraFragment needs no change. */
public class SettingsBottomSheet extends DialogFragment {

    public static final String TAG = "settings_sheet";
    public static final String RESULT = "settings_changed";

    private CameraSettings settings;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setStyle(DialogFragment.STYLE_NORMAL, R.style.Theme_GeoTagCamera);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.bottom_sheet_settings, container, false);
    }

    @Override
    public void onStart() {
        super.onStart();
        Dialog dialog = getDialog();
        Window window = dialog == null ? null : dialog.getWindow();
        if (window == null) return;
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT);
        window.setWindowAnimations(R.style.SettingsWindowAnimation);

        boolean night = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        WindowInsetsControllerCompat bars =
                WindowCompat.getInsetsController(window, window.getDecorView());
        bars.setAppearanceLightStatusBars(!night);
        bars.setAppearanceLightNavigationBars(!night);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        settings = new CameraSettings(requireContext());

        ((MaterialToolbar) view.findViewById(R.id.toolbarSettings))
                .setNavigationOnClickListener(v -> dismiss());
        if (savedInstanceState == null) animateSections(view);

        MaterialButtonToggleGroup quality = view.findViewById(R.id.groupQuality);
        quality.check(settings.get(CameraSettings.HIGH_QUALITY)
                ? R.id.btnQualityHigh : R.id.btnQualityStandard);
        quality.addOnButtonCheckedListener((group, id, checked) -> {
            if (!checked) return;
            settings.set(CameraSettings.HIGH_QUALITY, id == R.id.btnQualityHigh);
            notifyChanged();
        });

        MaterialButtonToggleGroup flash = view.findViewById(R.id.groupFlash);
        int mode = settings.getFlashMode();
        flash.check(mode == ImageCapture.FLASH_MODE_ON ? R.id.btnFlashOn
                : mode == ImageCapture.FLASH_MODE_AUTO ? R.id.btnFlashAuto
                : R.id.btnFlashOff);
        flash.addOnButtonCheckedListener((group, id, checked) -> {
            if (!checked) return;
            settings.setFlashMode(id == R.id.btnFlashOn ? ImageCapture.FLASH_MODE_ON
                    : id == R.id.btnFlashAuto ? ImageCapture.FLASH_MODE_AUTO
                    : ImageCapture.FLASH_MODE_OFF);
            notifyChanged();
        });

        MaterialSwitch original = view.findViewById(R.id.switchOriginal);
        MaterialSwitch watermark = view.findViewById(R.id.switchWatermark);
        bind(view.findViewById(R.id.switchGrid), CameraSettings.GRID, null);
        bind(view.findViewById(R.id.switchGps), CameraSettings.GPS_TAGGING, null);
        bind(original, CameraSettings.SAVE_ORIGINAL, watermark);
        bind(watermark, CameraSettings.WATERMARK, original);

        MaterialButtonToggleGroup theme = view.findViewById(R.id.groupTheme);
        int saved = ThemeManager.getSavedTheme(requireContext());
        theme.check(saved == ThemeManager.LIGHT ? R.id.btnThemeLight
                : saved == ThemeManager.DARK ? R.id.btnThemeDark
                : R.id.btnThemeSystem);
        theme.addOnButtonCheckedListener((group, id, checked) -> {
            if (!checked) return;
            int chosen = id == R.id.btnThemeLight ? ThemeManager.LIGHT
                    : id == R.id.btnThemeDark ? ThemeManager.DARK
                    : ThemeManager.SYSTEM;
            if (chosen != ThemeManager.getSavedTheme(requireContext())) {
                ThemeManager.saveTheme(requireContext(), chosen);
            }
        });
    }

    /** Sections rise and fade in one after another. */
    private void animateSections(View view) {
        ViewGroup content = view.findViewById(R.id.settingsContent);
        float offset = 40 * getResources().getDisplayMetrics().density;
        for (int i = 0; i < content.getChildCount(); i++) {
            View section = content.getChildAt(i);
            section.setAlpha(0f);
            section.setTranslationY(offset);
            section.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setStartDelay(150 + i * 90L)
                    .setDuration(350)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
        }
    }

    /** If both "partner" switches would be off, the partner is turned back on. */
    private void bind(MaterialSwitch view, String key, @Nullable MaterialSwitch partner) {
        view.setChecked(settings.get(key));
        view.setOnCheckedChangeListener((button, checked) -> {
            settings.set(key, checked);
            if (!checked && partner != null && !partner.isChecked()) {
                partner.setChecked(true);
            }
            notifyChanged();
        });
    }

    private void notifyChanged() {
        getParentFragmentManager().setFragmentResult(RESULT, Bundle.EMPTY);
    }
}