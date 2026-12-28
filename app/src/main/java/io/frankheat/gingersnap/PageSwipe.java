package io.frankheat.gingersnap;

import android.animation.*;
import android.view.*;
import android.view.animation.PathInterpolator;
import java.util.function.*;

/** Moves the existing pages together. Only a completed gesture changes the selected tab. */
final class PageSwipe<T> {
    enum Origin {
        LOCAL,
        PAGE,
        CARD,
        BOTTOM
    }

    interface Tabs<T> {
        T selected();

        T adjacent(int step);

        void progress(T target, float fraction);

        void finishSwipe(T target);

        default void swipeCancelled() {}
    }

    interface Policy<T> {
        Origin start(View page, T selected, MotionEvent event);
    }

    private final View body;
    private final Tabs<T> tabs;
    private final Function<T, View> page;
    private final Consumer<T> prepare;
    private final BooleanSupplier enabled;
    private final Consumer<MotionEvent> cancelTouch;
    private final Policy<T> policy;
    private final float density;
    private final int slop;
    private Origin origin = Origin.LOCAL;
    private T start, target;
    private View current, next;
    private int width, sign, accessibility;
    private float downX, downY, distance, progress;
    private boolean dragging, swallow;
    private VelocityTracker tracker;
    private ValueAnimator settle;

    PageSwipe(
            View body,
            Tabs<T> tabs,
            Function<T, View> page,
            Consumer<T> prepare,
            BooleanSupplier enabled,
            Policy<T> policy,
            Consumer<MotionEvent> cancelTouch) {
        this.policy = policy;
        this.body = body;
        this.tabs = tabs;
        this.page = page;
        this.prepare = prepare;
        this.enabled = enabled;
        this.cancelTouch = cancelTouch;
        density = body.getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(body.getContext()).getScaledTouchSlop();
        body.addOnLayoutChangeListener(
                (v, l, t, r, b, ol, ot, or, ob) -> {
                    if (current != null && (r - l != width || b - t != ob - ot)) cancel();
                });
    }

    private static boolean allowed(View body, MotionEvent e) {
        if (!e.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)
                || body.getContext()
                        .getSystemService(android.view.accessibility.AccessibilityManager.class)
                        .isTouchExplorationEnabled()) return false;
        var insets = androidx.core.view.ViewCompat.getRootWindowInsets(body);
        if (insets == null) return true;
        var edges = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemGestures());
        View root = body.getRootView();
        int[] location = new int[2];
        root.getLocationOnScreen(location);
        float x = e.getRawX() - location[0], y = e.getRawY() - location[1];
        return x >= edges.left
                && x < root.getWidth() - edges.right
                && y >= edges.top
                && y < root.getHeight() - edges.bottom;
    }

    boolean tracking() {
        return origin != Origin.LOCAL;
    }

    boolean touch(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            if (settle != null) settle.end();
            cancel();
            swallow = false;
            if (body.getWidth() == 0 || !enabled.getAsBoolean() || !allowed(body, e)) return false;
            start = tabs.selected();
            origin = policy.start(page.apply(start), start, e);
            if (origin == Origin.LOCAL) return false;
            downX = e.getX();
            downY = e.getY();
            width = body.getWidth();
            tracker = VelocityTracker.obtain();
            tracker.addMovement(e);
            return false;
        }
        if (origin == Origin.LOCAL) return swallow;
        if (e.getPointerCount() != 1
                || action == MotionEvent.ACTION_CANCEL
                || !start.equals(tabs.selected())
                || !enabled.getAsBoolean()) {
            cancel();
            return swallow;
        }
        tracker.addMovement(e);
        float dx = e.getX() - downX, dy = e.getY() - downY;
        if (!dragging) {
            if (action != MotionEvent.ACTION_MOVE
                    || e.getEventTime() - e.getDownTime()
                            >= ViewConfiguration.getLongPressTimeout()) {
                cancel();
                return false;
            }
            if (Math.max(Math.abs(dx), Math.abs(dy)) <= slop) return false;
            if (Math.abs(dx) <= 1.6f * Math.abs(dy) || origin == Origin.CARD && dx > 0) {
                cancel();
                return false;
            }
            // Cancel presses before moving either page, including a press on Tools itself.
            cancelTouch.accept(e);
            dragging = swallow = true;
            current = page.apply(start);
            sign = dx < 0 ? -1 : 1;
            int step = body.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL ? sign : -sign;
            target = tabs.adjacent(step);
            distance = origin == Origin.BOTTOM ? Math.min(width, 235 * density) : width;
            if (target != null) {
                next = page.apply(target);
                accessibility = next.getImportantForAccessibility();
                next.setImportantForAccessibility(
                        View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
                next.setVisibility(View.VISIBLE);
                prepare.accept(target);
            }
        }
        float travel = Math.max(0, dx * sign);
        draw(Math.min(1, travel / distance));
        if (action == MotionEvent.ACTION_UP) {
            tracker.computeCurrentVelocity(1000);
            float speed = sign * tracker.getXVelocity() / density;
            boolean commit =
                    target != null
                            && speed > -550
                            && (progress >= .28f || travel >= 32 * density && speed >= 800);
            release();
            animate(commit, speed);
        }
        return true;
    }

    private void draw(float value) {
        progress = value;
        if (next == null) {
            current.setTranslationX(sign * 16 * density * (1 - (float) Math.exp(-5 * value)));
            return;
        }
        float offset = sign * width * value;
        current.setTranslationX(offset);
        next.setTranslationX(offset - sign * width);
        tabs.progress(target, value);
    }

    private void animate(boolean commit, float speed) {
        float end = commit ? 1 : 0;
        if (!ValueAnimator.areAnimatorsEnabled() || Math.abs(end - progress) < .005f) {
            finish(commit);
            return;
        }
        settle = ValueAnimator.ofFloat(progress, end);
        settle.setInterpolator(new PathInterpolator(.18f, .55f, .32f, 1));
        settle.setDuration(
                (long)
                        Math.max(
                                90,
                                Math.min(
                                        235,
                                        110
                                                + 135 * Math.abs(end - progress)
                                                - Math.abs(speed) * .035f)));
        settle.addUpdateListener(a -> draw((float) a.getAnimatedValue()));
        settle.addListener(
                new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        if (settle == animation) {
                            settle = null;
                            finish(commit);
                        }
                    }
                });
        settle.start();
    }

    private void release() {
        if (tracker != null) tracker.recycle();
        tracker = null;
        origin = Origin.LOCAL;
        dragging = false;
    }

    private void finish(boolean commit) {
        if (current == null) return;
        boolean change = commit && start.equals(tabs.selected()) && enabled.getAsBoolean();
        current.setTranslationX(0);
        if (next != null) {
            next.setTranslationX(0);
            next.setImportantForAccessibility(accessibility);
            if (!change && !target.equals(tabs.selected())) next.setVisibility(View.GONE);
        }
        current = next = null;
        if (change) {
            tabs.finishSwipe(target);
            body.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        } else {
            tabs.progress(tabs.selected(), 0);
            tabs.swipeCancelled();
        }
    }

    void cancel() {
        if (settle != null) {
            var running = settle;
            settle = null;
            running.cancel();
        }
        release();
        finish(false);
    }
}
