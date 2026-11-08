package dev.vibecoder.debugport;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.slider.Slider;

/**
 * Encapsulates the UI presentation and interactions for USB Debugging
 * and USB Auto-Lock on Disconnect.
 */
public class UsbSectionController {

    public interface Listener {
        void onUsbToggleRequested();
        void onRequestNotificationPermission();
        void onStateChanged();
    }

    private final Context context;
    private final Listener listener;

    private final MaterialCardView cardHero;
    private final MaterialCardView cardIconSquircle;
    private final ImageView iconHeroAdb;
    private final TextView textHeroTitle;
    private final TextView textHeroSubtitle;
    private final MaterialSwitch switchHeroAdb;
    private final View layoutHeroSubstrip;
    private final ImageView iconHeroSubstrip;
    private final TextView textHeroSubstrip;

    private final MaterialCardView cardAutoDisableContainer;
    private final MaterialCardView cardIconAutoDisable;
    private final ImageView iconAutoDisable;
    private final View layoutAutoDisableHeader;
    private final MaterialSwitch switchAutoDisable;
    private final View layoutAutoDisableDetails;
    private final Slider sliderTimeout;
    private final MaterialCardView badgeTimeoutValue;
    private final TextView textTimeoutValue;
    private final TextView textAutoDisableStatus;

    private boolean isSyncingSlider = false;

    public UsbSectionController(View root, Listener listener) {
        this.context = root.getContext();
        this.listener = listener;

        cardHero = root.findViewById(R.id.cardHero);
        cardIconSquircle = root.findViewById(R.id.cardIconSquircle);
        iconHeroAdb = root.findViewById(R.id.iconHeroAdb);
        textHeroTitle = root.findViewById(R.id.textHeroTitle);
        textHeroSubtitle = root.findViewById(R.id.textHeroSubtitle);
        switchHeroAdb = root.findViewById(R.id.switchHeroAdb);
        layoutHeroSubstrip = root.findViewById(R.id.layoutHeroSubstrip);
        iconHeroSubstrip = root.findViewById(R.id.iconHeroSubstrip);
        textHeroSubstrip = root.findViewById(R.id.textHeroSubstrip);

        cardAutoDisableContainer = root.findViewById(R.id.cardAutoDisableContainer);
        cardIconAutoDisable = root.findViewById(R.id.cardIconAutoDisable);
        iconAutoDisable = root.findViewById(R.id.iconAutoDisable);
        layoutAutoDisableHeader = root.findViewById(R.id.layoutAutoDisableHeader);
        switchAutoDisable = root.findViewById(R.id.switchAutoDisable);
        layoutAutoDisableDetails = root.findViewById(R.id.layoutAutoDisableDetails);
        sliderTimeout = root.findViewById(R.id.sliderTimeout);
        badgeTimeoutValue = root.findViewById(R.id.badgeTimeoutValue);
        textTimeoutValue = root.findViewById(R.id.textTimeoutValue);
        textAutoDisableStatus = root.findViewById(R.id.textAutoDisableStatus);

        setupListeners();
    }

    private void setupListeners() {
        if (switchHeroAdb != null) switchHeroAdb.setThumbIconDrawable(null);
        if (switchAutoDisable != null) switchAutoDisable.setThumbIconDrawable(null);

        if (cardHero != null) {
            cardHero.setOnClickListener(v -> {
                if (listener != null) listener.onUsbToggleRequested();
            });
        }

        if (layoutAutoDisableHeader != null) {
            layoutAutoDisableHeader.setOnClickListener(v -> {
                if (switchAutoDisable != null) {
                    switchAutoDisable.toggle();
                }
            });
        }

        if (sliderTimeout != null) {
            sliderTimeout.setLabelFormatter(value -> {
                int idx = Math.round(value);
                int mins = AutoDisableManager.getTimeoutForIndex(idx);
                return AutoDisableManager.formatTimeoutShort(mins);
            });

            sliderTimeout.addOnChangeListener((slider, value, fromUser) -> {
                int idx = Math.round(value);
                int mins = AutoDisableManager.getTimeoutForIndex(idx);
                if (textTimeoutValue != null) {
                    textTimeoutValue.setText(AutoDisableManager.formatTimeout(mins));
                }
                if (fromUser && !isSyncingSlider) {
                    AutoDisableManager.setTimeoutMinutes(context, mins);
                    updateCountdown();
                }
            });
        }
    }

