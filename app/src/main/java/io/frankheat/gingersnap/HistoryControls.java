package io.frankheat.gingersnap;

import android.content.Context;
import android.view.*;
import android.widget.*;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.textfield.*;
import com.google.android.material.textview.MaterialTextView;
import java.util.*;
import java.util.function.Consumer;

/** Coalesce rapid changes and flush pending filter edits on exit. */
final class HistoryControls {
    private final Context context;
    private final HistoryQuery initial;
    private final Consumer<HistoryQuery> apply;
    private final Runnable manageScope;

    HistoryControls(
            Context context,
            HistoryQuery initial,
            Consumer<HistoryQuery> apply,
            Runnable manageScope) {
        this.context = context;
        this.initial = initial;
        this.apply = apply;
        this.manageScope = manageScope;
    }

    private int dp(int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private LinearLayout column() {
        LinearLayout view = new LinearLayout(context);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }

    private MaterialTextView text(int resource, boolean title) {
        MaterialTextView text = new MaterialTextView(context);
        text.setText(resource);
        text.setTextSize(title ? 18 : 14);
        text.setTextColor(
                MaterialColors.getColor(
                        text,
                        title
                                ? com.google.android.material.R.attr.colorOnSurface
                                : com.google.android.material.R.attr.colorOnSurfaceVariant));
        text.setPadding(0, dp(title ? 20 : 8), 0, dp(8));
        return text;
    }

    private ChipGroup chips(LinearLayout parent, boolean required) {
        ChipGroup group = new ChipGroup(context);
        group.setSingleLine(false);
        group.setChipSpacingHorizontal(dp(8));
        group.setChipSpacingVertical(0);
        group.setSelectionRequired(required);
        parent.addView(group, new LinearLayout.LayoutParams(-1, -2));
        return group;
    }

    private Chip chip(ChipGroup group, String label, String tag, boolean checked) {
        Chip chip =
                new Chip(
                        new androidx.appcompat.view.ContextThemeWrapper(
                                context, R.style.ThemeOverlay_Gingersnap_FilterChip));
        chip.setId(View.generateViewId());
        chip.setText(label);
        chip.setTag(tag);
        chip.setCheckable(true);
        chip.setEnsureMinTouchTargetSize(true);
        chip.setCheckedIconVisible(true);
        group.addView(chip);
        chip.setChecked(checked);
        return chip;
    }

    private Chip chip(ChipGroup group, int label, String tag, boolean checked) {
        return chip(group, context.getString(label), tag, checked);
    }

    androidx.appcompat.app.AppCompatDialog show() {
        HistoryQuery[] baseline = {initial};
        androidx.appcompat.app.AppCompatDialog dialog =
                new androidx.appcompat.app.AppCompatDialog(
                        context, R.style.Theme_Gingersnap_Fullscreen);
        LinearLayout root = column();
        int surface =
                MaterialColors.getColor(root, com.google.android.material.R.attr.colorSurface);
        root.setBackgroundColor(surface);
        MaterialToolbar heading = new MaterialToolbar(context);
        heading.setTitle(R.string.history_filters);
        heading.setNavigationIcon(R.drawable.ic_back);
        heading.setNavigationIconTint(
                MaterialColors.getColor(
                        heading, com.google.android.material.R.attr.colorOnSurface));
        heading.setNavigationContentDescription(R.string.ui_back);

        root.addView(heading, new LinearLayout.LayoutParams(-1, dp(56)));
        AdaptiveLayout.readable(root, heading);
        LinearLayout content = column();
        content.setPadding(dp(20), 0, dp(20), dp(24));
        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(false);
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        AdaptiveLayout.readable(root, scroll);
        java.util.function.Supplier<HistoryQuery> result;
        content.addView(text(R.string.history_filter_status, true));
        ChipGroup statusGroup = chips(content, false);
        Map<Integer, Chip> statuses = new TreeMap<>();
        for (int code = 1; code <= 5; code++)
            statuses.put(
                    code,
                    chip(
                            statusGroup,
                            code + "xx",
                            "status:" + code,
                            initial.statusClasses.contains(code)));
        statuses.put(
                0,
                chip(
                        statusGroup,
                        R.string.history_filter_no_response,
                        "status:0",
                        initial.statusClasses.contains(0)));
        MaterialSwitch scope = new MaterialSwitch(context);
        scope.setText(R.string.history_filter_scope);
        scope.setTag("filter:scope");
        scope.setChecked(initial.inScope);
        scope.setMinHeight(dp(48));
        scope.setSwitchPadding(dp(16));
        LinearLayout.LayoutParams scopeParams = new LinearLayout.LayoutParams(-1, -2);
        scopeParams.topMargin = dp(16);
        content.addView(scope, scopeParams);
        content.addView(text(R.string.history_filter_scope_help, false));
        MaterialButton manageScope =
                new MaterialButton(
                        new androidx.appcompat.view.ContextThemeWrapper(
                                context, R.style.ThemeOverlay_Gingersnap_TextButton));
        manageScope.setText(R.string.scope_manage);
        manageScope.setOnClickListener(v -> this.manageScope.run());
        content.addView(manageScope);
        content.addView(text(R.string.history_filter_extensions, true));
        ExtensionChips
                show =
                        new ExtensionChips(
                                context,
                                R.string.history_filter_show,
                                "filter:show",
                                initial.showExtensions),
                hide =
                        new ExtensionChips(
                                context,
                                R.string.history_filter_hide,
                                "filter:hide",
                                initial.hideExtensions);
        content.addView(show);
        content.addView(hide);
        content.addView(text(R.string.history_filter_tools, true));
        ChipGroup toolGroup = chips(content, false);
        Map<String, Chip> sources = new LinkedHashMap<>();
        Set<String> known =
                new LinkedHashSet<>(List.of("Browser", "Repeater", "Download", "Intruder"));
        known.addAll(new TreeSet<>(initial.sources));
        for (String tool : known)
            sources.put(
                    tool, chip(toolGroup, tool, "source:" + tool, initial.sources.contains(tool)));
        content.addView(text(R.string.history_filter_search, true));
        content.addView(text(R.string.history_filter_search_help, false));
        ChipGroup options = chips(content, false);
        Chip
                sensitive =
                        chip(
                                options,
                                R.string.history_filter_case,
                                "filter:case",
                                initial.caseSensitive),
                negative =
                        chip(
                                options,
                                R.string.history_filter_negative,
                                "filter:negative",
                                initial.negative);
        content.addView(text(R.string.history_filter_location, true));
        ChipGroup messages = chips(content, true), partsGroup = chips(content, true);
        Chip
                request =
                        chip(
                                messages,
                                R.string.ui_request,
                                "location:request",
                                initial.parts.contains(0) || initial.parts.contains(1)),
                response =
                        chip(
                                messages,
                                R.string.ui_response,
                                "location:response",
                                initial.parts.contains(2) || initial.parts.contains(3));
        Chip
                headers =
                        chip(
                                partsGroup,
                                R.string.history_filter_headers,
                                "location:headers",
                                initial.parts.contains(0) || initial.parts.contains(2)),
                body =
                        chip(
                                partsGroup,
                                R.string.history_filter_body,
                                "location:body",
                                initial.parts.contains(1) || initial.parts.contains(3));
        result =
                () -> {
                    Set<Integer> classes = new HashSet<>(), parts = new HashSet<>();
                    Set<String> tools = new HashSet<>();
                    statuses.forEach(
                            (key, view) -> {
                                if (view.isChecked()) classes.add(key);
                            });
                    sources.forEach(
                            (key, view) -> {
                                if (view.isChecked()) tools.add(key);
                            });
                    if (request.isChecked()) {
                        if (headers.isChecked()) parts.add(0);
                        if (body.isChecked()) parts.add(1);
                    }
                    if (response.isChecked()) {
                        if (headers.isChecked()) parts.add(2);
                        if (body.isChecked()) parts.add(3);
                    }
                    return new HistoryQuery.Builder(baseline[0])
                            .statusClasses(classes)
                            .sources(tools)
                            .extensions(show.values(), hide.values())
                            .inScope(scope.isChecked())
                            .searchOptions(sensitive.isChecked(), negative.isChecked(), parts)
                            .build();
                };
        View line = new View(context);
        line.setBackgroundColor(
                MaterialColors.getColor(
                        line, com.google.android.material.R.attr.colorOutlineVariant));
        root.addView(line, new LinearLayout.LayoutParams(-1, dp(1)));
        LinearLayout footer = new LinearLayout(context);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        footer.setPadding(dp(12), dp(8), dp(12), dp(16));
        MaterialButton reset =
                new MaterialButton(
                        new androidx.appcompat.view.ContextThemeWrapper(
                                context, R.style.ThemeOverlay_Gingersnap_TextButton));
        reset.setText(R.string.ux_clear_filters);
        reset.setAllCaps(false);
        reset.setId(R.id.history_filter_clear);
        class Filters implements View.OnAttachStateChangeListener {
            final SettingsUndo undo = new SettingsUndo();
            boolean binding, pending;
            final Runnable publish =
                    () -> {
                        if (pending) {
                            pending = false;
                            apply.accept(result.get());
                        }
                    };

            void change() {
                if (binding) return;
                undo.dismiss();
                pending = true;
                root.removeCallbacks(publish);
                root.postDelayed(publish, 120);
            }

            void display(HistoryQuery q) {
                binding = true;
                pending = false;
                root.removeCallbacks(publish);
                baseline[0] = q;
                statuses.forEach((code, c) -> c.setChecked(q.statusClasses.contains(code)));
                sources.forEach((source, c) -> c.setChecked(q.sources.contains(source)));
                scope.setChecked(q.inScope);
                sensitive.setChecked(q.caseSensitive);
                negative.setChecked(q.negative);
                show.replace(q.showExtensions);
                hide.replace(q.hideExtensions);
                request.setChecked(q.parts.contains(0) || q.parts.contains(1));
                response.setChecked(q.parts.contains(2) || q.parts.contains(3));
                headers.setChecked(q.parts.contains(0) || q.parts.contains(2));
                body.setChecked(q.parts.contains(1) || q.parts.contains(3));
                binding = false;
                apply.accept(q);
            }

            void clear() {
                var previous = result.get();
                var next = HistoryQueryPresentation.clear(previous);
                display(next);
                if (!next.equals(previous))
                    undo.show(root, "Filters cleared", () -> display(previous));
            }

            @Override
            public void onViewAttachedToWindow(View v) {}

            @Override
            public void onViewDetachedFromWindow(View v) {
                flush();
            }

            void flush() {
                undo.dismiss();
                show.commit();
                hide.commit();
                root.removeCallbacks(publish);
                publish.run();
            }
        }
        var filters = new Filters();
        heading.setNavigationOnClickListener(
                v -> {
                    filters.flush();
                    dialog.dismiss();
                });
        root.addOnAttachStateChangeListener(filters);
        for (var group : List.of(statusGroup, toolGroup, options, messages, partsGroup))
            group.setOnCheckedStateChangeListener((g, ids) -> filters.change());
        scope.setOnCheckedChangeListener((button, checked) -> filters.change());
        for (var extensions : List.of(show, hide)) {
            extensions.onChange(filters::change);
        }
        reset.setOnClickListener(v -> filters.clear());
        footer.addView(reset, new LinearLayout.LayoutParams(-1, -2));
        root.addView(footer);
        AdaptiveLayout.readable(root, footer);
        dialog.setContentView(root);
        root.setLayoutParams(new android.widget.FrameLayout.LayoutParams(-1, -1));
        WindowInsetsLayout.install(dialog.getWindow(), root);
        dialog.setCanceledOnTouchOutside(false);
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(-1, -1);
            window.setStatusBarColor(surface);
            window.setNavigationBarColor(surface);
            window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(surface));
            boolean dark =
                    (context.getResources().getConfiguration().uiMode
                                    & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                            == android.content.res.Configuration.UI_MODE_NIGHT_YES;
            var bars =
                    androidx.core.view.WindowCompat.getInsetsController(
                            window, window.getDecorView());
            bars.setAppearanceLightStatusBars(!dark);
            bars.setAppearanceLightNavigationBars(!dark);
        }
        return dialog;
    }
}
