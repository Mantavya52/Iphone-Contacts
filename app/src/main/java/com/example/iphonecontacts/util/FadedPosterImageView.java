package com.example.iphonecontacts.util;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;
import android.util.AttributeSet;

import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatImageView;

/**
 * ImageView that masks its top portion smoothly to transparent so a blurred poster layer
 * blends progressively over an unblurred full-bleed photo underneath (iOS Contact Poster style).
 */
public class FadedPosterImageView extends AppCompatImageView {

    private final Paint maskPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float fadeStart = 0.58f;
    private float fadeEnd = 0.86f;
    private int cachedHeight = -1;
    private LinearGradient cachedShader;

    public FadedPosterImageView(Context context) {
        super(context);
        init();
    }

    public FadedPosterImageView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public FadedPosterImageView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        maskPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
    }

    public void setFadeRange(float startFraction, float endFraction) {
        float clampedStart = Math.max(0f, Math.min(0.95f, startFraction));
        float clampedEnd = Math.max(clampedStart + 0.04f, Math.min(1f, endFraction));
        if (Math.abs(clampedStart - fadeStart) > 0.002f
                || Math.abs(clampedEnd - fadeEnd) > 0.002f) {
            fadeStart = clampedStart;
            fadeEnd = clampedEnd;
            cachedShader = null;
            invalidate();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            super.onDraw(canvas);
            return;
        }
        if (cachedShader == null || cachedHeight != h) {
            cachedHeight = h;
            cachedShader = new LinearGradient(
                    0f, h * fadeStart,
                    0f, h * fadeEnd,
                    0x00FFFFFF,
                    0xFFFFFFFF,
                    Shader.TileMode.CLAMP);
            maskPaint.setShader(cachedShader);
        }
        int save = canvas.saveLayer(0f, 0f, w, h, null);
        super.onDraw(canvas);
        canvas.drawRect(0f, 0f, w, h, maskPaint);
        canvas.restoreToCount(save);
    }
}
