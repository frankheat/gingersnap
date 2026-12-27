package io.frankheat.gingersnap;

import android.os.Build;
import android.view.View;
import android.view.Window;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsAnimationCompat;
import androidx.core.view.WindowInsetsCompat;
import java.util.List;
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
        followKeyboard(
                root,
                insets -> {
                    var safe = insets.getInsets(SAFE_AREA);
                    root.setPadding(safe.left, safe.top, safe.right, safe.bottom);
                    // Collapse before layout so the focused editor never measures at zero height.
                    if (onCompact != null) onCompact.accept(compactKeyboard(root, insets));
                });
    }

    static final int SAFE_AREA =
            WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout()
                    | WindowInsetsCompat.Type.ime();

    static void followKeyboard(View root, Consumer<WindowInsetsCompat> apply) {
        // Android dispatches the target insets before the animation starts. Applying them
        // immediately makes the controls jump to their final position ahead of the IME.
        class Keyboard extends WindowInsetsAnimationCompat.Callback {
            WindowInsetsAnimationCompat active;

            Keyboard() {
                super(DISPATCH_MODE_STOP);
            }

            @Override
            public void onPrepare(WindowInsetsAnimationCompat animation) {
                if ((animation.getTypeMask() & WindowInsetsCompat.Type.ime()) != 0)
                    active = animation;
            }

            @Override
            public WindowInsetsCompat onProgress(
                    WindowInsetsCompat insets, List<WindowInsetsAnimationCompat> running) {
                if (active != null) apply.accept(insets);
                return insets;
            }

            @Override
            public void onEnd(WindowInsetsAnimationCompat animation) {
                if (active != animation) return;
                active = null;
                // Also handle a cancelled gesture or a keyboard with animations disabled.
                var settled = ViewCompat.getRootWindowInsets(root);
                if (settled != null) apply.accept(settled);
            }
        }
        Keyboard keyboard = new Keyboard();
        if (Build.VERSION.SDK_INT >= 30)
            ViewCompat.setWindowInsetsAnimationCallback(root, keyboard);
        ViewCompat.setOnApplyWindowInsetsListener(
                root,
                (view, insets) -> {
                    if (keyboard.active == null) apply.accept(insets);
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
