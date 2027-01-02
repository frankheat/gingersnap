package io.frankheat.gingersnap;

import android.content.res.ColorStateList;
import android.view.*;
import android.widget.FrameLayout;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;

/** Tracks the head of the last History results seen at the top, without retaining traffic. */
final class HistoryJump extends RecyclerView.OnScrollListener {
    private final RecyclerView list;
    private final MaterialButton button;
    private final ScreenWidgets widgets;
    private long seenSequence, displayedSequence;
    private boolean away, selecting, descending, atTop = true, showing;
    private int count, displayed = -1;

    HistoryJump(FrameLayout parent, RecyclerView list, ScreenWidgets widgets, Runnable jump) {
        this.list = list;
        this.widgets = widgets;
        button = new MaterialButton(list.getContext());
        button.setId(R.id.history_top);
        button.setVisibility(View.GONE);
        button.setSingleLine(true);
        button.setAllCaps(false);
        button.setTextSize(14);
        button.setMinHeight(0);
        button.setMinimumHeight(0);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setInsetTop(0);
        button.setInsetBottom(0);
        button.setCornerRadius(widgets.dp(16));
        int ink = MaterialColors.getColor(list, com.google.android.material.R.attr.colorOnPrimary);
        button.setBackgroundTintList(
                ColorStateList.valueOf(
                        MaterialColors.getColor(list, androidx.appcompat.R.attr.colorPrimary)));
        button.setTextColor(ink);
        button.setIconTint(ColorStateList.valueOf(ink));
        button.setIconResource(R.drawable.ic_history_top);
        button.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
        button.setElevation(widgets.dp(5));
        button.setOnClickListener(v -> jump.run());
        var params = new FrameLayout.LayoutParams(-2, widgets.dp(52), Gravity.BOTTOM | Gravity.END);
        params.bottomMargin = widgets.dp(14);
        params.setMarginEnd(widgets.dp(12));
        parent.addView(button, params);
        list.addOnScrollListener(this);
    }

    void leave() {
        away = true;
    }

    void selecting(boolean active) {
        selecting = active;
        if (!active && atTop && !away) acknowledge();
        update();
    }

    void reset() {
        seenSequence = displayedSequence = 0;
        count = 0;
        atTop = true;
        descending = false;
        away = false;
        update();
    }

    void returnToTop() {
        // A tab change may happen before RecyclerView processes scrollToPosition.
        atTop = true;
        descending = false;
        acknowledge();
        update();
    }

    long seenSequence() {
        return seenSequence;
    }

    void restore(long seen, boolean top) {
        seenSequence = displayedSequence = seen;
        atTop = top;
        away = true;
    }

    private void acknowledge() {
        seenSequence = displayedSequence;
        count = 0;
    }

    void committed(HistoryFeed.Snapshot snapshot) {
        HistoryQuery query = snapshot.query();
        displayedSequence = snapshot.lastSequence();
        if (snapshot.items().isEmpty()) {
            reset();
            return;
        }
        boolean newestFirst =
                !query.ascending
                        && (query.sort == HistoryQuery.Sort.TIME
                                || query.sort == HistoryQuery.Sort.ID);
        if (seenSequence == 0) acknowledge();
        else if (newestFirst) {
            int previous = count;
            count = newer(snapshot);
            // Follow live traffic only if the user was already watching the top.
            if (count > 0
                    && atTop
                    && !away
                    && !selecting
                    && list.getScrollState() == RecyclerView.SCROLL_STATE_IDLE) {
                list.scrollToPosition(0);
                acknowledge();
            }
            if (count > 0) {
                atTop = false;
                // A short list can still fit entirely after inserts, with no scroll callback.
                if (previous == 0)
                    androidx.core.view.OneShotPreDrawListener.add(
                            list,
                            () -> {
                                if (!away && count > 0 && !list.canScrollVertically(-1)) {
                                    atTop = true;
                                    if (!selecting) acknowledge();
                                    update();
                                }
                            });
            }
        }
        away = false;
        update();
    }

    private int newer(HistoryFeed.Snapshot snapshot) {
        // Arrival order is independent of request start time. Updating a response keeps its ID.
        long arrivals = displayedSequence - seenSequence;
        if (arrivals <= 0) return 0;
        if (snapshot.query().unfiltered()) return (int) Math.min(100, arrivals);
        int n = 0;
        for (var row : snapshot.items()) {
            if (row.sequenceNumber() <= seenSequence) continue;
            n++;
            if (n == 100 || n == arrivals) break;
        }
        return n;
    }

    @Override
    public void onScrolled(@NonNull RecyclerView view, int dx, int dy) {
        if (away || list.getChildCount() == 0) return;
        atTop = !list.canScrollVertically(-1);
        if (atTop && !selecting) acknowledge();
        if (dy != 0) descending = dy > 0 && list.getScrollState() != RecyclerView.SCROLL_STATE_IDLE;
        update();
    }

    @Override
    public void onScrollStateChanged(@NonNull RecyclerView view, int state) {
        if (state == RecyclerView.SCROLL_STATE_IDLE) {
            descending = false;
            update();
        }
    }

    private void update() {
        boolean visible =
                !selecting
                        && !atTop
                        && (count > 0
                                || !descending
                                        && list.getHeight() > 0
                                        && list.computeVerticalScrollOffset()
                                                >= 2 * list.getHeight());
        if (visible && displayed != count) bind();
        if (visible == showing) return;
        showing = visible;
        animateVisibility(visible);
    }

    private void bind() {
        var resources = button.getResources();
        boolean extended = count > 0;
        String value =
                count >= 100
                        ? resources.getString(R.string.history_new_limit)
                        : Integer.toString(count);
        button.setText(extended ? resources.getString(R.string.history_new_count, value) : "");
        button.setContentDescription(
                extended
                        ? resources.getQuantityString(
                                R.plurals.history_new_description, count, value)
                        : resources.getString(R.string.history_top));
        if ((displayed > 0) != extended || displayed < 0) {
            button.setIconSize(widgets.dp(extended ? 20 : 23));
            button.setIconPadding(widgets.dp(extended ? 6 : 0));
            button.setPaddingRelative(
                    extended ? widgets.dp(15) : 0, 0, extended ? widgets.dp(18) : 0, 0);
            button.getLayoutParams().width =
                    extended ? ViewGroup.LayoutParams.WRAP_CONTENT : widgets.dp(52);
            button.requestLayout();
        }
        displayed = count;
    }

    private void animateVisibility(boolean visible) {
        button.animate().cancel();
        button.setClickable(visible);
        if (visible) {
            if (button.getVisibility() != View.VISIBLE) button.setAlpha(0);
            button.setVisibility(View.VISIBLE);
            button.animate().alpha(1).setDuration(150).start();
        } else if (selecting) button.setVisibility(View.GONE);
        else
            button.animate()
                    .alpha(0)
                    .setDuration(120)
                    .withEndAction(() -> button.setVisibility(View.GONE))
                    .start();
    }
}
