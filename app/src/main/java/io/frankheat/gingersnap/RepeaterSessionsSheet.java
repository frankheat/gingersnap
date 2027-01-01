package io.frankheat.gingersnap;

import android.content.Context;
import android.view.*;
import androidx.recyclerview.widget.*;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import java.util.*;
import java.util.function.*;

/** Request selection and drag ordering are transient UI; the project owns every draft. */
final class RepeaterSessionsSheet extends BottomSheetDialog {
    private final Supplier<RepeaterTabs> model;
    private final Consumer<String> select;
    private final java.util.function.BiConsumer<String, View> options;
    private final java.util.function.BiConsumer<String, Integer> move;

    private record RowState(String id, String label, String url, boolean selected) {}

    private List<RowState> shown = List.of();

    private List<RowState> snapshot() {
        var current = model.get();
        return current.entries().stream()
                .map(e -> new RowState(e.id, e.label(), e.url, e == current.selected()))
                .toList();
    }

    private final OrderedSheetPanel panel;
    private final RecyclerView list;
    private final Rows rows = new Rows();
    private final ItemTouchHelper drag;
    private List<RepeaterTabs.Entry> entries = List.of();
    private List<String> initialOrder = List.of();
    private final Consumer<java.util.Set<String>> closeSelected;
    private final MultiSelection<String> selection;

    private androidx.appcompat.app.AlertDialog confirmation;
    final SettingsUndo undo = new SettingsUndo();

    View undoAnchor() {
        return panel;
    }

    void closeRequests(String id, RepeaterTabs.Close action) {
        if (!isShowing() || confirmation != null) return;
        var bound = model.get();
        var ids = bound.closingIds(id, action);
        if (ids.isEmpty()) return;
        if (ids.size() == 1) {
            closeSelected.accept(ids);
            return;
        }
        confirmation =
                new com.google.android.material.dialog.MaterialAlertDialogBuilder(getContext())
                        .setTitle(getContext().getString(R.string.repeater_close_many, ids.size()))
                        .setMessage(R.string.repeater_close_warning)
                        .setNegativeButton(R.string.ui_cancel, null)
                        .setPositiveButton(
                                R.string.ui_close,
                                (d, w) -> {
                                    if (d == confirmation
                                            && isShowing()
                                            && bound == model.get()
                                            && ids.equals(bound.closingIds(id, action)))
                                        closeSelected.accept(ids);
                                })
                        .show();
        confirmation.setOnDismissListener(
                d -> {
                    if (d == confirmation) confirmation = null;
                });
    }

    @Override
    public void onDetachedFromWindow() {
        undo.dismiss();
        if (confirmation != null) confirmation.dismiss();
        confirmation = null;
        super.onDetachedFromWindow();
    }

    private void confirmClose(java.util.Set<String> ids) {
        selection.confirm(
                ids,
                getContext().getString(R.string.repeater_close_warning),
                R.string.selection_close,
                () -> {
                    if (ids.size() > 1) dismiss();
                    closeSelected.accept(ids);
                });
    }

    private boolean dragging, cancelled;

    RepeaterSessionsSheet(
            Context context,
            Supplier<RepeaterTabs> model,
            Runnable create,
            Consumer<String> select,
            java.util.function.BiConsumer<String, View> options,
            java.util.function.BiConsumer<String, Integer> move,
            Consumer<java.util.Set<String>> closeSelected) {
        super(context);
        this.model = model;
        this.select = select;
        this.options = options;
        this.move = move;
        this.closeSelected = closeSelected;
        panel =
                new OrderedSheetPanel(
                        context,
                        context.getString(R.string.repeater_requests),
                        context.getString(R.string.ui_close),
                        this::dismiss,
                        R.id.repeater_sessions_list);
        panel.setId(R.id.repeater_sessions_sheet);
        panel.addCreateAction(this, R.id.repeater_tab_new, R.string.repeater_new_tab, create);
        list = panel.list;
        list.setAdapter(rows);
        selection =
                new MultiSelection<>(
                        panel,
                        panel.toolbar,
                        () -> entries.stream().map(e -> e.id).toList(),
                        this::confirmClose,
                        () -> MultiSelection.rebind(list),
                        true);
        drag =
                new ItemTouchHelper(
                        new ItemTouchHelper.SimpleCallback(
                                ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) {
                            public boolean isLongPressDragEnabled() {
                                return false;
                            }

                            public void onSelectedChanged(
                                    RecyclerView.ViewHolder holder, int state) {
                                if (state == ItemTouchHelper.ACTION_STATE_DRAG) {
                                    undo.dismiss();
                                    dragging = true;
                                    holder.itemView.setPressed(false);
                                    cancelled = false;
                                    initialOrder = entries.stream().map(e -> e.id).toList();
                                }
                                super.onSelectedChanged(holder, state);
                            }

                            public boolean onMove(
                                    RecyclerView view,
                                    RecyclerView.ViewHolder source,
                                    RecyclerView.ViewHolder target) {
                                int from = source.getBindingAdapterPosition(),
                                        to = target.getBindingAdapterPosition();
                                if (from < 0 || to < 0 || from == to) return false;
                                var moving = entries.get(from);
                                move.accept(moving.id, to);
                                entries = List.copyOf(model.get().entries());
                                shown = snapshot();
                                rows.notifyItemMoved(from, to);
                                return true;
                            }

                            public void onSwiped(RecyclerView.ViewHolder holder, int direction) {}

                            public void clearView(
                                    RecyclerView view, RecyclerView.ViewHolder holder) {
                                super.clearView(view, holder);
                                if (cancelled)
                                    for (int i = 0; i < initialOrder.size(); i++)
                                        move.accept(initialOrder.get(i), i);
                                dragging = false;
                                render();
                                rows.notifyItemRangeChanged(0, entries.size(), "positions");
                            }
                        });
        drag.attachToRecyclerView(list);
        OrderedSheetRow.observeDragCancellation(
                list,
                () -> {
                    if (dragging) cancelled = true;
                });
        panel.install(this);
    }

