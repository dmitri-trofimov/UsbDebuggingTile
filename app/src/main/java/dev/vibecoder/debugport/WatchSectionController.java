package dev.vibecoder.debugport;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.interpolator.view.animation.FastOutSlowInInterpolator;
import androidx.transition.AutoTransition;
import androidx.transition.TransitionManager;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.slider.Slider;

import dev.vibecoder.debugport.shared.WatchBridgeContract;
import dev.vibecoder.debugport.shared.WatchState;

/**
 * Encapsulates the Watch Wireless Debugging segmented card UI on the phone companion screen.
 */
public class WatchSectionController {

    public interface Listener {
        void onWatchToggleRequested(@NonNull WatchBridgeClient.Snapshot snapshot);
        void onWatchRefreshRequested();
        void onWatchSetupGuideRequested();
        void onWatchAutoDisableChanged(boolean enabled, int timeoutMinutes);
        void onWatchAutoLockHelpRequested();
        void onCopyToClipboard(@NonNull String text, @NonNull String message);
        void onShareText(@NonNull String text, @NonNull String title);
        void onShowSnackbar(@NonNull String message);
    }

    private final Context context;
    private final Listener listener;

    private final MaterialCardView cardWatchHero;
    private final MaterialCardView cardWatchIconSquircle;
    private final ImageView iconWatchHeroAdb;
    private final TextView textWatchHeroTitle;
    private final TextView textWatchHeroSubtitle;
    private final MaterialSwitch switchWatchHeroAdb;
    private final ImageView iconWatchHeroSubstrip;
    private final TextView textWatchHeroSubstrip;

    private final MaterialCardView cardWatchEndpoint;
    private final TextView textWatchEndpoint;
    private final TextView textWatchEndpointSub;
    private final View btnWatchCopy;
    private final View btnWatchShare;

    private final TextView textWatchConnectionLine;
    private final TextView textWatchReadinessLine;
    private final View btnWatchRefresh;
    private final View btnWatchSetupGuide;

    private final MaterialCardView cardWatchAutoDisableContainer;
    private final View layoutWatchAutoDisableHeader;
    private final MaterialCardView cardIconWatchAutoDisable;
    private final ImageView iconWatchAutoDisable;
    private final View btnWatchAutoLockHelp;
    private final MaterialSwitch switchWatchAutoDisable;
    private final View layoutWatchAutoDisableDetails;
    private final MaterialCardView badgeWatchTimeoutValue;
    private final TextView textWatchTimeoutValue;
    private final Slider sliderWatchTimeout;
    private final TextView textWatchAutoDisableStatus;

    private WatchBridgeClient.Snapshot currentSnapshot =
            new WatchBridgeClient.Snapshot(false, false, null, null, null);
    private long stateReceivedElapsedMs = 0L;
    private boolean expiryRefreshRequested = false;

    private Boolean lastWatchWirelessState = null;
    private Boolean lastWatchAutoDisableState = null;
    private boolean isSyncingSlider = false;
    private boolean isUserDraggingSlider = false;
    private ValueAnimator heroColorAnimator = null;
    private ValueAnimator autoDisableColorAnimator = null;
    private int currentAutoDisableIconBg;
    private int currentAutoDisableIconTint;
    private int currentHeroCardBg;
    private int currentSquircleBg;
    private int currentIconTint;
    private int currentTitleColor;
    private int currentSubtitleColor;
    private int currentSubstripIconTint;
    private int currentSubstripTextColor;

