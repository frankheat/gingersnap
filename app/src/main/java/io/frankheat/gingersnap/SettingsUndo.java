package io.frankheat.gingersnap;

import android.view.View;
import com.google.android.material.snackbar.Snackbar;

/** A reset can only be undone while its settings page is still current. */
final class SettingsUndo {
    private Snackbar bar;

    void dismiss() {
        if (bar != null) bar.dismiss();
        bar = null;
    }

    void show(View page, Runnable restore) {
        dismiss();
        if (!page.isShown()) return;
        bar = Snackbar.make(page, R.string.settings_restored, Snackbar.LENGTH_LONG);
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
