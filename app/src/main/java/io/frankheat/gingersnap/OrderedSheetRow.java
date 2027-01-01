package io.frankheat.gingersnap;

import android.content.Context;
import android.view.MotionEvent;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.button.MaterialButton;

/** A selectable row with item actions and a drag handle. */
final class OrderedSheetRow extends SheetChoiceRow {
    final MaterialButton more, handle;

    OrderedSheetRow(Context context) {
        this(context, true);
    }

    OrderedSheetRow(Context context, boolean withMenu) {
        super(context);
        int gap = Math.round(8 * getResources().getDisplayMetrics().density);
        ((RecyclerView.LayoutParams) getLayoutParams()).bottomMargin = gap;
        setPadding(getPaddingLeft(), gap, getPaddingRight(), gap);
        more = withMenu ? addIcon(R.drawable.ic_more) : null;
        handle = addIcon(R.drawable.ic_drag_handle);
        // Keep taps off the row. Assistive technologies reorder via actions on the row.
        handle.setClickable(true);
        handle.setFocusable(false);
        handle.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    // Keep the leading radio space for alignment, but release the trailing action slots.
    void showActions(boolean show) {
        handle.setVisibility(show ? VISIBLE : GONE);
        if (more != null) more.setVisibility(show ? VISIBLE : GONE);
    }

    void bindDrag(
            RecyclerView list,
            RecyclerView.ViewHolder holder,
            ItemTouchHelper drag,
            int id,
            int description) {
        bindDrag(list, holder, drag, () -> true, id, getContext().getString(description));
    }

    // Only observe release outside the list. RecyclerView and ItemTouchHelper own the gesture.
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    static void observeDragCancellation(RecyclerView list, Runnable cancel) {
        list.setOnTouchListener(
                (v, event) -> {
                    if (event.getActionMasked() == MotionEvent.ACTION_CANCEL
                            || event.getActionMasked() == MotionEvent.ACTION_UP
                                    && (event.getX() < 0
                                            || event.getX() > v.getWidth()
                                            || event.getY() < 0
                                            || event.getY() > v.getHeight())) cancel.run();
                    return false;
                });
    }

    // Drag handles have no click action. Each row exposes accessible move actions instead.
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    void bindDrag(
            RecyclerView list,
            RecyclerView.ViewHolder holder,
            ItemTouchHelper drag,
            java.util.function.BooleanSupplier enabled,
            int id,
            String label) {
        handle.setId(id);
        handle.setContentDescription(label);
        handle.setTooltipText(handle.getContentDescription());
        handle.setOnTouchListener(
                (v, event) -> {
                    if (event.getActionMasked() == MotionEvent.ACTION_DOWN
                            && enabled.getAsBoolean()) {
                        list.getParent().requestDisallowInterceptTouchEvent(true);
                        drag.startDrag(holder);
                    }
                    return false;
                });
    }
}
