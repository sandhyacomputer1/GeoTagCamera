package com.sandhyasofttech.geotagcamera;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.camera.core.ImageCapture;

import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.materialswitch.MaterialSwitch;

public class SettingsBottomSheet extends BottomSheetDialogFragment {

    public static final String TAG = "settings_sheet";
    public static final String RESULT = "settings_changed";

    private CameraSettings settings;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.bottom_sheet_settings, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        settings = new CameraSettings(requireContext());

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