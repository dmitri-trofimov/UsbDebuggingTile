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

        setupListeners(root);
    }

    private void setupListeners(View root) {
        if (switchWirelessHeroAdb != null) switchWirelessHeroAdb.setThumbIconDrawable(null);
        if (switchWirelessAutoDisable != null) switchWirelessAutoDisable.setThumbIconDrawable(null);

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
                        listener.onCopyToClipboard(null, context.getString(R.string.wireless_endpoint_discovering_port));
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
                        listener.onShareText(null, "Share ADB Connect Command to PC");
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
                if (fromUser && !isSyncingSlider) {
                    WirelessAutoDisableManager.setTimeoutMinutes(context, mins);
                    updateCountdown();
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
        String ip = currentWifiIp != null ? currentWifiIp : AdbSettingsHelper.getWifiIpv4Address(context);
        if (ip == null) return null;
        if (ip.contains(":") && !ip.startsWith("[")) {
            int scopeIdx = ip.indexOf('%');
            if (scopeIdx > 0) ip = ip.substring(0, scopeIdx);
            ip = "[" + ip + "]";
        }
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

        applySwitchAccent(switchWirelessHeroAdb, wirelessAccent, onWirelessAccent,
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
            if (cardWirelessAutoDisableContainer != null) cardWirelessAutoDisableContainer.setVisibility(View.GONE);
            return;
        }

        if (switchWirelessHeroAdb != null) {
            switchWirelessHeroAdb.setChecked(isWirelessOn);
        }

        if (isWirelessOn) {
            if (cardWirelessHero != null) cardWirelessHero.setCardBackgroundColor(wirelessAccentContainer);
            if (textWirelessHeroTitle != null) textWirelessHeroTitle.setTextColor(onWirelessAccentContainer);
            if (textWirelessHeroSubtitle != null) {
                textWirelessHeroSubtitle.setTextColor(onWirelessAccentContainer);
                textWirelessHeroSubtitle.setText(R.string.hero_wireless_on);
            }

            if (cardWirelessIconSquircle != null) cardWirelessIconSquircle.setCardBackgroundColor(wirelessAccent);
            if (iconWirelessHeroAdb != null) iconWirelessHeroAdb.setColorFilter(onWirelessAccent);

            if (layoutWirelessHeroSubstrip != null) {
                layoutWirelessHeroSubstrip.setVisibility(View.VISIBLE);
                if (allSystemsReady) {
                    if (iconWirelessHeroSubstrip != null) {
                        iconWirelessHeroSubstrip.setImageResource(R.drawable.ic_check_circle);
                        iconWirelessHeroSubstrip.setColorFilter(onWirelessAccentContainer);
                    }
                    if (textWirelessHeroSubstrip != null) {
                        textWirelessHeroSubstrip.setText(R.string.hero_wireless_substrip_active);
                        textWirelessHeroSubstrip.setTextColor(onWirelessAccentContainer);
                    }
                } else {
                    if (iconWirelessHeroSubstrip != null) {
                        iconWirelessHeroSubstrip.setImageResource(R.drawable.ic_error_outline);
                        iconWirelessHeroSubstrip.setColorFilter(onWirelessAccentContainer);
                    }
                    if (textWirelessHeroSubstrip != null) {
                        textWirelessHeroSubstrip.setText(R.string.hero_wireless_substrip_action);
                        textWirelessHeroSubstrip.setTextColor(onWirelessAccentContainer);
                    }
                }
            }

            if (cardWirelessEndpoint != null) {
                cardWirelessEndpoint.setVisibility(View.VISIBLE);
                updateEndpointUi();
            }
        } else {
            if (cardWirelessHero != null) cardWirelessHero.setCardBackgroundColor(colorSurfaceContainerHigh);
            if (textWirelessHeroTitle != null) textWirelessHeroTitle.setTextColor(colorOnSurface);
            if (textWirelessHeroSubtitle != null) {
                textWirelessHeroSubtitle.setTextColor(colorOnSurfaceVariant);
                textWirelessHeroSubtitle.setText(isWifiConnected
                        ? context.getString(R.string.hero_wireless_off_ready)
                        : context.getString(R.string.hero_wireless_off_no_wifi));
            }

            if (cardWirelessIconSquircle != null) cardWirelessIconSquircle.setCardBackgroundColor(colorSurfaceContainerHighest);
            if (iconWirelessHeroAdb != null) iconWirelessHeroAdb.setColorFilter(colorOnSurfaceVariant);

            if (layoutWirelessHeroSubstrip != null) {
                layoutWirelessHeroSubstrip.setVisibility(View.VISIBLE);
                if (!allSystemsReady) {
                    if (iconWirelessHeroSubstrip != null) {
                        iconWirelessHeroSubstrip.setImageResource(R.drawable.ic_error_outline);
                        iconWirelessHeroSubstrip.setColorFilter(colorError);
                    }
                    if (textWirelessHeroSubstrip != null) {
                        textWirelessHeroSubstrip.setText(R.string.hero_wireless_substrip_setup);
                        textWirelessHeroSubstrip.setTextColor(colorOnSurfaceVariant);
                    }
                } else if (!isWifiConnected) {
                    if (iconWirelessHeroSubstrip != null) {
                        iconWirelessHeroSubstrip.setImageResource(R.drawable.ic_error_outline);
                        iconWirelessHeroSubstrip.setColorFilter(colorOnSurfaceVariant);
                    }
                    if (textWirelessHeroSubstrip != null) {
                        textWirelessHeroSubstrip.setText(R.string.hero_wireless_substrip_need_wifi);
                        textWirelessHeroSubstrip.setTextColor(colorOnSurfaceVariant);
                    }
                } else {
                    if (iconWirelessHeroSubstrip != null) {
                        iconWirelessHeroSubstrip.setImageResource(R.drawable.ic_check_circle);
                        iconWirelessHeroSubstrip.setColorFilter(colorSecondary);
                    }
                    if (textWirelessHeroSubstrip != null) {
                        textWirelessHeroSubstrip.setText(R.string.hero_wireless_substrip_tap_to_enable);
                        textWirelessHeroSubstrip.setTextColor(colorOnSurfaceVariant);
                    }
                }
            }

            if (cardWirelessEndpoint != null) {
                cardWirelessEndpoint.setVisibility(View.GONE);
            }
        }

        int subAccent = isWirelessOn ? wirelessAccent : colorSecondary;
        int subOnAccent = isWirelessOn ? onWirelessAccent : colorOnSecondary;
        int subContainer = isWirelessOn ? wirelessAccentContainer : colorSecondaryContainer;
        int subOnContainer = isWirelessOn ? onWirelessAccentContainer : colorOnSecondaryContainer;

        updateAutoDisableUi(subAccent, subOnAccent, subContainer, subOnContainer,
                colorSurfaceContainerHighest, colorOnSurfaceVariant, colorOutlineVariant, colorOutline);
    }

    public void updateEndpointUi() {
        if (textWirelessEndpoint == null || textWirelessEndpointSub == null) return;

        String ip = currentWifiIp != null ? currentWifiIp : AdbSettingsHelper.getWifiIpv4Address(context);
        if (ip == null) {
            textWirelessEndpoint.setText(R.string.wireless_endpoint_waiting_ip);
            textWirelessEndpointSub.setText(R.string.wireless_endpoint_check_wifi);
            return;
        }

        if (currentWifiPort > 0) {
            String endpoint = ip + ":" + currentWifiPort;
            textWirelessEndpoint.setText(endpoint);
            textWirelessEndpointSub.setText(context.getString(R.string.adb_connect_cmd, endpoint));
        } else {
            textWirelessEndpoint.setText(context.getString(R.string.wireless_endpoint_resolving_port, ip));
            textWirelessEndpointSub.setText(R.string.wireless_endpoint_discovering_port);
        }
    }

    private void updateAutoDisableUi(int accent, int onAccent, int accentContainer, int onAccentContainer,
                                     int colorSurfaceContainerHighest, int colorOnSurfaceVariant,
                                     int colorOutlineVariant, int colorOutline) {
        if (switchWirelessAutoDisable == null) return;

        boolean isAutoDisableOn = WirelessAutoDisableManager.isAutoDisableEnabled(context);

        applySwitchAccent(switchWirelessAutoDisable, accent, onAccent,
                colorSurfaceContainerHighest, colorOutlineVariant, colorOutline);
        applySliderAccent(sliderWirelessTimeout, accent, onAccent, accentContainer);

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

        if (isAutoDisableOn) {
            if (cardIconWirelessAutoDisable != null) cardIconWirelessAutoDisable.setCardBackgroundColor(accentContainer);
            if (iconWirelessAutoDisable != null) iconWirelessAutoDisable.setColorFilter(onAccentContainer);
            if (layoutWirelessAutoDisableDetails != null) layoutWirelessAutoDisableDetails.setVisibility(View.VISIBLE);
        } else {
            if (cardIconWirelessAutoDisable != null) cardIconWirelessAutoDisable.setCardBackgroundColor(colorSurfaceContainerHighest);
            if (iconWirelessAutoDisable != null) iconWirelessAutoDisable.setColorFilter(colorOnSurfaceVariant);
            if (layoutWirelessAutoDisableDetails != null) layoutWirelessAutoDisableDetails.setVisibility(View.GONE);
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
