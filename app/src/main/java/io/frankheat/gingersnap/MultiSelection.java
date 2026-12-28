package io.frankheat.gingersnap;

import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.view.MenuItem;
import android.view.View;
import android.widget.LinearLayout;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.ViewTreeOnBackPressedDispatcherOwner;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.*;
import java.util.function.*;

final class MultiSelection<K> {
    final MaterialToolbar bar;
    private androidx.appcompat.app.AlertDialog confirmation;

    private record Foreground(android.graphics.drawable.Drawable original) {}

    private boolean allSelected;
    private View normal;
    private SelectionLayout.Extras extras;
    private final Supplier<? extends Collection<K>> keys;
    private final Runnable refresh;
    private final Set<K> selected = new LinkedHashSet<>();
    private final OnBackPressedCallback back =
            new OnBackPressedCallback(false) {
                public void handleOnBackPressed() {
                    clear();
                }
            };

    MultiSelection(
            LinearLayout parent,
            View normal,
            Supplier<? extends Collection<K>> keys,
            Consumer<Set<K>> action,
            Runnable refresh,
            boolean closing) {
        this.normal = normal;
        this.keys = keys;
        this.refresh = refresh;
        var context = parent.getContext();
        bar = new MaterialToolbar(context);
        bar.setId(R.id.selection_toolbar);
        bar.setTag(this);
        bar.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        bar.setVisibility(View.GONE);
        bar.setNavigationIcon(R.drawable.ic_close);
        bar.setNavigationContentDescription(R.string.history_selection_cancel);
        bar.setNavigationOnClickListener(v -> clear());
        int tint =
                MaterialColors.getColor(parent, com.google.android.material.R.attr.colorOnSurface);
        bar.setNavigationIconTint(tint);
        add(
                R.id.selection_all,
                R.string.selection_all,
                R.drawable.ic_select_all,
                tint,
                () -> {
                    if (allSelected) {
                        clear();
                        return;
                    }
                    selected.clear();
                    selected.addAll(keys.get());
                    update();
                });
        add(
                R.id.selection_delete,
                closing ? R.string.selection_close : R.string.selection_delete,
                closing ? R.drawable.ic_close_tabs : R.drawable.ic_delete,
                tint,
                () -> action.accept(Set.copyOf(selected)));
        bar.addOnAttachStateChangeListener(
                new View.OnAttachStateChangeListener() {
                    public void onViewAttachedToWindow(View v) {
                        var owner = ViewTreeOnBackPressedDispatcherOwner.get(v);
                        if (owner != null) owner.getOnBackPressedDispatcher().addCallback(back);
                    }

                    public void onViewDetachedFromWindow(View v) {
                        back.remove();
                        dismissConfirmation();
                    }
                });
        parent.addView(
                bar,
                parent.indexOfChild(normal) + 1,
                new LinearLayout.LayoutParams(
                        -1,
                        normal instanceof MaterialToolbar ? normal.getLayoutParams().height : -2));
    }

    void useHeader(MaterialToolbar title) {
        // Browser screens own their list, while the enclosing hub owns navigation.
        var parent = (LinearLayout) title.getParent();
        ((LinearLayout) bar.getParent()).removeView(bar);
        parent.addView(
                bar,
                parent.indexOfChild(title) + 1,
                new LinearLayout.LayoutParams(-1, title.getLayoutParams().height));
        AdaptiveLayout.readable(parent, bar);
        normal = title;
    }

    void hideDuringSelection(RecyclerView list, View... controls) {
        extras = new SelectionLayout.Extras(list, controls);
    }

    private void add(int id, int title, int icon, int tint, Runnable click) {
        bar.getMenu()
                .add(0, id, 0, title)
                .setIcon(icon)
                .setIconTintList(ColorStateList.valueOf(tint))
                .setOnMenuItemClickListener(
                        i -> {
                            click.run();
                            return true;
                        })
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
    }

    static void updateAll(MaterialToolbar toolbar, boolean all) {
        var item = toolbar.getMenu().findItem(R.id.selection_all);
        String title =
                toolbar.getContext()
                        .getString(all ? R.string.selection_none : R.string.selection_all);
        if (title.contentEquals(
                item.getContentDescription() == null ? "" : item.getContentDescription())) return;
        item.setTitle(title)
                .setContentDescription(title)
                .setTooltipText(title)
                .setIcon(all ? R.drawable.ic_deselect_all : R.drawable.ic_select_all)
                .setIconTintList(
                        ColorStateList.valueOf(
                                MaterialColors.getColor(
                                        toolbar,
                                        com.google.android.material.R.attr.colorOnSurface)));
    }

