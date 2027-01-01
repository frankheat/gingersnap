package io.frankheat.gingersnap;

import android.view.View;
import com.google.android.material.snackbar.Snackbar;

/** Keep undo actions local to the visible page or dialog. */
final class SettingsUndo {
    private Snackbar bar;
    private Runnable onFinish;

    void dismiss() {
        var previous = bar;
        finish();
        if (previous != null) previous.dismiss();
    }

    private void finish() {
        bar = null;
        var finish = onFinish;
        onFinish = null;
        if (finish != null) finish.run();
    }

    void show(View page, Runnable restore) {
        show(page, page.getContext().getString(R.string.settings_restored), restore);
    }

    void show(View page, CharSequence message, Runnable restore) {
        show(page, message, restore, null);
    }

    void show(View page, CharSequence message, Runnable restore, Runnable finish) {
        show(page, null, message, restore, finish);
    }

    void showAbove(View page, View anchor, CharSequence message, Runnable restore) {
        show(page, anchor, message, restore, null);
    }

    private void show(
            View page, View anchor, CharSequence message, Runnable restore, Runnable finish) {
        dismiss();
        if (!page.isShown()) {
            if (finish != null) finish.run();
            return;
        }
        onFinish = finish;
        bar = Snackbar.make(page, message, Snackbar.LENGTH_LONG);
        var current = bar;
        if (anchor == null) anchor = page.getRootView().findViewById(R.id.navigation);
        if (anchor != null && anchor.isShown()) bar.setAnchorView(anchor);
        bar.setAction(
                R.string.ui_undo,
                v -> {
                    if (current == bar && page.isShown()) restore.run();
                });
        bar.addCallback(
                new Snackbar.Callback() {
                    @Override
                    public void onDismissed(Snackbar dismissed, int event) {
                        if (bar == dismissed) finish();
                    }
                });
        bar.show();
    }
}
