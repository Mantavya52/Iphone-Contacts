package com.example.iphonecontacts.util;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.iphonecontacts.R;

/**
 * Hardware-accelerated iOS 26 Liquid Glass utilities with clean fallbacks for older Android APIs.
 * Never blurs text or foreground icons inside glass controls—blur is applied strictly to
 * background layers, modal backdrops, and compositor window-behind surfaces.
 */
public final class LiquidGlassHelper {

    private LiquidGlassHelper() {
    }

    /**
     * Applies or clears RenderEffect blur on a background layer (API 31+).
     * Safely no-ops on API < 31 where layered translucent drawables provide frosted depth.
     */
    public static void applyBackdropBlur(View backgroundView, boolean enabled, float radiusPx) {
        if (backgroundView == null) {
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (enabled && radiusPx > 0f) {
                backgroundView.setRenderEffect(
                        RenderEffect.createBlurEffect(radiusPx, radiusPx, Shader.TileMode.CLAMP));
            } else {
                backgroundView.setRenderEffect(null);
            }
        }
    }

    /**
     * Generates a lightweight downscaled blurred bitmap for API < 31 ambient poster backdrops.
     */
    public static Bitmap createSoftPosterFallback(Bitmap source) {
        if (source == null || source.isRecycled()) {
            return null;
        }
        int w = Math.max(12, source.getWidth() / 12);
        int h = Math.max(12, source.getHeight() / 12);
        return Bitmap.createScaledBitmap(source, w, h, true);
    }

