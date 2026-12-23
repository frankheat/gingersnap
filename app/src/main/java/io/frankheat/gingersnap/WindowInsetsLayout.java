package io.frankheat.gingersnap;

import android.view.View;
import android.view.Window;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import java.util.function.Consumer;

/** The window root owns safe-area/IME padding; Material children must not apply it again. */
final class WindowInsetsLayout {
    static void install(Window window, View root) {
        install(window, root, null);
    }

    static void install(Window window, View root, Consumer<Boolean> onCompact) {
        WindowCompat.setDecorFitsSystemWindows(window, false);
        if (onCompact != null) {
            root.addOnLayoutChangeListener(
                    (v, l, t, r, b, ol, ot, or, ob) -> {
                        if (b - t != ob - ot) {
                            var insets = ViewCompat.getRootWindowInsets(v);
                            if (insets != null) onCompact.accept(compactKeyboard(v, insets));
                        }
                    });
        }
        ViewCompat.setOnApplyWindowInsetsListener(
                root,
                (view, insets) -> {
                    var bars =
                            insets.getInsets(
                                    WindowInsetsCompat.Type.systemBars()
                                            | WindowInsetsCompat.Type.displayCutout());
                    int keyboard = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom;
                    view.setPadding(
                            bars.left, bars.top, bars.right, Math.max(bars.bottom, keyboard));
                    // Collapse before layout so the focused editor never measures at zero height.
                    if (onCompact != null) onCompact.accept(compactKeyboard(view, insets));
                    return WindowInsetsCompat.CONSUMED;
                });
    }

    private static boolean compactKeyboard(View root, WindowInsetsCompat insets) {
        return insets.isVisible(WindowInsetsCompat.Type.ime())
                && root.getHeight() - root.getPaddingTop() - root.getPaddingBottom()
                        < 300 * root.getResources().getDisplayMetrics().density;
    }

    private WindowInsetsLayout() {}
}
