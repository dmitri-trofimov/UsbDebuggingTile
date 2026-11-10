package dev.vibecoder.debugport;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.shape.ShapeAppearanceModel;

/**
 * Encapsulates the UI presentation and interactions for the Shared Device Status
 * section (WRITE_SECURE_SETTINGS permission, Samsung Auto Blocker, Notification permission,
 * and 1-Click setup script export).
 */
public class DeviceStatusSectionController {

    public interface Listener {
        void onPermissionHelpRequested();
        void onAutoBlockerHelpRequested();
        void onScriptHelpRequested();
        void onExportScriptRequested(View anchor);
        void onNotificationCardClicked();
        void onCopyToClipboard(String text, String message);
        void onShareText(String text, String title);
    }

    private final Context context;
    private final Listener listener;

    private final TextView textSectionStatus;
    private final View badgeAllReady;

    private final MaterialCardView cardPermissionContainer;
    private final ImageView iconPermission;
    private final TextView textPermissionStatus;
    private final MaterialCardView badgePermission;
    private final TextView textBadgePermission;

    private final MaterialCardView cardAutoBlockerContainer;
    private final ImageView iconAutoBlocker;
    private final TextView textAutoBlockerStatus;
    private final MaterialCardView badgeAutoBlocker;
    private final TextView textBadgeAutoBlocker;

    private final MaterialCardView cardNotificationContainer;
    private final ImageView iconNotification;
    private final TextView textNotificationStatus;
    private final MaterialCardView badgeNotification;
    private final TextView textBadgeNotification;

    private final View layoutPermissionCommand;
    private final View layoutAutoBlockerCommand;
    private final View layoutExportScriptSection;
    private final TextView textExportScriptLabel;

    private final View btnMainCopyFreeze;
    private final View btnMainShareFreeze;
    private final View btnMainHelpFreeze;
    private final View btnMainCopyGrant;
    private final View btnMainShareGrant;
    private final View btnMainHelpGrant;
    private final View btnMainExportScript;
    private final View btnMainExportScriptHelp;

    private boolean isPermissionCmdExpandedByUser = false;
    private boolean isAutoBlockerCmdExpandedByUser = false;
    private long lastExportClickRealtime = 0L;

    public DeviceStatusSectionController(View root, Listener listener) {
        this.context = root.getContext();
        this.listener = listener;

        textSectionStatus = root.findViewById(R.id.textSectionStatus);
        badgeAllReady = root.findViewById(R.id.badgeAllReady);

        cardPermissionContainer = root.findViewById(R.id.cardPermissionContainer);
        iconPermission = root.findViewById(R.id.iconPermission);
        textPermissionStatus = root.findViewById(R.id.textPermissionStatus);
        badgePermission = root.findViewById(R.id.badgePermission);
        textBadgePermission = root.findViewById(R.id.textBadgePermission);

        cardAutoBlockerContainer = root.findViewById(R.id.cardAutoBlockerContainer);
        iconAutoBlocker = root.findViewById(R.id.iconAutoBlocker);
        textAutoBlockerStatus = root.findViewById(R.id.textAutoBlockerStatus);
        badgeAutoBlocker = root.findViewById(R.id.badgeAutoBlocker);
        textBadgeAutoBlocker = root.findViewById(R.id.textBadgeAutoBlocker);

        cardNotificationContainer = root.findViewById(R.id.cardNotificationContainer);
        iconNotification = root.findViewById(R.id.iconNotification);
        textNotificationStatus = root.findViewById(R.id.textNotificationStatus);
        badgeNotification = root.findViewById(R.id.badgeNotification);
        textBadgeNotification = root.findViewById(R.id.textBadgeNotification);

        layoutPermissionCommand = root.findViewById(R.id.layoutPermissionCommand);
        layoutAutoBlockerCommand = root.findViewById(R.id.layoutAutoBlockerCommand);
        layoutExportScriptSection = root.findViewById(R.id.layoutExportScriptSection);
        textExportScriptLabel = root.findViewById(R.id.textExportScriptLabel);

        btnMainCopyFreeze = root.findViewById(R.id.btnMainCopyFreeze);
        btnMainShareFreeze = root.findViewById(R.id.btnMainShareFreeze);
        btnMainHelpFreeze = root.findViewById(R.id.btnMainHelpFreeze);
        btnMainCopyGrant = root.findViewById(R.id.btnMainCopyGrant);
        btnMainShareGrant = root.findViewById(R.id.btnMainShareGrant);
        btnMainHelpGrant = root.findViewById(R.id.btnMainHelpGrant);
        btnMainExportScript = root.findViewById(R.id.btnMainExportScript);
        btnMainExportScriptHelp = root.findViewById(R.id.btnMainExportScriptHelp);

        setupListeners();
    }

