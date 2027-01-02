package io.frankheat.gingersnap;

import android.os.SystemClock;
import androidx.test.core.app.ActivityScenario;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.*;

/** Probe the UI on the main thread, but wait only on the instrumentation thread. */
final class UiWait {
    static void workspace(ActivityScenario<MainActivity> scenario) throws InterruptedException {
        until(
                scenario,
                "visible project workspace",
                a ->
                        a.hasWindowFocus()
                                && a.findViewById(R.id.navigation) != null
                                && (a.findViewById(R.id.navigation).isShown()
                                        || a.findViewById(R.id.navigation_rail).isShown())
                                && a.getWindow().getDecorView().isLaidOut());
    }

    static <T> T read(ActivityScenario<MainActivity> scenario, Function<MainActivity, T> action) {
        var result = new AtomicReference<T>();
        scenario.onActivity(a -> result.set(action.apply(a)));
        return result.get();
    }

    static void until(
            ActivityScenario<MainActivity> scenario,
            String description,
            Predicate<MainActivity> ready)
            throws InterruptedException {
        until(description, () -> read(scenario, ready::test));
    }

    static void until(String description, BooleanSupplier ready) throws InterruptedException {
        long start = SystemClock.uptimeMillis();
        do {
            if (ready.getAsBoolean()) return;
            Thread.sleep(25);
        } while (SystemClock.uptimeMillis() - start < 10000);
        throw new AssertionError("Timed out waiting for " + description);
    }
}
