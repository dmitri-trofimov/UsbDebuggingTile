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
import com.google.android.material.shape.ShapeAppearanceModel;
import com.google.android.material.slider.Slider;

/**
 * Encapsulates the UI presentation and interactions for Wireless Debugging,
 * live mDNS Endpoint card, and Wireless Session Auto-Lock.
 */
public class WirelessSectionController {

    public interface Listener {
        void onWirelessToggleRequested();
        void onRequestNotificationPermission();
        void onOpenWirelessSettingsRequested();
        void onShowAutoLockHelpRequested();
        void onCopyToClipboard(String text, String message);
        void onShareText(String text, String title);
        void onShowSnackbar(String message);
        void onStateChanged();
    }

    private final Context context;
    private final Listener listener;

    private final MaterialCardView cardWirelessHero;
    private final MaterialCardView cardWirelessIconSquircle;
    private final ImageView iconWirelessHeroAdb;
    private final TextView textWirelessHeroTitle;
    private final TextView textWirelessHeroSubtitle;
    private final MaterialSwitch switchWirelessHeroAdb;
    private final View layoutWirelessHeroSubstrip;
    private final ImageView iconWirelessHeroSubstrip;
    private final TextView textWirelessHeroSubstrip;

    private final MaterialCardView cardWirelessEndpoint;
    private final TextView textWirelessEndpoint;
    private final TextView textWirelessEndpointSub;
    private final View btnWirelessCopy;
    private final View btnWirelessShare;
    private final View btnWirelessPairSettings;

    private final MaterialCardView cardWirelessKeepAliveContainer;
    private final MaterialCardView cardIconWirelessKeepAlive;
    private final ImageView iconWirelessKeepAlive;
    private final View layoutWirelessKeepAliveHeader;
    private final MaterialSwitch switchWirelessKeepAlive;
    private final View layoutWirelessKeepAliveDetails;
    private final View layoutWirelessAutoRecoverRow;
    private final MaterialSwitch switchWirelessAutoRecover;
    private final TextView textWirelessKeepAliveStatus;

    private final MaterialCardView cardWirelessAutoDisableContainer;
    private final MaterialCardView cardIconWirelessAutoDisable;
    private final ImageView iconWirelessAutoDisable;
    private final View layoutWirelessAutoDisableHeader;
    private final MaterialSwitch switchWirelessAutoDisable;
    private final View layoutWirelessAutoDisableDetails;
    private final Slider sliderWirelessTimeout;
    private final MaterialCardView badgeWirelessTimeoutValue;
    private final TextView textWirelessTimeoutValue;
    private final TextView textWirelessAutoDisableStatus;

    private boolean isSyncingSlider = false;
    private String currentWifiIp = null;
    private int currentWifiPort = -1;

    private Boolean lastWirelessAdbState = null;
    private ValueAnimator heroColorAnimator = null;
    private int currentHeroCardBg;
    private int currentSquircleBg;
    private int currentIconTint;
    private int currentTitleColor;
    private int currentSubtitleColor;
    private int currentSubstripIconTint;
    private int currentSubstripTextColor;

    private Boolean lastWirelessKeepAliveState = null;
    private ValueAnimator wirelessKeepAliveColorAnimator = null;
    private int currentWirelessKeepAliveIconBg;
    private int currentWirelessKeepAliveIconTint;

    private Boolean lastWirelessAutoDisableState = null;
    private ValueAnimator wirelessAutoDisableColorAnimator = null;
    private int currentWirelessAutoDisableIconBg;
    private int currentWirelessAutoDisableIconTint;

