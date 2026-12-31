package io.frankheat.gingersnap;

import android.content.Context;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.*;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.textfield.*;
import com.google.android.material.textview.MaterialTextView;
import java.util.*;

/** Focused full-screen settings pages. Controls stay in place while saving. */
@android.annotation.SuppressLint("ViewConstructor")
final class BehaviorSettingsView extends LinearLayout {
    enum Kind {
        CAPTURE,
        NETWORK,
        EDITOR
    }

    private final AppSettings settings;
    private final ScreenWidgets widgets;
    private final String owner;
    private final Session session;
    private MaterialButton reset;
    private boolean syncing;
    private final SettingsUndo undo = new SettingsUndo();
    androidx.appcompat.app.AlertDialog timeoutDialog;
    private MaterialTextView error;
    private boolean saving;
    private final List<View> captureInputs = new ArrayList<>();

    BehaviorSettingsView(
            Context context,
            AppSettings settings,
            Kind kind,
            Runnable back,
            Runnable editorChanged,
            java.util.function.Function<LinearLayout, LinearLayout> appearance) {
        super(context);
        this.settings = settings;
        widgets = new ScreenWidgets(context);

        session = Session.get(context);
        owner = session.projectId();
        setOrientation(VERTICAL);
        setTag("behavior_settings");
        var toolbar = new MaterialToolbar(context);
        toolbar.setTitleTextAppearance(
                context, R.style.TextAppearance_Gingersnap_TitleLarge_Emphasized);
        toolbar.setTitle(
                kind == Kind.CAPTURE
                        ? R.string.settings_capture_title
                        : kind == Kind.NETWORK
                                ? R.string.settings_network_title
                                : R.string.settings_editor_title);
        toolbar.setNavigationIcon(R.drawable.ic_back);
        toolbar.setNavigationIconTint(color(com.google.android.material.R.attr.colorOnSurface));
        toolbar.setNavigationContentDescription(R.string.ui_back);
        toolbar.setNavigationOnClickListener(
                v -> {
                    if (!saving) back.run();
                });
        addView(toolbar, new LayoutParams(-1, dp(56)));
        error = label("", 14);
        error.setTextColor(color(androidx.appcompat.R.attr.colorError));
        error.setVisibility(GONE);
        if (kind == Kind.CAPTURE) {
            var message = label("Opening capture settings…", 14);
            message.setVisibility(GONE);
            var loadingStatus = new DelayedStatus();
            loadingStatus.start(() -> message.setVisibility(VISIBLE));
            addView(message);
            session.capturePolicy(owner)
                    .whenComplete(
                            (policy, failure) ->
                                    post(
                                            () -> {
                                                loadingStatus.cancel();
                                                if (!isAttachedToWindow()
                                                        || !owner.equals(session.projectId()))
                                                    return;
                                                removeView(message);
                                                if (failure != null) {
                                                    addView(error);
                                                    failure(failure);
                                                } else {
                                                    capture(policy);
                                                }
                                            }));
        } else if (kind == Kind.NETWORK) network();
        else editor(editorChanged, appearance);
    }

    private int dp(int n) {
        return Math.round(n * getResources().getDisplayMetrics().density);
    }

    private int color(int attr) {
        return MaterialColors.getColor(this, attr);
    }

    private MaterialTextView label(String text, int size) {
        var view = new MaterialTextView(getContext());
        view.setText(text);
        view.setTextAppearance(
                size == 16
                        ? R.style.TextAppearance_Gingersnap_SettingsOption
                        : R.style.TextAppearance_Gingersnap_SettingsHelp);
        view.setTextColor(
                color(
                        size == 16
                                ? com.google.android.material.R.attr.colorOnSurface
                                : com.google.android.material.R.attr.colorOnSurfaceVariant));
        view.setPadding(0, dp(10), 0, dp(10));
        return view;
    }

    private void optionText(TextView view) {
        var colors = view.getTextColors();
        view.setTextAppearance(R.style.TextAppearance_Gingersnap_SettingsOption);
        view.setTextColor(colors);
    }

