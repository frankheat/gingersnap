package io.frankheat.gingersnap;

import android.os.SystemClock;
import androidx.test.core.app.ActivityScenario;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;

/** Probe the UI on the main thread, but wait only on the instrumentation thread. */
final class UiWait {
    static void until(
            ActivityScenario<MainActivity> scenario,
            String description,
            Predicate<MainActivity> ready)
            throws InterruptedException {
        long start = SystemClock.uptimeMillis();
        var result = new AtomicBoolean();
        do {
            scenario.onActivity(activity -> result.set(ready.test(activity)));
            if (result.get()) return;
            Thread.sleep(25);
        } while (SystemClock.uptimeMillis() - start < 10000);
        throw new AssertionError("Timed out waiting for " + description);
    }
}