    public WirelessSectionController(View root, Listener listener) {
        this.context = root.getContext();
        this.listener = listener;

        cardWirelessHero = root.findViewById(R.id.cardWirelessHero);
        cardWirelessIconSquircle = root.findViewById(R.id.cardWirelessIconSquircle);
        iconWirelessHeroAdb = root.findViewById(R.id.iconWirelessHeroAdb);
        textWirelessHeroTitle = root.findViewById(R.id.textWirelessHeroTitle);
        textWirelessHeroSubtitle = root.findViewById(R.id.textWirelessHeroSubtitle);
        switchWirelessHeroAdb = root.findViewById(R.id.switchWirelessHeroAdb);
        layoutWirelessHeroSubstrip = root.findViewById(R.id.layoutWirelessHeroSubstrip);
        iconWirelessHeroSubstrip = root.findViewById(R.id.iconWirelessHeroSubstrip);
        textWirelessHeroSubstrip = root.findViewById(R.id.textWirelessHeroSubstrip);

        cardWirelessEndpoint = root.findViewById(R.id.cardWirelessEndpoint);
        textWirelessEndpoint = root.findViewById(R.id.textWirelessEndpoint);
        textWirelessEndpointSub = root.findViewById(R.id.textWirelessEndpointSub);
        btnWirelessCopy = root.findViewById(R.id.btnWirelessCopy);
        btnWirelessShare = root.findViewById(R.id.btnWirelessShare);
        btnWirelessPairSettings = root.findViewById(R.id.btnWirelessPairSettings);

        cardWirelessKeepAliveContainer = root.findViewById(R.id.cardWirelessKeepAliveContainer);
        cardIconWirelessKeepAlive = root.findViewById(R.id.cardIconWirelessKeepAlive);
        iconWirelessKeepAlive = root.findViewById(R.id.iconWirelessKeepAlive);
        layoutWirelessKeepAliveHeader = root.findViewById(R.id.layoutWirelessKeepAliveHeader);
        switchWirelessKeepAlive = root.findViewById(R.id.switchWirelessKeepAlive);
        layoutWirelessKeepAliveDetails = root.findViewById(R.id.layoutWirelessKeepAliveDetails);
        layoutWirelessAutoRecoverRow = root.findViewById(R.id.layoutWirelessAutoRecoverRow);
        switchWirelessAutoRecover = root.findViewById(R.id.switchWirelessAutoRecover);
        textWirelessKeepAliveStatus = root.findViewById(R.id.textWirelessKeepAliveStatus);

        cardWirelessAutoDisableContainer = root.findViewById(R.id.cardWirelessAutoDisableContainer);
        cardIconWirelessAutoDisable = root.findViewById(R.id.cardIconWirelessAutoDisable);
        iconWirelessAutoDisable = root.findViewById(R.id.iconWirelessAutoDisable);
        layoutWirelessAutoDisableHeader = root.findViewById(R.id.layoutWirelessAutoDisableHeader);
        switchWirelessAutoDisable = root.findViewById(R.id.switchWirelessAutoDisable);
        layoutWirelessAutoDisableDetails = root.findViewById(R.id.layoutWirelessAutoDisableDetails);
        sliderWirelessTimeout = root.findViewById(R.id.sliderWirelessTimeout);
        badgeWirelessTimeoutValue = root.findViewById(R.id.badgeWirelessTimeoutValue);
        textWirelessTimeoutValue = root.findViewById(R.id.textWirelessTimeoutValue);
        textWirelessAutoDisableStatus = root.findViewById(R.id.textWirelessAutoDisableStatus);

        if (cardWirelessHero != null) {
            cardWirelessHero.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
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

        if (cardWirelessKeepAliveContainer != null) {
            cardWirelessKeepAliveContainer.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(@NonNull View v) {}

                @Override
                public void onViewDetachedFromWindow(@NonNull View v) {
                    if (wirelessKeepAliveColorAnimator != null) {
                        wirelessKeepAliveColorAnimator.cancel();
                        wirelessKeepAliveColorAnimator = null;
                    }
                }
            });
        }

