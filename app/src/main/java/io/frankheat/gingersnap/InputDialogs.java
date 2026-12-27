package io.frankheat.gingersnap;

import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.InsetDrawable;
import android.os.Build;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ScrollView;
import androidx.appcompat.app.AlertDialog;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

/** Shared Material input dialogs. Only the form scrolls, leaving the actions reachable. */
final class InputDialogs {
    private InputDialogs() {}

    static ScrollView scroll(View form) {
        ScrollView scroll = new ScrollView(form.getContext());
        scroll.addView(form);
        return scroll;
    }

    static void dismiss(AlertDialog dialog, EditText input) {
        new WindowInsetsControllerCompat(dialog.getWindow(), input)
                .hide(WindowInsetsCompat.Type.ime());
        input.clearFocus();
        dialog.dismiss();
    }

    static void show(AlertDialog dialog) {
        show(dialog, null);
    }

    static void show(AlertDialog dialog, EditText input) {
        if (input != null) input.requestFocus();
        Window window = dialog.getWindow();
        window.setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN
                        | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        dialog.show();
        if (Build.VERSION.SDK_INT >= 30) layoutPanel(dialog, window);
        if (input == null) return;
        input.requestFocus();
        input.selectAll();
        input.post(
                () -> {
                    if (dialog.isShowing() && input.hasFocus()) {
                        new WindowInsetsControllerCompat(window, input)
                                .show(WindowInsetsCompat.Type.ime());
                    }
                });
    }

    @androidx.annotation.RequiresApi(30)
    private static void layoutPanel(AlertDialog dialog, Window window) {
        // Keep the window stable during predictive Back. Move the original Material
        // background onto the panel, replacing its fixed insets with the animated margins.
        FrameLayout host = dialog.findViewById(android.R.id.content);
        View panel = host.getChildAt(0);
        var background = window.getDecorView().getBackground();
        if (background instanceof InsetDrawable inset) background = inset.getDrawable();
        window.setDecorFitsSystemWindows(false);
        var params = window.getAttributes();
        params.setFitInsetsTypes(0);
        params.softInputMode =
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
                        | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN;
        window.setAttributes(params);
        window.setBackgroundDrawable(new ColorDrawable(0));
        window.setLayout(-1, -1);
        panel.setBackground(background);
        panel.setClickable(true);
        panel.setLayoutParams(new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        host.setOnClickListener(
                v -> {
                    // Let Dialog honor setCancelable(false) while a save is in progress.
                    long now = SystemClock.uptimeMillis();
                    MotionEvent outside =
                            MotionEvent.obtain(now, now, MotionEvent.ACTION_OUTSIDE, -1, -1, 0);
                    try {
                        dialog.onTouchEvent(outside);
                    } finally {
                        outside.recycle();
                    }
                });
        WindowInsetsLayout.followKeyboard(
                host,
                insets -> {
                    var safe = insets.getInsets(WindowInsetsLayout.SAFE_AREA);
                    var metrics = host.getResources().getDisplayMetrics();
                    int side =
                            Math.max(
                                    Math.round(24 * metrics.density),
                                    (metrics.widthPixels
                                                    - safe.left
                                                    - safe.right
                                                    - Math.round(480 * metrics.density))
                                            / 2);
                    int vertical = Math.round(12 * metrics.density);
                    host.setPadding(
                            safe.left + side,
                            safe.top + vertical,
                            safe.right + side,
                            safe.bottom + vertical);
                });
    }
}