    private void setupListeners() {
        if (cardPermissionContainer != null) {
            cardPermissionContainer.setOnClickListener(v -> {
                if (AdbSettingsHelper.hasSecureSettingsPermission(context)) {
                    isPermissionCmdExpandedByUser = !isPermissionCmdExpandedByUser;
                    updatePermissionCommandVisibility(true);
                }
            });
        }

        if (cardAutoBlockerContainer != null) {
            cardAutoBlockerContainer.setOnClickListener(v -> {
                if (SamsungBlockerHelper.getAutoBlockerState(context) != SamsungBlockerHelper.AUTO_BLOCKER_ACTIVE) {
                    isAutoBlockerCmdExpandedByUser = !isAutoBlockerCmdExpandedByUser;
                    updateAutoBlockerCommandVisibility(SamsungBlockerHelper.getAutoBlockerState(context));
                }
            });
        }

        if (cardNotificationContainer != null) {
            cardNotificationContainer.setOnClickListener(v -> {
                if (listener != null) listener.onNotificationCardClicked();
            });
        }

        if (btnMainCopyFreeze != null) {
            btnMainCopyFreeze.setOnClickListener(v -> {
                if (listener != null) listener.onCopyToClipboard(SamsungBlockerHelper.CMD_FREEZE, "Freeze command copied");
            });
        }

        if (btnMainShareFreeze != null) {
            btnMainShareFreeze.setOnClickListener(v -> {
                if (listener != null) listener.onShareText(SamsungBlockerHelper.CMD_FREEZE, "Share Freeze Command to PC");
            });
        }

        if (btnMainHelpFreeze != null) {
            btnMainHelpFreeze.setOnClickListener(v -> {
                if (listener != null) listener.onAutoBlockerHelpRequested();
            });
        }

        if (btnMainCopyGrant != null) {
            btnMainCopyGrant.setOnClickListener(v -> {
                if (listener != null) listener.onCopyToClipboard(SetupScriptExporter.CMD_GRANT, "Grant command copied");
            });
        }

        if (btnMainShareGrant != null) {
            btnMainShareGrant.setOnClickListener(v -> {
                if (listener != null) listener.onShareText(SetupScriptExporter.CMD_GRANT, "Share Grant Command to PC");
            });
        }

        if (btnMainHelpGrant != null) {
            btnMainHelpGrant.setOnClickListener(v -> {
                if (listener != null) listener.onPermissionHelpRequested();
            });
        }

        if (btnMainExportScript != null) {
            btnMainExportScript.setOnClickListener(v -> {
                long now = android.os.SystemClock.elapsedRealtime();
                if (now - lastExportClickRealtime < 1200L) return;
                lastExportClickRealtime = now;
                if (listener != null) listener.onExportScriptRequested(v);
            });
        }

        if (btnMainExportScriptHelp != null) {
            btnMainExportScriptHelp.setOnClickListener(v -> {
                if (listener != null) listener.onScriptHelpRequested();
            });
        }
    }

    public boolean isPermissionCmdExpanded() {
        return isPermissionCmdExpandedByUser;
    }

    public void setPermissionCmdExpanded(boolean expanded) {
        this.isPermissionCmdExpandedByUser = expanded;
    }

    public boolean isAutoBlockerCmdExpanded() {
        return isAutoBlockerCmdExpandedByUser;
    }

    public void setAutoBlockerCmdExpanded(boolean expanded) {
        this.isAutoBlockerCmdExpandedByUser = expanded;
    }

    public void updateUi(boolean hasPermission, int blockerState, boolean notificationWarningNeeded, boolean allSystemsReady) {
        int colorPrimary = MaterialColors.getColor(context, com.google.android.material.R.attr.colorPrimary, 0);
        int colorPrimaryContainer = MaterialColors.getColor(context, com.google.android.material.R.attr.colorPrimaryContainer, 0);
        int colorOnPrimaryContainer = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnPrimaryContainer, 0);