        if (cardWirelessAutoDisableContainer != null) {
            cardWirelessAutoDisableContainer.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(@NonNull View v) {}

                @Override
                public void onViewDetachedFromWindow(@NonNull View v) {
                    if (wirelessAutoDisableColorAnimator != null) {
                        wirelessAutoDisableColorAnimator.cancel();
                        wirelessAutoDisableColorAnimator = null;
                    }
                }
            });
        }

        setupListeners(root);
    }

    private void setupListeners(View root) {
        if (switchWirelessHeroAdb != null) switchWirelessHeroAdb.setThumbIconDrawable(null);
        if (switchWirelessKeepAlive != null) switchWirelessKeepAlive.setThumbIconDrawable(null);
        if (switchWirelessAutoRecover != null) switchWirelessAutoRecover.setThumbIconDrawable(null);
        if (switchWirelessAutoDisable != null) switchWirelessAutoDisable.setThumbIconDrawable(null);

        if (layoutWirelessKeepAliveHeader != null) {
            layoutWirelessKeepAliveHeader.setOnClickListener(v -> {
                if (switchWirelessKeepAlive != null && switchWirelessKeepAlive.isEnabled()) {
                    switchWirelessKeepAlive.toggle();
                }
            });
        }

        if (layoutWirelessAutoRecoverRow != null) {
            layoutWirelessAutoRecoverRow.setOnClickListener(v -> {
                if (switchWirelessAutoRecover != null && switchWirelessAutoRecover.isEnabled()) {
                    switchWirelessAutoRecover.toggle();
                }
            });
        }

        if (cardWirelessHero != null) {
            cardWirelessHero.setOnClickListener(v -> {
                if (listener != null) listener.onWirelessToggleRequested();
            });
        }

        View btnHelp = root.findViewById(R.id.btnWirelessAutoLockHelp);
        if (btnHelp != null) {
            btnHelp.setOnClickListener(v -> {
                if (listener != null) listener.onShowAutoLockHelpRequested();
            });
        }

        if (btnWirelessCopy != null) {
            btnWirelessCopy.setOnClickListener(v -> {
                String cmd = getWirelessConnectCommand();
                if (listener != null) {
                    if (cmd != null) {
                        listener.onCopyToClipboard(cmd, "Copied: " + cmd);
                    } else {
                        listener.onShowSnackbar(context.getString(R.string.wireless_endpoint_discovering_port));
                    }
                }
            });
        }

        if (btnWirelessShare != null) {
            btnWirelessShare.setOnClickListener(v -> {
                String cmd = getWirelessConnectCommand();
                if (listener != null) {
                    if (cmd != null) {
                        listener.onShareText(cmd, "Share ADB Connect Command to PC");
                    } else {
                        listener.onShowSnackbar(context.getString(R.string.wireless_endpoint_discovering_port));
                    }
                }
            });
        }

        if (btnWirelessPairSettings != null) {
            btnWirelessPairSettings.setOnClickListener(v -> {
                if (listener != null) listener.onOpenWirelessSettingsRequested();
            });
        }

        if (layoutWirelessAutoDisableHeader != null) {
            layoutWirelessAutoDisableHeader.setOnClickListener(v -> {
                if (switchWirelessAutoDisable != null && switchWirelessAutoDisable.isEnabled()) {
                    switchWirelessAutoDisable.toggle();
                }
            });
        }

        if (sliderWirelessTimeout != null) {
            sliderWirelessTimeout.setLabelFormatter(value -> {
                int idx = Math.round(value);
                int mins = WirelessAutoDisableManager.getTimeoutForIndex(idx);
                return WirelessAutoDisableManager.formatTimeoutShort(mins);
            });

            sliderWirelessTimeout.addOnChangeListener((slider, value, fromUser) -> {
                int idx = Math.round(value);
                int mins = WirelessAutoDisableManager.getTimeoutForIndex(idx);
                if (textWirelessTimeoutValue != null) {
                    textWirelessTimeoutValue.setText(WirelessAutoDisableManager.formatTimeout(mins));
                }
            });

            sliderWirelessTimeout.addOnSliderTouchListener(new Slider.OnSliderTouchListener() {
                @Override
                public void onStartTrackingTouch(@NonNull Slider slider) {}

                @Override
                public void onStopTrackingTouch(@NonNull Slider slider) {
                    if (!isSyncingSlider) {
                        int idx = Math.round(slider.getValue());
                        int mins = WirelessAutoDisableManager.getTimeoutForIndex(idx);
                        WirelessAutoDisableManager.setTimeoutMinutes(context, mins);
                        updateCountdown();
                    }
                }
            });
        }
    }

    public MaterialCardView getCardWirelessHero() {
        return cardWirelessHero;
    }

    public void setEndpoint(String ipAddress, int port) {
        this.currentWifiIp = ipAddress;
        this.currentWifiPort = port;
        updateEndpointUi();
    }

    public String getWirelessConnectCommand() {
        if (currentWifiPort <= 0) {
            return null;
        }
        String ip = currentWifiIp != null ? currentWifiIp : AdbSettingsHelper.getWifiIpAddress(context);
        if (ip == null || ip.trim().isEmpty()) return null;
        ip = AutoLockUtils.formatHostAddress(ip);
        return "adb connect " + ip + ":" + currentWifiPort;
    }

    public void updateUi(boolean isWirelessOn, boolean isWifiConnected, boolean allSystemsReady) {
        boolean isSupported = AdbSettingsHelper.isWirelessAdbSupported();

        int wirelessAccent = ContextCompat.getColor(context, R.color.wireless_accent);
        int onWirelessAccent = ContextCompat.getColor(context, R.color.on_wireless_accent);
        int wirelessAccentContainer = ContextCompat.getColor(context, R.color.wireless_accent_container);
        int onWirelessAccentContainer = ContextCompat.getColor(context, R.color.on_wireless_accent_container);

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

        DebugPortUiUtils.applySwitchAccent(switchWirelessHeroAdb, wirelessAccent, onWirelessAccent,
                colorSurfaceContainerHighest, colorOutlineVariant, colorOutline);

        if (!isSupported) {
            if (cardWirelessHero != null) {
                cardWirelessHero.setShapeAppearanceModel(
                        ShapeAppearanceModel.builder(context, 0, R.style.ShapeAppearanceOverlay_DebugPort_SegmentSingle).build()
                );
                cardWirelessHero.setCardBackgroundColor(colorSurfaceContainerHigh);
            }
            if (textWirelessHeroTitle != null) textWirelessHeroTitle.setTextColor(colorOnSurfaceVariant);
            if (textWirelessHeroSubtitle != null) {
                textWirelessHeroSubtitle.setTextColor(colorOnSurfaceVariant);
                textWirelessHeroSubtitle.setText(R.string.hero_wireless_unsupported);
            }
            if (switchWirelessHeroAdb != null) {
                switchWirelessHeroAdb.setChecked(false);
                switchWirelessHeroAdb.setEnabled(false);
            }
            if (layoutWirelessHeroSubstrip != null) layoutWirelessHeroSubstrip.setVisibility(View.GONE);
            if (cardWirelessEndpoint != null) cardWirelessEndpoint.setVisibility(View.GONE);
            if (cardWirelessKeepAliveContainer != null) cardWirelessKeepAliveContainer.setVisibility(View.GONE);
            if (cardWirelessAutoDisableContainer != null) cardWirelessAutoDisableContainer.setVisibility(View.GONE);
            return;
        }

        if (switchWirelessHeroAdb != null) {
            switchWirelessHeroAdb.setChecked(isWirelessOn);
        }

        final int targetHeroCardBg = isWirelessOn ? wirelessAccentContainer : colorSurfaceContainerHigh;
        final int targetSquircleBg = isWirelessOn ? wirelessAccent : colorSurfaceContainerHighest;
        final int targetIconTint = isWirelessOn ? onWirelessAccent : colorOnSurfaceVariant;
        final int targetTitleColor = isWirelessOn ? onWirelessAccentContainer : colorOnSurface;
        final int targetSubtitleColor = isWirelessOn ? onWirelessAccentContainer : colorOnSurfaceVariant;
        final int targetSubstripIconTint;
        if (isWirelessOn) {
            targetSubstripIconTint = onWirelessAccentContainer;
        } else if (!allSystemsReady) {
            targetSubstripIconTint = colorError;
        } else if (!isWifiConnected) {
            targetSubstripIconTint = colorOnSurfaceVariant;
        } else {
            targetSubstripIconTint = colorSecondary;
        }
        final int targetSubstripTextColor = isWirelessOn ? onWirelessAccentContainer : colorOnSurfaceVariant;

        if (textWirelessHeroTitle != null) {
            textWirelessHeroTitle.setText(R.string.hero_wireless_title);
        }
        if (textWirelessHeroSubtitle != null) {
            if (isWirelessOn) {
                textWirelessHeroSubtitle.setText(R.string.hero_wireless_on);
            } else {
                textWirelessHeroSubtitle.setText(isWifiConnected
                        ? context.getString(R.string.hero_wireless_off_ready)
                        : context.getString(R.string.hero_wireless_off_no_wifi));
            }
        }

        if (layoutWirelessHeroSubstrip != null) {
            layoutWirelessHeroSubstrip.setVisibility(View.VISIBLE);
            if (isWirelessOn) {
                if (iconWirelessHeroSubstrip != null) {
                    iconWirelessHeroSubstrip.setImageResource(allSystemsReady ? R.drawable.ic_check_circle : R.drawable.ic_error_outline);
                }
                if (textWirelessHeroSubstrip != null) {
                    textWirelessHeroSubstrip.setText(allSystemsReady ? R.string.hero_wireless_substrip_active : R.string.hero_wireless_substrip_action);
                }
            } else {
                if (!allSystemsReady) {
                    if (iconWirelessHeroSubstrip != null) iconWirelessHeroSubstrip.setImageResource(R.drawable.ic_error_outline);
                    if (textWirelessHeroSubstrip != null) textWirelessHeroSubstrip.setText(R.string.hero_wireless_substrip_setup);
                } else if (!isWifiConnected) {
                    if (iconWirelessHeroSubstrip != null) iconWirelessHeroSubstrip.setImageResource(R.drawable.ic_error_outline);
                    if (textWirelessHeroSubstrip != null) textWirelessHeroSubstrip.setText(R.string.hero_wireless_substrip_need_wifi);
                } else {
                    if (iconWirelessHeroSubstrip != null) iconWirelessHeroSubstrip.setImageResource(R.drawable.ic_check_circle);
                    if (textWirelessHeroSubstrip != null) textWirelessHeroSubstrip.setText(R.string.hero_wireless_substrip_tap_to_enable);
                }
            }
        }

        if (lastWirelessAdbState == null) {
            if (cardWirelessEndpoint != null) {
                cardWirelessEndpoint.setVisibility(isWirelessOn ? View.VISIBLE : View.GONE);
                if (isWirelessOn) {
                    updateEndpointUi();
                }
            }
            applyHeroColors(targetHeroCardBg, targetSquircleBg, targetIconTint,
                    targetTitleColor, targetSubtitleColor, targetSubstripIconTint, targetSubstripTextColor);
            lastWirelessAdbState = isWirelessOn;
        } else if (lastWirelessAdbState != isWirelessOn) {
            if (cardWirelessHero != null && cardWirelessHero.getParent() instanceof ViewGroup) {
                AutoTransition layoutTransition = new AutoTransition();
                layoutTransition.setOrdering(AutoTransition.ORDERING_TOGETHER);
                layoutTransition.setDuration(250);
                layoutTransition.setInterpolator(new FastOutSlowInInterpolator());
                TransitionManager.beginDelayedTransition((ViewGroup) cardWirelessHero.getParent(), layoutTransition);
            }
            if (cardWirelessEndpoint != null) {
                cardWirelessEndpoint.setVisibility(isWirelessOn ? View.VISIBLE : View.GONE);
                if (isWirelessOn) {
                    updateEndpointUi();
                }
            }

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
            lastWirelessAdbState = isWirelessOn;
        } else if (heroColorAnimator == null) {
            if (cardWirelessEndpoint != null) {
                cardWirelessEndpoint.setVisibility(isWirelessOn ? View.VISIBLE : View.GONE);
                if (isWirelessOn) {
                    updateEndpointUi();
                }
            }
            applyHeroColors(targetHeroCardBg, targetSquircleBg, targetIconTint,
                    targetTitleColor, targetSubtitleColor, targetSubstripIconTint, targetSubstripTextColor);
        }

        int subAccent = isWirelessOn ? wirelessAccent : colorSecondary;
        int subOnAccent = isWirelessOn ? onWirelessAccent : colorOnSecondary;
        int subContainer = isWirelessOn ? wirelessAccentContainer : colorSecondaryContainer;
        int subOnContainer = isWirelessOn ? onWirelessAccentContainer : colorOnSecondaryContainer;

        updateKeepAliveUi(isWirelessOn, wirelessAccent, subAccent, subOnAccent, subContainer, subOnContainer,
                colorSurfaceContainerHighest, colorOnSurfaceVariant, colorOutlineVariant, colorOutline, colorError);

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

        if (cardWirelessHero != null) cardWirelessHero.setCardBackgroundColor(cardBg);
        if (cardWirelessIconSquircle != null) cardWirelessIconSquircle.setCardBackgroundColor(squircleBg);
        if (iconWirelessHeroAdb != null) iconWirelessHeroAdb.setColorFilter(iconTint);
        if (textWirelessHeroTitle != null) textWirelessHeroTitle.setTextColor(titleColor);
        if (textWirelessHeroSubtitle != null) textWirelessHeroSubtitle.setTextColor(subtitleColor);
        if (iconWirelessHeroSubstrip != null) iconWirelessHeroSubstrip.setColorFilter(substripIconTint);
        if (textWirelessHeroSubstrip != null) textWirelessHeroSubstrip.setTextColor(substripTextColor);
    }

    public void updateEndpointUi() {
        if (textWirelessEndpoint == null || textWirelessEndpointSub == null) return;

        String ip = currentWifiIp != null ? currentWifiIp : AdbSettingsHelper.getWifiIpAddress(context);
        if (ip == null || ip.trim().isEmpty()) {
            textWirelessEndpoint.setText(R.string.wireless_endpoint_waiting_ip);
            textWirelessEndpointSub.setText(R.string.wireless_endpoint_check_wifi);
            return;
        }
        ip = AutoLockUtils.formatHostAddress(ip);

        if (currentWifiPort > 0) {
            String endpoint = ip + ":" + currentWifiPort;
            textWirelessEndpoint.setText(endpoint);
            textWirelessEndpointSub.setText(context.getString(R.string.adb_connect_cmd, endpoint));
        } else {
            textWirelessEndpoint.setText(context.getString(R.string.wireless_endpoint_resolving_port, ip));
            textWirelessEndpointSub.setText(R.string.wireless_endpoint_discovering_port);
        }
    }

    private void updateKeepAliveUi(boolean isWirelessOn, int wirelessAccent,
                                   int accent, int onAccent, int accentContainer, int onAccentContainer,
                                   int colorSurfaceContainerHighest, int colorOnSurfaceVariant,
                                   int colorOutlineVariant, int colorOutline, int colorError) {
        if (switchWirelessKeepAlive == null) return;

        boolean isKeepAliveOn = WirelessKeepAliveManager.isKeepAliveEnabled(context);
        boolean isAutoRecoverOn = WirelessKeepAliveManager.isAutoRecoverEnabled(context);

        DebugPortUiUtils.applySwitchAccent(switchWirelessKeepAlive, accent, onAccent,
                colorSurfaceContainerHighest, colorOutlineVariant, colorOutline);
        DebugPortUiUtils.applySwitchAccent(switchWirelessAutoRecover, accent, onAccent,
                colorSurfaceContainerHighest, colorOutlineVariant, colorOutline);

        switchWirelessKeepAlive.setOnCheckedChangeListener(null);
        switchWirelessKeepAlive.setChecked(isKeepAliveOn);
        switchWirelessKeepAlive.setOnCheckedChangeListener((buttonView, isChecked) -> {
            WirelessKeepAliveManager.setKeepAliveEnabled(context, isChecked);
            if (isChecked && listener != null) {
                listener.onRequestNotificationPermission();
            }
            if (listener != null) {
                listener.onStateChanged();
            }
        });

        if (switchWirelessAutoRecover != null) {
            switchWirelessAutoRecover.setEnabled(isKeepAliveOn);
            switchWirelessAutoRecover.setOnCheckedChangeListener(null);
            switchWirelessAutoRecover.setChecked(isAutoRecoverOn);
            switchWirelessAutoRecover.setOnCheckedChangeListener((buttonView, isChecked) -> {
                WirelessKeepAliveManager.setAutoRecoverEnabled(context, isChecked);
                if (listener != null) {
                    listener.onStateChanged();
                }
            });
        }

        final int targetIconBg = isKeepAliveOn ? accentContainer : colorSurfaceContainerHighest;
        final int targetIconTint = isKeepAliveOn ? onAccentContainer : colorOnSurfaceVariant;

        if (lastWirelessKeepAliveState == null) {
            if (layoutWirelessKeepAliveDetails != null) {
                layoutWirelessKeepAliveDetails.setVisibility(isKeepAliveOn ? View.VISIBLE : View.GONE);
            }
            if (cardIconWirelessKeepAlive != null) cardIconWirelessKeepAlive.setCardBackgroundColor(targetIconBg);
            if (iconWirelessKeepAlive != null) iconWirelessKeepAlive.setColorFilter(targetIconTint);
            currentWirelessKeepAliveIconBg = targetIconBg;
            currentWirelessKeepAliveIconTint = targetIconTint;
            lastWirelessKeepAliveState = isKeepAliveOn;
        } else if (lastWirelessKeepAliveState != isKeepAliveOn) {
            if (cardWirelessKeepAliveContainer != null && cardWirelessKeepAliveContainer.getParent() instanceof ViewGroup) {
                AutoTransition transition = new AutoTransition();
                transition.setOrdering(AutoTransition.ORDERING_TOGETHER);
                transition.setDuration(250);
                transition.setInterpolator(new FastOutSlowInInterpolator());
                TransitionManager.beginDelayedTransition((ViewGroup) cardWirelessKeepAliveContainer.getParent(), transition);
            }
            if (layoutWirelessKeepAliveDetails != null) {
                layoutWirelessKeepAliveDetails.setVisibility(isKeepAliveOn ? View.VISIBLE : View.GONE);
            }
            if (wirelessKeepAliveColorAnimator != null) {
                wirelessKeepAliveColorAnimator.cancel();
            }
            final int fromBg = currentWirelessKeepAliveIconBg;
            final int fromTint = currentWirelessKeepAliveIconTint;
            final ArgbEvaluator evaluator = new ArgbEvaluator();
            wirelessKeepAliveColorAnimator = ValueAnimator.ofFloat(0f, 1f);
            wirelessKeepAliveColorAnimator.setDuration(250);
            wirelessKeepAliveColorAnimator.setInterpolator(new FastOutSlowInInterpolator());
            wirelessKeepAliveColorAnimator.addUpdateListener(anim -> {
                float frac = anim.getAnimatedFraction();
                currentWirelessKeepAliveIconBg = (int) evaluator.evaluate(frac, fromBg, targetIconBg);
                currentWirelessKeepAliveIconTint = (int) evaluator.evaluate(frac, fromTint, targetIconTint);
                if (cardIconWirelessKeepAlive != null) cardIconWirelessKeepAlive.setCardBackgroundColor(currentWirelessKeepAliveIconBg);
                if (iconWirelessKeepAlive != null) iconWirelessKeepAlive.setColorFilter(currentWirelessKeepAliveIconTint);
            });
            wirelessKeepAliveColorAnimator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    wirelessKeepAliveColorAnimator = null;
                }
            });
            wirelessKeepAliveColorAnimator.start();
            lastWirelessKeepAliveState = isKeepAliveOn;
        } else if (wirelessKeepAliveColorAnimator == null) {
            if (cardIconWirelessKeepAlive != null) cardIconWirelessKeepAlive.setCardBackgroundColor(targetIconBg);
            if (iconWirelessKeepAlive != null) iconWirelessKeepAlive.setColorFilter(targetIconTint);
            currentWirelessKeepAliveIconBg = targetIconBg;
            currentWirelessKeepAliveIconTint = targetIconTint;
        }

        if (textWirelessKeepAliveStatus != null) {
            boolean unrestricted = WirelessKeepAliveManager.isIgnoringBatteryOptimizations(context);
            if (isWirelessOn && isKeepAliveOn) {
                if (WirelessKeepAliveService.isFgsStartBlocked()) {
                    textWirelessKeepAliveStatus.setText(R.string.wireless_keep_alive_status_blocked);
                    textWirelessKeepAliveStatus.setTextColor(colorError);
                } else {
                    textWirelessKeepAliveStatus.setText(unrestricted
                            ? R.string.wireless_keep_alive_status_active
                            : R.string.wireless_keep_alive_status_active_battery_hint);
                    textWirelessKeepAliveStatus.setTextColor(unrestricted ? wirelessAccent : colorOnSurfaceVariant);
                }
            } else {
                textWirelessKeepAliveStatus.setText(unrestricted
                        ? R.string.wireless_keep_alive_status_armed
                        : R.string.wireless_keep_alive_status_armed_battery_hint);
                textWirelessKeepAliveStatus.setTextColor(colorOnSurfaceVariant);
            }
        }
    }

    private void updateAutoDisableUi(int accent, int onAccent, int accentContainer, int onAccentContainer,
                                     int colorSurfaceContainerHighest, int colorOnSurfaceVariant,
                                     int colorOutlineVariant, int colorOutline) {
        if (switchWirelessAutoDisable == null) return;

        boolean isAutoDisableOn = WirelessAutoDisableManager.isAutoDisableEnabled(context);

        DebugPortUiUtils.applySwitchAccent(switchWirelessAutoDisable, accent, onAccent,
                colorSurfaceContainerHighest, colorOutlineVariant, colorOutline);
        DebugPortUiUtils.applySliderAccent(sliderWirelessTimeout, accent, onAccent, accentContainer);

        if (badgeWirelessTimeoutValue != null) badgeWirelessTimeoutValue.setCardBackgroundColor(accentContainer);
        if (textWirelessTimeoutValue != null) textWirelessTimeoutValue.setTextColor(onAccentContainer);

        switchWirelessAutoDisable.setOnCheckedChangeListener(null);
        switchWirelessAutoDisable.setChecked(isAutoDisableOn);
        switchWirelessAutoDisable.setOnCheckedChangeListener((buttonView, isChecked) -> {
            WirelessAutoDisableManager.setAutoDisableEnabled(context, isChecked);
            if (isChecked && listener != null) {
                listener.onRequestNotificationPermission();
            }
            if (listener != null) {
                listener.onStateChanged();
            }
        });

        final int targetAutoDisableIconBg = isAutoDisableOn ? accentContainer : colorSurfaceContainerHighest;
        final int targetAutoDisableIconTint = isAutoDisableOn ? onAccentContainer : colorOnSurfaceVariant;

        if (lastWirelessAutoDisableState == null) {
            if (layoutWirelessAutoDisableDetails != null) {
                layoutWirelessAutoDisableDetails.setVisibility(isAutoDisableOn ? View.VISIBLE : View.GONE);
            }
            if (cardIconWirelessAutoDisable != null) cardIconWirelessAutoDisable.setCardBackgroundColor(targetAutoDisableIconBg);
            if (iconWirelessAutoDisable != null) iconWirelessAutoDisable.setColorFilter(targetAutoDisableIconTint);
            currentWirelessAutoDisableIconBg = targetAutoDisableIconBg;
            currentWirelessAutoDisableIconTint = targetAutoDisableIconTint;
            lastWirelessAutoDisableState = isAutoDisableOn;
        } else if (lastWirelessAutoDisableState != isAutoDisableOn) {
            if (cardWirelessAutoDisableContainer != null && cardWirelessAutoDisableContainer.getParent() instanceof ViewGroup) {
                AutoTransition transition = new AutoTransition();
                transition.setOrdering(AutoTransition.ORDERING_TOGETHER);
                transition.setDuration(250);
                transition.setInterpolator(new FastOutSlowInInterpolator());
                TransitionManager.beginDelayedTransition((ViewGroup) cardWirelessAutoDisableContainer.getParent(), transition);
            }
            if (layoutWirelessAutoDisableDetails != null) {
                layoutWirelessAutoDisableDetails.setVisibility(isAutoDisableOn ? View.VISIBLE : View.GONE);
            }

            if (wirelessAutoDisableColorAnimator != null) {
                wirelessAutoDisableColorAnimator.cancel();
            }
            final int fromBg = currentWirelessAutoDisableIconBg;
            final int fromTint = currentWirelessAutoDisableIconTint;
            final ArgbEvaluator evaluator = new ArgbEvaluator();
            wirelessAutoDisableColorAnimator = ValueAnimator.ofFloat(0f, 1f);
            wirelessAutoDisableColorAnimator.setDuration(250);
            wirelessAutoDisableColorAnimator.setInterpolator(new FastOutSlowInInterpolator());
            wirelessAutoDisableColorAnimator.addUpdateListener(anim -> {
                float frac = anim.getAnimatedFraction();
                currentWirelessAutoDisableIconBg = (int) evaluator.evaluate(frac, fromBg, targetAutoDisableIconBg);
                currentWirelessAutoDisableIconTint = (int) evaluator.evaluate(frac, fromTint, targetAutoDisableIconTint);
                if (cardIconWirelessAutoDisable != null) cardIconWirelessAutoDisable.setCardBackgroundColor(currentWirelessAutoDisableIconBg);
                if (iconWirelessAutoDisable != null) iconWirelessAutoDisable.setColorFilter(currentWirelessAutoDisableIconTint);
            });
            wirelessAutoDisableColorAnimator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    wirelessAutoDisableColorAnimator = null;
                }
            });
            wirelessAutoDisableColorAnimator.start();
            lastWirelessAutoDisableState = isAutoDisableOn;
        } else if (wirelessAutoDisableColorAnimator == null) {
            if (cardIconWirelessAutoDisable != null) cardIconWirelessAutoDisable.setCardBackgroundColor(targetAutoDisableIconBg);
            if (iconWirelessAutoDisable != null) iconWirelessAutoDisable.setColorFilter(targetAutoDisableIconTint);
            currentWirelessAutoDisableIconBg = targetAutoDisableIconBg;
            currentWirelessAutoDisableIconTint = targetAutoDisableIconTint;
        }

        if (sliderWirelessTimeout != null) {
            int currentTimeout = WirelessAutoDisableManager.getTimeoutMinutes(context);
            int targetIdx = WirelessAutoDisableManager.getIndexForTimeout(currentTimeout);
            if (Math.round(sliderWirelessTimeout.getValue()) != targetIdx) {
                isSyncingSlider = true;
                sliderWirelessTimeout.setValue(targetIdx);
                isSyncingSlider = false;
            }
            if (textWirelessTimeoutValue != null) {
                textWirelessTimeoutValue.setText(WirelessAutoDisableManager.formatTimeout(currentTimeout));
            }
        }

        updateCountdown();
    }

    public void updateCountdown() {
        if (textWirelessAutoDisableStatus == null || !AdbSettingsHelper.isWirelessAdbSupported()) return;

        boolean isAutoDisableOn = WirelessAutoDisableManager.isAutoDisableEnabled(context);
        int colorOnSurfaceVariant = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurfaceVariant, 0);
        int wirelessAccent = ContextCompat.getColor(context, R.color.wireless_accent);
        int colorError = MaterialColors.getColor(context, com.google.android.material.R.attr.colorError, 0);

        if (!isAutoDisableOn) {
            textWirelessAutoDisableStatus.setText(R.string.session_auto_lock_disabled);
            textWirelessAutoDisableStatus.setTextColor(colorOnSurfaceVariant);
            return;
        }

        boolean isWirelessOn = AdbSettingsHelper.isWirelessAdbEnabled(context);
        if (!isWirelessOn) {
            textWirelessAutoDisableStatus.setText(R.string.session_auto_lock_armed);
            textWirelessAutoDisableStatus.setTextColor(colorOnSurfaceVariant);
            return;
        }

        int remainingSeconds = WirelessAutoDisableManager.getRemainingSeconds(context);
        if (remainingSeconds > 0) {
            textWirelessAutoDisableStatus.setText(context.getString(R.string.session_auto_lock_active_countdown,
                    AutoLockUtils.formatRemainingTime(remainingSeconds)));
            textWirelessAutoDisableStatus.setTextColor(remainingSeconds <= 60 ? colorError : wirelessAccent);
        } else if (remainingSeconds == 0) {
            textWirelessAutoDisableStatus.setText(R.string.session_auto_lock_ended_disabling);
            textWirelessAutoDisableStatus.setTextColor(colorError);
            WirelessAutoDisableManager.executeAutoDisable(context);
            if (listener != null) listener.onStateChanged();
        } else {
            textWirelessAutoDisableStatus.setText(R.string.session_auto_lock_armed);
            textWirelessAutoDisableStatus.setTextColor(colorOnSurfaceVariant);
        }
    }
}
