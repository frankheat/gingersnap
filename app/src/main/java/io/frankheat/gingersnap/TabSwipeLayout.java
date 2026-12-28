package io.frankheat.gingersnap;

import android.content.Context;
import android.view.*;
import android.widget.*;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.textfield.TextInputLayout;
import java.util.function.*;

/** Local tabs in a dialog. Never delegate an edge drag to the underlying tool. */
@android.annotation.SuppressLint("ViewConstructor") // Built by the two dialog controllers.
class TabSwipeLayout extends LinearLayout implements PageSwipe.Tabs<Integer> {
    private TabLayout tabs;
    private PageSwipe<Integer> swipe;
    private final int[] position = new int[2];

    TabSwipeLayout(Context context) {
        super(context);
        setOrientation(VERTICAL);
    }

    void installSwipe(
            TabLayout tabs,
            View body,
            Function<Integer, View> page,
            Consumer<Integer> prepare,
            BooleanSupplier enabled) {
        this.tabs = tabs;
        swipe =
                new PageSwipe<>(
                        body,
                        this,
                        page,
                        prepare,
                        () ->
                                isShown()
                                        && hasWindowFocus()
                                        && tabs.isShown()
                                        && enabled.getAsBoolean(),
                        (v, i, e) ->
                                allowed(this, (int) e.getRawX(), (int) e.getRawY())
                                        ? PageSwipe.Origin.PAGE
                                        : PageSwipe.Origin.LOCAL,
                        this::cancelPress);
    }

    private boolean allowed(View view, int x, int y) {
        view.getLocationOnScreen(position);
        int localX = x - position[0], localY = y - position[1];
        if (localX < 0 || localY < 0 || localX >= view.getWidth() || localY >= view.getHeight())
            return false;
        if (view == tabs) return true;
        if (view instanceof MaterialSwitch toggle) {
            // A switch and its label are one view. Keep the track plus the label gap local.
            return view.getLayoutDirection() == LAYOUT_DIRECTION_RTL
                    ? localX > toggle.getCompoundPaddingLeft()
                    : localX < toggle.getWidth() - toggle.getCompoundPaddingRight();
        }
        if (view instanceof EditText
                || view instanceof TextInputLayout
                || view instanceof ToolSearchBar
                || view instanceof BrowserFrameSelector
                || view instanceof ImageButton
                || view.getId() == R.id.intercept_filter_reset
                || view.getId() == R.id.intercept_filter_apply) return false;
        if (view instanceof ViewGroup group) {
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                View child = group.getChildAt(i);
                if (child.getVisibility() != VISIBLE) continue;
                child.getLocationOnScreen(position);
                if (x >= position[0]
                        && x < position[0] + child.getWidth()
                        && y >= position[1]
                        && y < position[1] + child.getHeight()) return allowed(child, x, y);
            }
        }
        return true;
    }

    private void cancelPress(MotionEvent e) {
        MotionEvent cancel = MotionEvent.obtain(e);
        try {
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(cancel);
        } finally {
            cancel.recycle();
        }
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (swipe != null && swipe.touch(event)) return true;
        // A label or empty margin may have no native touch target.
        return super.dispatchTouchEvent(event) || swipe != null && swipe.tracking();
    }

    void cancelSwipe() {
        if (swipe != null) swipe.cancel();
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelSwipe();
        super.onDetachedFromWindow();
    }

    @Override
    public Integer selected() {
        return tabs.getSelectedTabPosition();
    }

    @Override
    public Integer adjacent(int step) {
        int target = selected() + step;
        return target < 0 || target >= tabs.getTabCount() ? null : target;
    }

    @Override
    public void progress(Integer target, float fraction) {
        float offset = selected() + (target - selected()) * fraction;
        tabs.setScrollPosition((int) offset, offset - (int) offset, false, true);
    }

    @Override
    public void finishSwipe(Integer target) {
        tabs.selectTab(tabs.getTabAt(target), false);
        tabs.setScrollPosition(target, 0, true, true);
    }
}