    private ChipGroup choices(String title, String tag, String[] labels, int selected) {
        return choices(this, title, tag, labels, selected);
    }

    private ChipGroup choices(
            LinearLayout parent, String title, String tag, String[] labels, int selected) {
        parent.addView(label(title, 16));
        var group = new ChipGroup(getContext());
        group.setSingleSelection(true);
        group.setSelectionRequired(true);
        for (int i = 0; i < labels.length; i++) {
            var chip = widgets.settingsChip();
            chip.setId(View.generateViewId());
            chip.setText(labels[i]);
            chip.setTag(tag + ":" + i);
            chip.setChecked(i == selected);
            group.addView(chip);
        }
        parent.addView(group, new LayoutParams(-1, -2));
        return group;
    }

    private int selected(ChipGroup group) {
        for (int i = 0; i < group.getChildCount(); i++)
            if (((Chip) group.getChildAt(i)).isChecked()) return i;
        throw new IllegalStateException("Choose an option");
    }

    private void select(ChipGroup group, int index) {
        group.check(group.getChildAt(index).getId());
    }

    private MaterialSwitch toggle(String title, String tag, boolean checked) {
        return toggle(this, title, tag, checked);
    }

    private MaterialSwitch toggle(LinearLayout parent, String title, String tag, boolean checked) {
        var view = new MaterialSwitch(getContext());
        optionText(view);
        view.setText(title);
        view.setTag(tag);
        view.setChecked(checked);
        view.setMinHeight(dp(56));
        parent.addView(view, new LayoutParams(-1, -2));

        return view;
    }

    private void resetButton(Runnable resetAction) {
        addView(error);
        View divider = new View(getContext());
        divider.setBackgroundColor(color(com.google.android.material.R.attr.colorOutlineVariant));
        LayoutParams line = new LayoutParams(-1, dp(1));
        line.topMargin = dp(20);
        addView(divider, line);
        reset =
                new MaterialButton(
                        new androidx.appcompat.view.ContextThemeWrapper(
                                getContext(), R.style.ThemeOverlay_Gingersnap_TextButton));
        optionText(reset);
        reset.setId(R.id.behavior_reset);
        reset.setText(R.string.settings_reset_defaults);
        reset.setOnClickListener(
                v -> {
                    if (!saving) {
                        resetAction.run();
                    }
                });
        addView(reset, new LayoutParams(-1, dp(56)));
    }

    private void failure(Throwable failure) {
        while (failure.getCause() != null) failure = failure.getCause();
        error.setText(Objects.toString(failure.getMessage(), "Changes could not be saved"));
        error.setVisibility(VISIBLE);
        error.post(
                () ->
                        error.requestRectangleOnScreen(
                                new android.graphics.Rect(
                                        0, 0, error.getWidth(), error.getHeight())));
    }

