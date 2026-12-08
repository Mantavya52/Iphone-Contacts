package com.example.iphonecontacts.ui.call;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.iphonecontacts.util.LedLightConfig;

/**
 * Hardware-accelerated animated LED edge-light border view.
 * Shared by both the preview in {@code LedLightActivity} and the real incoming call
 * screen in {@link InCallActivity} so preview and incoming call animations match exactly.
 */
public class LedBorderView extends View {

    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint corePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path borderPath = new Path();
    private final RectF borderRect = new RectF();
    private final Matrix shaderMatrix = new Matrix();

    @Nullable
    private LedLightConfig currentConfig;
    @Nullable
    private ValueAnimator animator;
    @Nullable
    private Shader baseShader;

    private float animationPhase = 0f;
    private float previewScale = 1f;
    private boolean previewAlwaysDrawWhenDisabled = false;
    private int lastWidth = 0;
    private int lastHeight = 0;

    public LedBorderView(Context context) {
        this(context, null);
    }

    public LedBorderView(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public LedBorderView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setClickable(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);

        glowPaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStrokeCap(Paint.Cap.ROUND);
        glowPaint.setStrokeJoin(Paint.Join.ROUND);

        corePaint.setStyle(Paint.Style.STROKE);
        corePaint.setStrokeCap(Paint.Cap.ROUND);
        corePaint.setStrokeJoin(Paint.Join.ROUND);
    }

    /**
     * Scales border stroke and corner radii proportionally for miniature preview containers.
     * Use {@code 1.0f} for full-screen previews and {@link InCallActivity}.
     */
    public void setPreviewScale(float scale) {
        float clamped = Math.max(0.15f, Math.min(2f, scale));
        if (Math.abs(this.previewScale - clamped) > 0.001f) {
            this.previewScale = clamped;
            rebuildGeometryAndShader();
            invalidate();
        }
    }

    /**
     * Updates the active configuration and refreshes geometry, shader, and animation speed.
     */
    public void setConfig(@Nullable LedLightConfig config) {
        LedLightConfig copy = config != null ? config.copy() : null;
        boolean same = currentConfig != null && currentConfig.configEquals(copy);
        this.currentConfig = copy;
        if (!same) {
            rebuildGeometryAndShader();
        }
        if (currentConfig == null || !currentConfig.enabled) {
            stopAnimation();
            return;
        }
        setVisibility(VISIBLE);
        ensureAnimatorRunning();
        invalidate();
    }

    /**
     * Starts or updates the single LED animation loop if enabled.
     * Guarantees no duplicate animator instances are created.
     */
    public void startAnimation() {
        if (currentConfig == null || !currentConfig.enabled) {
            stopAnimation();
            return;
        }
        setVisibility(VISIBLE);
        ensureAnimatorRunning();
    }

    /**
     * Stops the LED animation immediately and hides the view to prevent leaks or stale loops.
     */
    public void stopAnimation() {
        if (animator != null) {
            animator.cancel();
            animator.removeAllUpdateListeners();
            animator = null;
        }
        if (!previewAlwaysDrawWhenDisabled) {
            setVisibility(GONE);
        }
        invalidate();
    }

    public boolean isAnimating() {
        return animator != null && animator.isRunning();
    }

