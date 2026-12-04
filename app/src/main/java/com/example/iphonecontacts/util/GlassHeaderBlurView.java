package com.example.iphonecontacts.util;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.os.Build;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.iphonecontacts.R;

/**
 * Live blurred backdrop view positioned behind floating glass headers and search bars.
 * Blurs only the scrolled RecyclerView region behind/above the search bar without blurring
 * any foreground controls or items below the search bar.
 */
public class GlassHeaderBlurView extends View {

    private static final float BLUR_RADIUS_PX = 42f;
    private static final int FALLBACK_DOWNSCALE = 8;

    @Nullable
    private RecyclerView sourceRecyclerView;
    private final int bgColor;
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Rect srcRect = new Rect();
    private final Rect dstRect = new Rect();

    @Nullable
    private Bitmap fallbackBitmap;
    @Nullable
    private Canvas fallbackCanvas;
    private boolean isDrawingSource = false;
    private int totalScrolledY = 0;

    private final RecyclerView.OnScrollListener scrollListener = new RecyclerView.OnScrollListener() {
        @Override
        public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
            if (!rv.canScrollVertically(-1)) {
                totalScrolledY = 0;
            } else {
                totalScrolledY = Math.max(0, totalScrolledY + dy);
            }
            float maxScrollPx = 18f * getResources().getDisplayMetrics().density;
            float nextAlpha = Math.min(1f, totalScrolledY / maxScrollPx);
            setAlpha(nextAlpha);
            if (nextAlpha > 0.01f) {
                invalidate();
            }
        }
    };

    public GlassHeaderBlurView(Context context) {
        this(context, null);
    }

    public GlassHeaderBlurView(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public GlassHeaderBlurView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        bgColor = ContextCompat.getColor(context, R.color.ios_bg_primary);
        setAlpha(0f);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            setRenderEffect(RenderEffect.createBlurEffect(
                    BLUR_RADIUS_PX, BLUR_RADIUS_PX, Shader.TileMode.CLAMP));
        }
    }

    public void attachToRecyclerView(@Nullable RecyclerView recyclerView) {
        if (this.sourceRecyclerView != null) {
            this.sourceRecyclerView.removeOnScrollListener(scrollListener);
        }
        this.sourceRecyclerView = recyclerView;
        totalScrolledY = 0;
        setAlpha(0f);
        if (recyclerView != null) {
            recyclerView.addOnScrollListener(scrollListener);
        }
    }

    public void resetScrollState() {
        totalScrolledY = 0;
        setAlpha(0f);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (sourceRecyclerView == null || isDrawingSource || getAlpha() <= 0.01f) {
            return;
        }
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }

        isDrawingSource = true;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                canvas.drawColor(bgColor);
                int save = canvas.save();
                canvas.clipRect(0, 0, w, h);
                sourceRecyclerView.draw(canvas);
                canvas.restoreToCount(save);
            } else {
                int bw = Math.max(8, w / FALLBACK_DOWNSCALE);
                int bh = Math.max(8, h / FALLBACK_DOWNSCALE);
                if (fallbackBitmap == null
                        || fallbackBitmap.getWidth() != bw
                        || fallbackBitmap.getHeight() != bh) {
                    if (fallbackBitmap != null) {
                        fallbackBitmap.recycle();
                    }
                    fallbackBitmap = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
                    fallbackCanvas = new Canvas(fallbackBitmap);
                }
                if (fallbackCanvas != null) {
                    fallbackCanvas.drawColor(bgColor);
                    int save = fallbackCanvas.save();
                    fallbackCanvas.scale((float) bw / w, (float) bh / h);
                    fallbackCanvas.clipRect(0, 0, w, h);
                    sourceRecyclerView.draw(fallbackCanvas);
                    fallbackCanvas.restoreToCount(save);

                    srcRect.set(0, 0, bw, bh);
                    dstRect.set(0, 0, w, h);
                    canvas.drawBitmap(fallbackBitmap, srcRect, dstRect, bitmapPaint);
                }
            }
        } finally {
            isDrawingSource = false;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        if (sourceRecyclerView != null) {
            sourceRecyclerView.removeOnScrollListener(scrollListener);
            sourceRecyclerView = null;
        }
        if (fallbackBitmap != null) {
            fallbackBitmap.recycle();
            fallbackBitmap = null;
            fallbackCanvas = null;
        }
        super.onDetachedFromWindow();
    }
}