        int colorSecondary = MaterialColors.getColor(context, com.google.android.material.R.attr.colorSecondary, 0);
        int colorSecondaryContainer = MaterialColors.getColor(context, com.google.android.material.R.attr.colorSecondaryContainer, 0);
        int colorOnSecondaryContainer = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSecondaryContainer, 0);

        int colorError = MaterialColors.getColor(context, com.google.android.material.R.attr.colorError, 0);
        int colorErrorContainer = MaterialColors.getColor(context, com.google.android.material.R.attr.colorErrorContainer, 0);
        int colorOnErrorContainer = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnErrorContainer, 0);

        boolean autoBlockerSupported = (blockerState != SamsungBlockerHelper.AUTO_BLOCKER_NOT_SUPPORTED);
        boolean isAutoBlockerOn = (blockerState == SamsungBlockerHelper.AUTO_BLOCKER_ACTIVE);

        // 1. Permission Item
        if (hasPermission) {
            iconPermission.setImageResource(R.drawable.ic_check_circle);
            iconPermission.setColorFilter(colorPrimary);
            textPermissionStatus.setText(R.string.status_permission_granted);
            badgePermission.setCardBackgroundColor(colorPrimaryContainer);
            textBadgePermission.setTextColor(colorOnPrimaryContainer);
            textBadgePermission.setText(R.string.badge_granted);
            if (cardPermissionContainer != null) {
                cardPermissionContainer.setClickable(true);
                cardPermissionContainer.setFocusable(true);
            }
            updatePermissionCommandVisibility(true);
        } else {
            isPermissionCmdExpandedByUser = false;
            iconPermission.setImageResource(R.drawable.ic_error_outline);
            iconPermission.setColorFilter(colorError);
            textPermissionStatus.setText(R.string.status_permission_missing);
            badgePermission.setCardBackgroundColor(colorErrorContainer);
            textBadgePermission.setTextColor(colorOnErrorContainer);
            textBadgePermission.setText(R.string.badge_missing);
            if (cardPermissionContainer != null) {
                cardPermissionContainer.setClickable(false);
                cardPermissionContainer.setFocusable(false);
            }
            if (layoutPermissionCommand != null) {
                layoutPermissionCommand.setVisibility(View.VISIBLE);
            }
        }

        // 2. Shape overlay styling for segments
        boolean hasCardBelowPermission = autoBlockerSupported || notificationWarningNeeded;
        if (cardPermissionContainer != null) {
            int shapeOverlay = hasCardBelowPermission
                    ? R.style.ShapeAppearanceOverlay_DebugPort_SegmentTop
                    : R.style.ShapeAppearanceOverlay_DebugPort_SegmentSingle;
            cardPermissionContainer.setShapeAppearanceModel(
                    ShapeAppearanceModel.builder(context, 0, shapeOverlay).build()
            );
            ViewGroup.LayoutParams lp = cardPermissionContainer.getLayoutParams();
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                int marginRes = hasCardBelowPermission
                        ? R.dimen.segment_margin_middle
                        : R.dimen.segment_margin_bottom;
                ((ViewGroup.MarginLayoutParams) lp).bottomMargin = context.getResources().getDimensionPixelSize(marginRes);
                cardPermissionContainer.setLayoutParams(lp);
            }
        }

        if (textExportScriptLabel != null) {
            textExportScriptLabel.setText(autoBlockerSupported
                    ? R.string.btn_export_setup_script
                    : R.string.btn_export_permission_script);
        }

        // 3. Samsung Auto Blocker Item
        if (!autoBlockerSupported) {
            if (cardAutoBlockerContainer != null) {
                cardAutoBlockerContainer.setVisibility(View.GONE);
            }
        } else {
            if (cardAutoBlockerContainer != null) {
                cardAutoBlockerContainer.setVisibility(View.VISIBLE);
                int blockerOverlay = notificationWarningNeeded
                        ? R.style.ShapeAppearanceOverlay_DebugPort_SegmentMiddle
                        : R.style.ShapeAppearanceOverlay_DebugPort_SegmentBottom;
                cardAutoBlockerContainer.setShapeAppearanceModel(
                        ShapeAppearanceModel.builder(context, 0, blockerOverlay).build()
                );
                ViewGroup.LayoutParams lp = cardAutoBlockerContainer.getLayoutParams();
                if (lp instanceof ViewGroup.MarginLayoutParams) {
                    int marginRes = notificationWarningNeeded
                            ? R.dimen.segment_margin_middle
                            : R.dimen.segment_margin_bottom;
                    ((ViewGroup.MarginLayoutParams) lp).bottomMargin = context.getResources().getDimensionPixelSize(marginRes);
                    cardAutoBlockerContainer.setLayoutParams(lp);
                }
            }

            if (blockerState == SamsungBlockerHelper.AUTO_BLOCKER_ACTIVE) {
                isAutoBlockerCmdExpandedByUser = false;
                iconAutoBlocker.setImageResource(R.drawable.ic_error_outline);
                iconAutoBlocker.setColorFilter(colorError);
                textAutoBlockerStatus.setText(R.string.status_auto_blocker_active);
                badgeAutoBlocker.setCardBackgroundColor(colorErrorContainer);
                textBadgeAutoBlocker.setTextColor(colorOnErrorContainer);
                textBadgeAutoBlocker.setText(R.string.badge_active);
                if (cardAutoBlockerContainer != null) {
                    cardAutoBlockerContainer.setClickable(false);
                    cardAutoBlockerContainer.setFocusable(false);
                }
                if (layoutAutoBlockerCommand != null) {
                    layoutAutoBlockerCommand.setVisibility(View.VISIBLE);
                }
            } else if (blockerState == SamsungBlockerHelper.AUTO_BLOCKER_OFF_SETTINGS) {
                iconAutoBlocker.setImageResource(R.drawable.ic_check_circle);
                iconAutoBlocker.setColorFilter(colorSecondary);
                textAutoBlockerStatus.setText(R.string.status_auto_blocker_off);
                badgeAutoBlocker.setCardBackgroundColor(colorSecondaryContainer);
                textBadgeAutoBlocker.setTextColor(colorOnSecondaryContainer);
                textBadgeAutoBlocker.setText(R.string.badge_off_settings);
                if (cardAutoBlockerContainer != null) {
                    cardAutoBlockerContainer.setClickable(true);
                    cardAutoBlockerContainer.setFocusable(true);
                }
                updateAutoBlockerCommandVisibility(blockerState);
            } else {
                iconAutoBlocker.setImageResource(R.drawable.ic_check_circle);
                iconAutoBlocker.setColorFilter(colorPrimary);
                textAutoBlockerStatus.setText(R.string.status_auto_blocker_frozen);
                badgeAutoBlocker.setCardBackgroundColor(colorPrimaryContainer);
                textBadgeAutoBlocker.setTextColor(colorOnPrimaryContainer);
                textBadgeAutoBlocker.setText(R.string.badge_frozen);
                if (cardAutoBlockerContainer != null) {
                    cardAutoBlockerContainer.setClickable(true);
                    cardAutoBlockerContainer.setFocusable(true);
                }
                updateAutoBlockerCommandVisibility(blockerState);
            }
        }

        // 4. Notification Warning Item
        if (cardNotificationContainer != null) {
            if (notificationWarningNeeded) {
                cardNotificationContainer.setVisibility(View.VISIBLE);
                int notifOverlay = R.style.ShapeAppearanceOverlay_DebugPort_SegmentBottom;
                cardNotificationContainer.setShapeAppearanceModel(
                        ShapeAppearanceModel.builder(context, 0, notifOverlay).build()
                );
                iconNotification.setImageResource(R.drawable.ic_error_outline);
                iconNotification.setColorFilter(colorError);
                badgeNotification.setCardBackgroundColor(colorErrorContainer);
                textBadgeNotification.setTextColor(colorOnErrorContainer);
                textBadgeNotification.setText(R.string.badge_enable);
            } else {
                cardNotificationContainer.setVisibility(View.GONE);
            }
        }

        // 5. Overall Readiness State
        if (allSystemsReady) {
            if (badgeAllReady != null) badgeAllReady.setVisibility(View.VISIBLE);
            if (layoutExportScriptSection != null) layoutExportScriptSection.setVisibility(View.GONE);
            if (textSectionStatus != null) textSectionStatus.setText(R.string.status_title_ready);
        } else {
            if (badgeAllReady != null) badgeAllReady.setVisibility(View.GONE);
            boolean needsExport = !hasPermission || blockerState == SamsungBlockerHelper.AUTO_BLOCKER_ACTIVE;
            if (layoutExportScriptSection != null) layoutExportScriptSection.setVisibility(needsExport ? View.VISIBLE : View.GONE);
            if (textSectionStatus != null) textSectionStatus.setText(R.string.status_title_actions);
        }
    }

    private void updatePermissionCommandVisibility(boolean hasPermission) {
        if (layoutPermissionCommand != null) {
            layoutPermissionCommand.setVisibility(!hasPermission || isPermissionCmdExpandedByUser
                    ? View.VISIBLE
                    : View.GONE);
        }
    }

    private void updateAutoBlockerCommandVisibility(int blockerState) {
        if (layoutAutoBlockerCommand != null) {
            layoutAutoBlockerCommand.setVisibility(blockerState == SamsungBlockerHelper.AUTO_BLOCKER_ACTIVE || isAutoBlockerCmdExpandedByUser
                    ? View.VISIBLE
                    : View.GONE);
        }
    }
}