    public WatchSectionController(@NonNull View root, @NonNull Listener listener) {
        this.context = root.getContext();
        this.listener = listener;

        cardWatchHero = root.findViewById(R.id.cardWatchHero);
        cardWatchIconSquircle = root.findViewById(R.id.cardWatchIconSquircle);
        iconWatchHeroAdb = root.findViewById(R.id.iconWatchHeroAdb);
        textWatchHeroTitle = root.findViewById(R.id.textWatchHeroTitle);
        textWatchHeroSubtitle = root.findViewById(R.id.textWatchHeroSubtitle);
        switchWatchHeroAdb = root.findViewById(R.id.switchWatchHeroAdb);
        iconWatchHeroSubstrip = root.findViewById(R.id.iconWatchHeroSubstrip);
        textWatchHeroSubstrip = root.findViewById(R.id.textWatchHeroSubstrip);

        cardWatchEndpoint = root.findViewById(R.id.cardWatchEndpoint);
        textWatchEndpoint = root.findViewById(R.id.textWatchEndpoint);
        textWatchEndpointSub = root.findViewById(R.id.textWatchEndpointSub);
        btnWatchCopy = root.findViewById(R.id.btnWatchCopy);
        btnWatchShare = root.findViewById(R.id.btnWatchShare);

        textWatchConnectionLine = root.findViewById(R.id.textWatchConnectionLine);
        textWatchReadinessLine = root.findViewById(R.id.textWatchReadinessLine);
        btnWatchRefresh = root.findViewById(R.id.btnWatchRefresh);
        btnWatchSetupGuide = root.findViewById(R.id.btnWatchSetupGuide);

        cardWatchAutoDisableContainer = root.findViewById(R.id.cardWatchAutoDisableContainer);
        layoutWatchAutoDisableHeader = root.findViewById(R.id.layoutWatchAutoDisableHeader);
        cardIconWatchAutoDisable = root.findViewById(R.id.cardIconWatchAutoDisable);
        iconWatchAutoDisable = root.findViewById(R.id.iconWatchAutoDisable);
        btnWatchAutoLockHelp = root.findViewById(R.id.btnWatchAutoLockHelp);
        switchWatchAutoDisable = root.findViewById(R.id.switchWatchAutoDisable);
        layoutWatchAutoDisableDetails = root.findViewById(R.id.layoutWatchAutoDisableDetails);
        badgeWatchTimeoutValue = root.findViewById(R.id.badgeWatchTimeoutValue);
        textWatchTimeoutValue = root.findViewById(R.id.textWatchTimeoutValue);
        sliderWatchTimeout = root.findViewById(R.id.sliderWatchTimeout);
        textWatchAutoDisableStatus = root.findViewById(R.id.textWatchAutoDisableStatus);

        if (switchWatchHeroAdb != null) {
            switchWatchHeroAdb.setThumbIconDrawable(null);
        }
        if (switchWatchAutoDisable != null) {
            switchWatchAutoDisable.setThumbIconDrawable(null);
        }

        if (cardWatchHero != null) {
            cardWatchHero.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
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

            cardWatchHero.setOnClickListener(v -> this.listener.onWatchToggleRequested(currentSnapshot));
        }

        if (btnWatchRefresh != null) {
            btnWatchRefresh.setOnClickListener(v -> this.listener.onWatchRefreshRequested());
        }

        if (btnWatchSetupGuide != null) {
            btnWatchSetupGuide.setOnClickListener(v -> this.listener.onWatchSetupGuideRequested());
        }

        if (btnWatchCopy != null) {
            btnWatchCopy.setOnClickListener(v -> {
                String cmd = getWatchConnectCommand();
                if (cmd != null) {
                    this.listener.onCopyToClipboard(cmd, "Copied: " + cmd);
                } else {
                    this.listener.onShowSnackbar(context.getString(R.string.watch_endpoint_discovering_port));
                }
            });
        }

        if (btnWatchShare != null) {
            btnWatchShare.setOnClickListener(v -> {
                String cmd = getWatchConnectCommand();
                if (cmd != null) {
                    this.listener.onShareText(cmd, context.getString(R.string.share_watch_adb_title));
                } else {
                    this.listener.onShowSnackbar(context.getString(R.string.watch_endpoint_discovering_port));
                }
            });
        }

        setupAutoDisableListeners();

        updateUi(currentSnapshot);
    }

    public MaterialCardView getCardWatchHero() {
        return cardWatchHero;
    }