    private void ensureAnimatorRunning() {
        if (currentConfig == null || !currentConfig.enabled) {
            return;
        }
        long targetDuration = computeDurationMs(currentConfig.lightSpeed);
        if (animator != null) {
            if (animator.getDuration() != targetDuration) {
                animator.setDuration(targetDuration);
            }
            if (!animator.isRunning()) {
                animator.start();
            }
            return;
        }

        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(targetDuration);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.setRepeatMode(ValueAnimator.RESTART);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(anim -> {
            animationPhase = (float) anim.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    private long computeDurationMs(int speedStep) {
        int clamped = LedLightConfig.clamp(speedStep, LedLightConfig.MIN_SPEED, LedLightConfig.MAX_SPEED);
        // Step 1 = slowest (~5.2s per cycle), Step 10 = fastest (~0.9s per cycle).
        return Math.round(5200f - (clamped - 1) * (4300f / 9f));
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        lastWidth = w;
        lastHeight = h;
        rebuildGeometryAndShader();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (animator != null) {
            animator.cancel();
            animator.removeAllUpdateListeners();
            animator = null;
        }
        super.onDetachedFromWindow();
    }

    private void rebuildGeometryAndShader() {
        if (lastWidth <= 0 || lastHeight <= 0 || currentConfig == null) {
            baseShader = null;
            return;
        }

        float density = getResources().getDisplayMetrics().density;
        // Map borderSize (1..10) -> 2dp..14dp (scaled by previewScale).
        float coreStrokePx = (2f + (currentConfig.borderSize - 1) * (12f / 9f)) * density * previewScale;
        float glowStrokePx = coreStrokePx * 2.1f;

        corePaint.setStrokeWidth(coreStrokePx);
        glowPaint.setStrokeWidth(glowStrokePx);
        glowPaint.setAlpha(68);
        corePaint.setAlpha(255);

        float inset = Math.max(coreStrokePx * 0.55f, 2f * density * previewScale);
        borderRect.set(inset, inset, lastWidth - inset, lastHeight - inset);

        // Map topRadius / bottomRadius (0..10) -> 0dp..46dp (scaled by previewScale).
        float maxRadiusPx = Math.min(borderRect.width(), borderRect.height()) * 0.48f;
        float topR = Math.min(maxRadiusPx, currentConfig.topRadius * 4.6f * density * previewScale);
        float bottomR = Math.min(maxRadiusPx, currentConfig.bottomRadius * 4.6f * density * previewScale);

        borderPath.reset();
        borderPath.addRoundRect(
                borderRect,
                new float[]{topR, topR, topR, topR, bottomR, bottomR, bottomR, bottomR},
                Path.Direction.CW);

        int[] sourceColors = currentConfig.resolveAnimationColors();
        int[] cyclicColors = buildCyclicColors(sourceColors);
        float w = lastWidth;
        float h = lastHeight;

        switch (currentConfig.rotationMode) {
            case TOP_DOWN:
            case BOTTOM_UP:
                baseShader = new LinearGradient(
                        0f, 0f, 0f, h,
                        cyclicColors,
                        null,
                        Shader.TileMode.REPEAT);
                break;
            case TOP_RIGHT:
                baseShader = new LinearGradient(
                        w, 0f, 0f, h,
                        cyclicColors,
                        null,
                        Shader.TileMode.REPEAT);
                break;
            case BOTTOM_LEFT:
                baseShader = new LinearGradient(
                        0f, h, w, 0f,
                        cyclicColors,
                        null,
                        Shader.TileMode.REPEAT);
                break;
            case REVERSE:
            case DEFAULT:
            default:
                baseShader = new SweepGradient(w * 0.5f, h * 0.5f, cyclicColors, null);
                break;
        }
    }

    @NonNull
    private int[] buildCyclicColors(@NonNull int[] source) {
        if (source.length == 0) {
            return new int[]{Color.MAGENTA, Color.CYAN, Color.MAGENTA};
        }
        int[] cyclic = new int[source.length + 1];
        System.arraycopy(source, 0, cyclic, 0, source.length);
        cyclic[source.length] = source[0];
        return cyclic;
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (currentConfig == null || !currentConfig.enabled || baseShader == null) {
            return;
        }
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }

        shaderMatrix.reset();
        switch (currentConfig.rotationMode) {
            case REVERSE:
                shaderMatrix.setRotate(-animationPhase * 360f, w * 0.5f, h * 0.5f);
                break;
            case TOP_DOWN:
                shaderMatrix.setTranslate(0f, animationPhase * h);
                break;
            case BOTTOM_UP:
                shaderMatrix.setTranslate(0f, -animationPhase * h);
                break;
            case TOP_RIGHT:
                shaderMatrix.setTranslate(-animationPhase * w, animationPhase * h);
                break;
            case BOTTOM_LEFT:
                shaderMatrix.setTranslate(animationPhase * w, -animationPhase * h);
                break;
            case DEFAULT:
            default:
                shaderMatrix.setRotate(animationPhase * 360f, w * 0.5f, h * 0.5f);
                break;
        }
        baseShader.setLocalMatrix(shaderMatrix);

        glowPaint.setShader(baseShader);
        corePaint.setShader(baseShader);

        canvas.drawPath(borderPath, glowPaint);
        canvas.drawPath(borderPath, corePaint);
    }
}
