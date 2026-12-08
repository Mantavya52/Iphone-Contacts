package com.example.iphonecontacts.ui.settings;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ComposeShader;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Circular HSV Hue/Saturation color wheel matching Reference Image 5.
 * Supports dragging anywhere inside the wheel and displays a crisp circular thumb indicator.
 */
public class ColorWheelView extends View {

    public interface OnHueSaturationChangedListener {
        void onHueSaturationChanged(float hue, float saturation);
    }

    private final Paint wheelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint valueOverlayPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private float centerX = 0f;
    private float centerY = 0f;
    private float wheelRadius = 0f;

    private float hue = 0f;
    private float saturation = 1f;
    private float value = 1f;

    @Nullable
    private OnHueSaturationChangedListener listener;

    public ColorWheelView(Context context) {
        this(context, null);
    }

    public ColorWheelView(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public ColorWheelView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setLayerType(LAYER_TYPE_SOFTWARE, null);

        valueOverlayPaint.setStyle(Paint.Style.FILL);

        thumbShadowPaint.setStyle(Paint.Style.FILL);
        thumbShadowPaint.setColor(0x44000000);

        thumbPaint.setStyle(Paint.Style.FILL);
        thumbPaint.setColor(Color.WHITE);
    }

    public void setOnHueSaturationChangedListener(@Nullable OnHueSaturationChangedListener listener) {
        this.listener = listener;
    }

    public void setHueSaturationValue(float hue, float saturation, float value) {
        this.hue = ((hue % 360f) + 360f) % 360f;
        this.saturation = Math.max(0f, Math.min(1f, saturation));
        this.value = Math.max(0f, Math.min(1f, value));
        invalidate();
    }

    public void setValue(float value) {
        this.value = Math.max(0f, Math.min(1f, value));
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        float density = getResources().getDisplayMetrics().density;
        float padding = 10f * density;
        centerX = w * 0.5f;
        centerY = h * 0.5f;
        wheelRadius = Math.max(10f, Math.min(w, h) * 0.5f - padding);

        int[] hueColors = new int[]{
                Color.RED, Color.MAGENTA, Color.BLUE, Color.CYAN,
                Color.GREEN, Color.YELLOW, Color.RED
        };
        Shader hueShader = new SweepGradient(centerX, centerY, hueColors, null);
        Shader satShader = new RadialGradient(
                centerX, centerY, wheelRadius,
                Color.WHITE, 0x00FFFFFF, Shader.TileMode.CLAMP);
        wheelPaint.setShader(new ComposeShader(hueShader, satShader, PorterDuff.Mode.SRC_OVER));
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        if (wheelRadius <= 0f) {
            return;
        }
        canvas.drawCircle(centerX, centerY, wheelRadius, wheelPaint);

        if (value < 0.999f) {
            int darkAlpha = Math.round((1f - value) * 255f);
            valueOverlayPaint.setColor(Color.argb(darkAlpha, 0, 0, 0));
            canvas.drawCircle(centerX, centerY, wheelRadius, valueOverlayPaint);
        }

        // Convert HSV (hue clockwise from right in SweepGradient) to screen coordinates.
        double angleRad = Math.toRadians(-hue);
        float dist = saturation * wheelRadius;
        float thumbX = centerX + (float) (Math.cos(angleRad) * dist);
        float thumbY = centerY + (float) (Math.sin(angleRad) * dist);
        float density = getResources().getDisplayMetrics().density;
        float thumbR = 9f * density;

        canvas.drawCircle(thumbX, thumbY + 1.5f * density, thumbR + 1.5f * density, thumbShadowPaint);
        canvas.drawCircle(thumbX, thumbY, thumbR, thumbPaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
            getParent().requestDisallowInterceptTouchEvent(true);
            updateFromTouch(event.getX(), event.getY());
            return true;
        }
        return super.onTouchEvent(event);
    }

    private void updateFromTouch(float x, float y) {
        if (wheelRadius <= 0f) {
            return;
        }
        float dx = x - centerX;
        float dy = y - centerY;
        float dist = (float) Math.hypot(dx, dy);
        saturation = Math.max(0f, Math.min(1f, dist / wheelRadius));

        double angleDeg = Math.toDegrees(Math.atan2(dy, dx));
        hue = (float) (((-angleDeg) % 360.0 + 360.0) % 360.0);
        invalidate();
        if (listener != null) {
            listener.onHueSaturationChanged(hue, saturation);
        }
    }
}
