package dev.vibecoder.debugport;

import android.app.Activity;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.core.text.HtmlCompat;

import com.android.billingclient.api.ProductDetails;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.Map;

/**
 * Handles creation and presentation of bottom sheets and educational Material 3 dialogs.
 */
public final class DebugPortDialogHelper {

    public interface DialogActionListener {
        void onCopyToClipboard(String text, String message);
        void onShareText(String text, String title);
        void onExportScriptRequested();
        void onPermissionHelpRequested();
    }

    private DebugPortDialogHelper() {
    }

    public static AlertDialog showUntrustedWifiDialog(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return null;

        CharSequence msg = HtmlCompat.fromHtml(
                "Android automatically turned Wireless Debugging back off because this Wi-Fi network has not been authorized yet.<br><br>" +
                "Open <b>System Wireless Debugging</b> once on this Wi-Fi network and tap <b>Allow</b> (check <i>Always allow on this network</i> for 1-tap Quick Settings toggling).",
                HtmlCompat.FROM_HTML_MODE_LEGACY
        );

        return new MaterialAlertDialogBuilder(activity)
                .setIcon(getTintedDialogIcon(activity, R.drawable.ic_tile_wireless))
                .setTitle("Authorize This Wi-Fi Network")
                .setMessage(msg)
                .setPositiveButton("Open Settings", (d, w) -> AdbSettingsHelper.openWirelessDebuggingSettings(activity))
                .setNegativeButton("Cancel", null)
                .show();
    }

    public static AlertDialog showAutoBlockerHelpDialog(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return null;

        CharSequence formattedMessage = HtmlCompat.fromHtml(
                "<b>What this command does</b><br>" +
                "Freezes Samsung's Auto Blocker package (com.samsung.android.rampart) for user 0.<br><br>" +
                "<b>Why you need it</b><br>" +
                "Samsung Auto Blocker monitors physical USB ports and developer settings, blocking ADB commands, developer tooling, and sideloading. Even if you turn Auto Blocker OFF in Settings, background security policies can still silently prevent ADB from opening properly.<br><br>" +
                "<b>Knox &amp; safety</b><br>" +
                "Freezing a package via ADB does not trip Knox or void warranty. The app remains safely installed on the system partition.<br><br>" +
                "<b>How to revert</b><br>" +
                "Run from your PC:<br>" +
                "<tt>" + SamsungBlockerHelper.CMD_ENABLE + "</tt>",
                HtmlCompat.FROM_HTML_MODE_LEGACY
        );

        return new MaterialAlertDialogBuilder(activity)
                .setIcon(getTintedDialogIcon(activity, R.drawable.ic_help_outline))
                .setTitle("Why Freeze Auto Blocker?")
                .setMessage(formattedMessage)
                .setPositiveButton("Understood", null)
                .show();
    }

    public static AlertDialog showPermissionHelpDialog(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return null;

        CharSequence formattedMessage = HtmlCompat.fromHtml(
                "<b>What this command does</b><br>" +
                "Grants this app permission to modify system-level developer toggles (USB Debugging &amp; Wireless Debugging).<br><br>" +
                "<b>Why you need it</b><br>" +
                "Android restricts regular apps from toggling developer settings. Granting this once via PC ADB empowers both Quick Settings tiles to switch USB and Wireless Debugging on and off with 1 tap.<br><br>" +
                "<b>Safety &amp; revocation</b><br>" +
                "The permission is only used to toggle ADB states. Uninstalling the app revokes it completely.",
                HtmlCompat.FROM_HTML_MODE_LEGACY
        );

        return new MaterialAlertDialogBuilder(activity)
                .setIcon(getTintedDialogIcon(activity, R.drawable.ic_help_outline))
                .setTitle("Why WRITE_SECURE_SETTINGS?")
                .setMessage(formattedMessage)
                .setPositiveButton("Understood", null)
                .show();
    }

    public static AlertDialog showScriptHelpDialog(Activity activity, boolean samsungBlocker) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return null;

