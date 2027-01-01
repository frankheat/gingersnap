package io.frankheat.gingersnap;

import android.content.Context;
import android.view.MotionEvent;
import androidx.appcompat.view.ContextThemeWrapper;
import com.google.android.material.chip.Chip;

/** Route touches in the vertical Material insets through the native chip hit test. */
@android.annotation.SuppressLint("ViewConstructor")
final class RemovableFilterChip extends Chip {
    RemovableFilterChip(Context context, boolean extension) {
        super(new ContextThemeWrapper(context, R.style.ThemeOverlay_Gingersnap_FilterChip));
        setEnsureMinTouchTargetSize(true);
        if (extension) {
            float extra = 4 * getResources().getDisplayMetrics().density;
            setCloseIconStartPadding(getCloseIconStartPadding() + extra);
            setCloseIconEndPadding(getCloseIconEndPadding() + extra);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        float y = event.getY();
        var bounds = getChipDrawable().getBounds();
        if (!isCloseIconVisible()
                || y < 0
                || y >= getHeight()
                || (y >= bounds.top && y < bounds.bottom)) return super.onTouchEvent(event);
        MotionEvent adjusted = MotionEvent.obtain(event);
        try {
            adjusted.setLocation(event.getX(), bounds.exactCenterY());
            return super.onTouchEvent(adjusted);
        } finally {
            adjusted.recycle();
        }
    }
}
