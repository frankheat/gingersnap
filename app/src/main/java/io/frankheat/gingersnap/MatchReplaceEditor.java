package io.frankheat.gingersnap;

import android.content.Context;
import android.view.accessibility.AccessibilityNodeInfo;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import androidx.appcompat.app.AppCompatDialog;
import androidx.recyclerview.widget.*;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.*;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.textfield.*;
import com.google.android.material.textview.MaterialTextView;
import java.util.*;

/** Project-owned, atomic rule editing. In-flight requests retain their immutable rule snapshot. */
final class MatchReplaceEditor {
    private final Context context;
    private final Session session;
    private final String owner;
    private final AppCompatDialog dialog;
    private final List<MatchReplace.Rule> rules = new ArrayList<>();
    private final Bundle restored;
    private LinearLayout root, footer;
    private RecyclerView list;
    private android.os.Parcelable listPosition;
    private ScrollView formScroll;
    private Adapter adapter;
    private ItemTouchHelper drag;
    private MaterialToolbar toolbar;
    private MultiSelection<String> selection;
    private boolean saving, editing, dragChanged;
    private final SettingsUndo undo = new SettingsUndo();
    private int editIndex = -1;
    private MatchReplace.Rule base;
    private TextInputEditText name, header, match, replacement;
    private MaterialSwitch enabled, sensitive, scoped, highlight;
    private ChipGroup tools, direction, location, field, operation;
    private TextView error, emptyHint, removalHelp, bodyHelp;

    MatchReplaceEditor(Context context, Session session, Bundle state) {
        this.context = context;
        this.session = session;
        this.owner = session.projectId();
        restored = state;
        if (state != null) listPosition = state.getParcelable("mr_list_position");
        rules.addAll(session.matchReplace().rules);
        dialog = new AppCompatDialog(context, R.style.Theme_Gingersnap_Fullscreen);
    }

    boolean showing() {
        return dialog.isShowing();
    }

    void dismiss() {
        dialog.dismiss();
    }

    private int dp(int n) {
        return Math.round(n * context.getResources().getDisplayMetrics().density);
    }

    private int color(int attr) {
        return MaterialColors.getColor(context, attr, "MatchReplace");
    }

    private LinearLayout column() {
        var layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private MaterialTextView text(String value, int size) {
        var view = new MaterialTextView(context);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color(com.google.android.material.R.attr.colorOnSurfaceVariant));
        view.setPadding(0, dp(8), 0, dp(8));
        return view;
    }

