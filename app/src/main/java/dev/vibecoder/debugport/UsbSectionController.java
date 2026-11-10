package dev.vibecoder.debugport;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.interpolator.view.animation.FastOutSlowInInterpolator;
import androidx.transition.AutoTransition;
import androidx.transition.TransitionManager;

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

    private Boolean lastUsbAdbState = null;
    private ValueAnimator heroColorAnimator = null;
    private int currentHeroCardBg;
    private int currentSquircleBg;
    private int currentIconTint;
    private int currentTitleColor;
    private int currentSubtitleColor;
    private int currentSubstripIconTint;
    private int currentSubstripTextColor;

    private Boolean lastAutoDisableState = null;
    private ValueAnimator autoDisableColorAnimator = null;
    private int currentAutoDisableIconBg;
    private int currentAutoDisableIconTint;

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

        if (cardHero != null) {
            cardHero.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(@NonNull View v) {}

                @Override
                public void onViewDetachedFromWindow(@NonNull View v) {
                    if (heroColorAnimator != null) {
                        heroColorAnimator.cancel();
                        heroColorAnimator = null;
                    }
                }
            });
        }

        if (cardAutoDisableContainer != null) {
            cardAutoDisableContainer.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(@NonNull View v) {}

                @Override
                public void onViewDetachedFromWindow(@NonNull View v) {
                    if (autoDisableColorAnimator != null) {
                        autoDisableColorAnimator.cancel();
                        autoDisableColorAnimator = null;
                    }
                }
            });
        }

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
                if (switchAutoDisable != null && switchAutoDisable.isEnabled()) {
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
            });

            sliderTimeout.addOnSliderTouchListener(new Slider.OnSliderTouchListener() {
                @Override
                public void onStartTrackingTouch(@NonNull Slider slider) {}

                @Override
                public void onStopTrackingTouch(@NonNull Slider slider) {
                    if (!isSyncingSlider) {
                        int idx = Math.round(slider.getValue());
                        int mins = AutoDisableManager.getTimeoutForIndex(idx);
                        AutoDisableManager.setTimeoutMinutes(context, mins);
                        updateCountdown();
                    }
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

        DebugPortUiUtils.applySwitchAccent(switchHeroAdb, usbAccent, onUsbAccent,
                colorSurfaceContainerHighest, colorOutlineVariant, colorOutline);

        if (switchHeroAdb != null) {
            switchHeroAdb.setChecked(isUsbAdbOn);
        }

        final int targetHeroCardBg = isUsbAdbOn ? usbAccentContainer : colorSurfaceContainerHigh;
        final int targetSquircleBg = isUsbAdbOn ? usbAccent : colorSurfaceContainerHighest;
        final int targetIconTint = isUsbAdbOn ? onUsbAccent : colorOnSurfaceVariant;
        final int targetTitleColor = isUsbAdbOn ? onUsbAccentContainer : colorOnSurface;
        final int targetSubtitleColor = isUsbAdbOn ? onUsbAccentContainer : colorOnSurfaceVariant;
        final int targetSubstripIconTint = isUsbAdbOn
                ? onUsbAccentContainer
                : (allSystemsReady ? colorSecondary : colorError);
        final int targetSubstripTextColor = isUsbAdbOn ? onUsbAccentContainer : colorOnSurfaceVariant;

        if (textHeroTitle != null) {
            textHeroTitle.setText(R.string.hero_usb_title);
        }
        if (textHeroSubtitle != null) {
            textHeroSubtitle.setText(isUsbAdbOn ? R.string.hero_usb_on : R.string.hero_usb_off);
        }

        if (layoutHeroSubstrip != null) {
            layoutHeroSubstrip.setVisibility(View.VISIBLE);
            if (iconHeroSubstrip != null) {
                iconHeroSubstrip.setImageResource(allSystemsReady ? R.drawable.ic_check_circle : R.drawable.ic_error_outline);
            }
            if (textHeroSubstrip != null) {
                if (isUsbAdbOn) {
                    textHeroSubstrip.setText(allSystemsReady ? R.string.hero_usb_armed_ready : R.string.hero_usb_action_required);
                } else {
                    textHeroSubstrip.setText(allSystemsReady ? R.string.hero_usb_tap_to_enable : R.string.hero_usb_setup_required);
                }
            }
        }

        if (lastUsbAdbState == null) {
            applyHeroColors(targetHeroCardBg, targetSquircleBg, targetIconTint,
                    targetTitleColor, targetSubtitleColor, targetSubstripIconTint, targetSubstripTextColor);
            lastUsbAdbState = isUsbAdbOn;
        } else if (lastUsbAdbState != isUsbAdbOn) {
            if (heroColorAnimator != null) {
                heroColorAnimator.cancel();
            }

            final int fromHeroCardBg = currentHeroCardBg;
            final int fromSquircleBg = currentSquircleBg;
            final int fromIconTint = currentIconTint;
            final int fromTitleColor = currentTitleColor;
            final int fromSubtitleColor = currentSubtitleColor;
            final int fromSubstripIconTint = currentSubstripIconTint;
            final int fromSubstripTextColor = currentSubstripTextColor;

            final ArgbEvaluator evaluator = new ArgbEvaluator();
            heroColorAnimator = ValueAnimator.ofFloat(0f, 1f);
            heroColorAnimator.setDuration(250);
            heroColorAnimator.setInterpolator(new FastOutSlowInInterpolator());
            heroColorAnimator.addUpdateListener(animation -> {
                float fraction = animation.getAnimatedFraction();
                applyHeroColors(
                        (int) evaluator.evaluate(fraction, fromHeroCardBg, targetHeroCardBg),
                        (int) evaluator.evaluate(fraction, fromSquircleBg, targetSquircleBg),
                        (int) evaluator.evaluate(fraction, fromIconTint, targetIconTint),
                        (int) evaluator.evaluate(fraction, fromTitleColor, targetTitleColor),
                        (int) evaluator.evaluate(fraction, fromSubtitleColor, targetSubtitleColor),
                        (int) evaluator.evaluate(fraction, fromSubstripIconTint, targetSubstripIconTint),
                        (int) evaluator.evaluate(fraction, fromSubstripTextColor, targetSubstripTextColor)
                );
            });
            heroColorAnimator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    heroColorAnimator = null;
                }
            });
            heroColorAnimator.start();
            lastUsbAdbState = isUsbAdbOn;
        } else if (heroColorAnimator == null) {
            applyHeroColors(targetHeroCardBg, targetSquircleBg, targetIconTint,
                    targetTitleColor, targetSubtitleColor, targetSubstripIconTint, targetSubstripTextColor);
        }

        int subAccent = isUsbAdbOn ? usbAccent : colorSecondary;
        int subOnAccent = isUsbAdbOn ? onUsbAccent : colorOnSecondary;
        int subContainer = isUsbAdbOn ? usbAccentContainer : colorSecondaryContainer;
        int subOnContainer = isUsbAdbOn ? onUsbAccentContainer : colorOnSecondaryContainer;

        updateAutoDisableUi(subAccent, subOnAccent, subContainer, subOnContainer,
                colorSurfaceContainerHighest, colorOnSurfaceVariant, colorOutlineVariant, colorOutline);
    }

    private void applyHeroColors(int cardBg, int squircleBg, int iconTint,
                                 int titleColor, int subtitleColor,
                                 int substripIconTint, int substripTextColor) {
        currentHeroCardBg = cardBg;
        currentSquircleBg = squircleBg;
        currentIconTint = iconTint;
        currentTitleColor = titleColor;
        currentSubtitleColor = subtitleColor;
        currentSubstripIconTint = substripIconTint;
        currentSubstripTextColor = substripTextColor;

        if (cardHero != null) cardHero.setCardBackgroundColor(cardBg);
        if (cardIconSquircle != null) cardIconSquircle.setCardBackgroundColor(squircleBg);
        if (iconHeroAdb != null) iconHeroAdb.setColorFilter(iconTint);
        if (textHeroTitle != null) textHeroTitle.setTextColor(titleColor);
        if (textHeroSubtitle != null) textHeroSubtitle.setTextColor(subtitleColor);
        if (iconHeroSubstrip != null) iconHeroSubstrip.setColorFilter(substripIconTint);
        if (textHeroSubstrip != null) textHeroSubstrip.setTextColor(substripTextColor);
    }

    private void updateAutoDisableUi(int accent, int onAccent, int accentContainer, int onAccentContainer,
                                     int colorSurfaceContainerHighest, int colorOnSurfaceVariant,
                                     int colorOutlineVariant, int colorOutline) {
        if (switchAutoDisable == null) return;

        boolean isAutoDisableOn = AutoDisableManager.isAutoDisableEnabled(context);

        DebugPortUiUtils.applySwitchAccent(switchAutoDisable, accent, onAccent,
                colorSurfaceContainerHighest, colorOutlineVariant, colorOutline);
        DebugPortUiUtils.applySliderAccent(sliderTimeout, accent, onAccent, accentContainer);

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

        final int targetAutoDisableIconBg = isAutoDisableOn ? accentContainer : colorSurfaceContainerHighest;
        final int targetAutoDisableIconTint = isAutoDisableOn ? onAccentContainer : colorOnSurfaceVariant;

        if (lastAutoDisableState == null) {
            if (layoutAutoDisableDetails != null) {
                layoutAutoDisableDetails.setVisibility(isAutoDisableOn ? View.VISIBLE : View.GONE);
            }
            if (cardIconAutoDisable != null) cardIconAutoDisable.setCardBackgroundColor(targetAutoDisableIconBg);
            if (iconAutoDisable != null) iconAutoDisable.setColorFilter(targetAutoDisableIconTint);
            currentAutoDisableIconBg = targetAutoDisableIconBg;
            currentAutoDisableIconTint = targetAutoDisableIconTint;
            lastAutoDisableState = isAutoDisableOn;
        } else if (lastAutoDisableState != isAutoDisableOn) {
            if (cardAutoDisableContainer != null && cardAutoDisableContainer.getParent() instanceof ViewGroup) {
                AutoTransition transition = new AutoTransition();
                transition.setOrdering(AutoTransition.ORDERING_TOGETHER);
                transition.setDuration(250);
                transition.setInterpolator(new FastOutSlowInInterpolator());
                TransitionManager.beginDelayedTransition((ViewGroup) cardAutoDisableContainer.getParent(), transition);
            }
            if (layoutAutoDisableDetails != null) {
                layoutAutoDisableDetails.setVisibility(isAutoDisableOn ? View.VISIBLE : View.GONE);
            }

            if (autoDisableColorAnimator != null) {
                autoDisableColorAnimator.cancel();
            }
            final int fromBg = currentAutoDisableIconBg;
            final int fromTint = currentAutoDisableIconTint;
            final ArgbEvaluator evaluator = new ArgbEvaluator();
            autoDisableColorAnimator = ValueAnimator.ofFloat(0f, 1f);
            autoDisableColorAnimator.setDuration(250);
            autoDisableColorAnimator.setInterpolator(new FastOutSlowInInterpolator());
            autoDisableColorAnimator.addUpdateListener(anim -> {
                float frac = anim.getAnimatedFraction();
                currentAutoDisableIconBg = (int) evaluator.evaluate(frac, fromBg, targetAutoDisableIconBg);
                currentAutoDisableIconTint = (int) evaluator.evaluate(frac, fromTint, targetAutoDisableIconTint);
                if (cardIconAutoDisable != null) cardIconAutoDisable.setCardBackgroundColor(currentAutoDisableIconBg);
                if (iconAutoDisable != null) iconAutoDisable.setColorFilter(currentAutoDisableIconTint);
            });
            autoDisableColorAnimator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    autoDisableColorAnimator = null;
                }
            });
            autoDisableColorAnimator.start();
            lastAutoDisableState = isAutoDisableOn;
        } else if (autoDisableColorAnimator == null) {
            if (cardIconAutoDisable != null) cardIconAutoDisable.setCardBackgroundColor(targetAutoDisableIconBg);
            if (iconAutoDisable != null) iconAutoDisable.setColorFilter(targetAutoDisableIconTint);
            currentAutoDisableIconBg = targetAutoDisableIconBg;
            currentAutoDisableIconTint = targetAutoDisableIconTint;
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
}
