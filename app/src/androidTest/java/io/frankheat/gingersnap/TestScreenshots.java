package io.frankheat.gingersnap;

import android.graphics.Bitmap;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;

/** Optional review images. Pixel checks acquire their own frames regardless of this flag. */
final class TestScreenshots {
    private TestScreenshots() {}

    static boolean enabled() {
        return Boolean.parseBoolean(
                InstrumentationRegistry.getArguments().getString("screenshots"));
    }

    static void capture(String name, int settleMs) throws InterruptedException {
        if (!enabled()) return;
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        instrumentation.waitForIdleSync();
        if (settleMs > 0) Thread.sleep(settleMs);
        captureNow(name);
    }

    static void captureNow(String name) {
        if (!enabled()) return;
        Bitmap frame =
                InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
        if (frame == null) throw new AssertionError("Could not capture " + name);
        try {
            save(frame, name);
        } finally {
            frame.recycle();
        }
    }

    static void save(Bitmap frame, String name) {
        if (!enabled()) return;
        var context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        try (var out = new FileOutputStream(new File(context.getCacheDir(), name))) {
            if (!frame.compress(Bitmap.CompressFormat.PNG, 100, out))
                throw new AssertionError("Could not encode " + name);
        } catch (IOException e) {
            throw new AssertionError("Could not save " + name, e);
        }
    }
}
