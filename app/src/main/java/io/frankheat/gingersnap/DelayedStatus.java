package io.frankheat.gingersnap;

import android.os.Handler;
import android.os.Looper;

/** A single wait per operation, even when the screen renders repeatedly. Main thread only. */
final class DelayedStatus {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final long DELAY_MS = 500;
    private Runnable pending;

    void start(Runnable show) {
        if (pending != null) return;
        pending = show;
        MAIN.postDelayed(show, DELAY_MS);
    }

    void cancel() {
        if (pending == null) return;
        MAIN.removeCallbacks(pending);
        pending = null;
    }
}