    /**
     * Styles an AlertDialog with a translucent Liquid Glass surface, API 31+ window-behind blur,
     * and crisp iOS typography/action colors.
     */
    public static AlertDialog showGlassDialog(AlertDialog dialog) {
        if (dialog == null) {
            return null;
        }
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            Context ctx = dialog.getContext();
            window.setBackgroundDrawable(
                    ContextCompat.getDrawable(ctx, R.drawable.bg_glass_dialog));
            window.setWindowAnimations(R.style.IosGlassDialogAnimation);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
                WindowManager.LayoutParams attrs = window.getAttributes();
                attrs.setBlurBehindRadius(44);
                window.setAttributes(attrs);
            }
            window.setDimAmount(0.28f);
            int maxDialogWidth = ctx.getResources().getDimensionPixelSize(R.dimen.ios_dialog_max_width);
            int screenWidth = ctx.getResources().getDisplayMetrics().widthPixels;
            if (screenWidth > 0 && maxDialogWidth > 0) {
                int targetWidth = Math.min(maxDialogWidth, Math.round(screenWidth * 0.90f));
                window.setLayout(targetWidth, WindowManager.LayoutParams.WRAP_CONTENT);
            }
        }

        int blue = ContextCompat.getColor(dialog.getContext(), R.color.ios_blue);
        int red = ContextCompat.getColor(dialog.getContext(), R.color.ios_red);
        Button pos = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        Button neg = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
        Button neu = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        if (pos != null) {
            String label = pos.getText() == null ? "" : pos.getText().toString().toLowerCase();
            pos.setTextColor(label.contains("delete") ? red : blue);
            pos.setAllCaps(false);
        }
        if (neg != null) {
            neg.setTextColor(blue);
            neg.setAllCaps(false);
        }
        if (neu != null) {
            neu.setTextColor(blue);
            neu.setAllCaps(false);
        }
        return dialog;
    }

    /**
     * Smoothly reveals a translucent glass header scrim as a RecyclerView scrolls beneath it,
     * preserving zero alpha when scrolled to the very top.
     */
    public static void attachScrollGlassScrim(RecyclerView recyclerView, View headerScrim) {
        if (recyclerView == null || headerScrim == null) {
            return;
        }
        headerScrim.setAlpha(0f);
        float maxScrollPx = 28f * recyclerView.getResources().getDisplayMetrics().density;
        recyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            private int totalScrolledY = 0;

            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                if (!rv.canScrollVertically(-1)) {
                    totalScrolledY = 0;
                } else {
                    totalScrolledY = Math.max(0, totalScrolledY + dy);
                }
                float alpha = Math.min(1f, totalScrolledY / maxScrollPx);
                headerScrim.setAlpha(alpha);
            }
        });
    }

    /**
     * Makes a Window background clean transparent where needed for floating sheets.
     */
    public static void clearWindowBackground(Window window) {
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }
    }

    /**
     * Applies an atmospheric iOS 26 indigo/periwinkle multi-layer gradient (linear base + soft
     * upper-center radial glow) to a detail or call history root container.
     */
    public static void applyDetailGradient(View target, int top, int mid, int bottom, int glowColor) {
        if (target == null) {
            return;
        }
        GradientDrawable base = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top, mid, bottom});
        GradientDrawable glow = new GradientDrawable();
        glow.setShape(GradientDrawable.RECTANGLE);
        glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glow.setGradientCenter(0.5f, 0.30f);
        glow.setGradientRadius(target.getResources().getDisplayMetrics().widthPixels * 0.85f);
        glow.setColors(new int[]{glowColor, Color.TRANSPARENT});
        target.setBackground(new LayerDrawable(new Drawable[]{base, glow}));
    }

    /**
     * Applies an iOS 26 specular glass avatar ring (brighter top/bottom rim fading softly on sides,
     * with a subtle translucent interior tint) matching Reference Image 2.
     */
    public static void applySpecularAvatarRing(View ringView) {
        if (ringView == null) {
            return;
        }
        final float density = ringView.getResources().getDisplayMetrics().density;
        ringView.setBackground(new Drawable() {
            private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final RectF oval = new RectF();
            private int lastW = -1;
            private int lastH = -1;

            {
                strokePaint.setStyle(Paint.Style.STROKE);
                strokePaint.setStrokeWidth(1.6f * density);
            }

            @Override
            public void draw(@NonNull Canvas canvas) {
                Rect b = getBounds();
                int w = b.width();
                int h = b.height();
                if (w <= 0 || h <= 0) {
                    return;
                }
                if (w != lastW || h != lastH) {
                    lastW = w;
                    lastH = h;
                    fillPaint.setShader(new LinearGradient(
                            0f, b.top, 0f, b.bottom,
                            new int[]{0x2EFFFFFF, 0x0AFFFFFF, 0x1EFFFFFF},
                            new float[]{0f, 0.5f, 1f},
                            Shader.TileMode.CLAMP));
                    strokePaint.setShader(new LinearGradient(
                            0f, b.top, 0f, b.bottom,
                            new int[]{0xE8FFFFFF, 0x24FFFFFF, 0x24FFFFFF, 0xE0FFFFFF},
                            new float[]{0f, 0.32f, 0.68f, 1f},
                            Shader.TileMode.CLAMP));
                }
                float inset = strokePaint.getStrokeWidth() * 0.5f;
                oval.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset);
                canvas.drawOval(oval, fillPaint);
                canvas.drawOval(oval, strokePaint);
            }

            @Override
            public void setAlpha(int alpha) {
                fillPaint.setAlpha(alpha);
                strokePaint.setAlpha(alpha);
            }

            @Override
            public void setColorFilter(@Nullable ColorFilter colorFilter) {
                fillPaint.setColorFilter(colorFilter);
                strokePaint.setColorFilter(colorFilter);
            }

            @Override
            @SuppressWarnings("deprecation")
            public int getOpacity() {
                return PixelFormat.TRANSLUCENT;
            }
        });
    }

    /**
     * Reusable controller for smoothly tinting a circular Liquid Glass button
     * (e.g. subtle blue/teal glass highlight on tap or when a non-default state is active).
     */
    public static final class GlassButtonTintController {
        private final View buttonView;
        @Nullable
        private final ImageView iconView;
        private final Drawable tintedLayer;
        private final int defaultIconColor;
        private final int tintedIconColor;
        private final ArgbEvaluator argbEvaluator = new ArgbEvaluator();
        private ValueAnimator animator;
        private float currentTint = 0f;
        private boolean pressed = false;
        private boolean active = false;

        public GlassButtonTintController(@NonNull View buttonView) {
            this.buttonView = buttonView;
            this.iconView = findFirstImageView(buttonView);

            Context ctx = buttonView.getContext();
            Drawable base = ContextCompat.getDrawable(ctx, R.drawable.bg_header_circle);
            Drawable tinted = ContextCompat.getDrawable(ctx, R.drawable.bg_header_circle_tinted);
            if (base != null && tinted != null) {
                Drawable baseMut = base.mutate();
                Drawable tintedMut = tinted.mutate();
                tintedMut.setAlpha(0);
                LayerDrawable layered = new LayerDrawable(new Drawable[]{baseMut, tintedMut});
                this.tintedLayer = tintedMut;
                buttonView.setBackground(layered);
            } else {
                this.tintedLayer = null;
            }

            this.defaultIconColor = ContextCompat.getColor(ctx, R.color.ios_text_primary);
            this.tintedIconColor = ContextCompat.getColor(ctx, R.color.glass_filter_tint_icon);
            applyTint(0f);
        }

        public void setPressed(boolean pressed) {
            if (this.pressed == pressed) {
                return;
            }
            this.pressed = pressed;
            updateTarget(pressed ? 50L : 100L);
        }

        public void setActive(boolean active) {
            if (this.active == active) {
                return;
            }
            this.active = active;
            updateTarget(100L);
        }

        public boolean isTinted() {
            return pressed || active;
        }

        public boolean isActive() {
            return active;
        }

        public void release() {
            if (animator != null) {
                animator.cancel();
                animator = null;
            }
        }

        private void updateTarget(long durationMs) {
            float target = (pressed || active) ? 1f : 0f;
            if (animator != null) {
                animator.cancel();
            }
            if (!ValueAnimator.areAnimatorsEnabled() || Math.abs(target - currentTint) < 0.005f) {
                applyTint(target);
                return;
            }
            animator = ValueAnimator.ofFloat(currentTint, target);
            animator.setDuration(durationMs);
            animator.setInterpolator(new DecelerateInterpolator(1.3f));
            animator.addUpdateListener(anim -> applyTint((float) anim.getAnimatedValue()));
            animator.start();
        }

        private void applyTint(float fraction) {
            currentTint = Math.max(0f, Math.min(1f, fraction));
            if (tintedLayer != null) {
                tintedLayer.setAlpha(Math.round(currentTint * 255f));
                buttonView.invalidate();
            }
            if (iconView != null) {
                int color = (int) argbEvaluator.evaluate(currentTint, defaultIconColor, tintedIconColor);
                iconView.setColorFilter(color);
            }
        }

        @Nullable
        private static ImageView findFirstImageView(View root) {
            if (root instanceof ImageView) {
                return (ImageView) root;
            }
            if (root instanceof ViewGroup) {
                ViewGroup vg = (ViewGroup) root;
                for (int i = 0; i < vg.getChildCount(); i++) {
                    ImageView found = findFirstImageView(vg.getChildAt(i));
                    if (found != null) {
                        return found;
                    }
                }
            }
            return null;
        }
    }
}
