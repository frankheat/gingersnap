package io.frankheat.gingersnap;

import android.content.Context;
import android.view.*;
import android.widget.*;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.textfield.*;
import com.google.android.material.textview.MaterialTextView;
import androidx.appcompat.app.AppCompatDialog;
import java.util.*;
import java.util.function.*;
import static io.frankheat.gingersnap.IntruderSpec.*;

/** Focused full-screen configuration forms; request text is never crowded by desktop-sized side panels. */
final class IntruderDialogs {
    private final Context context;
    private final List<AppCompatDialog> opened = new ArrayList<>();
    private final IntruderManager manager;

    IntruderDialogs(Context context, IntruderManager manager) {
        this.context = context;
        this.manager = manager;
    }

    void dismiss() {
        for (var dialog : List.copyOf(opened)) dialog.dismiss();
        opened.clear();
    }

    private int dp(int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private int color(View view, int attr) {
        return MaterialColors.getColor(view, attr);
    }

    private LinearLayout column() {
        LinearLayout result = new LinearLayout(context);
        result.setOrientation(LinearLayout.VERTICAL);
        return result;
    }

    private MaterialButton button(String text, Runnable action) {
        MaterialButton button = new MaterialButton(context);
        button.setText(text);
        button.setAllCaps(false);
        button.setOnClickListener(v -> action.run());
        return button;
    }

    private MaterialTextView label(String text) {
        MaterialTextView label = new MaterialTextView(context);
        label.setText(text);
        label.setTextSize(14);
        label.setTextColor(color(label, com.google.android.material.R.attr.colorOnSurfaceVariant));
        label.setPadding(0, dp(8), 0, dp(12));
        return label;
    }

    private static int integer(EditText view) {
        try {
            return Integer.parseInt(view.getText().toString());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Enter a whole number");
        }
    }

    private static long number(EditText view) {
        try {
            return Long.parseLong(view.getText().toString());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Enter a whole number");
        }
    }

    static String name(Enum<?> value) {
        return switch (value.name()) {
            case "URL_ENCODE" -> "URL encode";
            case "URL_DECODE" -> "URL decode";
            case "BASE64_ENCODE" -> "Base64 encode";
            case "BASE64_DECODE" -> "Base64 decode";
            case "NULL" -> "Null";
            case "FILE" -> "Wordlist file";
            case "LIST" -> "Simple list";
            default ->
                    value.name().charAt(0)
                            + value.name().substring(1).toLowerCase(Locale.ROOT).replace('_', ' ');
        };
    }

    private final class Form {
        final AppCompatDialog dialog =
                new AppCompatDialog(context, R.style.Theme_Gingersnap_Fullscreen);
        final LinearLayout root = column(), body = column();
        final MaterialTextView error = label("");
        Runnable save = () -> {};

        final SettingsUndo undo = new SettingsUndo();

        Form(String title) {
            this(title, "Save");
        }

        Form(String title, String confirmation) {
            int surface = color(root, com.google.android.material.R.attr.colorSurface);
            root.setBackgroundColor(surface);
            MaterialToolbar toolbar = new MaterialToolbar(context);
            toolbar.setTitle(title);
            toolbar.setNavigationIcon(R.drawable.ic_back);
            toolbar.setNavigationIconTint(
                    color(root, com.google.android.material.R.attr.colorOnSurface));
            toolbar.setNavigationContentDescription(R.string.ui_back);
            toolbar.setNavigationOnClickListener(v -> dialog.dismiss());
            root.addView(toolbar, new LinearLayout.LayoutParams(-1, dp(56)));
            AdaptiveLayout.readable(root, toolbar);
            body.setPadding(dp(20), dp(8), dp(20), dp(20));
            ScrollView scroll = new ScrollView(context);
            scroll.addView(body);
            root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
            AdaptiveLayout.readable(root, scroll);
            error.setTextColor(color(root, androidx.appcompat.R.attr.colorError));
            error.setPadding(dp(20), dp(8), dp(20), dp(8));
            error.setVisibility(View.GONE);
            root.addView(error);
            if (confirmation != null) {
                LinearLayout footer = new LinearLayout(context);
                footer.setPadding(dp(16), dp(8), dp(16), dp(16));
                footer.setGravity(Gravity.END);
                footer.addView(
                        button(
                                confirmation,
                                () ->
                                        attempt(
                                                () -> {
                                                    save.run();
                                                    dialog.dismiss();
                                                })));
                root.addView(footer);
                AdaptiveLayout.readable(root, footer);
            }
            dialog.setContentView(root);
            root.setLayoutParams(new FrameLayout.LayoutParams(-1, -1));
            WindowInsetsLayout.install(dialog.getWindow(), root);
            dialog.setCanceledOnTouchOutside(false);
            dialog.setOnDismissListener(
                    d -> {
                        undo.dismiss();
                        opened.remove(dialog);
                    });
            opened.add(dialog);
        }

        void attempt(Runnable job) {
            try {
                error.setVisibility(View.GONE);
                job.run();
            } catch (Exception e) {
                error.setText(IntruderRun.message(e));
                error.setVisibility(View.VISIBLE);
            }
        }

        void show() {
            dialog.show();
            Window window = dialog.getWindow();
            int surface = color(root, com.google.android.material.R.attr.colorSurface);
            window.setLayout(-1, -1);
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

        TextInputEditText field(String hint, String value, int lines) {
            TextInputLayout box =
                    new TextInputLayout(
                            context,
                            null,
                            com.google.android.material.R.attr.textInputOutlinedStyle);
            box.setHint(hint);
            TextInputEditText input = new TextInputEditText(box.getContext());
            input.setText(value);
            input.setSelectAllOnFocus(false);
            input.setSingleLine(lines == 1);
            if (lines > 1) {
                input.setMinLines(lines);
                input.setMaxLines(Math.max(lines, 8));
                input.setGravity(Gravity.TOP);
                input.setInputType(
                        android.text.InputType.TYPE_CLASS_TEXT
                                | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            }
            input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
            input.setTag(hint);
            input.setFilters(
                    new android.text.InputFilter[] {
                        new android.text.InputFilter.LengthFilter(lines > 3 ? 256 * 1024 : 8192)
                    });
            box.addView(input);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
            params.topMargin = dp(12);
            body.addView(box, params);
            return input;
        }

        MaterialAutoCompleteTextView select(
                String hint, List<String> labels, int selected, IntConsumer change) {
            TextInputLayout box =
                    new TextInputLayout(
                            context,
                            null,
                            com.google.android.material.R.attr
                                    .textInputOutlinedExposedDropdownMenuStyle);
            box.setHint(hint);
            MaterialAutoCompleteTextView choice =
                    new MaterialAutoCompleteTextView(box.getContext());
            choice.setInputType(android.text.InputType.TYPE_NULL);
            choice.setSimpleItems(labels.toArray(new String[0]));
            choice.setText(labels.get(Math.max(0, selected)), false);
            choice.setOnItemClickListener((p, v, index, id) -> change.accept(index));
            box.addView(choice);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
            params.topMargin = dp(16);
            body.addView(box, params);
            return choice;
        }

        MaterialSwitch toggle(String text, boolean checked) {
            MaterialSwitch toggle = new MaterialSwitch(context);
            toggle.setText(text);
            toggle.setChecked(checked);
            toggle.setSwitchPadding(dp(16));
            toggle.setMinHeight(dp(56));
            body.addView(toggle, new LinearLayout.LayoutParams(-1, -2));
            return toggle;
        }
    }

    void payload(
            int position,
            Payload initial,
            List<IntruderStore.Wordlist> files,
            Consumer<Payload> saved,
            Consumer<Payload> importFile) {
        Form form = new Form("Payload " + (position + 1));
        Kind[] kind = {initial.kind()};
        String[] file = {initial.file()};
        List<Processor> steps = new ArrayList<>(initial.processors());
        Map<Kind, List<View>> panels = new EnumMap<>(Kind.class);
        for (Kind type : Kind.values()) panels.put(type, new ArrayList<>());
        Runnable visibility =
                () ->
                        panels.forEach(
                                (type, views) ->
                                        views.forEach(
                                                v ->
                                                        v.setVisibility(
                                                                type == kind[0]
                                                                        ? View.VISIBLE
                                                                        : View.GONE)));
        form.select(
                "Type",
                Arrays.stream(Kind.values()).map(IntruderDialogs::name).toList(),
                initial.kind().ordinal(),
                index -> {
                    kind[0] = Kind.values()[index];
                    form.error.setVisibility(View.GONE);
                    visibility.run();
                });
        var list = form.field("One payload per line", initial.text(), 6);
        panels.get(Kind.LIST).add((View) list.getParent().getParent());
        List<String> labels = new ArrayList<>();
        labels.add("Select a project wordlist");
        for (var entry : files) labels.add(entry.name() + " · " + entry.items() + " items");
        int chosen = 0;
        for (int i = 0; i < files.size(); i++)
            if (files.get(i).id().equals(initial.file())) chosen = i + 1;
        var chooser =
                form.select(
                        "Wordlist",
                        labels,
                        chosen,
                        index -> file[0] = index == 0 ? "" : files.get(index - 1).id());
        panels.get(Kind.FILE).add((View) chooser.getParent().getParent());
        TextInputEditText start = form.field("Start", initial.start(), 1),
                end = form.field("End (inclusive)", initial.end(), 1),
                step = form.field("Increment", initial.step(), 1),
                digits =
                        form.field(
                                "Minimum digits (zero padded)",
                                Integer.toString(initial.digits()),
                                1),
                count = form.field("Number of requests", Long.toString(initial.count()), 1);
        for (var view : List.of(start, end, step, digits))
            panels.get(Kind.NUMBERS).add((View) view.getParent().getParent());
        panels.get(Kind.NULL).add((View) count.getParent().getParent());
        var nullHelp = label("Repeats the original request without replacing the selected values.");
        form.body.addView(nullHelp);
        panels.get(Kind.NULL).add(nullHelp);
        Supplier<Payload> value =
                () ->
                        new Payload(
                                kind[0],
                                list.getText().toString(),
                                file[0],
                                start.getText().toString(),
                                end.getText().toString(),
                                step.getText().toString(),
                                kind[0] == Kind.NUMBERS ? integer(digits) : initial.digits(),
                                kind[0] == Kind.NULL ? number(count) : initial.count(),
                                List.copyOf(steps));
        MaterialButton load =
                button(
                        "Load from file",
                        () ->
                                form.attempt(
                                        () -> {
                                            Payload payload = value.get().withFile(file[0]);
                                            saved.accept(payload);
                                            form.dialog.dismiss();
                                            importFile.accept(payload);
                                        }));
        form.body.addView(load);
        panels.get(Kind.FILE).add(load);
        MaterialButton processors =
                button(
                        "Preprocessors",
                        () ->
                                processors(
                                        steps,
                                        result -> {
                                            steps.clear();
                                            steps.addAll(result);
                                        }));
        form.body.addView(processors);
        form.save =
                () -> {
                    Payload payload = value.get();
                    if (payload.kind() == Kind.FILE && payload.file().isBlank())
                        throw new IllegalArgumentException("Select or import a wordlist file");
                    if (payload.kind() != Kind.FILE)
                        try (var values =
                                IntruderPlan.values(
                                        payload,
                                        id -> {
                                            throw new java.io.IOException("Select a file");
                                        })) {
                            if (values.size() == 0)
                                throw new IllegalArgumentException("Add at least one payload");
                        } catch (java.io.IOException e) {
                            throw new IllegalArgumentException(e.getMessage());
                        }
                    saved.accept(payload);
                };
        visibility.run();
        form.show();
    }

    private MaterialButton icon(int drawable, String label, Runnable action) {
        MaterialButton button =
                new MaterialButton(
                        new androidx.appcompat.view.ContextThemeWrapper(
                                context, R.style.ThemeOverlay_Gingersnap_TextButton));
        button.setIconResource(drawable);
        button.setText("");
        button.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
        button.setIconPadding(0);
        button.setPadding(dp(12), 0, dp(12), 0);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setContentDescription(label);
        button.setOnClickListener(v -> action.run());
        return button;
    }

    void processors(List<Processor> initial, Consumer<List<Processor>> saved) {
        Form form = new Form("Preprocessors", null);
        form.body.addView(
                label("Applied in the displayed order before a payload replaces a position."));
        List<Processor> steps = new ArrayList<>(initial);
        LinearLayout active = column();
        form.body.addView(active);
        Runnable[] render = {null};
        Runnable publish =
                () -> {
                    form.undo.dismiss();
                    saved.accept(List.copyOf(steps));
                    render[0].run();
                };
        render[0] =
                () -> {
                    active.removeAllViews();
                    for (int i = 0; i < steps.size(); i++) {
                        int index = i;
                        Processor step = steps.get(i);
                        LinearLayout row = new LinearLayout(context);
                        row.setGravity(Gravity.CENTER_VERTICAL);
                        MaterialTextView title =
                                label(
                                        (i + 1)
                                                + ". "
                                                + name(step.operation())
                                                + (step.value().isEmpty()
                                                        ? ""
                                                        : " · " + step.value().replace('\n', ' ')));
                        title.setMaxLines(2);
                        row.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
                        MaterialButton up =
                                icon(
                                        R.drawable.ic_up,
                                        "Move up",
                                        () -> {
                                            Collections.swap(steps, index, index - 1);
                                            publish.run();
                                        });
                        up.setEnabled(i > 0);
                        row.addView(up, new LinearLayout.LayoutParams(dp(48), dp(48)));
                        MaterialButton down =
                                icon(
                                        R.drawable.ic_down,
                                        "Move down",
                                        () -> {
                                            Collections.swap(steps, index, index + 1);
                                            publish.run();
                                        });
                        down.setEnabled(i < steps.size() - 1);
                        row.addView(down, new LinearLayout.LayoutParams(dp(48), dp(48)));
                        row.addView(
                                icon(
                                        R.drawable.ic_close,
                                        "Remove preprocessor",
                                        () -> {
                                            var removed = steps.remove(index);
                                            publish.run();
                                            form.undo.show(
                                                    form.root,
                                                    "Preprocessor removed",
                                                    () -> {
                                                        steps.add(index, removed);
                                                        publish.run();
                                                    });
                                        }),
                                new LinearLayout.LayoutParams(dp(48), dp(48)));
                        active.addView(row);
                    }
                };
        render[0].run();
        Operation[] type = {Operation.PREFIX};
        var value = form.field("Value / characters to encode", "", 2);
        MaterialSwitch nonAscii = form.toggle("Encode non-ASCII characters", true);
        form.select(
                "Add preprocessor",
                Arrays.stream(Operation.values()).map(IntruderDialogs::name).toList(),
                0,
                index -> {
                    type[0] = Operation.values()[index];
                    boolean parameter =
                            List.of(Operation.PREFIX, Operation.SUFFIX, Operation.URL_ENCODE)
                                    .contains(type[0]);
                    ((View) value.getParent().getParent())
                            .setVisibility(parameter ? View.VISIBLE : View.GONE);
                    nonAscii.setVisibility(
                            type[0] == Operation.URL_ENCODE ? View.VISIBLE : View.GONE);
                    if (type[0] == Operation.URL_ENCODE) value.setText(Processor.url().value());
                });
        nonAscii.setVisibility(View.GONE);
        form.body.addView(
                button(
                        "Add",
                        () ->
                                form.attempt(
                                        () -> {
                                            if (steps.size() >= 32)
                                                throw new IllegalArgumentException(
                                                        "Use at most 32 preprocessors");
                                            steps.add(
                                                    new Processor(
                                                            type[0],
                                                            value.getText().toString(),
                                                            nonAscii.isChecked()));
                                            publish.run();
                                        })));

        form.show();
    }

    void settings(IntruderSpec initial, Consumer<IntruderSpec> saved) {
        Form form = new Form("Intruder settings", null);
        record Options(int workers, long delay, boolean close) {}
        class Controls {
            Options current =
                    new Options(initial.workers(), initial.delayMs(), initial.closeConnection());
            final MaterialSwitch close = new MaterialSwitch(context);
            MaterialTextView workers, delay;

            void render() {
                workers.setText(context.getString(R.string.intruder_number, current.workers()));
                delay.setText(context.getString(R.string.intruder_milliseconds, current.delay()));
                close.setChecked(current.close());
            }

            void apply(Options next) {
                if (next.equals(current)) return;
                form.undo.dismiss();
                current = next;
                saved.accept(initial.settings(next.workers(), next.delay(), next.close()));
                render();
            }

            void number(boolean count) {
                var box =
                        new TextInputLayout(
                                context,
                                null,
                                com.google.android.material.R.attr.textInputOutlinedStyle);
                box.setHint(count ? R.string.intruder_workers : R.string.intruder_delay);
                var input = new TextInputEditText(box.getContext());
                input.setSingleLine(true);
                input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
                input.setText(
                        context.getString(
                                R.string.intruder_number,
                                count ? current.workers() : current.delay()));
                input.setSelectAllOnFocus(true);
                box.addView(input);
                var body = column();
                body.setPadding(dp(24), dp(16), dp(24), dp(8));
                body.addView(box);
                var dialog =
                        new com.google.android.material.dialog.MaterialAlertDialogBuilder(context)
                                .setView(InputDialogs.scroll(body))
                                .setNegativeButton(R.string.ui_cancel, null)
                                .setPositiveButton(R.string.settings_apply, null)
                                .create();
                opened.add(dialog);
                dialog.setOnDismissListener(d -> opened.remove(dialog));
                InputDialogs.show(dialog, input);
                dialog.getButton(-1)
                        .setOnClickListener(
                                v -> {
                                    try {
                                        long next = IntruderDialogs.number(input);
                                        if (count
                                                ? (next < 1 || next > 8)
                                                : (next < 0 || next > 3600000))
                                            throw new IllegalArgumentException();
                                        apply(
                                                count
                                                        ? new Options(
                                                                (int) next,
                                                                current.delay(),
                                                                current.close())
                                                        : new Options(
                                                                current.workers(),
                                                                next,
                                                                current.close()));
                                        dialog.dismiss();
                                    } catch (IllegalArgumentException ex) {
                                        box.setError(count ? "Enter 1–8" : "Enter 0–3600000 ms");
                                    }
                                });
            }
        }
        var state = new Controls();
        var widgets = new ScreenWidgets(context);
        state.workers =
                widgets.settingRow(
                        form.body,
                        View.generateViewId(),
                        R.string.intruder_workers,
                        "",
                        () -> state.number(true));
        form.body.addView(label(context.getString(R.string.intruder_workers_help)));
        state.delay =
                widgets.settingRow(
                        form.body,
                        View.generateViewId(),
                        R.string.intruder_delay,
                        "",
                        () -> state.number(false));
        form.body.addView(label(context.getString(R.string.intruder_delay_help)));
        state.close.setText(R.string.intruder_close_connection);
        state.close.setMinHeight(dp(56));
        state.close.setSwitchPadding(dp(16));
        form.body.addView(state.close, new LinearLayout.LayoutParams(-1, -2));
        form.body.addView(label(context.getString(R.string.intruder_protocol_help)));
        state.render();
        state.close.setOnCheckedChangeListener(
                (v, on) ->
                        state.apply(
                                new Options(state.current.workers(), state.current.delay(), on)));
        var reset =
                widgets.button(
                        context.getString(R.string.settings_reset_defaults),
                        true,
                        () -> {
                            var previous = state.current;
                            var defaults = IntruderSpec.empty();
                            state.apply(
                                    new Options(
                                            defaults.workers(),
                                            defaults.delayMs(),
                                            defaults.closeConnection()));
                            if (!state.current.equals(previous))
                                form.undo.show(form.root, () -> state.apply(previous));
                        });
        form.body.addView(reset);
        form.show();
    }

    void extractors(List<Extractor> initial, Consumer<List<Extractor>> saved) {
        Form form = new Form("Extractors", null);
        form.body.addView(label(context.getString(R.string.intruder_extractors_help)));
        List<Extractor> extractors = new ArrayList<>(initial);
        LinearLayout list = column();
        form.body.addView(list);
        Runnable[] render = {null};
        Runnable publish =
                () -> {
                    form.undo.dismiss();
                    saved.accept(List.copyOf(extractors));
                    render[0].run();
                };
        render[0] =
                () -> {
                    list.removeAllViews();
                    for (int i = 0; i < extractors.size(); i++) {
                        int at = i;
                        LinearLayout row = new LinearLayout(context);
                        row.addView(
                                button(
                                        extractors.get(i).name(),
                                        () ->
                                                extractor(
                                                        false,
                                                        extractors.get(at),
                                                        next -> {
                                                            extractors.set(at, next);
                                                            publish.run();
                                                        })),
                                new LinearLayout.LayoutParams(0, -2, 1));
                        row.addView(
                                icon(
                                        R.drawable.ic_close,
                                        "Remove extractor",
                                        () -> {
                                            var removed = extractors.remove(at);
                                            publish.run();
                                            form.undo.show(
                                                    form.root,
                                                    "Extractor removed",
                                                    () -> {
                                                        extractors.add(at, removed);
                                                        publish.run();
                                                    });
                                        }),
                                new LinearLayout.LayoutParams(dp(48), dp(48)));
                        list.addView(row);
                    }
                };
        render[0].run();
        form.body.addView(
                button(
                        "Add extractor",
                        () ->
                                form.attempt(
                                        () -> {
                                            if (extractors.size() >= 8)
                                                throw new IllegalArgumentException(
                                                        "Use at most 8 extractors");
                                            extractor(
                                                    true,
                                                    new Extractor(
                                                            "Extractor " + (extractors.size() + 1),
                                                            "",
                                                            0,
                                                            true,
                                                            false,
                                                            null),
                                                    next -> {
                                                        extractors.add(next);
                                                        publish.run();
                                                    });
                                        })));

        form.show();
    }

    private void extractor(boolean adding, Extractor initial, Consumer<Extractor> saved) {
        Form form = new Form("Extractor", adding ? "Add" : "Save");
        var title = form.field("Column name", initial.name(), 1);
        var regex = form.field("Regex", initial.regex(), 3);
        form.body.addView(label(context.getString(R.string.intruder_regex_help)));
        var group = form.field("Capture group", Integer.toString(initial.group()), 1);
        form.body.addView(label(context.getString(R.string.intruder_group_help)));
        MaterialSwitch body = form.toggle("Match response body only", initial.bodyOnly()),
                insensitive = form.toggle("Ignore case", initial.insensitive());
        List<Operation> transforms =
                Arrays.asList(
                        null,
                        Operation.BASE64_ENCODE,
                        Operation.BASE64_DECODE,
                        Operation.URL_DECODE,
                        Operation.LOWERCASE,
                        Operation.UPPERCASE);
        Operation[] transform = {initial.transform()};
        List<String> labels = transforms.stream().map(v -> v == null ? "None" : name(v)).toList();
        form.select(
                "Transform match",
                labels,
                Math.max(0, transforms.indexOf(initial.transform())),
                index -> transform[0] = transforms.get(index));
        Supplier<Extractor> value =
                () ->
                        new Extractor(
                                title.getText().toString(),
                                regex.getText().toString(),
                                integer(group),
                                body.isChecked(),
                                insensitive.isChecked(),
                                transform[0]);
        var test = form.field("Test response / body", "", 4);
        MaterialTextView result = label("");
        result.setTextIsSelectable(true);
        form.body.addView(
                button(
                        "Test",
                        () ->
                                form.attempt(
                                        () -> {
                                            Extractor extractor = value.get();
                                            IntruderExtractor.validate(extractor);
                                            String input = test.getText().toString();
                                            manager.testExtractor(extractor, input)
                                                    .whenComplete(
                                                            (match, error) ->
                                                                    form.root.post(
                                                                            () -> {
                                                                                if (!form.dialog
                                                                                        .isShowing())
                                                                                    return;
                                                                                result.setText(
                                                                                        error
                                                                                                        == null
                                                                                                ? (match
                                                                                                                .isEmpty()
                                                                                                        ? "No match"
                                                                                                        : match)
                                                                                                : IntruderRun
                                                                                                        .message(
                                                                                                                error));
                                                                            }));
                                        })));
        form.body.addView(result);
        form.save =
                () -> {
                    Extractor extractor = value.get();
                    IntruderExtractor.validate(extractor);
                    saved.accept(extractor);
                };
        form.show();
    }
}