        String deviceModel = (Build.MODEL != null && !Build.MODEL.trim().isEmpty())
                ? TextUtils.htmlEncode(Build.MODEL.trim())
                : "phone";
        String scriptName = samsungBlocker ? "setup_debugport" : "grant_permission";
        String actionsHtml = samsungBlocker
                ? "1. Disables Samsung Auto Blocker (com.samsung.android.rampart)<br>" +
                  "2. Grants WRITE_SECURE_SETTINGS to DebugPort<br><br>"
                : "1. Grants WRITE_SECURE_SETTINGS to DebugPort so both Quick Settings tiles can toggle ADB in 1 tap<br><br>";
        String safetyHtml = samsungBlocker
                ? "Uses standard ADB commands with status confirmation and error handling. It does not modify system partitions or trip Knox."
                : "Uses standard ADB commands with status confirmation and error handling. Uninstalling the app revokes the permission completely.";

        CharSequence formattedMessage = HtmlCompat.fromHtml(
                "<b>What this script does</b><br>" +
                "1-click setup scripts (<b>" + scriptName + ".bat</b> for Windows, <b>" + scriptName + ".sh</b> for macOS/Linux) that automate your setup in seconds.<br><br>" +
                "<b>Actions performed</b><br>" +
                actionsHtml +
                "<b>How to use it</b><br>" +
                "1. Tap export to save both scripts into Downloads.<br>" +
                "2. Connect your " + deviceModel + " to your computer via USB.<br>" +
                "3. <b>Windows:</b> Double-click <tt>" + scriptName + ".bat</tt>.<br>" +
                "4. <b>macOS / Linux:</b> Run <tt>bash " + scriptName + ".sh</tt>.<br><br>" +
                "<b>Safety</b><br>" +
                safetyHtml,
                HtmlCompat.FROM_HTML_MODE_LEGACY
        );

