package io.frankheat.gingersnap;

import android.graphics.Rect;
import android.os.SystemClock;
import android.view.*;
import androidx.test.platform.app.InstrumentationRegistry;
import static org.junit.Assert.*;

final class DialogSwipe {
    static void drag(View view, float start, float end, boolean cancel) throws Exception {
        var inst = InstrumentationRegistry.getInstrumentation();
        Rect r = new Rect();
        inst.runOnMainSync(
                () -> {
                    view.requestRectangleOnScreen(
                            new Rect(0, 0, view.getWidth(), view.getHeight()), true);
                    assertTrue(
                            "Swipe target " + view.getTag() + " " + view.getClass().getSimpleName(),
                            view.getGlobalVisibleRect(r));
                });
        long down = SystemClock.uptimeMillis();
        for (int i = 0; i <= 11; i++) {
            int action =
                    i == 0
                            ? MotionEvent.ACTION_DOWN
                            : i <= 10
                                    ? MotionEvent.ACTION_MOVE
                                    : cancel ? MotionEvent.ACTION_CANCEL : MotionEvent.ACTION_UP;
            float x = r.left + r.width() * (start + (end - start) * Math.min(i, 10) / 10);
            var e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, r.centerY(), 0);
            e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            try {
                assertTrue(inst.getUiAutomation().injectInputEvent(e, true));
            } finally {
                e.recycle();
            }
            Thread.sleep(16);
        }
        Thread.sleep(380);
        inst.waitForIdleSync();
    }
}
