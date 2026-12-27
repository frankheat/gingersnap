package io.frankheat.gingersnap;

import android.view.View;
import com.google.android.material.snackbar.Snackbar;

/** Keep undo actions local to the visible page or dialog. */
final class SettingsUndo {
    private Snackbar bar;

    void dismiss() {
        if (bar != null) bar.dismiss();
        bar = null;
    }

    void show(View page, Runnable restore) {
        show(page, page.getContext().getString(R.string.settings_restored), restore);
    }

    void show(View page, CharSequence message, Runnable restore) {
        dismiss();
        if (!page.isShown()) return;
        bar = Snackbar.make(page, message, Snackbar.LENGTH_LONG);
        var current = bar;
        View nav = page.getRootView().findViewById(R.id.navigation);
        if (nav != null && nav.isShown()) bar.setAnchorView(nav);
        bar.setAction(
                R.string.ui_undo,
                v -> {
                    if (current == bar && page.isShown()) restore.run();
                });
        bar.show();
    }
}
