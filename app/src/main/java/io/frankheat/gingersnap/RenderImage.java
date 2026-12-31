package io.frankheat.gingersnap;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.ImageView;
import java.io.IOException;
import java.nio.ByteBuffer;

/** A bounded native image viewer. Pan only within the scaled image. */
@SuppressWarnings("ViewConstructor")
final class RenderImage extends androidx.appcompat.widget.AppCompatImageView {
    private final Matrix transform = new Matrix();
    private final ScaleGestureDetector pinch;
    private final GestureDetector drag;
    private float scale, minimum, x, y;

    static Drawable decode(Context context, byte[] bytes) throws IOException {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
        int sample = 1;
        if (bounds.outWidth < 1 || bounds.outHeight < 1) throw new IOException();
        while (Math.max(bounds.outWidth, bounds.outHeight) / sample > 4096
                || (long) (bounds.outWidth / sample) * (bounds.outHeight / sample) > 8_000_000)
            sample *= 2;
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            int factor = sample;
            return ImageDecoder.decodeDrawable(
                    ImageDecoder.createSource(ByteBuffer.wrap(bytes)),
                    (decoder, info, src) -> decoder.setTargetSampleSize(factor));
        }
        bounds.inJustDecodeBounds = false;
        bounds.inSampleSize = sample;
        Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
        if (bitmap == null) throw new IOException();
        return new BitmapDrawable(context.getResources(), bitmap);
    }

    RenderImage(Context context, Drawable image) {
        super(context);
        setScaleType(ImageView.ScaleType.MATRIX);
        setImageDrawable(image);
        setContentDescription("Response image");
        pinch =
                new ScaleGestureDetector(
                        context,
                        new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                            @Override
                            public boolean onScale(ScaleGestureDetector d) {
                                zoom(scale * d.getScaleFactor(), d.getFocusX(), d.getFocusY());
                                return true;
                            }
                        });
        drag =
                new GestureDetector(
                        context,
                        new GestureDetector.SimpleOnGestureListener() {
                            @Override
                            public boolean onDown(MotionEvent e) {
                                return true;
                            }

                            @Override
                            public boolean onDoubleTap(MotionEvent e) {
                                zoom(scale > minimum ? minimum : minimum * 2, e.getX(), e.getY());
                                return true;
                            }

                            @Override
                            public boolean onScroll(
                                    MotionEvent a, MotionEvent b, float dx, float dy) {
                                if (!pinch.isInProgress()) {
                                    x -= dx;
                                    y -= dy;
                                    place();
                                }
                                return true;
                            }
                        });
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (getDrawable() instanceof Animatable animation) animation.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (getDrawable() instanceof Animatable animation) animation.stop();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        if (w <= 0 || h <= 0) return;
        minimum =
                Math.min(
                        1f,
                        Math.min(
                                (float) w / getDrawable().getIntrinsicWidth(),
                                (float) h / getDrawable().getIntrinsicHeight()));
        scale = minimum;
        place();
    }

    private void zoom(float value, float cx, float cy) {
        if (scale <= 0) return;
        float next = Math.max(minimum, Math.min(8f, value));
        x = cx + (x - cx) * next / scale;
        y = cy + (y - cy) * next / scale;
        scale = next;
        place();
    }

    private void place() {
        float dx = getWidth() - scale * getDrawable().getIntrinsicWidth();
        float dy = getHeight() - scale * getDrawable().getIntrinsicHeight();
        x = dx >= 0 ? dx / 2 : Math.max(dx, Math.min(0, x));
        y = dy >= 0 ? dy / 2 : Math.max(dy, Math.min(0, y));
        transform.setScale(scale, scale);
        transform.postTranslate(x, y);
        setImageMatrix(transform);
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        pinch.onTouchEvent(event);
        drag.onTouchEvent(event);
        return true;
    }
}
