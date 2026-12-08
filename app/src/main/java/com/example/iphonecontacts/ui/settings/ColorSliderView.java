package com.example.iphonecontacts.ui.settings;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Horizontal slider for either Alpha (with checkerboard background) or Brightness/Value
 * matching Reference Image 5.
 */
public class ColorSliderView extends View {

    public enum Mode {
        ALPHA,
        VALUE
    }

    public interface OnProgressChangedListener {
        void onProgressChanged(float progress);
    }

    private final Paint checkerLightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint checkerDarkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gradientPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF trackRect = new RectF();

    private Mode mode = Mode.VALUE;
    private float progress = 1f;
    @ColorInt
    private int baseHueSatColor = Color.RED;
    @Nullable
    private OnProgressChangedListener listener;

    public ColorSliderView(Context context) {
        this(context, null);
    }

    public ColorSliderView(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public ColorSliderView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        checkerLightPaint.setColor(0xFFFFFFFF);
        checkerDarkPaint.setColor(0xFFC8C8C8);

        thumbShadowPaint.setColor(0x44000000);
        thumbPaint.setColor(Color.WHITE);
    }

    public void setMode(@NonNull Mode mode) {
        this.mode = mode;
        rebuildShader();
        invalidate();
    }

    public void setBaseColor(@ColorInt int fullBrightColor) {
        this.baseHueSatColor = fullBrightColor | 0xFF000000;
        rebuildShader();
        invalidate();
    }

    public void setProgress(float progress) {
        this.progress = Math.max(0f, Math.min(1f, progress));
        invalidate();
    }

    public void setOnProgressChangedListener(@Nullable OnProgressChangedListener listener) {
        this.listener = listener;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        float density = getResources().getDisplayMetrics().density;
        float padX = 10f * density;
        float barH = Math.min(h - 6f * density, 22f * density);
        float top = (h - barH) * 0.5f;
        trackRect.set(padX, top, w - padX, top + barH);
        rebuildShader();
    }

    private void rebuildShader() {
        if (trackRect.width() <= 0f) {
            return;
        }
        int startColor = mode == Mode.ALPHA ? (baseHueSatColor & 0x00FFFFFF) : Color.BLACK;
        int endColor = baseHueSatColor | 0xFF000000;
        gradientPaint.setShader(new LinearGradient(
                trackRect.left, 0f, trackRect.right, 0f,
                startColor, endColor, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        if (trackRect.width() <= 0f) {
            return;
        }
        float density = getResources().getDisplayMetrics().density;
        if (mode == Mode.ALPHA) {
            float cell = trackRect.height() * 0.5f;
            int cols = (int) Math.ceil(trackRect.width() / cell);
            int save = canvas.save();
            canvas.clipRect(trackRect);
            for (int r = 0; r < 2; r++) {
                float y0 = trackRect.top + r * cell;
                for (int c = 0; c < cols; c++) {
                    float x0 = trackRect.left + c * cell;
                    Paint p = ((r + c) % 2 == 0) ? checkerLightPaint : checkerDarkPaint;
                    canvas.drawRect(x0, y0, x0 + cell, y0 + cell, p);
                }
            }
            canvas.restoreToCount(save);
        }

        canvas.drawRect(trackRect, gradientPaint);

        float thumbX = trackRect.left + progress * trackRect.width();
        float thumbY = trackRect.centerY();
        float thumbR = trackRect.height() * 0.44f;
        canvas.drawCircle(thumbX, thumbY + 1.2f * density, thumbR + 1.2f * density, thumbShadowPaint);
        canvas.drawCircle(thumbX, thumbY, thumbR, thumbPaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
            getParent().requestDisallowInterceptTouchEvent(true);
            if (trackRect.width() > 0f) {
                progress = Math.max(0f, Math.min(1f,
                        (event.getX() - trackRect.left) / trackRect.width()));
                invalidate();
                if (listener != null) {
                    listener.onProgressChanged(progress);
                }
            }
            return true;
        }
        return super.onTouchEvent(event);
    }
}
