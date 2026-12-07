package com.example.iphonecontacts.ui.calls;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.iphonecontacts.R;

/**
 * Renders the trailing red Liquid Glass Delete button that starts as a 44dp circle
 * and smoothly stretches horizontally into a rounded capsule without triggering layout passes.
 */
public class StretchRedCapsuleView extends View {

    private final Drawable capsuleDrawable;
    private final float baseSizePx;

    private float pillWidthPx;
    private float capsuleScale = 1f;
    private float rightOffsetPx = 0f;

    public StretchRedCapsuleView(@NonNull Context context) {
        this(context, null);
    }

    public StretchRedCapsuleView(@NonNull Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public StretchRedCapsuleView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        this.capsuleDrawable = ContextCompat.getDrawable(context, R.drawable.bg_glass_red_capsule);
        this.baseSizePx = 44f * context.getResources().getDisplayMetrics().density;
        this.pillWidthPx = baseSizePx;
        setClickable(false);
        setFocusable(false);
    }

    public void setCapsuleState(float pillWidthPx, float scale, float rightOffsetPx, float alpha) {
        this.pillWidthPx = Math.max(baseSizePx, pillWidthPx);
        this.capsuleScale = scale;
        this.rightOffsetPx = rightOffsetPx;
        setAlpha(alpha);
        invalidate();
    }

    public void reset() {
        this.pillWidthPx = baseSizePx;
        this.capsuleScale = 1f;
        this.rightOffsetPx = 0f;
        setAlpha(1f);
        invalidate();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (capsuleDrawable == null) {
            return;
        }
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }

        float drawW = Math.min(w, Math.max(baseSizePx, pillWidthPx));
        float right = w + rightOffsetPx;
        float left = right - drawW;
        int intW = Math.max(1, Math.round(drawW));

        capsuleDrawable.setBounds(0, 0, intW, h);

        int save = canvas.save();
        canvas.translate(left, 0f);
        if (Math.abs(capsuleScale - 1f) > 0.001f) {
            canvas.scale(capsuleScale, capsuleScale, drawW * 0.5f, h * 0.5f);
        }
        capsuleDrawable.draw(canvas);
        canvas.restoreToCount(save);
    }
}
