package com.example.iphonecontacts.ui.call;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.SweepGradient;
import android.util.AttributeSet;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Circular call-button container capable of rendering an animated rainbow LED border ring
 * around its perimeter. Driven by a shared phase in {@link CallerButtonsStageView} so all
 * visible buttons animate smoothly in lockstep with minimal overhead.
 */
public class LedButtonRingView extends FrameLayout {

    private static final int[] RAINBOW_COLORS = new int[]{
            0xFFFF1744, // Red
            0xFFFF9100, // Orange
            0xFFFFEA00, // Yellow
            0xFF00E676, // Green
            0xFF00E5FF, // Cyan
            0xFF2979FF, // Blue
            0xFFD500F9, // Magenta/Violet
            0xFFFF1744  // Wrap back to Red
    };

    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint corePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix shaderMatrix = new Matrix();

    @Nullable
    private SweepGradient sweepShader;
    private boolean ledEnabled = false;
    private float animationPhase = 0f;
    private float previewScale = 1.0f;
    private int lastW = 0;
    private int lastH = 0;

    public LedButtonRingView(@NonNull Context context) {
        this(context, null);
    }

    public LedButtonRingView(@NonNull Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public LedButtonRingView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setClipChildren(false);
        setClipToPadding(false);

        glowPaint.setStyle(Paint.Style.STROKE);
        glowPaint.setAlpha(96);

        corePaint.setStyle(Paint.Style.STROKE);
        corePaint.setAlpha(255);
    }

    public void setLedEnabled(boolean enabled) {
        if (this.ledEnabled != enabled) {
            this.ledEnabled = enabled;
            invalidate();
        }
    }

    public boolean isLedEnabled() {
        return ledEnabled;
    }

    public void setPreviewScale(float scale) {
        float clamped = Math.max(0.2f, Math.min(2.0f, scale));
        if (Math.abs(this.previewScale - clamped) > 0.001f) {
            this.previewScale = clamped;
            updateStrokeWidths();
            invalidate();
        }
    }

    public void setAnimationPhase(float phase) {
        this.animationPhase = phase;
        if (ledEnabled) {
            invalidate();
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        lastW = w;
        lastH = h;
        rebuildShader();
        updateStrokeWidths();
    }

    private void rebuildShader() {
        if (lastW <= 0 || lastH <= 0) {
            sweepShader = null;
            return;
        }
        sweepShader = new SweepGradient(lastW * 0.5f, lastH * 0.5f, RAINBOW_COLORS, null);
    }

    private void updateStrokeWidths() {
        float density = getResources().getDisplayMetrics().density;
        float corePx = Math.max(1.2f, 2.7f * density * previewScale);
        float glowPx = corePx * 2.05f;
        corePaint.setStrokeWidth(corePx);
        glowPaint.setStrokeWidth(glowPx);
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        super.dispatchDraw(canvas);
        if (!ledEnabled || sweepShader == null || lastW <= 0 || lastH <= 0) {
            return;
        }
        float cx = lastW * 0.5f;
        float cy = lastH * 0.5f;
        float coreStroke = corePaint.getStrokeWidth();
        float radius = Math.min(cx, cy) - coreStroke * 0.45f;
        if (radius <= 0f) {
            return;
        }

        shaderMatrix.setRotate(animationPhase * 360f, cx, cy);
        sweepShader.setLocalMatrix(shaderMatrix);
        glowPaint.setShader(sweepShader);
        corePaint.setShader(sweepShader);

        canvas.drawCircle(cx, cy, radius, glowPaint);
        canvas.drawCircle(cx, cy, radius, corePaint);
    }
}
