package io.frankheat.gingersnap;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textview.MaterialTextView;

/** Replaces the search row in History and Sitemap. Outer spacing belongs to the pane. */
@android.annotation.SuppressLint("ViewConstructor")
final class ToolSelectionBar extends LinearLayout {
    enum Source {
        HISTORY,
        SITEMAP
    }

    private final MaterialTextView count;
    private final MaterialButton all, remove;

    ToolSelectionBar(
            Context context, Source source, Runnable cancel, Runnable selectAll, Runnable delete) {
        super(context);
        boolean history = source == Source.HISTORY;
        var widgets = new ScreenWidgets(context);
        setId(history ? R.id.history_selection_bar : R.id.sitemap_selection_bar);
        setGravity(Gravity.CENTER_VERTICAL);
        setVisibility(GONE);
        var close =
                widgets.iconButton(
                        context.getString(R.string.history_selection_cancel),
                        R.drawable.ic_close,
                        cancel);
        close.setId(history ? R.id.history_selection_cancel : R.id.sitemap_selection_cancel);
        addView(close);
        count = widgets.text("", 16, false);
        count.setId(history ? R.id.history_selection_count : R.id.sitemap_selection_count);
        count.setTextColor(widgets.color(com.google.android.material.R.attr.colorOnSurface));
        count.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        count.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        count.setPadding(widgets.dp(8), 0, widgets.dp(8), 0);
        count.setGravity(Gravity.CENTER_VERTICAL);
        addView(count, new LayoutParams(0, widgets.dp(48), 1));
        all =
                widgets.iconButton(
                        context.getString(R.string.selection_all),
                        R.drawable.ic_select_all,
                        selectAll);
        all.setId(history ? R.id.history_select_all : R.id.sitemap_select_all);
        addView(all);
        remove =
                widgets.iconButton(
                        context.getString(
                                history
                                        ? R.string.history_delete_selected
                                        : R.string.sitemap_remove_selected),
                        R.drawable.ic_delete,
                        delete);
        remove.setId(history ? R.id.history_delete_selected : R.id.sitemap_remove);
        addView(remove);
    }

    void updateAll(boolean selected) {
        MultiSelection.updateAll(all, selected);
    }

    void render(View search, int size, boolean allSelected) {
        updateAll(allSelected);
        count.setText(getContext().getString(R.string.history_selected_count, size));
        SelectionLayout.swap(search, this, size > 0);
    }

    void setRemovalEnabled(boolean enabled) {
        remove.setEnabled(enabled);
    }
}
