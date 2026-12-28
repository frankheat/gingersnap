package io.frankheat.gingersnap;

import android.content.*;
import android.net.Uri;
import android.provider.Settings;
import android.view.View;
import android.widget.*;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.button.MaterialButton;
import androidx.core.view.ViewCompat;
import java.io.*;
import java.util.Arrays;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Owns the HTTPS settings page and failed-certificate dialog for one activity. */
final class CertificateSetupController {
    private final AppCompatActivity activity;
    private final Session session;
    private final BrowserTabs browserTabs;
    private final ScreenWidgets widgets;
    private final BooleanSupplier canReload;
    private final Consumer<String> message;
    private final ActivityResultLauncher<String> exportCa;
    private AlertDialog caDialog;
    private final Runnable openSetup, openBrowser;
    private int caCheck;

    CertificateSetupController(
            AppCompatActivity activity,
            Session session,
            BrowserTabs browserTabs,
            ScreenWidgets widgets,
            BooleanSupplier canReload,
            Runnable openSetup,
            Runnable openBrowser,
            Consumer<String> message) {
        this.activity = activity;
        this.session = session;
        this.browserTabs = browserTabs;
        this.widgets = widgets;
        this.canReload = canReload;
        this.openSetup = openSetup;
        this.openBrowser = openBrowser;
        this.message = message;
        exportCa =
                activity.registerForActivityResult(
                        new ActivityResultContracts.CreateDocument("application/x-x509-ca-cert"),
                        uri -> {
                            if (uri == null) return;
                            session.io.execute(() -> exportCertificate(uri));
                        });
    }

    void dismiss() {
        if (caDialog != null) caDialog.dismiss();
    }

    void showTlsError() {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        if (!session.proxyEnabled()) {
            message.accept(activity.getString(R.string.browser_untrusted_certificate));
            return;
        }
        if (caDialog != null) return;
        caDialog =
                new MaterialAlertDialogBuilder(activity)
                        .setTitle(R.string.ui_untrusted_certificate)
                        .setNeutralButton(R.string.ui_reload, null)
                        .setMessage(R.string.ca_untrusted_instructions)
                        .setPositiveButton(R.string.ui_setup, (d, w) -> openSetup.run())
                        .setNegativeButton(R.string.ui_close, null)
                        .create();
        caDialog.setOnDismissListener(
                dialog -> {
                    if (caDialog == dialog) caDialog = null;
                });
        caDialog.show();
        caDialog.getButton(DialogInterface.BUTTON_NEUTRAL).setVisibility(View.GONE);
        refresh();
    }

    private void exportCertificate(Uri uri) {
        String result;
        try {
            var ca = session.ca;
            if (ca == null)
                throw new IOException(activity.getString(R.string.ui_the_ca_is_not_ready_yet));
            byte[] encoded = ca.encoded();
            var resolver = activity.getContentResolver();
            try (OutputStream stream = resolver.openOutputStream(uri, "wt")) {
                if (stream == null)
                    throw new IOException(activity.getString(R.string.ca_export_failed));
                stream.write(encoded);
            }
            try (InputStream input = resolver.openInputStream(uri)) {
                if (input == null)
                    throw new IOException(activity.getString(R.string.ca_export_failed));
                byte[] saved = new byte[encoded.length];
                new DataInputStream(input).readFully(saved);
                if (input.read() != -1 || !Arrays.equals(encoded, saved))
                    throw new IOException(activity.getString(R.string.ca_export_failed));
            }
            result = activity.getString(R.string.ca_exported);
        } catch (Exception e) {
            String detail = e.getMessage();
            result =
                    activity.getString(R.string.ui_export)
                            + (e instanceof EOFException || detail == null
                                    ? activity.getString(R.string.ca_export_failed)
                                    : detail);
        }
        String notice = result;
        activity.runOnUiThread(
                () -> {
                    if (!activity.isDestroyed() && !activity.isFinishing()) message.accept(notice);
                });
    }

    private int certificateStatus(Throwable failure) {
        if (failure instanceof java.security.cert.CertificateExpiredException)
            return R.string.ca_expired;
        if (failure != null) return R.string.ca_check_failed;
        try {
            var store = java.security.KeyStore.getInstance("AndroidCAStore");
            store.load(null);
            return session.ca.installedIn(store) ? R.string.ca_installed : R.string.ca_missing;
        } catch (java.security.cert.CertificateExpiredException expired) {
            return R.string.ca_expired;
        } catch (Exception unavailable) {
            return R.string.ca_check_failed;
        }
    }

