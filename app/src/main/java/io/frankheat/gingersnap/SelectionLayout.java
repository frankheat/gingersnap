package io.frankheat.gingersnap;

import android.graphics.drawable.GradientDrawable;
import android.view.View;
import androidx.core.view.OneShotPreDrawListener;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.color.MaterialColors;

/** Shared presentation for contextual actions. Keep the same list and search field mounted. */
final class SelectionLayout {
    private SelectionLayout() {}

    static void swap(View normal, View actions, boolean active) {
        if ((actions.getVisibility() == View.VISIBLE) == active) return;
        normal.setVisibility(active ? View.GONE : View.VISIBLE);
        actions.setVisibility(active ? View.VISIBLE : View.GONE);
        if (active) background(actions, true);
        fadeIn(active ? actions : normal);
    }

    static void background(View view, boolean active) {
        if (!active) {
            view.setBackgroundColor(android.graphics.Color.TRANSPARENT);
            return;
        }
        int base = MaterialColors.getColor(view, com.google.android.material.R.attr.colorSurface);
        int color =
                MaterialColors.layer(
                        base,
                        MaterialColors.getColor(view, androidx.appcompat.R.attr.colorPrimary),
                        view instanceof ToolSelectionBar ? .15f : .09f);
        if (view instanceof ToolSelectionBar) {
            var shape = new GradientDrawable();
            shape.setColor(color);
            shape.setCornerRadius(24 * view.getResources().getDisplayMetrics().density);
            view.setBackground(shape);
        } else view.setBackgroundColor(color);
    }

    static void fadeIn(View view) {
        if (!view.isAttachedToWindow() || !android.animation.ValueAnimator.areAnimatorsEnabled())
            return;
        view.animate().cancel();
        view.setAlpha(.45f);
        view.animate().alpha(1).setDuration(140).start();
    }

    /** Restore the original anchor if extra space caused the last page to reflow. */
    static final class Extras {
        private final RecyclerView list;
        private final View[] views;
        private int anchor = RecyclerView.NO_POSITION, offset;
        private boolean hidden;

        Extras(RecyclerView list, View... views) {
            this.list = list;
            this.views = views;
            list.addOnScrollListener(
                    new RecyclerView.OnScrollListener() {
                        @Override
                        public void onScrollStateChanged(RecyclerView view, int state) {
                            if (state != RecyclerView.SCROLL_STATE_IDLE)
                                anchor = RecyclerView.NO_POSITION;
                        }
                    });
        }

        void hide(boolean active) {
            if (hidden == active) return;
            hidden = active;
            if (list.getLayoutManager() instanceof LinearLayoutManager manager) {
                if (active) {
                    anchor = manager.findFirstVisibleItemPosition();
                    View first = manager.findViewByPosition(anchor);
                    if (first != null)
                        offset =
                                manager.getDecoratedTop(first)
                                        - ((RecyclerView.LayoutParams) first.getLayoutParams())
                                                .topMargin
                                        - list.getPaddingTop();
                    else anchor = RecyclerView.NO_POSITION;
                } else if (anchor != RecyclerView.NO_POSITION && anchor < manager.getItemCount()) {
                    manager.scrollToPositionWithOffset(anchor, offset);
                    anchor = RecyclerView.NO_POSITION;
                }
            }
            View content =
                    list.getParent() instanceof android.widget.FrameLayout frame ? frame : list;
            content.animate().cancel();
            content.setClipBounds(null);
            // Track a row, not just the list edge. Near the end of the list Android
            // fills the newly available space above the last row.
            View first = list.getChildAt(0);
            int position =
                    first == null ? RecyclerView.NO_POSITION : list.getChildAdapterPosition(first);
            int before = first == null ? 0 : first.getTop();
            float start = content.getY();
            content.setTranslationY(0);
            for (View view : views) {
                view.setVisibility(active ? View.GONE : View.VISIBLE);
                if (!active) fadeIn(view);
            }
            if (!list.isLaidOut() || !android.animation.ValueAnimator.areAnimatorsEnabled()) return;
            OneShotPreDrawListener.add(
                    content,
                    () -> {
                        if (hidden != active) return;
                        float delta = start - content.getTop();
                        if (position != RecyclerView.NO_POSITION) {
                            var holder = list.findViewHolderForAdapterPosition(position);
                            if (holder != null) delta += before - holder.itemView.getTop();
                        }
                        if (delta == 0 || Math.abs(delta) > content.getHeight()) return;
                        content.setTranslationY(delta);
                        clip(content);
                        content.animate()
                                .translationY(0)
                                .setDuration(160)
                                .setUpdateListener(animation -> clip(content))
                                .withEndAction(() -> content.setClipBounds(null))
                                .start();
                    });
        }

        // The returning search field must never be covered by the first row.
        private static void clip(View content) {
            int top = Math.max(0, Math.round(-content.getTranslationY()));
            content.setClipBounds(
                    top == 0
                            ? null
                            : new android.graphics.Rect(
                                    0, top, content.getWidth(), content.getHeight()));
        }
    }
}
