package com.example.iphonecontacts.ui.settings;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.iphonecontacts.R;

/**
 * 10-segment rounded vertical pill progress indicator matching Reference Image 2
 * for Light Speed, Border Size, Top Radius, and Bottom Radius.
 */
public class LedStepBarView extends View {

    private static final int TOTAL_SEGMENTS = 10;

    private final Paint activePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint inactivePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF segRect = new RectF();

    private int progress = 0;

    public LedStepBarView(Context context) {
        this(context, null);
    }

    public LedStepBarView(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public LedStepBarView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        activePaint.setStyle(Paint.Style.FILL);
        activePaint.setColor(ContextCompat.getColor(context, R.color.led_accent_orange));

        inactivePaint.setStyle(Paint.Style.FILL);
        inactivePaint.setColor(ContextCompat.getColor(context, R.color.led_bar_inactive));
    }

    public void setProgress(int value) {
        int clamped = Math.max(0, Math.min(TOTAL_SEGMENTS, value));
        if (this.progress != clamped) {
            this.progress = clamped;
            invalidate();
        }
    }

    public int getProgress() {
        return progress;
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth() - getPaddingLeft() - getPaddingRight();
        int h = getHeight() - getPaddingTop() - getPaddingBottom();
        if (w <= 0 || h <= 0) {
            return;
        }

        float density = getResources().getDisplayMetrics().density;
        float gap = Math.max(2f * density, w * 0.045f);
        float segWidth = (w - gap * (TOTAL_SEGMENTS - 1)) / TOTAL_SEGMENTS;
        if (segWidth <= 1f) {
            return;
        }
        float radius = segWidth * 0.5f;
        float startX = getPaddingLeft();
        float top = getPaddingTop();
        float bottom = getHeight() - getPaddingBottom();

        for (int i = 0; i < TOTAL_SEGMENTS; i++) {
            float left = startX + i * (segWidth + gap);
            segRect.set(left, top, left + segWidth, bottom);
            canvas.drawRoundRect(segRect, radius, radius, i < progress ? activePaint : inactivePaint);
        }
    }
}
