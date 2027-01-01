package io.frankheat.gingersnap;

import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.view.Gravity;
import android.webkit.WebView;
import android.widget.*;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.stream.Collectors;

final class AboutSettings {
    private static final String REPO = "https://github.com/frankheat/gingersnap";
    private final LinearLayout body;
    private final ScreenWidgets ui;
    private final Context context;

    AboutSettings(LinearLayout body, ScreenWidgets ui) {
        this.body = body;
        this.ui = ui;
        context = body.getContext();
    }

    void overview(Runnable license, Runnable thirdParty) {
        body.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(12));
        ui.gap(body, 2);
        var heading = ui.column(0);
        heading.setGravity(Gravity.CENTER);
        body.addView(heading, new LinearLayout.LayoutParams(-1, -2));
        var logo = new ImageView(context);
        logo.setImageResource(R.mipmap.ic_gingersnap);
        heading.addView(logo, new LinearLayout.LayoutParams(ui.dp(80), ui.dp(80)));
        ui.gap(heading, 4);
        var name = ui.text(context.getString(R.string.about_name), 24, true);
        name.setGravity(Gravity.CENTER);
        heading.addView(name);
        var author = ui.text(context.getString(R.string.about_author), 15, false);
        author.setGravity(Gravity.CENTER);
        heading.addView(author);
        ui.gap(body, 12);
        details();
        ui.gap(body, 12);
        var links = group();
        external(links, R.string.about_changes, "/releases");
        external(links, R.string.about_source, "");
        external(links, R.string.about_issue, "/issues/new");
        external(links, R.string.about_security, "/security/advisories/new");
        ui.finishCategory(links);
        ui.gap(body, 12);
        var legal = group();
        external(legal, R.string.about_privacy, "/blob/main/PRIVACY.md");
        action(legal, context.getString(R.string.about_license), false, license);
        action(legal, context.getString(R.string.about_third_party), false, thirdParty);
        ui.finishCategory(legal);
    }

    private void details() {
        var box = ui.column(0);
        box.setId(R.id.about_details);
        box.setPadding(ui.dp(18), ui.dp(13), ui.dp(18), ui.dp(13));
        var bg = new GradientDrawable();
        bg.setCornerRadius(ui.dp(24));
        bg.setColor(ui.color(com.google.android.material.R.attr.colorSurfaceContainerHigh));
        box.setBackground(bg);
        body.addView(box, new LinearLayout.LayoutParams(-1, -2));
        var info = new StringBuilder(context.getString(R.string.about_name));
        detail(
                box,
                info,
                R.string.about_version,
                context.getString(
                        R.string.about_build, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE));
        if (!BuildConfig.GIT_COMMIT.isEmpty())
            detail(box, info, R.string.about_commit, BuildConfig.GIT_COMMIT);
        detail(
                box,
                info,
                R.string.about_android,
                context.getString(
                        R.string.about_api, Build.VERSION.RELEASE, Build.VERSION.SDK_INT));
        var web = WebView.getCurrentWebViewPackage();
        if (web != null && web.versionName != null)
            detail(box, info, R.string.about_webview, web.versionName);
        box.setOnLongClickListener(
                v -> {
                    context.getSystemService(ClipboardManager.class)
                            .setPrimaryClip(
                                    ClipData.newPlainText(
                                            context.getString(R.string.about_title),
                                            info.toString()));
                    if (Build.VERSION.SDK_INT < 33)
                        Toast.makeText(context, R.string.about_copied, Toast.LENGTH_SHORT).show();
                    return true;
                });
        ViewCompat.replaceAccessibilityAction(
                box,
                AccessibilityActionCompat.ACTION_LONG_CLICK,
                context.getString(R.string.about_copy),
                null);
    }

    private void detail(LinearLayout box, StringBuilder info, int key, String value) {
        String label = context.getString(key);
        info.append('\n').append(label).append(": ").append(value);
        var line = ui.row();
        line.setMinimumHeight(ui.dp(27));
        line.addView(ui.text(label, 14, false), new LinearLayout.LayoutParams(0, -2, 1));
        var data = ui.text(value, 14, false);
        data.setGravity(Gravity.END);
        data.setTextColor(ui.color(com.google.android.material.R.attr.colorOnSurface));
        line.addView(data, new LinearLayout.LayoutParams(0, -2, 2));
        box.addView(line, new LinearLayout.LayoutParams(-1, -2));
    }

    private LinearLayout group() {
        var group = ui.column(0);
        body.addView(group, new LinearLayout.LayoutParams(-1, -2));
        return group;
    }

    private void external(LinearLayout group, int title, String path) {
        action(
                group,
                context.getString(title),
                true,
                () -> {
                    try {
                        context.startActivity(
                                new Intent(Intent.ACTION_VIEW, Uri.parse(REPO + path)));
                    } catch (ActivityNotFoundException | SecurityException e) {
                        Toast.makeText(context, R.string.about_open_failed, Toast.LENGTH_SHORT)
                                .show();
                    }
                });
    }

    private void action(LinearLayout group, String title, boolean external, Runnable onClick) {
        if (group.getChildCount() > 0) ui.gap(group, 3);
        var row = ui.row();
        row.setPadding(ui.dp(18), ui.dp(6), ui.dp(18), ui.dp(6));
        row.setMinimumHeight(ui.dp(52));
        var label = ui.text(title, 16, false);
        label.setTextColor(ui.color(com.google.android.material.R.attr.colorOnSurface));
        row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
        var end = new ImageView(context);
        end.setImageResource(external ? R.drawable.ic_open_external : R.drawable.ic_chevron_right);
        if (external) end.setContentDescription(context.getString(R.string.about_external));
        end.setImageTintList(
                ColorStateList.valueOf(
                        ui.color(com.google.android.material.R.attr.colorOnSurfaceVariant)));
        row.addView(end, new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)));
        var card = ui.card();
        card.setStrokeWidth(0);
        card.setCardBackgroundColor(
                ui.color(com.google.android.material.R.attr.colorSurfaceContainerHigh));
        card.addView(row, new FrameLayout.LayoutParams(-1, -2));
        card.setOnClickListener(v -> onClick.run());
        group.addView(card, new LinearLayout.LayoutParams(-1, -2));
    }

    void license() {
        var text = ui.text(read("gingersnap-LICENSE.txt"), 14, false);
        text.setTextIsSelectable(true);
        body.addView(text);
    }

    void thirdParty() {
        var list = group();
        notice(list, context.getString(R.string.about_libraries), "material-symbols-LICENSE.txt");
        notice(list, context.getString(R.string.about_desugar), "desugar-LICENSE.txt");
        notice(list, "Bouncy Castle", "/META-INF/LICENSE.md");
        notice(list, "Brotli", "brotli-LICENSE.txt");
        notice(list, "CommonMark Java", "commonmark-LICENSE.txt");
        notice(list, "Netty", "netty-NOTICE.txt", "material-symbols-LICENSE.txt");
        notice(list, "RE2/J", "re2j-LICENSE.txt");
        notice(list, "highlight.js", "http-themes.txt", "highlightjs-LICENSE.txt");
        ui.finishCategory(list);
        ui.gap(body, 12);
        var fonts = group();
        notice(fonts, "DejaVu Sans Mono", "dejavu-LICENSE.txt");
        notice(fonts, "IBM Plex Mono", "google-fonts-ibmplexmono-OFL.txt");
        notice(fonts, "Inter", "google-fonts-inter-OFL.txt");
        notice(fonts, "JetBrains Mono", "google-fonts-jetbrainsmono-OFL.txt");
        notice(fonts, "Manrope", "google-fonts-manrope-OFL.txt");
        notice(fonts, "Roboto", "google-fonts-roboto-OFL.txt");
        notice(fonts, "Roboto Mono", "google-fonts-robotomono-OFL.txt");
        ui.finishCategory(fonts);
    }

    private void notice(LinearLayout list, String title, String... files) {
        action(
                list,
                title,
                false,
                () -> {
                    var dialog =
                            new MaterialAlertDialogBuilder(context)
                                    .setTitle(title)
                                    .setMessage(read(files))
                                    .setPositiveButton(R.string.ui_close, null)
                                    .show();
                    TextView message = dialog.findViewById(android.R.id.message);
                    if (message != null) message.setTextIsSelectable(true);
                });
    }

    private String read(String... files) {
        var result = new StringBuilder();
        for (String file : files) {
            try (InputStream input =
                    file.startsWith("/")
                            ? AboutSettings.class.getResourceAsStream(file)
                            : context.getAssets().open("licenses/" + file)) {
                if (input == null) return context.getString(R.string.about_read_failed);
                if (result.length() > 0) result.append("\n\n");
                var reader =
                        new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8));
                result.append(reader.lines().collect(Collectors.joining("\n")));
            } catch (IOException | UncheckedIOException e) {
                return context.getString(R.string.about_read_failed);
            }
        }
        return result.toString();
    }
}