    void refresh() {
        var dialog = caDialog;
        TextView status = activity.findViewById(R.id.ca_status);
        if (dialog == null && status == null) return;
        int check = ++caCheck;
        var tab = browserTabs.active();
        long revision = tab == null ? -1 : tab.documentRevision;
        session.ready
                .handleAsync((ignored, failure) -> certificateStatus(failure), session.io)
                .thenAccept(
                        result ->
                                activity.runOnUiThread(
                                        () -> {
                                            if (check != caCheck
                                                    || activity.isDestroyed()
                                                    || activity.isFinishing()) return;
                                            if (dialog != null
                                                    && caDialog == dialog
                                                    && dialog.isShowing())
                                                renderCertificateStatus(
                                                        dialog, result, tab, revision);
                                            if (status != null
                                                    && status
                                                            == activity.findViewById(
                                                                    R.id.ca_status))
                                                updatePage(status, result, tab, revision);
                                        }));
    }

    private boolean canRetryCertificate(BrowserTabs.Tab tab, long revision) {
        return tab != null
                && tab == browserTabs.active()
                && tab.documentRevision == revision
                && tab.certificateFailure
                && tab.failed
                && !tab.loading;
    }

    private void renderCertificateStatus(
            AlertDialog dialog, int result, BrowserTabs.Tab tab, long revision) {
        boolean installed = result == R.string.ca_installed;
        dialog.setTitle(installed ? R.string.ca_installed : R.string.ui_untrusted_certificate);
        dialog.setMessage(
                activity.getString(
                        installed
                                ? R.string.ca_installed_retry
                                : R.string.ca_untrusted_instructions));
        var retry = dialog.getButton(DialogInterface.BUTTON_NEUTRAL);
        if (retry == null) return;
        retry.setVisibility(
                installed && canRetryCertificate(tab, revision) ? View.VISIBLE : View.GONE);
        retry.setOnClickListener(
                v -> {
                    dialog.dismiss();
                    if (installed && canReload.getAsBoolean() && canRetryCertificate(tab, revision))
                        browserTabs.reload();
                });
    }

    private final DelayedStatus loadingStatus = new DelayedStatus();

    void populate(LinearLayout content) {
        var card = widgets.card();
        card.setRadius(widgets.dp(28));
        card.setStrokeWidth(0);
        var body = widgets.column(16);
        card.addView(body, new FrameLayout.LayoutParams(-1, -2));
        content.addView(card, new LinearLayout.LayoutParams(-1, -2));

        var status = widgets.text("", 18, true);
        loadingStatus.cancel();
        loadingStatus.start(
                () -> {
                    if (status.isAttachedToWindow()) status.setText(R.string.ca_checking);
                });
        status.setId(R.id.ca_status);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);

        status.setCompoundDrawablePadding(widgets.dp(10));
        body.addView(status);
        var steps = widgets.column(0);
        steps.setId(R.id.ca_steps);
        steps.setVisibility(View.GONE);
        widgets.gap(steps, 12);
        steps.addView(
                widgets.text(activity.getString(R.string.ca_installation_explanation), 15, false));
        widgets.gap(steps, 16);
        steps.addView(widgets.text(activity.getString(R.string.ui_ca_install_steps), 14, false));
        body.addView(steps, new LinearLayout.LayoutParams(-1, -2));
        widgets.gap(body, 16);