    @Override
    public void show() {
        render();
        super.show();
        panel.expand(this);
        panel.revealSelection(entries.indexOf(model.get().selected()));
    }

    void render() {
        List<RowState> before = shown, next = snapshot();
        if (before.equals(next)) return;
        DiffUtil.DiffResult changes =
                DiffUtil.calculateDiff(
                        new DiffUtil.Callback() {
                            public int getOldListSize() {
                                return before.size();
                            }

                            public int getNewListSize() {
                                return next.size();
                            }

                            public boolean areItemsTheSame(int old, int current) {
                                return before.get(old).id().equals(next.get(current).id());
                            }

                            public boolean areContentsTheSame(int old, int current) {
                                return before.get(old).equals(next.get(current));
                            }
                        });
        entries = List.copyOf(model.get().entries());
        shown = next;
        changes.dispatchUpdatesTo(rows);
        if (selection.active()) selection.retain(entries.stream().map(e -> e.id).toList());
    }

    private final class Rows extends RecyclerView.Adapter<Holder> {
        Rows() {
            setHasStableIds(true);
        }

        public long getItemId(int position) {
            return entries.get(position).number;
        }

        public int getItemCount() {
            return entries.size();
        }

        public Holder onCreateViewHolder(ViewGroup parent, int type) {
            var row = new OrderedSheetRow(getContext());
            var holder = new Holder(row);
            row.bindDrag(
                    list,
                    holder,
                    drag,
                    R.id.repeater_request_drag,
                    R.string.repeater_reorder_request);
            return holder;
        }

        public void onBindViewHolder(Holder holder, int position) {
            var entry = entries.get(position);
            boolean current = !selection.active() && entry == model.get().selected();
            holder.itemView.setTag(entry.id);
            String host = "";
            try {
                host = HttpCodec.uri(entry.url).getHost();
            } catch (java.io.IOException ignored) {
            }
            ((OrderedSheetRow) holder.itemView).bind(entry.label(), host, current);
            holder.itemView.setContentDescription(
                    getContext().getString(R.string.repeater_tab_description, entry.label()));
            androidx.core.view.ViewCompat.setStateDescription(
                    holder.itemView,
                    current ? getContext().getString(R.string.repeater_current_request) : null);
            var row = (OrderedSheetRow) holder.itemView;
            selection.bind(
                    row,
                    entry.id,
                    v -> {
                        select.accept(entry.id);
                        dismiss();
                    },
                    row.radio);
            row.showActions(!selection.active());
            holder.more.setContentDescription(
                    getContext().getString(R.string.repeater_request_options, entry.label()));
            holder.more.setTooltipText(holder.more.getContentDescription());
            holder.more.setOnClickListener(v -> options.accept(entry.id, holder.more));
            androidx.core.view.ViewCompat.removeAccessibilityAction(
                    holder.itemView, R.id.repeater_move_before);
            androidx.core.view.ViewCompat.removeAccessibilityAction(
                    holder.itemView, R.id.repeater_move_after);
            if (!selection.active() && position > 0)
                androidx.core.view.ViewCompat.replaceAccessibilityAction(
                        holder.itemView,
                        new androidx.core.view.accessibility.AccessibilityNodeInfoCompat
                                .AccessibilityActionCompat(
                                R.id.repeater_move_before,
                                getContext().getString(R.string.repeater_move_up)),
                        null,
                        (v, args) -> {
                            move.accept(entry.id, position - 1);
                            render();
                            return true;
                        });
            if (!selection.active() && position < entries.size() - 1)
                androidx.core.view.ViewCompat.replaceAccessibilityAction(
                        holder.itemView,
                        new androidx.core.view.accessibility.AccessibilityNodeInfoCompat
                                .AccessibilityActionCompat(
                                R.id.repeater_move_after,
                                getContext().getString(R.string.repeater_move_down)),
                        null,
                        (v, args) -> {
                            move.accept(entry.id, position + 1);
                            render();
                            return true;
                        });
        }
    }

    private static final class Holder extends RecyclerView.ViewHolder {
        final MaterialButton more;

        Holder(OrderedSheetRow row) {
            super(row);
            more = row.more;
        }
    }
}