    private void busy(boolean value) {
        saving = value;
        reset.setEnabled(!value);
        for (View input : captureInputs) input.setEnabled(!value);
    }

    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (!visible) undo.dismiss();
    }

    @Override
    protected void onDetachedFromWindow() {
        undo.dismiss();
        if (timeoutDialog != null) timeoutDialog.dismiss();
        super.onDetachedFromWindow();
    }

    private void capture(CapturePolicy policy) {
        addView(label(getContext().getString(R.string.capture_scope_help), 14));
        var bodies =
                choices(
                        "Save bodies",
                        "capture_bodies",
                        new String[] {
                            "Request and response", "Request only", "Response only", "None"
                        },
                        policy.bodies().ordinal());
        int index = 0;
        for (int i = 0; i < CapturePolicy.LIMITS.length; i++)
            if (CapturePolicy.LIMITS[i] == policy.limit()) index = i;
        var limits =
                choices(
                        "Maximum saved size per body",
                        "capture_limit",
                        new String[] {"Unlimited", "64 KiB", "256 KiB", "1 MiB", "4 MiB", "8 MiB"},
                        index);
        for (var group : List.of(bodies, limits))
            for (int i = 0; i < group.getChildCount(); i++) captureInputs.add(group.getChildAt(i));
        var limitHelp = label(getContext().getString(R.string.capture_limit_help), 14);
        var resendHelp = label(getContext().getString(R.string.capture_resend_help), 14);
        limitHelp.setTag("capture_limit_help");
        addView(limitHelp);
        addView(resendHelp);
        Runnable updateHelp =
                () -> {
                    var saved = CapturePolicy.Bodies.values()[selected(bodies)];
                    boolean limited = CapturePolicy.LIMITS[selected(limits)] != 0;
                    limitHelp.setVisibility(
                            limited && saved != CapturePolicy.Bodies.NONE ? VISIBLE : GONE);
                    resendHelp.setVisibility(
                            limited
                                            || saved == CapturePolicy.Bodies.NONE
                                            || saved == CapturePolicy.Bodies.RESPONSE
                                    ? VISIBLE
                                    : GONE);
                };
        class Capture {
            CapturePolicy current = policy;

            void render() {
                syncing = true;
                select(bodies, current.bodies().ordinal());
                for (int i = 0; i < CapturePolicy.LIMITS.length; i++)
                    if (CapturePolicy.LIMITS[i] == current.limit()) select(limits, i);
                syncing = false;
                updateHelp.run();
            }

            void change() {
                if (syncing) return;
                updateHelp.run();
                apply(
                        new CapturePolicy(
                                CapturePolicy.Bodies.values()[selected(bodies)],
                                CapturePolicy.LIMITS[selected(limits)]),
                        false);
            }

            void apply(CapturePolicy next, boolean resetting) {
                if (saving || current.equals(next)) return;
                undo.dismiss();
                var previous = current;
                error.setVisibility(GONE);
                busy(true);
                session.saveCapturePolicy(owner, next)
                        .whenComplete(
                                (v, e) ->
                                        post(
                                                () -> {
                                                    if (!isAttachedToWindow()
                                                            || !owner.equals(session.projectId()))
                                                        return;
                                                    busy(false);
                                                    if (e != null) failure(e);
                                                    else current = next;
                                                    render();
                                                    if (e == null && resetting)
                                                        undo.show(
                                                                BehaviorSettingsView.this,
                                                                () -> apply(previous, false));
                                                }));
            }
        }
        var state = new Capture();
        bodies.setOnCheckedStateChangeListener((group, ids) -> state.change());
        limits.setOnCheckedStateChangeListener((group, ids) -> state.change());
        updateHelp.run();
        resetButton(() -> state.apply(CapturePolicy.DEFAULT, true));
    }

    private record Network(NetworkTimeouts proxy, boolean override, NetworkTimeouts tools) {
        Network withValue(boolean tool, boolean connection, int value) {
            var old = tool ? tools : proxy;
            var next =
                    connection
                            ? new NetworkTimeouts(value, old.read())
                            : new NetworkTimeouts(old.connect(), value);
            return tool
                    ? new Network(proxy, true, next)
                    : new Network(next, override, override ? tools : next);
        }
    }

    private Network network;
    private MaterialSwitch override;
    private LinearLayout toolRows;
    private final List<Runnable> summaries = new ArrayList<>();

    private void network() {
        network =
                new Network(
                        settings.networkTimeouts(false),
                        settings.networkToolsOverride(),
                        settings.networkTimeouts(true));
        timeoutRow(this, false, true, R.string.network_connect_label, "network_connect");
        timeoutRow(this, false, false, R.string.network_read_label, "network_read");
        override =
                toggle(
                        "Use separate timeouts for Repeater and Intruder",
                        "network_override",
                        network.override());
        toolRows = new LinearLayout(getContext());
        toolRows.setOrientation(VERTICAL);
        addView(toolRows, new LayoutParams(-1, -2));
        timeoutRow(
                toolRows, true, true, R.string.network_tool_connect_label, "network_tools_connect");
        timeoutRow(toolRows, true, false, R.string.network_tool_read_label, "network_tools_read");
        override.setOnCheckedChangeListener(
                (v, on) -> {
                    if (!syncing) applyNetwork(new Network(network.proxy(), on, network.proxy()));
                });
        resetButton(
                () -> {
                    var previous = network;
                    var defaults =
                            new Network(NetworkTimeouts.DEFAULT, false, NetworkTimeouts.DEFAULT);
                    if (!previous.equals(defaults) && applyNetwork(defaults))
                        undo.show(this, () -> applyNetwork(previous));
                });
        renderNetwork();
    }

    private void renderNetwork() {
        syncing = true;
        override.setChecked(network.override());
        toolRows.setVisibility(network.override() ? VISIBLE : GONE);
        summaries.forEach(Runnable::run);
        syncing = false;
    }

    private boolean applyNetwork(Network next) {
        undo.dismiss();
        error.setVisibility(GONE);
        try {
            settings.saveNetworkTimeouts(next.proxy(), next.override(), next.tools());
            network = next;
            return true;
        } catch (IllegalStateException ex) {
            failure(ex);
            return false;
        } finally {
            renderNetwork();
        }
    }

    private void timeoutRow(
            LinearLayout parent, boolean tool, boolean connection, int title, String tag) {
        java.util.function.IntSupplier value =
                () -> {
                    var pair = tool ? network.tools() : network.proxy();
                    return connection ? pair.connect() : pair.read();
                };
        var summary =
                widgets.settingRow(
                        parent,
                        View.generateViewId(),
                        title,
                        "",
                        () -> editTimeout(tool, connection, title, tag, value.getAsInt()));
        ((View) summary.getParent()).setTag(tag);
        summaries.add(
                () ->
                        summary.setText(
                                getContext().getString(R.string.network_value, value.getAsInt())));
    }

    private void editTimeout(boolean tool, boolean connection, int title, String tag, int value) {
        if (timeoutDialog != null && timeoutDialog.isShowing()) return;
        var box =
                new TextInputLayout(
                        getContext(),
                        null,
                        com.google.android.material.R.attr.textInputOutlinedStyle);
        box.setHint(title);
        box.setSuffixText(getContext().getString(R.string.network_seconds));
        box.setHelperText(
                getContext()
                        .getString(
                                connection
                                        ? R.string.network_connect_help
                                        : R.string.network_read_help));
        var input = new TextInputEditText(box.getContext());
        optionText(input);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        ScreenWidgets.setDecimalInput(input, value);
        input.setSelectAllOnFocus(true);
        input.setTag(tag + "_input");
        box.addView(input);
        var body = new FrameLayout(getContext());
        body.setPadding(dp(24), dp(16), dp(24), 0);
        body.addView(box);
        var dialog =
                new com.google.android.material.dialog.MaterialAlertDialogBuilder(getContext())
                        .setView(InputDialogs.scroll(body))
                        .setNegativeButton(R.string.ui_cancel, null)
                        .setPositiveButton(R.string.settings_apply, null)
                        .create();
        timeoutDialog = dialog;
        dialog.setOnDismissListener(
                d -> {
                    if (timeoutDialog == dialog) timeoutDialog = null;
                });
        InputDialogs.show(dialog);
        dialog.getButton(-1)
                .setOnClickListener(
                        v -> {
                            try {
                                int seconds = Integer.parseInt(input.getText().toString());
                                var next = network.withValue(tool, connection, seconds);
                                if (next.equals(network) || applyNetwork(next)) dialog.dismiss();
                                else box.setError(error.getText());
                            } catch (IllegalArgumentException ex) {
                                box.setError(
                                        getContext()
                                                .getString(
                                                        R.string.network_range,
                                                        connection ? 120 : 300));
                            }
                        });
    }

    private void editor(
            Runnable changed, java.util.function.Function<LinearLayout, LinearLayout> appearance) {
        LinearLayout display = appearance.apply(this);
        var prefs = new EditorPreferences(getContext());
        var wrap = toggle(display, "Word wrap", "editor_wrap", prefs.wrap());
        var numbers = toggle(display, "Line numbers", "editor_numbers", prefs.numbers());
        var card = new com.google.android.material.card.MaterialCardView(getContext());
        card.setCardElevation(0);
        card.setRadius(dp(28));
        card.setStrokeWidth(0);
        card.setCardBackgroundColor(
                color(com.google.android.material.R.attr.colorSurfaceContainerLow));
        LinearLayout jsonBody = new LinearLayout(getContext());
        jsonBody.setOrientation(VERTICAL);
        jsonBody.setPadding(dp(16), dp(16), dp(16), dp(16));
        var heading = label("JSON assistance", 16);
        heading.setTextAppearance(R.style.TextAppearance_Gingersnap_TitleMedium_Emphasized);
        jsonBody.addView(heading);
        card.addView(jsonBody);
        LayoutParams spacing = new LayoutParams(-1, -2);
        spacing.topMargin = dp(16);
        spacing.bottomMargin = dp(16);
        addView(card, spacing);
        var json = toggle(jsonBody, "Enable JSON assistance", "editor_json", prefs.json());
        var indent =
                choices(
                        jsonBody,
                        "JSON indentation",
                        "editor_indent",
                        new String[] {"2 spaces", "4 spaces"},
                        prefs.indent() == 4 ? 1 : 0);
        var rendering = widgets.settingsSection(this, R.string.settings_response_rendering);
        var resources =
                toggle(rendering, "Load external resources", "render_resources", prefs.resources());
        rendering.addView(
                label(
                        "Each preview can send additional requests through the proxy. They bypass History and Intercept.",
                        14));
        var scripts = toggle(rendering, "JavaScript", "render_scripts", prefs.scripts());
        rendering.addView(
                label(
                        "Run scripts in rendered responses, even when external resources are blocked.",
                        14));
        record Options(
                boolean wrap,
                boolean numbers,
                boolean json,
                int indent,
                boolean resources,
                boolean scripts) {}
        class Editor {
            Options current =
                    new Options(
                            prefs.wrap(),
                            prefs.numbers(),
                            prefs.json(),
                            prefs.indent(),
                            prefs.resources(),
                            prefs.scripts());

            void change() {
                if (!syncing)
                    apply(
                            new Options(
                                    wrap.isChecked(),
                                    numbers.isChecked(),
                                    json.isChecked(),
                                    selected(indent) == 1 ? 4 : 2,
                                    resources.isChecked(),
                                    scripts.isChecked()),
                            false);
            }

            void apply(Options next, boolean resetting) {
                if (next.equals(current)) return;
                undo.dismiss();
                error.setVisibility(GONE);
                var previous = current;
                try {
                    prefs.save(
                            next.wrap(),
                            next.numbers(),
                            next.json(),
                            next.indent(),
                            next.resources(),
                            next.scripts());
                    current = next;
                    if (next.wrap() != previous.wrap()
                            || next.numbers() != previous.numbers()
                            || next.indent() != previous.indent()) changed.run();
                    if (resetting)
                        undo.show(BehaviorSettingsView.this, () -> apply(previous, false));
                } catch (IllegalStateException ex) {
                    failure(ex);
                }
                syncing = true;
                wrap.setChecked(current.wrap());
                numbers.setChecked(current.numbers());
                json.setChecked(current.json());
                resources.setChecked(current.resources());
                scripts.setChecked(current.scripts());
                select(indent, current.indent() == 4 ? 1 : 0);
                syncing = false;
            }
        }
        var state = new Editor();
        for (var control : List.of(wrap, numbers, json, resources, scripts))
            control.setOnCheckedChangeListener((v, on) -> state.change());
        indent.setOnCheckedStateChangeListener((group, ids) -> state.change());
        resetButton(() -> state.apply(new Options(true, true, true, 2, false, false), true));
        reset.setText(R.string.settings_reset_editor);
    }
}