        return new MaterialAlertDialogBuilder(activity)
                .setIcon(getTintedDialogIcon(activity, R.drawable.ic_help_outline))
                .setTitle("1-Click Setup Script Help")
                .setMessage(formattedMessage)
                .setPositiveButton("Understood", null)
                .show();
    }

    public static AlertDialog showWirelessAutoLockHelpDialog(Activity activity, DialogActionListener listener) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return null;

        CharSequence formattedMessage = HtmlCompat.fromHtml(
                "<b>How the timer works</b><br>" +
                "Countdown starts immediately as soon as Wireless Debugging turns on and automatically closes the port once your chosen time limit expires. (Android also disables Wireless Debugging immediately if Wi-Fi disconnects.)<br><br>" +
                "<b>Resetting via ADB (AI Agents &amp; Scripts)</b><br>" +
                "AI coding agents or build scripts can reset the countdown back to your configured slider limit mid-work so the session doesn't expire during an active task:<br><br>" +
                "<tt>" + AdbControlProvider.CMD_ADB_RESET + "</tt><br><br>" +
                "<b>Check remaining time</b><br>" +
                "<tt>" + AdbControlProvider.CMD_ADB_STATUS + "</tt><br><br>" +
                "<b>Security</b><br>" +
                "Protected at the OS level (<tt>SHELL_UID</tt>) — only an authenticated ADB host can reset the timer, never apps installed on your phone.",
                HtmlCompat.FROM_HTML_MODE_LEGACY
        );

        AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
                .setIcon(getTintedDialogIcon(activity, R.drawable.ic_help_outline))
                .setTitle("Session Timeout & ADB Reset")
                .setMessage(formattedMessage)
                .setNeutralButton("Copy Cmd", (d, w) -> {
                    if (listener != null) {
                        listener.onCopyToClipboard(AdbControlProvider.CMD_ADB_RESET, "ADB reset command copied");
                    }
                })
                .setNegativeButton("Share", (d, w) -> {
                    if (listener != null) {
                        listener.onShareText(AdbControlProvider.CMD_ADB_RESET, "Share ADB Reset Command to PC");
                    }
                })
                .setPositiveButton("Done", null)
                .show();
        configureSingleRowButtons(dialog);
        return dialog;
    }

    public static BottomSheetDialog createPermissionBottomSheet(Activity activity,
                                                                  boolean autoBlockerSupported,
                                                                  DialogActionListener listener) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return null;

        BottomSheetDialog sheet = new BottomSheetDialog(activity);
        sheet.setContentView(R.layout.bottom_sheet_permission);

        BottomSheetBehavior<?> permBehavior = sheet.getBehavior();
        permBehavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        permBehavior.setSkipCollapsed(true);

        MaterialButton btnOpenDevSettings = sheet.findViewById(R.id.btnOpenDevSettings);
        View btnSheetCopy = sheet.findViewById(R.id.btnSheetCopy);
        View btnSheetShare = sheet.findViewById(R.id.btnSheetShare);
        View btnSheetHelp = sheet.findViewById(R.id.btnSheetHelp);
        MaterialButton btnSheetExportBat = sheet.findViewById(R.id.btnSheetExportBat);

        if (btnOpenDevSettings != null) {
            btnOpenDevSettings.setOnClickListener(v -> {
                openDeveloperOptions(activity);
                sheet.dismiss();
            });
        }

        if (btnSheetCopy != null && listener != null) {
            btnSheetCopy.setOnClickListener(v ->
                    listener.onCopyToClipboard(SetupScriptExporter.CMD_GRANT, "Grant command copied"));
        }

        if (btnSheetShare != null && listener != null) {
            btnSheetShare.setOnClickListener(v ->
                    listener.onShareText(SetupScriptExporter.CMD_GRANT, "Share ADB Command to PC"));
        }

        if (btnSheetHelp != null) {
            btnSheetHelp.setOnClickListener(v -> {
                if (listener != null) {
                    listener.onPermissionHelpRequested();
                } else {
                    showPermissionHelpDialog(activity);
                }
            });
        }

        if (btnSheetExportBat != null) {
            btnSheetExportBat.setText(autoBlockerSupported
                    ? "Export setup_debugport (.bat & .sh)"
                    : "Export grant_permission (.bat & .sh)");
            btnSheetExportBat.setOnClickListener(v -> {
                sheet.dismiss();
                if (listener != null) {
                    listener.onExportScriptRequested();
                }
            });
        }

        return sheet;
    }

    public static void openDeveloperOptions(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        try {
            android.content.Intent intent = new android.content.Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS);
            intent.putExtra(":settings:fragment_args_key", "enable_adb");
            Bundle bundle = new Bundle();
            bundle.putString(":settings:fragment_args_key", "enable_adb");
            intent.putExtra(":settings:show_fragment_args", bundle);
            activity.startActivity(intent);
        } catch (Exception e) {
            try {
                activity.startActivity(new android.content.Intent(Settings.ACTION_SETTINGS));
            } catch (Exception ignored) {
            }
        }
    }

    public static BottomSheetDialog createSupportBottomSheet(Activity activity,
                                                              BillingManager billingManager,
                                                              String githubUrl) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return null;

        BottomSheetDialog sheet = new BottomSheetDialog(activity);
        sheet.setContentView(R.layout.bottom_sheet_support);

        BottomSheetBehavior<?> behavior = sheet.getBehavior();
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        behavior.setSkipCollapsed(true);

        View cardSmall = sheet.findViewById(R.id.cardCoffeeSmall);
        MaterialButton btnSmall = sheet.findViewById(R.id.btnPriceSmall);
        View cardMedium = sheet.findViewById(R.id.cardCoffeeMedium);
        MaterialButton btnMedium = sheet.findViewById(R.id.btnPriceMedium);
        View cardLarge = sheet.findViewById(R.id.cardCoffeeLarge);
        MaterialButton btnLarge = sheet.findViewById(R.id.btnPriceLarge);
        TextView textStatus = sheet.findViewById(R.id.textSupportStatus);
        MaterialButton btnGitHub = sheet.findViewById(R.id.btnSupportGitHub);

        // Prepopulate prices if already loaded
        updateSupportPriceButton(btnSmall, billingManager != null ? billingManager.getProductDetails(BillingManager.PRODUCT_COFFEE_SMALL) : null);
        updateSupportPriceButton(btnMedium, billingManager != null ? billingManager.getProductDetails(BillingManager.PRODUCT_COFFEE_MEDIUM) : null);
        updateSupportPriceButton(btnLarge, billingManager != null ? billingManager.getProductDetails(BillingManager.PRODUCT_COFFEE_LARGE) : null);

        if (billingManager != null && !billingManager.isReady() && textStatus != null) {
            textStatus.setVisibility(View.VISIBLE);
            textStatus.setText(R.string.support_status_loading);
        }

        View.OnClickListener smallClick = v -> {
            if (billingManager != null) {
                billingManager.launchPurchaseFlow(activity, BillingManager.PRODUCT_COFFEE_SMALL);
            }
        };
        if (cardSmall != null) cardSmall.setOnClickListener(smallClick);
        if (btnSmall != null) btnSmall.setOnClickListener(smallClick);

        View.OnClickListener mediumClick = v -> {
            if (billingManager != null) {
                billingManager.launchPurchaseFlow(activity, BillingManager.PRODUCT_COFFEE_MEDIUM);
            }
        };
        if (cardMedium != null) cardMedium.setOnClickListener(mediumClick);
        if (btnMedium != null) btnMedium.setOnClickListener(mediumClick);

        View.OnClickListener largeClick = v -> {
            if (billingManager != null) {
                billingManager.launchPurchaseFlow(activity, BillingManager.PRODUCT_COFFEE_LARGE);
            }
        };
        if (cardLarge != null) cardLarge.setOnClickListener(largeClick);
        if (btnLarge != null) btnLarge.setOnClickListener(largeClick);

        if (btnGitHub != null) {
            btnGitHub.setOnClickListener(v -> {
                try {
                    Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(githubUrl));
                    activity.startActivity(intent);
                } catch (Exception ignored) {
                }
            });
        }

        return sheet;
    }

    public static void updateSupportBottomSheetPrices(BottomSheetDialog sheet, Map<String, ProductDetails> products) {
        if (sheet == null || !sheet.isShowing() || products == null) return;

        MaterialButton btnSmall = sheet.findViewById(R.id.btnPriceSmall);
        MaterialButton btnMedium = sheet.findViewById(R.id.btnPriceMedium);
        MaterialButton btnLarge = sheet.findViewById(R.id.btnPriceLarge);
        TextView textStatus = sheet.findViewById(R.id.textSupportStatus);

        updateSupportPriceButton(btnSmall, products.get(BillingManager.PRODUCT_COFFEE_SMALL));
        updateSupportPriceButton(btnMedium, products.get(BillingManager.PRODUCT_COFFEE_MEDIUM));
        updateSupportPriceButton(btnLarge, products.get(BillingManager.PRODUCT_COFFEE_LARGE));

        if (textStatus != null) {
            textStatus.setVisibility(View.GONE);
        }
    }

    private static void updateSupportPriceButton(MaterialButton button, ProductDetails details) {
        if (button == null || details == null) return;
        ProductDetails.OneTimePurchaseOfferDetails offer = details.getOneTimePurchaseOfferDetails();
        if (offer != null && !TextUtils.isEmpty(offer.getFormattedPrice())) {
            String formattedPrice = offer.getFormattedPrice();
            String tipText = button.getContext().getString(R.string.support_tip_button_format, formattedPrice);
            button.setText(tipText);
        }
    }

    public static void setSupportBottomSheetStatus(BottomSheetDialog sheet, String statusMessage) {
        if (sheet == null || !sheet.isShowing()) return;
        TextView textStatus = sheet.findViewById(R.id.textSupportStatus);
        if (textStatus != null) {
            textStatus.setText(statusMessage);
            textStatus.setVisibility(View.VISIBLE);
        }
    }

    public static AlertDialog showThankYouDialog(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return null;

        return new MaterialAlertDialogBuilder(activity)
                .setIcon(getTintedDialogIcon(activity, R.drawable.ic_coffee))
                .setTitle(R.string.support_thank_you_title)
                .setMessage(R.string.support_thank_you_message)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    public static AlertDialog showWatchSetupDialog(Activity activity, DialogActionListener listener) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return null;

        CharSequence msg = HtmlCompat.fromHtml(
                "<b>1. Enable Wireless Debugging on Watch</b><br>" +
                "Open <b>Settings → About watch → Software</b> and tap <b>Software version</b> 7 times, then turn on <b>Developer options → ADB debugging</b> and <b>Wireless debugging</b>.<br><br>" +
                "<b>2. Pair &amp; Connect from PC</b><br>" +
                "<tt>adb pair &lt;watch-ip&gt;:&lt;pair-port&gt;</tt><br>" +
                "<tt>adb connect &lt;watch-ip&gt;:&lt;connect-port&gt;</tt><br><br>" +
                "<b>3. Install DebugPort Wear &amp; Grant Permission</b><br>" +
                "<tt>adb -s &lt;watch&gt; install -r wear-debug.apk</tt><br>" +
                "<tt>" + SetupScriptExporter.CMD_GRANT + "</tt><br><br>" +
                "<b>4. Required for Phone QS Tile Keep-Alive:</b><br>" +
                "In DebugPort on your watch, tap <b>Allow Unrestricted Battery</b> (and <b>Allow Notifications</b>), or run via ADB:<br>" +
                "<tt>adb -s &lt;watch&gt; shell dumpsys deviceidle whitelist +dev.vibecoder.debugport</tt><br><br>" +
                "<i>Tip: Keep Watch on Wi-Fi and check \"Always allow on this network\" once on the watch screen.</i>",
                HtmlCompat.FROM_HTML_MODE_LEGACY
        );

        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(activity)
                .setIcon(getTintedDialogIcon(activity, R.drawable.ic_watch))
                .setTitle(R.string.watch_setup_dialog_title)
                .setMessage(msg)
                .setPositiveButton("Close", null);

        if (listener != null) {
            builder.setNeutralButton("Copy Grant", (d, w) ->
                    listener.onCopyToClipboard(
                            SetupScriptExporter.CMD_GRANT,
                            "Copied: " + SetupScriptExporter.CMD_GRANT
                    )
            );
            builder.setNegativeButton("Share", (d, w) ->
                    listener.onShareText(
                            SetupScriptExporter.CMD_GRANT,
                            "Share Watch ADB Grant Command"
                    )
            );
        }

        AlertDialog dialog = builder.show();
        configureSingleRowButtons(dialog);
        return dialog;
    }

    private static Drawable getTintedDialogIcon(Activity activity, @DrawableRes int iconRes) {
        Drawable drawable = ContextCompat.getDrawable(activity, iconRes);
        if (drawable == null) return null;
        Drawable wrapped = DrawableCompat.wrap(drawable.mutate());
        int tintColor = MaterialColors.getColor(
                activity,
                com.google.android.material.R.attr.colorOnSurface,
                0xFF1D1B20
        );
        DrawableCompat.setTint(wrapped, tintColor);
        return wrapped;
    }

    private static void configureSingleRowButtons(AlertDialog dialog) {
        if (dialog == null) return;
        Button neutral = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        Button negative = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
        Button positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE);

        styleActionButton(neutral, 0);
        styleActionButton(negative, 4);
        styleActionButton(positive, 4);

        Button anchor = positive != null ? positive : (negative != null ? negative : neutral);
        if (anchor != null && anchor.getParent() instanceof ViewGroup) {
            ViewGroup buttonBar = (ViewGroup) anchor.getParent();
            int barPaddingH = dpToPx(buttonBar, 8);
            buttonBar.setPaddingRelative(
                    barPaddingH,
                    buttonBar.getPaddingTop(),
                    barPaddingH,
                    buttonBar.getPaddingBottom()
            );
            buttonBar.requestLayout();
        }
    }

    private static void styleActionButton(Button button, int marginStartDp) {
        if (button == null || button.getVisibility() != View.VISIBLE) return;
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setSingleLine(true);
        button.setMaxLines(1);
        button.setEllipsize(TextUtils.TruncateAt.END);

        int padH = dpToPx(button, 10);
        button.setPaddingRelative(padH, button.getPaddingTop(), padH, button.getPaddingBottom());

        ViewGroup.LayoutParams lp = button.getLayoutParams();
        if (lp instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
            mlp.setMarginStart(dpToPx(button, marginStartDp));
            mlp.setMarginEnd(0);
            button.setLayoutParams(mlp);
        }
    }

    private static int dpToPx(View view, int dp) {
        return Math.round(dp * view.getResources().getDisplayMetrics().density);
    }
}