        var export =
                widgets.button(
                        activity.getString(R.string.ui_export_ca_certificate),
                        false,
                        () -> {
                            if (session.ca == null) {
                                message.accept(
                                        activity.getString(
                                                R.string
                                                        .ui_preparing_certificate_try_again_in_a_few_seconds));
                                return;
                            }
                            exportCa.launch("gingersnap-ca.crt");
                        });
        export.setId(R.id.ca_export);
        export.setIconResource(R.drawable.ic_download);
        export.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
        body.addView(export, new LinearLayout.LayoutParams(-1, -2));
        var settings =
                widgets.button(
                        activity.getString(R.string.ui_open_android_settings),
                        true,
                        () -> {
                            try {
                                activity.startActivity(new Intent(Settings.ACTION_SETTINGS));
                            } catch (ActivityNotFoundException e) {
                                message.accept(activity.getString(R.string.ui_unavailable));
                            }
                        });
        settings.setId(R.id.ca_open_settings);
        body.addView(settings, new LinearLayout.LayoutParams(-1, -2));
        var reload = widgets.button(activity.getString(R.string.ui_reload), true, null);
        reload.setId(R.id.ca_reload);
        reload.setVisibility(View.GONE);
        body.addView(reload, new LinearLayout.LayoutParams(-1, -2));
        widgets.gap(content, 16);
        addFingerprint(content);
        content.post(this::refresh);
    }

    private void updatePage(TextView status, int result, BrowserTabs.Tab tab, long revision) {
        loadingStatus.cancel();
        status.setText(result);
        boolean installed = result == R.string.ca_installed;
        int tint =
                installed
                        ? (TrafficHighlighter.isDark(activity) ? 0xff81dba6 : 0xff126835)
                        : widgets.color(androidx.appcompat.R.attr.colorError);
        status.setCompoundDrawablesRelativeWithIntrinsicBounds(
                installed ? R.drawable.ic_certificate : R.drawable.ic_info, 0, 0, 0);
        androidx.core.widget.TextViewCompat.setCompoundDrawableTintList(
                status, android.content.res.ColorStateList.valueOf(tint));
        activity.findViewById(R.id.ca_steps)
                .setVisibility(result == R.string.ca_missing ? View.VISIBLE : View.GONE);
        View retry = activity.findViewById(R.id.ca_reload);
        retry.setVisibility(
                installed && canRetryCertificate(tab, revision) ? View.VISIBLE : View.GONE);
        retry.setOnClickListener(
                v -> {
                    if (installed
                            && canReload.getAsBoolean()
                            && canRetryCertificate(tab, revision)) {
                        openBrowser.run();
                        browserTabs.reload();
                    }
                });
        TextView fingerprint = activity.findViewById(R.id.ca_fingerprint);
        String value = null;
        try {
            if (session.ca != null) value = session.ca.fingerprint();
        } catch (java.security.GeneralSecurityException ignored) {
            // Keep the fingerprint unavailable and copying disabled.
        }
        // Eight bytes per row so the fingerprint is easy to compare with another device.
        if (value == null) fingerprint.setText(R.string.ui_unavailable);
        else
            fingerprint.setText(
                    new StringBuilder(value).insert(72, '\n').insert(48, '\n').insert(24, '\n'));

        activity.findViewById(R.id.ca_copy_fingerprint).setEnabled(value != null);
    }

    private void addFingerprint(LinearLayout content) {
        var card = widgets.card();
        card.setRadius(widgets.dp(28));
        card.setStrokeWidth(0);
        var body = widgets.column(0);
        var details = widgets.column(16);
        details.setVisibility(View.GONE);
        var toggle =
                widgets.button(activity.getString(R.string.ui_sha_256_fingerprint), true, null);
        toggle.setOnClickListener(
                v -> {
                    boolean expand = details.getVisibility() != View.VISIBLE;
                    details.setVisibility(expand ? View.VISIBLE : View.GONE);
                    toggle.setIconResource(expand ? R.drawable.ic_up : R.drawable.ic_down);
                    ViewCompat.setStateDescription(
                            toggle,
                            activity.getString(
                                    expand ? R.string.ca_expanded : R.string.ca_collapsed));
                });
        toggle.setId(R.id.ca_fingerprint_toggle);
        toggle.setIconResource(R.drawable.ic_down);
        toggle.setIconGravity(MaterialButton.ICON_GRAVITY_END);
        toggle.setGravity(android.view.Gravity.START | android.view.Gravity.CENTER_VERTICAL);
        toggle.setMinHeight(widgets.dp(64));
        ViewCompat.setStateDescription(toggle, activity.getString(R.string.ca_collapsed));
        body.addView(toggle, new LinearLayout.LayoutParams(-1, -2));
        var fingerprint = widgets.text(activity.getString(R.string.ui_preparing_ca), 14, false);
        fingerprint.setId(R.id.ca_fingerprint);
        fingerprint.setTypeface(AppFonts.editor(activity));
        fingerprint.setTextIsSelectable(true);
        details.addView(fingerprint);
        widgets.gap(details, 8);
        var copy =
                widgets.button(
                        activity.getString(R.string.ca_copy_fingerprint),
                        true,
                        () -> {
                            activity.getSystemService(ClipboardManager.class)
                                    .setPrimaryClip(
                                            ClipData.newPlainText(
                                                    activity.getString(
                                                            R.string.ui_sha_256_fingerprint),
                                                    fingerprint
                                                            .getText()
                                                            .toString()
                                                            .replace("\n", "")));
                            if (android.os.Build.VERSION.SDK_INT < 33)
                                message.accept(activity.getString(R.string.ca_fingerprint_copied));
                        });
        copy.setId(R.id.ca_copy_fingerprint);
        copy.setEnabled(false);
        copy.setIconResource(R.drawable.ic_copy);
        copy.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
        details.addView(copy, new LinearLayout.LayoutParams(-1, -2));
        body.addView(details, new LinearLayout.LayoutParams(-1, -2));
        card.addView(body, new FrameLayout.LayoutParams(-1, -2));
        content.addView(card, new LinearLayout.LayoutParams(-1, -2));
    }
}
