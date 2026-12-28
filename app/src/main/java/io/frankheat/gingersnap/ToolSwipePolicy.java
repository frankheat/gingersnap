package io.frankheat.gingersnap;

import android.graphics.Rect;
import android.view.*;
import android.view.accessibility.AccessibilityManager;
import android.webkit.WebView;
import android.widget.*;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.textfield.TextInputLayout;
import static io.frankheat.gingersnap.ToolLayout.Tool;

/** Decide who owns the gesture at touch-down, before an editor takes focus or a list moves. */
final class ToolSwipePolicy {
    enum Origin {
        LOCAL,
        PAGE,
        CARD,
        BOTTOM
    }

    private final Rect bounds = new Rect();
    private int x, y;
    private boolean keyboard;

    Origin start(View page, Tool tool, View navigation, MotionEvent e) {
        if (!e.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)
                || page.getContext()
                        .getSystemService(AccessibilityManager.class)
                        .isTouchExplorationEnabled()) return Origin.LOCAL;
        x = (int) e.getX();
        y = (int) e.getY();
        var insets = ViewCompat.getRootWindowInsets(page);
        keyboard = insets != null && insets.isVisible(WindowInsetsCompat.Type.ime());
        if (insets != null) {
            var edges = insets.getInsets(WindowInsetsCompat.Type.systemGestures());
            View root = page.getRootView();
            if (x < edges.left
                    || x >= root.getWidth() - edges.right
                    || y < edges.top
                    || y >= root.getHeight() - edges.bottom) return Origin.LOCAL;
        }
        if (navigation != null && hit(navigation.findViewById(R.id.nav_tools)))
            return Origin.BOTTOM;
        if (!hit(page)) return Origin.LOCAL;
        // Menus can be inside an otherwise reserved floating dock.
        int menu =
                switch (tool) {
                    case INTERCEPT -> R.id.intercept_editor_options;
                    case REPEATER -> R.id.repeater_tab_options;
                    case INTRUDER -> R.id.intruder_editor_options;
                    default -> View.NO_ID;
                };
        if (menu != View.NO_ID && hit(page.findViewById(menu))) return Origin.PAGE;
        if (tool == Tool.REPEATER && !hit(page.findViewById(R.id.editor_context_bar)))
            return Origin.LOCAL;
        return at(page);
    }

    private boolean hit(View v) {
        return v != null && v.isShown() && v.getGlobalVisibleRect(bounds) && bounds.contains(x, y);
    }

    private Origin at(View v) {
        int id = v.getId();
        if (id == R.id.intercept_switch
                || id == R.id.forward
                || id == R.id.drop
                || id == R.id.intruder_run
                || id == R.id.intruder_add_position
                || id == R.id.intercept_floating_actions
                || id == R.id.intruder_floating_actions
                || id == R.id.message_find_bar
                || id == R.id.notes_find_bar
                || v instanceof WebView
                || v instanceof TabLayout
                || v instanceof SeekBar
                || v instanceof TextInputLayout
                || v instanceof ToolSearchBar
                || v instanceof ChunkedMessageEditor
                || v instanceof HttpMessageView
                || v instanceof HorizontalScrollView) return Origin.LOCAL;
        if (v instanceof HistorySwipeCard) return Origin.CARD;
        if (v instanceof EditText edit) {
            if (id != R.id.notes_editor && id != R.id.intercept_raw && id != R.id.intruder_raw)
                return Origin.LOCAL;
            if (keyboard || edit.hasFocus() || edit.hasSelection() || edit.getLayout() == null)
                return Origin.LOCAL;
            int[] location = new int[2];
            edit.getLocationInWindow(location);
            if (edit instanceof NumberedMessageEditText && x - location[0] < edit.getPaddingLeft())
                return Origin.PAGE;
            int lineY = y - location[1] - edit.getTotalPaddingTop() + edit.getScrollY();
            return lineY >= edit.getLayout().getHeight() ? Origin.PAGE : Origin.LOCAL;
        }
        // Single-line buttons and ellipsized labels can report scroll range without a scroll
        // gesture.
        if (v instanceof TextView label
                && label.getMovementMethod() == null
                && !label.hasSelection()) return Origin.PAGE;
        if (v.canScrollHorizontally(1)
                || v.canScrollHorizontally(-1)
                || v instanceof TextView text && text.hasSelection()) return Origin.LOCAL;
        if (v instanceof ViewGroup group)
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                View child = group.getChildAt(i);
                if (hit(child)) return at(child);
            }
        return Origin.PAGE;
    }
}