    public void updateUi(@NonNull WatchBridgeClient.Snapshot snapshot) {
        this.currentSnapshot = snapshot;
        this.stateReceivedElapsedMs = SystemClock.elapsedRealtime();
        this.expiryRefreshRequested = false;

        int wirelessAccent = ContextCompat.getColor(context, R.color.wireless_accent);
        int onWirelessAccent = ContextCompat.getColor(context, R.color.on_wireless_accent);
        int wirelessAccentContainer = ContextCompat.getColor(context, R.color.wireless_accent_container);
        int onWirelessAccentContainer = ContextCompat.getColor(context, R.color.on_wireless_accent_container);

        int colorSecondary = MaterialColors.getColor(context, com.google.android.material.R.attr.colorSecondary, 0);
        int colorSurfaceContainerHigh = MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurfaceContainerHigh, 0);
        int colorSurfaceContainerHighest = MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurfaceContainerHighest, 0);
        int colorOutline = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOutline, 0);
        int colorOutlineVariant = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOutlineVariant, 0);
        int colorOnSurface = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurface, 0);
        int colorOnSurfaceVariant = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurfaceVariant, 0);
        int colorError = MaterialColors.getColor(context, com.google.android.material.R.attr.colorError, 0);

        DebugPortUiUtils.applySwitchAccent(
                switchWatchHeroAdb,
                wirelessAccent,
                onWirelessAccent,
                colorSurfaceContainerHighest,
                colorOutlineVariant,
                colorOutline
        );

        WatchState state = snapshot.watchState;
        boolean isWatchReady = snapshot.anyWatchConnected
                && snapshot.watchAppInstalled
                && state != null
                && state.permissionGranted;
        boolean isWatchWirelessOn = isWatchReady && state.wirelessAdbEnabled;

        if (switchWatchHeroAdb != null) {
            switchWatchHeroAdb.setChecked(isWatchWirelessOn);
            switchWatchHeroAdb.setEnabled(isWatchReady);
        }

        final int targetHeroCardBg = isWatchWirelessOn ? wirelessAccentContainer : colorSurfaceContainerHigh;
        final int targetSquircleBg = isWatchWirelessOn ? wirelessAccent : colorSurfaceContainerHighest;
        final int targetIconTint = isWatchWirelessOn ? onWirelessAccent : colorOnSurfaceVariant;
        final int targetTitleColor = isWatchWirelessOn ? onWirelessAccentContainer : colorOnSurface;
        final int targetSubtitleColor = isWatchWirelessOn ? onWirelessAccentContainer : colorOnSurfaceVariant;

        if (textWatchHeroSubtitle != null) {
            textWatchHeroSubtitle.setText(resolveHeroSubtitle(snapshot, isWatchWirelessOn));
        }

        final int targetSubstripIconRes;
        final int targetSubstripIconTint;
        final int targetSubstripTextColor;
        if (!snapshot.anyWatchConnected || !snapshot.watchAppInstalled || state == null || !state.permissionGranted) {
            targetSubstripIconRes = R.drawable.ic_error_outline;
            targetSubstripIconTint = colorError;
            targetSubstripTextColor = colorOnSurfaceVariant;
        } else if (!state.wifiConnected) {
            targetSubstripIconRes = R.drawable.ic_error_outline;
            targetSubstripIconTint = colorOutline;
            targetSubstripTextColor = colorOnSurfaceVariant;
        } else {
            targetSubstripIconRes = R.drawable.ic_check_circle;
            targetSubstripIconTint = isWatchWirelessOn ? onWirelessAccentContainer : colorSecondary;
            targetSubstripTextColor = isWatchWirelessOn ? onWirelessAccentContainer : colorOnSurfaceVariant;
        }

        if (iconWatchHeroSubstrip != null) {
            iconWatchHeroSubstrip.setImageResource(targetSubstripIconRes);
        }
        if (textWatchHeroSubstrip != null) {
            textWatchHeroSubstrip.setText(resolveSubstripText(snapshot));
        }

        updateEndpointCard(isWatchWirelessOn, state);
        updateStatusCard(snapshot);
        updateAutoDisableUi(
                snapshot,
                isWatchWirelessOn,
                wirelessAccent,
                onWirelessAccent,
                wirelessAccentContainer,
                onWirelessAccentContainer,
                colorSecondary,
                MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSecondary, 0),
                MaterialColors.getColor(context, com.google.android.material.R.attr.colorSecondaryContainer, 0),
                MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSecondaryContainer, 0),
                colorSurfaceContainerHighest,
                colorOnSurfaceVariant,
                colorOutlineVariant,
                colorOutline
        );
        animateHeroColors(
                isWatchWirelessOn,
                targetHeroCardBg,
                targetSquircleBg,
                targetIconTint,
                targetTitleColor,
                targetSubtitleColor,
                targetSubstripIconTint,
                targetSubstripTextColor
        );
    }

    private String resolveHeroSubtitle(@NonNull WatchBridgeClient.Snapshot snapshot, boolean isWatchWirelessOn) {
        WatchState state = snapshot.watchState;
        if (!snapshot.anyWatchConnected) {
            return context.getString(R.string.hero_watch_offline);
        }
        if (!snapshot.watchAppInstalled) {
            return context.getString(R.string.hero_watch_app_missing);
        }
        if (state == null) {
            return context.getString(R.string.hero_watch_syncing);
        }
        if (!state.permissionGranted) {
            return context.getString(R.string.hero_watch_setup_required);
        }
        if (isWatchWirelessOn) {
            String formattedEndpoint = state.getFormattedEndpoint();
            if (formattedEndpoint != null) {
                return context.getString(R.string.hero_watch_on_ip, formattedEndpoint);
            }
            if (!state.wifiIpv4.isEmpty()) {
                return context.getString(R.string.hero_watch_on_ip, state.wifiIpv4);
            }
            return context.getString(R.string.hero_watch_on_active);
        }
        return context.getString(R.string.hero_watch_off_closed);
    }

    @Nullable
    private String getWatchConnectCommand() {
        WatchState state = currentSnapshot.watchState;
        return state != null ? state.getConnectCommand() : null;
    }

    private void updateEndpointCard(boolean isWatchWirelessOn, @Nullable WatchState state) {
        if (cardWatchEndpoint == null) return;

        boolean stateChanged = lastWatchWirelessState != null && lastWatchWirelessState != isWatchWirelessOn;
        if (stateChanged && cardWatchHero != null && cardWatchHero.getParent() instanceof ViewGroup) {
            AutoTransition layoutTransition = new AutoTransition();
            layoutTransition.setOrdering(AutoTransition.ORDERING_TOGETHER);
            layoutTransition.setDuration(250);
            layoutTransition.setInterpolator(new FastOutSlowInInterpolator());
            TransitionManager.beginDelayedTransition((ViewGroup) cardWatchHero.getParent(), layoutTransition);
        }

        cardWatchEndpoint.setVisibility(isWatchWirelessOn ? View.VISIBLE : View.GONE);
        if (!isWatchWirelessOn || textWatchEndpoint == null || textWatchEndpointSub == null) {
            return;
        }

        if (state == null || state.wifiIpv4.trim().isEmpty()) {
            textWatchEndpoint.setText(R.string.watch_endpoint_waiting_ip);
            textWatchEndpointSub.setText(R.string.watch_endpoint_check_wifi);
            return;
        }

        String formattedEndpoint = state.getFormattedEndpoint();
        if (formattedEndpoint != null) {
            textWatchEndpoint.setText(formattedEndpoint);
            textWatchEndpointSub.setText(context.getString(R.string.adb_connect_cmd, formattedEndpoint));
        } else {
            String host = WatchState.formatHostAddress(state.wifiIpv4);
            textWatchEndpoint.setText(context.getString(R.string.watch_endpoint_resolving_port, host));
            textWatchEndpointSub.setText(R.string.watch_endpoint_discovering_port);
        }
    }

    private String resolveSubstripText(@NonNull WatchBridgeClient.Snapshot snapshot) {
        WatchState state = snapshot.watchState;
        if (!snapshot.anyWatchConnected) {
            return context.getString(R.string.hero_watch_substrip_offline);
        }
        if (!snapshot.watchAppInstalled) {
            return context.getString(R.string.hero_watch_substrip_app_missing);
        }
        if (state == null) {
            return context.getString(R.string.watch_readiness_unknown);
        }
        if (!state.permissionGranted) {
            return context.getString(R.string.hero_watch_substrip_perm_missing);
        }
        if (!state.wifiConnected) {
            return context.getString(R.string.hero_watch_substrip_no_wifi);
        }
        if (!state.wifiIpv4.isEmpty()) {
            return context.getString(R.string.hero_watch_substrip_ready_wifi_ip, state.wifiIpv4);
        }
        return context.getString(R.string.hero_watch_substrip_ready_wifi);
    }

    private void updateStatusCard(@NonNull WatchBridgeClient.Snapshot snapshot) {
        if (textWatchConnectionLine != null) {
            if (!snapshot.anyWatchConnected) {
                textWatchConnectionLine.setText(R.string.watch_status_offline);
            } else if (!snapshot.watchAppInstalled) {
                textWatchConnectionLine.setText(R.string.watch_status_app_missing);
            } else if (snapshot.watchNodeName != null && !snapshot.watchNodeName.trim().isEmpty()) {
                textWatchConnectionLine.setText(
                        context.getString(R.string.watch_status_online_named, snapshot.watchNodeName.trim())
                );
            } else {
                textWatchConnectionLine.setText(R.string.watch_status_online);
            }
        }

        if (textWatchReadinessLine != null) {
            WatchState state = snapshot.watchState;
            if (state == null) {
                textWatchReadinessLine.setText(R.string.watch_readiness_unknown);
            } else {
                String permStr = context.getString(
                        state.permissionGranted ? R.string.watch_perm_granted : R.string.watch_perm_missing
                );
                String wifiStr = context.getString(
                        state.wifiConnected ? R.string.watch_wifi_on : R.string.watch_wifi_off
                );
                textWatchReadinessLine.setText(
                        context.getString(R.string.watch_readiness_format, permStr, wifiStr)
                );
            }
        }
    }

    private void animateHeroColors(
            boolean isWatchWirelessOn,
            int targetHeroCardBg,
            int targetSquircleBg,
            int targetIconTint,
            int targetTitleColor,
            int targetSubtitleColor,
            int targetSubstripIconTint,
            int targetSubstripTextColor
    ) {
        boolean stateChanged = lastWatchWirelessState != null && lastWatchWirelessState != isWatchWirelessOn;
        if (!stateChanged && (heroColorAnimator == null || !heroColorAnimator.isRunning())) {
            applyHeroColors(
                    targetHeroCardBg,
                    targetSquircleBg,
                    targetIconTint,
                    targetTitleColor,
                    targetSubtitleColor,
                    targetSubstripIconTint,
                    targetSubstripTextColor
            );
        } else if (stateChanged) {
            if (heroColorAnimator != null) heroColorAnimator.cancel();
            final int startHeroCardBg = currentHeroCardBg;
            final int startSquircleBg = currentSquircleBg;
            final int startIconTint = currentIconTint;
            final int startTitleColor = currentTitleColor;
            final int startSubtitleColor = currentSubtitleColor;
            final int startSubstripIconTint = currentSubstripIconTint;
            final int startSubstripTextColor = currentSubstripTextColor;
            final ArgbEvaluator evaluator = new ArgbEvaluator();

            heroColorAnimator = ValueAnimator.ofFloat(0f, 1f);
            heroColorAnimator.setDuration(280);
            heroColorAnimator.setInterpolator(new FastOutSlowInInterpolator());
            heroColorAnimator.addUpdateListener(anim -> {
                float f = anim.getAnimatedFraction();
                applyHeroColors(
                        (int) evaluator.evaluate(f, startHeroCardBg, targetHeroCardBg),
                        (int) evaluator.evaluate(f, startSquircleBg, targetSquircleBg),
                        (int) evaluator.evaluate(f, startIconTint, targetIconTint),
                        (int) evaluator.evaluate(f, startTitleColor, targetTitleColor),
                        (int) evaluator.evaluate(f, startSubtitleColor, targetSubtitleColor),
                        (int) evaluator.evaluate(f, startSubstripIconTint, targetSubstripIconTint),
                        (int) evaluator.evaluate(f, startSubstripTextColor, targetSubstripTextColor)
                );
            });
            heroColorAnimator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    heroColorAnimator = null;
                }
            });
            heroColorAnimator.start();
        }
        lastWatchWirelessState = isWatchWirelessOn;
    }

    private void applyHeroColors(
            int heroBg,
            int squircleBg,
            int iconTint,
            int titleColor,
            int subtitleColor,
            int substripIconTint,
            int substripTextColor
    ) {
        currentHeroCardBg = heroBg;
        currentSquircleBg = squircleBg;
        currentIconTint = iconTint;
        currentTitleColor = titleColor;
        currentSubtitleColor = subtitleColor;
        currentSubstripIconTint = substripIconTint;
        currentSubstripTextColor = substripTextColor;

        if (cardWatchHero != null) cardWatchHero.setCardBackgroundColor(heroBg);
        if (cardWatchIconSquircle != null) cardWatchIconSquircle.setCardBackgroundColor(squircleBg);
        if (iconWatchHeroAdb != null) iconWatchHeroAdb.setColorFilter(iconTint);
        if (textWatchHeroTitle != null) textWatchHeroTitle.setTextColor(titleColor);
        if (textWatchHeroSubtitle != null) textWatchHeroSubtitle.setTextColor(subtitleColor);
        if (iconWatchHeroSubstrip != null) iconWatchHeroSubstrip.setColorFilter(substripIconTint);
        if (textWatchHeroSubstrip != null) textWatchHeroSubstrip.setTextColor(substripTextColor);
    }

    private void setupAutoDisableListeners() {
        if (cardWatchAutoDisableContainer != null) {
            cardWatchAutoDisableContainer.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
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

        if (btnWatchAutoLockHelp != null) {
            btnWatchAutoLockHelp.setOnClickListener(v -> listener.onWatchAutoLockHelpRequested());
        }

        if (layoutWatchAutoDisableHeader != null) {
            layoutWatchAutoDisableHeader.setOnClickListener(v -> {
                if (switchWatchAutoDisable != null && switchWatchAutoDisable.isEnabled()) {
                    switchWatchAutoDisable.toggle();
                }
            });
        }

        if (sliderWatchTimeout != null) {
            sliderWatchTimeout.setLabelFormatter(value -> {
                int idx = Math.round(value);
                int mins = AutoLockUtils.getTimeoutForIndex(WatchBridgeContract.AUTO_DISABLE_TIMEOUT_OPTIONS, idx);
                return AutoLockUtils.formatTimeoutShort(mins);
            });

            sliderWatchTimeout.addOnChangeListener((slider, value, fromUser) -> {
                int idx = Math.round(value);
                int mins = AutoLockUtils.getTimeoutForIndex(WatchBridgeContract.AUTO_DISABLE_TIMEOUT_OPTIONS, idx);
                if (textWatchTimeoutValue != null) {
                    textWatchTimeoutValue.setText(AutoLockUtils.formatTimeout(mins));
                }
            });

            sliderWatchTimeout.addOnSliderTouchListener(new Slider.OnSliderTouchListener() {
                @Override
                public void onStartTrackingTouch(@NonNull Slider slider) {
                    isUserDraggingSlider = true;
                }

                @Override
                public void onStopTrackingTouch(@NonNull Slider slider) {
                    isUserDraggingSlider = false;
                    if (!isSyncingSlider && switchWatchAutoDisable != null) {
                        int idx = Math.round(slider.getValue());
                        int mins = AutoLockUtils.getTimeoutForIndex(
                                WatchBridgeContract.AUTO_DISABLE_TIMEOUT_OPTIONS, idx);
                        listener.onWatchAutoDisableChanged(switchWatchAutoDisable.isChecked(), mins);
                    }
                }
            });
        }
    }

    private void updateAutoDisableUi(
            @NonNull WatchBridgeClient.Snapshot snapshot,
            boolean isWatchWirelessOn,
            int wirelessAccent,
            int onWirelessAccent,
            int wirelessAccentContainer,
            int onWirelessAccentContainer,
            int colorSecondary,
            int colorOnSecondary,
            int colorSecondaryContainer,
            int colorOnSecondaryContainer,
            int colorSurfaceContainerHighest,
            int colorOnSurfaceVariant,
            int colorOutlineVariant,
            int colorOutline
    ) {
        if (switchWatchAutoDisable == null) return;

        WatchState state = snapshot.watchState;
        boolean canConfigure = snapshot.anyWatchConnected && snapshot.watchAppInstalled && state != null;
        boolean isAutoDisableOn = canConfigure && state.autoDisableEnabled;
        int currentTimeout = state != null
                ? state.autoDisableMinutes
                : WatchBridgeContract.DEFAULT_AUTO_DISABLE_MINUTES;

        int accent = isWatchWirelessOn ? wirelessAccent : colorSecondary;
        int onAccent = isWatchWirelessOn ? onWirelessAccent : colorOnSecondary;
        int accentContainer = isWatchWirelessOn ? wirelessAccentContainer : colorSecondaryContainer;
        int onAccentContainer = isWatchWirelessOn ? onWirelessAccentContainer : colorOnSecondaryContainer;

        DebugPortUiUtils.applySwitchAccent(switchWatchAutoDisable, accent, onAccent,
                colorSurfaceContainerHighest, colorOutlineVariant, colorOutline);
        DebugPortUiUtils.applySliderAccent(sliderWatchTimeout, accent, onAccent, accentContainer);

        if (badgeWatchTimeoutValue != null) badgeWatchTimeoutValue.setCardBackgroundColor(accentContainer);
        if (textWatchTimeoutValue != null) textWatchTimeoutValue.setTextColor(onAccentContainer);

        switchWatchAutoDisable.setEnabled(canConfigure);
        switchWatchAutoDisable.setOnCheckedChangeListener(null);
        switchWatchAutoDisable.setChecked(isAutoDisableOn);
        switchWatchAutoDisable.setOnCheckedChangeListener((buttonView, isChecked) -> {
            int idx = sliderWatchTimeout != null ? Math.round(sliderWatchTimeout.getValue()) : 2;
            int mins = AutoLockUtils.getTimeoutForIndex(WatchBridgeContract.AUTO_DISABLE_TIMEOUT_OPTIONS, idx);
            listener.onWatchAutoDisableChanged(isChecked, mins);
        });

        int targetIconBg = isAutoDisableOn ? accentContainer : colorSurfaceContainerHighest;
        int targetIconTint = isAutoDisableOn ? onAccentContainer : colorOnSurfaceVariant;

        if (lastWatchAutoDisableState == null) {
            if (layoutWatchAutoDisableDetails != null) {
                layoutWatchAutoDisableDetails.setVisibility(isAutoDisableOn ? View.VISIBLE : View.GONE);
            }
            if (cardIconWatchAutoDisable != null) cardIconWatchAutoDisable.setCardBackgroundColor(targetIconBg);
            if (iconWatchAutoDisable != null) iconWatchAutoDisable.setColorFilter(targetIconTint);
            currentAutoDisableIconBg = targetIconBg;
            currentAutoDisableIconTint = targetIconTint;
            lastWatchAutoDisableState = isAutoDisableOn;
        } else if (lastWatchAutoDisableState != isAutoDisableOn) {
            if (cardWatchAutoDisableContainer != null && cardWatchAutoDisableContainer.getParent() instanceof ViewGroup) {
                AutoTransition transition = new AutoTransition();
                transition.setOrdering(AutoTransition.ORDERING_TOGETHER);
                transition.setDuration(250);
                transition.setInterpolator(new FastOutSlowInInterpolator());
                TransitionManager.beginDelayedTransition((ViewGroup) cardWatchAutoDisableContainer.getParent(), transition);
            }
            if (layoutWatchAutoDisableDetails != null) {
                layoutWatchAutoDisableDetails.setVisibility(isAutoDisableOn ? View.VISIBLE : View.GONE);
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
                currentAutoDisableIconBg = (int) evaluator.evaluate(frac, fromBg, targetIconBg);
                currentAutoDisableIconTint = (int) evaluator.evaluate(frac, fromTint, targetIconTint);
                if (cardIconWatchAutoDisable != null) cardIconWatchAutoDisable.setCardBackgroundColor(currentAutoDisableIconBg);
                if (iconWatchAutoDisable != null) iconWatchAutoDisable.setColorFilter(currentAutoDisableIconTint);
            });
            autoDisableColorAnimator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    autoDisableColorAnimator = null;
                }
            });
            autoDisableColorAnimator.start();
            lastWatchAutoDisableState = isAutoDisableOn;
        } else if (autoDisableColorAnimator == null) {
            if (cardIconWatchAutoDisable != null) cardIconWatchAutoDisable.setCardBackgroundColor(targetIconBg);
            if (iconWatchAutoDisable != null) iconWatchAutoDisable.setColorFilter(targetIconTint);
            currentAutoDisableIconBg = targetIconBg;
            currentAutoDisableIconTint = targetIconTint;
        }

        if (sliderWatchTimeout != null && !isUserDraggingSlider) {
            int targetIdx = AutoLockUtils.getIndexForTimeout(
                    WatchBridgeContract.AUTO_DISABLE_TIMEOUT_OPTIONS, currentTimeout, 2);
            if (Math.round(sliderWatchTimeout.getValue()) != targetIdx) {
                isSyncingSlider = true;
                sliderWatchTimeout.setValue(targetIdx);
                isSyncingSlider = false;
            }
            if (textWatchTimeoutValue != null) {
                textWatchTimeoutValue.setText(AutoLockUtils.formatTimeout(currentTimeout));
            }
        }

        updateCountdown();
    }

    public void updateCountdown() {
        if (textWatchAutoDisableStatus == null) return;

        int colorOnSurfaceVariant = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurfaceVariant, 0);
        int wirelessAccent = ContextCompat.getColor(context, R.color.wireless_accent);
        int colorError = MaterialColors.getColor(context, com.google.android.material.R.attr.colorError, 0);

        WatchState state = currentSnapshot.watchState;
        if (!currentSnapshot.anyWatchConnected || !currentSnapshot.watchAppInstalled || state == null) {
            textWatchAutoDisableStatus.setText(R.string.watch_session_auto_lock_unavailable);
            textWatchAutoDisableStatus.setTextColor(colorOnSurfaceVariant);
            return;
        }

        if (!state.autoDisableEnabled) {
            textWatchAutoDisableStatus.setText(R.string.session_auto_lock_disabled);
            textWatchAutoDisableStatus.setTextColor(colorOnSurfaceVariant);
            return;
        }

        if (!state.wirelessAdbEnabled) {
            textWatchAutoDisableStatus.setText(R.string.session_auto_lock_armed);
            textWatchAutoDisableStatus.setTextColor(colorOnSurfaceVariant);
            return;
        }

        if (state.autoDisableRemainingMs <= 0L) {
            textWatchAutoDisableStatus.setText(R.string.session_auto_lock_armed);
            textWatchAutoDisableStatus.setTextColor(colorOnSurfaceVariant);
            return;
        }

        long elapsedSinceSync = Math.max(0L, SystemClock.elapsedRealtime() - stateReceivedElapsedMs);
        long remainingMs = Math.max(0L, state.autoDisableRemainingMs - elapsedSinceSync);
        int remainingSeconds = (int) Math.ceil(remainingMs / 1000.0);

        if (remainingSeconds > 0) {
            textWatchAutoDisableStatus.setText(context.getString(
                    R.string.session_auto_lock_active_countdown,
                    AutoLockUtils.formatRemainingTime(remainingSeconds)));
            textWatchAutoDisableStatus.setTextColor(remainingSeconds <= 60 ? colorError : wirelessAccent);
        } else {
            textWatchAutoDisableStatus.setText(R.string.session_auto_lock_ended_disabling);
            textWatchAutoDisableStatus.setTextColor(colorError);
            if (!expiryRefreshRequested) {
                expiryRefreshRequested = true;
                listener.onWatchRefreshRequested();
            }
        }
    }
}