    void show() {
        root = column();
        root.setBackgroundColor(color(com.google.android.material.R.attr.colorSurface));
        dialog.setContentView(root);
        WindowInsetsLayout.install(dialog.getWindow(), root);
        dialog.setCanceledOnTouchOutside(false);
        dialog.getOnBackPressedDispatcher()
                .addCallback(
                        new androidx.activity.OnBackPressedCallback(true) {
                            @Override
                            public void handleOnBackPressed() {
                                back();
                            }
                        });
        showList();
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(-1, -1);
            window.setBackgroundDrawable(
                    new android.graphics.drawable.ColorDrawable(
                            color(com.google.android.material.R.attr.colorSurface)));
            window.setStatusBarColor(color(com.google.android.material.R.attr.colorSurface));
            window.setNavigationBarColor(color(com.google.android.material.R.attr.colorSurface));
            boolean light = (context.getResources().getConfiguration().uiMode & 48) != 32;
            var bars =
                    androidx.core.view.WindowCompat.getInsetsController(
                            window, window.getDecorView());
            bars.setAppearanceLightStatusBars(light);
            bars.setAppearanceLightNavigationBars(light);
        }
        if (restored != null && restored.getBoolean("mr_saving")) {
            saving = true;
            interactive(root, false);
            session.flush()
                    .whenComplete(
                            (v, failure) ->
                                    new android.os.Handler(android.os.Looper.getMainLooper())
                                            .post(
                                                    () -> {
                                                        if (!showing()) return;
                                                        saving = false;
                                                        if (!owner.equals(session.projectId())) {
                                                            dialog.dismiss();
                                                            return;
                                                        }
                                                        rules.clear();
                                                        rules.addAll(session.matchReplace().rules);
                                                        showList();
                                                        boolean matches = false;
                                                        try {
                                                            matches =
                                                                    MatchReplaceCodec.decode(
                                                                                    new org.json
                                                                                            .JSONArray(
                                                                                            new String(
                                                                                                    restored
                                                                                                            .getByteArray(
                                                                                                                    "mr_expected"),
                                                                                                    java
                                                                                                            .nio
                                                                                                            .charset
                                                                                                            .StandardCharsets
                                                                                                            .UTF_8)))
                                                                            .equals(rules);
                                                        } catch (Exception ignored) {
                                                        }
                                                        if (matches
                                                                && failure == null
                                                                && restored.getBoolean("mr_adding")
                                                                && !rules.isEmpty())
                                                            list.scrollToPosition(rules.size() - 1);
                                                        if (failure != null || !matches)
                                                            showError(
                                                                    "Changes could not be saved. Please try again.");
                                                    }));
        }
        if (restored != null
                && !restored.getBoolean("mr_saving")
                && restored.getBoolean("mr_edit")) {
            int index = restored.getInt("mr_index", -1);
            edit(index);
            restoreForm(restored.getBundle("mr_form"));
            int offset = restored.getInt("mr_form_scroll");
            if (offset > 0) {
                ScrollView form = formScroll;
                androidx.core.view.OneShotPreDrawListener.add(form, () -> form.scrollTo(0, offset));
            }
        }
    }

    private void page(String title) {
        undo.dismiss();
        root.removeAllViews();
        toolbar = new MaterialToolbar(context);
        toolbar.setTitle(title);
        toolbar.setNavigationIcon(R.drawable.ic_back);
        toolbar.setNavigationIconTint(color(com.google.android.material.R.attr.colorOnSurface));
        toolbar.setNavigationContentDescription(R.string.ui_back);
        toolbar.setNavigationOnClickListener(v -> back());
        root.addView(toolbar, new LinearLayout.LayoutParams(-1, dp(56)));
        AdaptiveLayout.readable(root, toolbar);
    }

    private Bundle original;

    private boolean modified() {
        Bundle current = formState();
        for (String key : original.keySet())
            if (!java.util.Objects.equals(original.get(key), current.get(key))) return true;
        return false;
    }

    private void back() {
        if (saving) return;
        if (editing && !modified()) {
            showList();
            return;
        }
        if (editing) {
            new MaterialAlertDialogBuilder(context)
                    .setMessage("Discard changes to this rule?")
                    .setNegativeButton(R.string.ui_cancel, null)
                    .setPositiveButton("Discard", (d, w) -> showList())
                    .show();
        } else dialog.dismiss();
    }

    private void deleteSelected(java.util.Set<String> ids) {
        if (saving) return;
        selection.confirm(
                ids,
                "Delete the selected rules?",
                R.string.projects_delete,
                () -> {
                    var before = List.copyOf(rules);
                    for (int i = rules.size() - 1; i >= 0; i--) {
                        if (ids.contains(rules.get(i).id())) {
                            rules.remove(i);
                            adapter.notifyItemRemoved(i);
                        }
                    }
                    if (rules.size() == 1) adapter.notifyItemChanged(0);
                    save(before, ids.size() == 1 ? "Rule deleted" : "Rules deleted");
                });
    }

    private void enableSelected(boolean enabled) {
        if (saving) return;
        var ids = selection.snapshot();
        var before = List.copyOf(rules);
        rules.replaceAll(r -> ids.contains(r.id()) ? r.enabled(enabled) : r);
        selection.clear();
        if (!rules.equals(before))
            save(before, enabled ? "Selection enabled" : "Selection disabled");
    }

    private void showList() {
        editing = false;
        formScroll = null;
        page("Match & Replace");
        LinearLayout help = column();
        help.setPadding(dp(20), 0, dp(20), 0);
        help.addView(text(context.getString(R.string.rule_order_help), 14));
        root.addView(help);
        AdaptiveLayout.readable(root, help);
        list = new RecyclerView(context);
        list.setTag("mr_list");
        list.setLayoutManager(new LinearLayoutManager(context));
        adapter = new Adapter();
        list.setAdapter(adapter);
        if (listPosition != null) list.getLayoutManager().onRestoreInstanceState(listPosition);
        selection =
                new MultiSelection<>(
                        root,
                        toolbar,
                        () -> rules.stream().map(r -> r.id()).toList(),
                        this::deleteSelected,
                        () -> MultiSelection.rebind(list),
                        false);
        selection
                .bar
                .getMenu()
                .add("Enable selected")
                .setOnMenuItemClickListener(
                        i -> {
                            enableSelected(true);
                            return true;
                        });
        selection
                .bar
                .getMenu()
                .add("Disable selected")
                .setOnMenuItemClickListener(
                        i -> {
                            enableSelected(false);
                            return true;
                        });
        list.setPadding(dp(16), dp(4), dp(16), dp(8));
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        AdaptiveLayout.readable(root, list);
        drag =
                new ItemTouchHelper(
                        new ItemTouchHelper.SimpleCallback(
                                ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) {
                            public boolean isLongPressDragEnabled() {
                                return false;
                            }

                            public boolean onMove(
                                    RecyclerView rv,
                                    RecyclerView.ViewHolder a,
                                    RecyclerView.ViewHolder b) {
                                int from = a.getBindingAdapterPosition(),
                                        to = b.getBindingAdapterPosition();
                                if (saving || from < 0 || to < 0) return false;
                                undo.dismiss();
                                rules.add(to, rules.remove(from));
                                dragChanged = true;
                                adapter.notifyItemMoved(from, to);
                                return true;
                            }

                            public void clearView(RecyclerView rv, RecyclerView.ViewHolder holder) {
                                super.clearView(rv, holder);
                                if (dragChanged) {
                                    dragChanged = false;
                                    save();
                                }
                            }

                            public void onSwiped(RecyclerView.ViewHolder h, int d) {}
                        });
        drag.attachToRecyclerView(list);
        emptyHint =
                text(
                        "No rules yet. Add a rule to modify headers or text bodies automatically.",
                        16);
        help.addView(emptyHint);
        emptyHint.setVisibility(rules.isEmpty() ? View.VISIBLE : View.GONE);
        footer = column();
        footer.setPadding(dp(20), dp(8), dp(20), dp(12));
        var add =
                button(
                        "Add rule",
                        () -> {
                            if (saving) return;
                            if (rules.size() < 100) edit(-1);
                            else
                                Toast.makeText(context, "Use at most 100 rules", Toast.LENGTH_SHORT)
                                        .show();
                        });
        add.setIconResource(R.drawable.ic_add);
        add.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
        add.setTag("mr_add");
        footer.addView(add);
        error = text("", 14);
        error.setTextColor(color(androidx.appcompat.R.attr.colorError));
        error.setVisibility(View.GONE);
        footer.addView(error);
        root.addView(footer);
        selection.hideDuringSelection(list, help, footer);
        AdaptiveLayout.readable(root, selection.bar);
        AdaptiveLayout.readable(root, footer);
    }

    private MaterialButton button(String title, Runnable click) {
        var b = new MaterialButton(context);
        b.setText(title);
        b.setOnClickListener(v -> click.run());
        return b;
    }

    private TextInputEditText input(
            LinearLayout parent, String hint, String value, boolean multiline) {
        var box =
                new TextInputLayout(
                        context, null, com.google.android.material.R.attr.textInputOutlinedStyle);
        box.setHint(hint);
        var input = new TextInputEditText(box.getContext());
        input.setSingleLine(!multiline);
        input.setInputType(
                android.text.InputType.TYPE_CLASS_TEXT
                        | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                        | (multiline ? android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        input.setText(value);
        input.setFilters(
                new android.text.InputFilter[] {
                    new android.text.InputFilter.LengthFilter(hint.equals("Name") ? 100 : 8192)
                });
        input.setTag("mr_" + hint);
        box.addView(input);
        var lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(12);
        parent.addView(box, lp);
        return input;
    }

    private MaterialSwitch toggle(LinearLayout parent, String label, boolean checked) {
        var v = new MaterialSwitch(context);
        v.setText(label);
        v.setChecked(checked);
        v.setMinHeight(dp(48));
        parent.addView(v, new LinearLayout.LayoutParams(-1, -2));
        return v;
    }

    // Keep stable rule keys independent of the translated chip text.
    private static int choiceLabel(String value) {
        return switch (value) {
            case "proxy" -> R.string.rule_choice_proxy;
            case "repeater" -> R.string.rule_choice_repeater;
            case "intruder" -> R.string.rule_choice_intruder;
            case "request" -> R.string.rule_choice_request;
            case "response" -> R.string.rule_choice_response;
            case "both" -> R.string.rule_choice_both;
            case "replace" -> R.string.rule_choice_replace;
            case "set header" -> R.string.rule_choice_set_header;
            case "remove header" -> R.string.rule_choice_remove_header;
            case "remove header if value" -> R.string.rule_choice_remove_header_if_value;
            case "headers" -> R.string.rule_choice_headers;
            case "body" -> R.string.rule_choice_body;
            case "name" -> R.string.rule_choice_name;
            case "value" -> R.string.rule_choice_value;
            default -> throw new IllegalArgumentException(value);
        };
    }

    private ChipGroup choices(
            LinearLayout parent,
            String label,
            String[] values,
            Set<String> selected,
            boolean single) {
        LinearLayout section = column();
        section.addView(text(label, 14));
        var group = new ChipGroup(context);
        group.setSingleSelection(single);
        group.setSelectionRequired(single);
        for (String value : values) {
            var chip =
                    new Chip(
                            new androidx.appcompat.view.ContextThemeWrapper(
                                    context, R.style.ThemeOverlay_Gingersnap_FilterChip));
            chip.setText(choiceLabel(value));
            chip.setTag(value);
            chip.setCheckable(true);
            chip.setEnsureMinTouchTargetSize(true);
            chip.setCheckedIconVisible(true);
            chip.setChecked(selected.contains(value));
            group.addView(chip);
        }
        section.addView(group);
        parent.addView(section);
        return group;
    }

    private String selected(ChipGroup group) {
        for (int i = 0; i < group.getChildCount(); i++)
            if (((Chip) group.getChildAt(i)).isChecked())
                return group.getChildAt(i).getTag().toString();
        return "";
    }

    private Set<String> selections(ChipGroup group) {
        Set<String> result = new HashSet<>();
        for (int i = 0; i < group.getChildCount(); i++)
            if (((Chip) group.getChildAt(i)).isChecked())
                result.add(group.getChildAt(i).getTag().toString());
        return result;
    }

    private String label(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    private <T extends Enum<T>> T choice(Class<T> type, ChipGroup group) {
        return Enum.valueOf(type, selected(group).toUpperCase(Locale.ROOT).replace(' ', '_'));
    }

    private void edit(int index) {
        if (saving) return;
        if (list.getChildCount() > 0) listPosition = list.getLayoutManager().onSaveInstanceState();
        editing = true;
        editIndex = index;
        base = index < 0 ? MatchReplace.Rule.create() : rules.get(index);
        page(index < 0 ? "Add rule" : "Edit rule");
        var info = toolbar.getMenu().add(R.string.rule_details);
        info.setIcon(R.drawable.ic_info);
        info.getIcon().mutate().setTint(color(com.google.android.material.R.attr.colorOnSurface));
        info.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        info.setOnMenuItemClickListener(
                item -> {
                    new MaterialAlertDialogBuilder(context)
                            .setTitle(R.string.rule_details)
                            .setMessage(R.string.rule_details_text)
                            .setPositiveButton(R.string.ui_close, null)
                            .show();
                    return true;
                });
        ScrollView scroll = new ScrollView(context);
        formScroll = scroll;
        LinearLayout body = column();
        body.setPadding(dp(20), dp(8), dp(20), dp(24));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        AdaptiveLayout.readable(root, scroll);
        name = input(body, "Name", base.name(), false);
        enabled = toggle(body, "Enabled", base.enabled());
        tools =
                choices(
                        body,
                        "Tools",
                        new String[] {"proxy", "repeater", "intruder"},
                        base.tools().stream()
                                .map(this::label)
                                .collect(java.util.stream.Collectors.toSet()),
                        false);
        direction =
                choices(
                        body,
                        "Messages",
                        new String[] {"request", "response", "both"},
                        Set.of(label(base.direction())),
                        true);
        operation =
                choices(
                        body,
                        "Operation",
                        new String[] {
                            "replace", "set header", "remove header", "remove header if value"
                        },
                        Set.of(label(base.operation())),
                        true);
        location =
                choices(
                        body,
                        "Location",
                        new String[] {"headers", "body", "both"},
                        Set.of(label(base.location())),
                        true);
        bodyHelp = text(context.getString(R.string.rule_body_help), 14);
        bodyHelp.setTag("mr_body_help");
        body.addView(bodyHelp);
        field =
                choices(
                        body,
                        "Header fields",
                        new String[] {"name", "value", "both"},
                        Set.of(label(base.field())),
                        true);
        header = input(body, "Header name (optional)", base.headerName(), false);
        match = input(body, "Match", base.match(), true);
        removalHelp = text(context.getString(R.string.rule_remove_help), 14);
        removalHelp.setTag("mr_removal_help");
        body.addView(removalHelp);
        replacement = input(body, "Replacement", base.replacement(), true);
        sensitive = toggle(body, "Case sensitive", base.caseSensitive());
        scoped = toggle(body, "In scope only", base.inScope());
        highlight = toggle(body, "Highlight changes", base.highlightChanges());
        highlight.setTag("mr_highlight");
        var highlightHelp = text(context.getString(R.string.rule_highlight_help), 14);
        highlightHelp.setTag("mr_highlight_help");
        highlightHelp.setVisibility(highlight.isChecked() ? View.GONE : View.VISIBLE);
        body.addView(highlightHelp);
        error = text("", 14);
        visibility();
        error.setTextColor(color(androidx.appcompat.R.attr.colorError));
        body.addView(error);
        var save =
                button(
                        "Save rule",
                        () -> {
                            try {
                                var rule = form();
                                List<MatchReplace.Rule> candidate = new ArrayList<>(rules);
                                if (editIndex < 0) candidate.add(rule);
                                else candidate.set(editIndex, rule);
                                new MatchReplace(candidate, session.scopeRules());
                                rules.clear();
                                rules.addAll(candidate);
                                save();
                            } catch (IllegalArgumentException e) {
                                error.setText(e.getMessage());
                            }
                        });
        save.setTag("mr_save_rule");
        body.addView(save);
        original = formState();
        Runnable update = () -> save.setEnabled(!saving && modified());
        var widgets = new ScreenWidgets(context);
        for (var input : List.of(name, header, match, replacement)) widgets.watch(input, update);
        for (var toggle : List.of(enabled, sensitive, scoped, highlight))
            toggle.setOnCheckedChangeListener(
                    (v, on) -> {
                        highlightHelp.setVisibility(
                                highlight.isChecked() ? View.GONE : View.VISIBLE);
                        update.run();
                    });
        for (var group : List.of(tools, direction, location, field, operation))
            group.setOnCheckedStateChangeListener(
                    (g, ids) -> {
                        if (g == operation || g == location) visibility();
                        update.run();
                    });
        update.run();
        var test = button("Test text match", this::test);
        body.addView(test);
        test.setTag("mr_test");
    }

    private TextInputLayout box(TextInputEditText input) {
        return (TextInputLayout) input.getParent().getParent();
    }

    private String activeText(TextInputEditText input) {
        return box(input).getVisibility() == View.VISIBLE ? input.getText().toString() : "";
    }

    private void visibility() {
        error.setText("");
        boolean replace = selected(operation).equals("replace"),
                conditional = selected(operation).equals("remove header if value");
        if (!replace) select(location, Set.of("headers"));
        ((View) location.getParent()).setVisibility(replace ? View.VISIBLE : View.GONE);
        boolean headers = !selected(location).equals("body");
        removalHelp.setVisibility(conditional ? View.VISIBLE : View.GONE);
        bodyHelp.setVisibility(
                replace && !selected(location).equals("headers") ? View.VISIBLE : View.GONE);
        box(header).setHint(replace ? "Header name (optional)" : "Header name");
        ((View) field.getParent()).setVisibility(replace && headers ? View.VISIBLE : View.GONE);
        box(header).setVisibility(headers ? View.VISIBLE : View.GONE);
        box(match).setVisibility(replace || conditional ? View.VISIBLE : View.GONE);
        box(replacement)
                .setVisibility(
                        !selected(operation).startsWith("remove header")
                                ? View.VISIBLE
                                : View.GONE);
        sensitive.setVisibility(replace || conditional ? View.VISIBLE : View.GONE);
    }

    private MatchReplace.Rule form() {
        Set<MatchReplace.Tool> ts = EnumSet.noneOf(MatchReplace.Tool.class);
        for (String t : selections(tools))
            ts.add(MatchReplace.Tool.valueOf(t.toUpperCase(Locale.ROOT)));
        return new MatchReplace.Rule(
                base.id(),
                name.getText().toString(),
                enabled.isChecked(),
                ts,
                choice(MatchReplace.Direction.class, direction),
                choice(MatchReplace.Location.class, location),
                choice(MatchReplace.Field.class, field),
                choice(MatchReplace.Operation.class, operation),
                activeText(header),
                activeText(match),
                activeText(replacement),
                sensitive.isChecked(),
                scoped.isChecked(),
                highlight.isChecked());
    }

    private void test() {
        try {
            var rule = form();
            if (rule.operation() != MatchReplace.Operation.REPLACE) {
                Toast.makeText(context, "Text testing is available for Replace", Toast.LENGTH_SHORT)
                        .show();
                return;
            }
            LinearLayout body = column();
            body.setPadding(dp(24), 0, dp(24), 0);
            var sample = input(body, "Sample text", "", true);
            var result = text("", 14);
            result.setTextIsSelectable(true);
            body.addView(result);
            var popup =
                    new MaterialAlertDialogBuilder(context)
                            .setTitle("Test text match")
                            .setView(InputDialogs.scroll(body))
                            .setNegativeButton(R.string.ui_close, null)
                            .setPositiveButton("Test", null)
                            .create();
            popup.setOnShowListener(
                    d ->
                            popup.getButton(-1)
                                    .setOnClickListener(
                                            v -> {
                                                try {
                                                    result.setText(
                                                            MatchReplace.replace(
                                                                    sample.getText().toString(),
                                                                    rule));
                                                } catch (IllegalArgumentException e) {
                                                    result.setText(e.getMessage());
                                                }
                                            }));
            InputDialogs.show(popup);
        } catch (IllegalArgumentException e) {
            error.setText(e.getMessage());
        }
    }

    private void interactive(View view, boolean value) {
        view.setEnabled(value);
        if (view instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++) interactive(group.getChildAt(i), value);
    }

    private void showError(String message) {
        error.setText(message);
        error.setVisibility(View.VISIBLE);
    }

    private void save() {
        save(null, null);
    }

    private void restoreRules(List<MatchReplace.Rule> before) {
        if (saving
                || editing
                || !showing()
                || !owner.equals(session.projectId())
                || session.changingProject
                || !rules.equals(session.matchReplace().rules)) return;
        selection.clear();
        rules.clear();
        rules.addAll(before);
        refreshList();
        save();
    }

    // Undo and failed saves restore the complete rule list, including its order.
    @android.annotation.SuppressLint("NotifyDataSetChanged")
    private void refreshList() {
        adapter.notifyDataSetChanged();
    }

    private void save(List<MatchReplace.Rule> before, String message) {
        undo.dismiss();
        if (saving) return;
        boolean fromList = !editing;
        saving = true;
        // Keep list rows and their enabled colors intact while persisting. Event handlers
        // guard concurrent mutations; rebuilding the page interrupts switch animations.
        if (!fromList) interactive(root, false);
        dialog.setCancelable(false);
        session.saveMatchReplace(owner, List.copyOf(rules))
                .whenComplete(
                        (v, failure) ->
                                new android.os.Handler(android.os.Looper.getMainLooper())
                                        .post(
                                                () -> {
                                                    saving = false;
                                                    if (!showing()) return;
                                                    if (!owner.equals(session.projectId())) {
                                                        dialog.dismiss();
                                                        return;
                                                    }
                                                    dialog.setCancelable(true);
                                                    if (!fromList) interactive(root, true);
                                                    if (failure == null) {
                                                        if (before != null)
                                                            undo.showAbove(
                                                                    root,
                                                                    footer,
                                                                    message,
                                                                    () -> restoreRules(before));
                                                        if (fromList) {
                                                            emptyHint.setVisibility(
                                                                    rules.isEmpty()
                                                                            ? View.VISIBLE
                                                                            : View.GONE);
                                                            error.setText("");
                                                            error.setVisibility(View.GONE);
                                                        } else {
                                                            showList();
                                                            if (editIndex < 0)
                                                                list.scrollToPosition(
                                                                        rules.size() - 1);
                                                        }
                                                    } else {
                                                        rules.clear();
                                                        rules.addAll(session.matchReplace().rules);
                                                        if (fromList) {
                                                            refreshList();
                                                            emptyHint.setVisibility(
                                                                    rules.isEmpty()
                                                                            ? View.VISIBLE
                                                                            : View.GONE);
                                                        }
                                                        Throwable cause = failure;
                                                        while (cause.getCause() != null)
                                                            cause = cause.getCause();
                                                        showError(cause.getMessage());
                                                    }
                                                }));
    }

    private void select(ChipGroup group, Set<String> values) {
        for (int i = 0; i < group.getChildCount(); i++) {
            Chip chip = (Chip) group.getChildAt(i);
            chip.setChecked(values.contains(chip.getTag().toString()));
        }
    }

    private Bundle formState() {
        Bundle b = new Bundle();
        b.putString("name", name.getText().toString());
        b.putString("header", header.getText().toString());
        b.putString("match", match.getText().toString());
        b.putString("replacement", replacement.getText().toString());
        b.putBoolean("enabled", enabled.isChecked());
        b.putBoolean("case", sensitive.isChecked());
        b.putBoolean("scope", scoped.isChecked());
        b.putBoolean("highlight", highlight.isChecked());
        ChipGroup[] groups = {tools, direction, location, field, operation};
        for (int i = 0; i < groups.length; i++)
            b.putStringArrayList("g" + i, new ArrayList<>(selections(groups[i])));
        return b;
    }

    private void restoreForm(Bundle b) {
        if (b == null) return;
        name.setText(b.getString("name"));
        header.setText(b.getString("header"));
        match.setText(b.getString("match"));
        replacement.setText(b.getString("replacement"));
        enabled.setChecked(b.getBoolean("enabled"));
        sensitive.setChecked(b.getBoolean("case"));
        scoped.setChecked(b.getBoolean("scope"));
        highlight.setChecked(b.getBoolean("highlight", base.highlightChanges()));
        ChipGroup[] groups = {tools, direction, location, field, operation};
        for (int i = 0; i < groups.length; i++)
            select(groups[i], new HashSet<>(b.getStringArrayList("g" + i)));
        visibility();
    }

    void saveUi(Bundle state) {
        if (!showing()) return;
        if (dragChanged) {
            dragChanged = false;
            save();
        }
        if (!editing) listPosition = list.getLayoutManager().onSaveInstanceState();
        state.putParcelable("mr_list_position", listPosition);
        if (editing) state.putInt("mr_form_scroll", formScroll.getScrollY());
        state.putBoolean("mr_open", true);
        state.putString("mr_owner", owner);
        state.putBoolean("mr_saving", saving);
        state.putBoolean("mr_adding", editing && editIndex < 0);
        if (saving)
            try {
                state.putByteArray(
                        "mr_expected",
                        MatchReplaceCodec.encode(rules)
                                .toString()
                                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
            } catch (Exception ignored) {
            }
        state.putBoolean("mr_edit", editing && !saving);
        state.putInt("mr_index", editIndex);
        if (editing && !saving) state.putBundle("mr_form", formState());
    }

    private final class Holder extends RecyclerView.ViewHolder {
        final MaterialTextView title;
        final MaterialSwitch toggle;
        final MaterialButton handle;

        Holder(
                LinearLayout row,
                MaterialTextView title,
                MaterialSwitch toggle,
                MaterialButton handle) {
            super(row);
            this.title = title;
            this.toggle = toggle;
            this.handle = handle;
        }
    }

    private MaterialButton icon(int drawable, String description) {
        var b =
                new MaterialButton(
                        new androidx.appcompat.view.ContextThemeWrapper(
                                context, R.style.ThemeOverlay_Gingersnap_TextButton));
        b.setIconResource(drawable);
        b.setIconPadding(0);
        b.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(12), 0, dp(12), 0);
        b.setContentDescription(description);
        return b;
    }

    private final class Adapter extends RecyclerView.Adapter<Holder> {
        public int getItemCount() {
            return rules.size();
        }

        public Holder onCreateViewHolder(ViewGroup parent, int type) {
            LinearLayout row = new LinearLayout(context);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(4), 0, dp(4));
            row.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));
            var toggle = new MaterialSwitch(context);
            toggle.setContentDescription("Enable rule");
            row.addView(toggle);
            var title = text("", 16);
            title.setPadding(dp(16), dp(12), dp(16), dp(12));
            title.setMaxLines(3);
            title.setMinHeight(dp(48));
            title.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
            var handle = icon(R.drawable.ic_drag_handle, "Reorder rule");
            row.addView(handle, new LinearLayout.LayoutParams(dp(48), dp(48)));
            handle.setFocusable(false);
            handle.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            var holder = new Holder(row, title, toggle, handle);
            title.setAccessibilityDelegate(
                    new View.AccessibilityDelegate() {
                        @Override
                        public void onInitializeAccessibilityNodeInfo(
                                View host, AccessibilityNodeInfo info) {
                            super.onInitializeAccessibilityNodeInfo(host, info);
                            int index = holder.getBindingAdapterPosition();
                            if (index < 0 || selection.active()) return;
                            if (index > 0)
                                info.addAction(
                                        new AccessibilityNodeInfo.AccessibilityAction(
                                                R.id.rule_move_up,
                                                context.getString(R.string.tool_tabs_move_up)));
                            if (index + 1 < rules.size())
                                info.addAction(
                                        new AccessibilityNodeInfo.AccessibilityAction(
                                                R.id.rule_move_down,
                                                context.getString(R.string.tool_tabs_move_down)));
                        }

                        @Override
                        public boolean performAccessibilityAction(
                                View host, int action, android.os.Bundle args) {
                            if (action != R.id.rule_move_up && action != R.id.rule_move_down)
                                return super.performAccessibilityAction(host, action, args);
                            int from = holder.getBindingAdapterPosition();
                            int to = from + (action == R.id.rule_move_up ? -1 : 1);
                            if (saving
                                    || selection.active()
                                    || from < 0
                                    || to < 0
                                    || to >= rules.size()) return false;
                            rules.add(to, rules.remove(from));
                            notifyItemMoved(from, to);
                            save();
                            return true;
                        }
                    });
            return holder;
        }

        public void onBindViewHolder(Holder h, int position) {
            var r = rules.get(position);
            h.title.setText(
                    context.getString(
                            R.string.rule_summary,
                            r.name(),
                            label(r.direction()),
                            label(r.location()),
                            r.tools().stream()
                                    .map(MatchReplaceEditor.this::label)
                                    .sorted()
                                    .collect(java.util.stream.Collectors.joining(", "))));
            selection.bindExpanded(
                    h.title,
                    r.id(),
                    v -> {
                        int p = h.getBindingAdapterPosition();
                        if (!saving && p >= 0) edit(p);
                    },
                    h.toggle,
                    h.handle);
            h.toggle.setOnCheckedChangeListener(null);
            h.toggle.setChecked(r.enabled());
            h.toggle.setTag("mr_enabled:" + r.id());
            h.title.setTag("mr_rule:" + r.id());
            if (rules.size() == 1) h.handle.setVisibility(View.GONE);
            h.toggle.setOnCheckedChangeListener(
                    (v, on) -> {
                        int p = h.getBindingAdapterPosition();
                        if (p >= 0) {
                            if (saving) {
                                boolean current = rules.get(p).enabled();
                                if (on != current) v.setChecked(current);
                                return;
                            }
                            rules.set(p, rules.get(p).enabled(on));
                            save();
                        }
                    });
            h.handle.setOnTouchListener(
                    (v, event) -> {
                        if (!saving && event.getActionMasked() == MotionEvent.ACTION_DOWN)
                            drag.startDrag(h);
                        if (event.getActionMasked() == MotionEvent.ACTION_UP) v.performClick();
                        return true;
                    });
        }
    }
}