    public void updateUi(boolean isUsbAdbOn, boolean allSystemsReady) {
        int usbAccent = ContextCompat.getColor(context, R.color.usb_accent);
        int onUsbAccent = ContextCompat.getColor(context, R.color.on_usb_accent);
        int usbAccentContainer = ContextCompat.getColor(context, R.color.usb_accent_container);
        int onUsbAccentContainer = ContextCompat.getColor(context, R.color.on_usb_accent_container);

        int colorSecondary = MaterialColors.getColor(context, com.google.android.material.R.attr.colorSecondary, 0);
        int colorOnSecondary = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSecondary, 0);
        int colorSecondaryContainer = MaterialColors.getColor(context, com.google.android.material.R.attr.colorSecondaryContainer, 0);
        int colorOnSecondaryContainer = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSecondaryContainer, 0);

        int colorSurfaceContainerHigh = MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurfaceContainerHigh, 0);
        int colorSurfaceContainerHighest = MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurfaceContainerHighest, 0);
        int colorOutline = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOutline, 0);
        int colorOutlineVariant = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOutlineVariant, 0);
        int colorOnSurface = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurface, 0);
        int colorOnSurfaceVariant = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurfaceVariant, 0);
        int colorError = MaterialColors.getColor(context, com.google.android.material.R.attr.colorError, 0);

        applySwitchAccent(switchHeroAdb, usbAccent, onUsbAccent,
                colorSurfaceContainerHighest, colorOutlineVariant, colorOutline);

        if (switchHeroAdb != null) {
            switchHeroAdb.setChecked(isUsbAdbOn);
        }

        if (isUsbAdbOn) {
            cardHero.setCardBackgroundColor(usbAccentContainer);
            textHeroTitle.setTextColor(onUsbAccentContainer);
            textHeroSubtitle.setTextColor(onUsbAccentContainer);
            textHeroTitle.setText(R.string.hero_usb_title);
            textHeroSubtitle.setText(R.string.hero_usb_on);

            cardIconSquircle.setCardBackgroundColor(usbAccent);
            iconHeroAdb.setColorFilter(onUsbAccent);

            if (layoutHeroSubstrip != null) {
                layoutHeroSubstrip.setVisibility(View.VISIBLE);
                if (allSystemsReady) {
                    iconHeroSubstrip.setImageResource(R.drawable.ic_check_circle);
                    iconHeroSubstrip.setColorFilter(onUsbAccentContainer);
                    textHeroSubstrip.setText(R.string.hero_usb_armed_ready);
                    textHeroSubstrip.setTextColor(onUsbAccentContainer);
                } else {
                    iconHeroSubstrip.setImageResource(R.drawable.ic_error_outline);
                    iconHeroSubstrip.setColorFilter(onUsbAccentContainer);
                    textHeroSubstrip.setText(R.string.hero_usb_action_required);
                    textHeroSubstrip.setTextColor(onUsbAccentContainer);
                }
            }
        } else {
            cardHero.setCardBackgroundColor(colorSurfaceContainerHigh);
            textHeroTitle.setTextColor(colorOnSurface);
            textHeroSubtitle.setTextColor(colorOnSurfaceVariant);
            textHeroTitle.setText(R.string.hero_usb_title);
            textHeroSubtitle.setText(R.string.hero_usb_off);

            cardIconSquircle.setCardBackgroundColor(colorSurfaceContainerHighest);
            iconHeroAdb.setColorFilter(colorOnSurfaceVariant);

            if (layoutHeroSubstrip != null) {
                layoutHeroSubstrip.setVisibility(View.VISIBLE);
                if (allSystemsReady) {
                    iconHeroSubstrip.setImageResource(R.drawable.ic_check_circle);
                    iconHeroSubstrip.setColorFilter(colorSecondary);
                    textHeroSubstrip.setText(R.string.hero_usb_tap_to_enable);
                    textHeroSubstrip.setTextColor(colorOnSurfaceVariant);
                } else {
                    iconHeroSubstrip.setImageResource(R.drawable.ic_error_outline);
                    iconHeroSubstrip.setColorFilter(colorError);
                    textHeroSubstrip.setText(R.string.hero_usb_setup_required);
                    textHeroSubstrip.setTextColor(colorOnSurfaceVariant);
                }
            }
        }

        int subAccent = isUsbAdbOn ? usbAccent : colorSecondary;
        int subOnAccent = isUsbAdbOn ? onUsbAccent : colorOnSecondary;
        int subContainer = isUsbAdbOn ? usbAccentContainer : colorSecondaryContainer;
        int subOnContainer = isUsbAdbOn ? onUsbAccentContainer : colorOnSecondaryContainer;

        updateAutoDisableUi(subAccent, subOnAccent, subContainer, subOnContainer,
                colorSurfaceContainerHighest, colorOnSurfaceVariant, colorOutlineVariant, colorOutline);
    }

    private void updateAutoDisableUi(int accent, int onAccent, int accentContainer, int onAccentContainer,
                                     int colorSurfaceContainerHighest, int colorOnSurfaceVariant,
                                     int colorOutlineVariant, int colorOutline) {
        if (switchAutoDisable == null) return;

        boolean isAutoDisableOn = AutoDisableManager.isAutoDisableEnabled(context);

        applySwitchAccent(switchAutoDisable, accent, onAccent,
                colorSurfaceContainerHighest, colorOutlineVariant, colorOutline);
        applySliderAccent(sliderTimeout, accent, onAccent, accentContainer);

        if (badgeTimeoutValue != null) badgeTimeoutValue.setCardBackgroundColor(accentContainer);
        if (textTimeoutValue != null) textTimeoutValue.setTextColor(onAccentContainer);

        switchAutoDisable.setOnCheckedChangeListener(null);
        switchAutoDisable.setChecked(isAutoDisableOn);
        switchAutoDisable.setOnCheckedChangeListener((buttonView, isChecked) -> {
            AutoDisableManager.setAutoDisableEnabled(context, isChecked);
            if (isChecked && listener != null) {
                listener.onRequestNotificationPermission();
            }
            if (listener != null) {
                listener.onStateChanged();
            }
        });

        if (isAutoDisableOn) {
            if (cardIconAutoDisable != null) cardIconAutoDisable.setCardBackgroundColor(accentContainer);
            if (iconAutoDisable != null) iconAutoDisable.setColorFilter(onAccentContainer);
            if (layoutAutoDisableDetails != null) layoutAutoDisableDetails.setVisibility(View.VISIBLE);
        } else {
            if (cardIconAutoDisable != null) cardIconAutoDisable.setCardBackgroundColor(colorSurfaceContainerHighest);
            if (iconAutoDisable != null) iconAutoDisable.setColorFilter(colorOnSurfaceVariant);
            if (layoutAutoDisableDetails != null) layoutAutoDisableDetails.setVisibility(View.GONE);
        }

        if (sliderTimeout != null) {
            int currentTimeout = AutoDisableManager.getTimeoutMinutes(context);
            int targetIdx = AutoDisableManager.getIndexForTimeout(currentTimeout);
            if (Math.round(sliderTimeout.getValue()) != targetIdx) {
                isSyncingSlider = true;
                sliderTimeout.setValue(targetIdx);
                isSyncingSlider = false;
            }
            if (textTimeoutValue != null) {
                textTimeoutValue.setText(AutoDisableManager.formatTimeout(currentTimeout));
            }
        }

        updateCountdown();
    }

    public void updateCountdown() {
        if (textAutoDisableStatus == null) return;

        boolean isAutoDisableOn = AutoDisableManager.isAutoDisableEnabled(context);
        int colorOnSurfaceVariant = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurfaceVariant, 0);
        int usbAccent = ContextCompat.getColor(context, R.color.usb_accent);
        int colorError = MaterialColors.getColor(context, com.google.android.material.R.attr.colorError, 0);

        if (!isAutoDisableOn) {
            textAutoDisableStatus.setText(R.string.auto_lock_disabled);
            textAutoDisableStatus.setTextColor(colorOnSurfaceVariant);
            return;
        }

        boolean isAdbOn = AdbSettingsHelper.isUsbAdbEnabled(context);
        if (!isAdbOn) {
            textAutoDisableStatus.setText(R.string.auto_lock_armed_will_activate);
            textAutoDisableStatus.setTextColor(colorOnSurfaceVariant);
            return;
        }

        boolean isUsbConnected = AutoDisableManager.isUsbConnected(context);
        if (isUsbConnected) {
            textAutoDisableStatus.setText(R.string.auto_lock_cable_connected);
            textAutoDisableStatus.setTextColor(usbAccent);
            return;
        }

        int remainingSeconds = AutoDisableManager.getRemainingSeconds(context);
        if (remainingSeconds > 0) {
            textAutoDisableStatus.setText(context.getString(R.string.auto_lock_unplugged_countdown,
                    AutoLockUtils.formatRemainingTime(remainingSeconds)));
            textAutoDisableStatus.setTextColor(colorError);
        } else if (remainingSeconds == 0) {
            textAutoDisableStatus.setText(R.string.auto_lock_unplugged_disabling);
            textAutoDisableStatus.setTextColor(colorError);
            AutoDisableManager.executeAutoDisable(context);
            if (listener != null) listener.onStateChanged();
        } else {
            textAutoDisableStatus.setText(R.string.auto_lock_armed_waiting_disconnect);
            textAutoDisableStatus.setTextColor(colorOnSurfaceVariant);
        }
    }

    private void applySwitchAccent(@Nullable MaterialSwitch sw,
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

    private void applySliderAccent(@Nullable Slider slider,
                                   int accent, int onAccent, int accentContainer) {
        if (slider == null) return;
        slider.setThumbTintList(ColorStateList.valueOf(accent));
        slider.setTrackActiveTintList(ColorStateList.valueOf(accent));
        slider.setTrackInactiveTintList(ColorStateList.valueOf(accentContainer));
        slider.setTickActiveTintList(ColorStateList.valueOf(onAccent));
        slider.setTickInactiveTintList(ColorStateList.valueOf(accent));
    }
}