    static void updateAll(com.google.android.material.button.MaterialButton button, boolean all) {
        String title =
                button.getContext()
                        .getString(all ? R.string.selection_none : R.string.selection_all);
        button.setContentDescription(title);
        button.setTooltipText(title);
        button.setIconResource(all ? R.drawable.ic_deselect_all : R.drawable.ic_select_all);
    }

    static void rebind(RecyclerView list) {
        var adapter = list.getAdapter();
        if (adapter != null) adapter.notifyItemRangeChanged(0, adapter.getItemCount());
    }

    Set<K> snapshot() {
        return Set.copyOf(selected);
    }

    boolean active() {
        return !selected.isEmpty();
    }

    static boolean cancelIn(View root) {
        var bar = root.findViewById(R.id.selection_toolbar);
        if (bar != null && bar.getTag() instanceof MultiSelection<?> mode && mode.active()) {
            mode.clear();
            return true;
        }
        return false;
    }

    private void dismissConfirmation() {
        if (confirmation != null) {
            confirmation.dismiss();
            confirmation = null;
        }
    }

    void clear() {
        dismissConfirmation();
        if (active()) {
            selected.clear();
            update();
        }
    }

    void retain(Collection<K> current) {
        if (!active()) return;
        if (selected.retainAll(new HashSet<>(current))) {
            dismissConfirmation();
            update();
        } else updateToggle(current);
    }

    private void updateToggle(Collection<K> current) {
        allSelected =
                active() && selected.size() == current.size() && selected.containsAll(current);
        updateAll(bar, allSelected);
    }

    private void toggle(K key) {
        if (!selected.add(key)) selected.remove(key);
        update();
    }

    private void update() {
        updateToggle(active() ? keys.get() : List.of());
        back.setEnabled(active());
        SelectionLayout.swap(normal, bar, active());
        if (extras != null) extras.hide(active());
        bar.setTitle(bar.getContext().getString(R.string.history_selected_count, selected.size()));
        refresh.run();
    }

    /** Let a weighted label occupy the entire row when the adjacent actions disappear. */
    void bindExpanded(View label, K key, View.OnClickListener open, View... controls) {
        bind(label, key, open);
        for (View control : controls) control.setVisibility(active() ? View.GONE : View.VISIBLE);
    }

    void bind(View row, K key, View.OnClickListener open, View... controls) {
        row.setOnClickListener(
                v -> {
                    if (active()) toggle(key);
                    else open.onClick(v);
                });
        row.setOnLongClickListener(
                v -> {
                    toggle(key);
                    return true;
                });
        for (var control : controls)
            control.setVisibility(active() ? View.INVISIBLE : View.VISIBLE);
        boolean checked = selected.contains(key);
        row.setSelected(checked);
        var prior = (Foreground) row.getTag(R.id.selection_foreground);
        if (checked && prior == null) {
            row.setTag(R.id.selection_foreground, new Foreground(row.getForeground()));
            int color = MaterialColors.getColor(row, androidx.appcompat.R.attr.colorPrimary);
            float dp = row.getResources().getDisplayMetrics().density;
            var mark = new GradientDrawable();
            mark.setCornerRadius(16 * dp);
            mark.setColor(ColorUtils.setAlphaComponent(color, 38));
            mark.setStroke(Math.round(2 * dp), color);
            row.setForeground(mark);
        } else if (!checked && prior != null) {
            row.setForeground(prior.original());
            row.setTag(R.id.selection_foreground, null);
        }
    }

    void confirm(Set<K> snapshot, String message, int button, Runnable apply) {
        dismissConfirmation();
        confirmation =
                new MaterialAlertDialogBuilder(bar.getContext())
                        .setTitle(
                                bar.getContext()
                                        .getString(
                                                R.string.history_selected_count, snapshot.size()))
                        .setMessage(message)
                        .setNegativeButton(R.string.ui_cancel, null)
                        .setPositiveButton(
                                button,
                                (d, w) -> {
                                    if (!bar.isAttachedToWindow() || !snapshot.equals(selected))
                                        return;
                                    confirmation = null;
                                    clear();
                                    apply.run();
                                })
                        .show();
        confirmation.setOnDismissListener(
                d -> {
                    if (d == confirmation) confirmation = null;
                });
    }
}
