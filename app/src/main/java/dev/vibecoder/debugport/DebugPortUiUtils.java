package dev.vibecoder.debugport;

import android.content.res.ColorStateList;

import androidx.annotation.Nullable;

import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.slider.Slider;

/**
 * Shared Material 3 Expressive UI styling utilities for switches and sliders across controllers.
 */
public final class DebugPortUiUtils {

    private DebugPortUiUtils() {
    }

    /**
     * Applies dynamic Material 3 tonal and track accenting to a MaterialSwitch.
     */
    public static void applySwitchAccent(@Nullable MaterialSwitch sw,
                                         int accent, int onAccent,
                                         int surfaceHighest, int outlineVariant, int outline) {
        if (sw == null) return;
        int[][] switchStates = new int[][]{
                new int[]{android.R.attr.state_checked},
                new int[]{-android.R.attr.state_checked}
        };
        sw.setTrackTintList(new ColorStateList(switchStates, new int[]{accent, surfaceHighest}));
        sw.setTrackDecorationTintList(new ColorStateList(switchStates, new int[]{accent, outlineVariant}));
        sw.setThumbTintList(new ColorStateList(switchStates, new int[]{onAccent, outline}));
    }

    /**
     * Applies dynamic Material 3 tonal and track accenting to a Slider.
     */
    public static void applySliderAccent(@Nullable Slider slider,
                                         int accent, int onAccent, int accentContainer) {
        if (slider == null) return;
        slider.setThumbTintList(ColorStateList.valueOf(accent));
        slider.setTrackActiveTintList(ColorStateList.valueOf(accent));
        slider.setTrackInactiveTintList(ColorStateList.valueOf(accentContainer));
        slider.setTickActiveTintList(ColorStateList.valueOf(onAccent));
        slider.setTickInactiveTintList(ColorStateList.valueOf(accent));
    }
}
