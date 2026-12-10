package com.example.iphonecontacts.ui.call;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.CornerPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathEffect;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.example.iphonecontacts.util.CallThemeCatalog.CallThemeOption;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Custom hardware-accelerated Canvas renderer for Call Theme backdrops and shaped caller portraits.
 *
 * <p>Supports every {@link CallThemeOption} at any scale (gallery thumbnail card, full-screen
 * preview, and live {@code InCallActivity}), seamlessly rendering either the caller's contact
 * photo ({@code photoUri}) or the theme's curated cartoon fallback avatar inside the theme's
 * geometric frame (glowing hexagon, noir wave, sunny concave arc, prism diagonal mosaic,
 * scarlet ripple, honeycomb hexagons, or pastel bloom circle).
 */
public class CallThemeCanvasView extends View {

    private CallThemeOption theme = CallThemeOption.CRIMSON_HEXAGON;
    private boolean isIncoming = true;
    private boolean thumbnailMode = false;
    @Nullable
    private String photoUri = null;
    @Nullable
    private Bitmap portraitBitmap = null;
    @Nullable
    private Bitmap blurredBitmap = null;
    @Nullable
    private CustomTarget<Bitmap> activeGlideTarget = null;
    private String lastLoadKey = "";

    // Reusable drawing objects (zero per-frame allocations in onDraw).
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint heartPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint grainPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path workPath = new Path();
    private final Path clipPath = new Path();
    private final RectF workRect = new RectF();
    private final Matrix bitmapMatrix = new Matrix();
    private final ColorFilter darkenFilter =
            new PorterDuffColorFilter(0xAA161006, PorterDuff.Mode.SRC_ATOP);

    private int cachedW = -1;
    private int cachedH = -1;
    private CallThemeOption cachedTheme = null;
    private boolean cachedIncoming = true;

    @Nullable
    private Shader cachedBgShader = null;
    @Nullable
    private Shader cachedGlowShader = null;
    @Nullable
    private static BitmapShader sharedGrainShader = null;
    private final List<RectF> frostedButtonSpots = new ArrayList<>();
    private final Matrix sweepMatrix = new Matrix();
    private float edgeAnimPhase = 0f;
    @Nullable
    private ValueAnimator edgeAnimator = null;

    public CallThemeCanvasView(@NonNull Context context) {
        this(context, null);
    }

    public CallThemeCanvasView(@NonNull Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public CallThemeCanvasView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        strokePaint.setStyle(Paint.Style.STROKE);
        grainPaint.setShader(getSharedGrainShader());
    }

    @NonNull
    private static synchronized BitmapShader getSharedGrainShader() {
        if (sharedGrainShader == null) {
            final int size = 96;
            Bitmap noise = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Random random = new Random(1337L);
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    int v = random.nextInt(28);
                    int alpha = random.nextInt(26);
                    noise.setPixel(x, y, Color.argb(alpha, 200 + v, 200 + v, 205 + v));
                }
            }
            sharedGrainShader = new BitmapShader(noise, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
        }
        return sharedGrainShader;
    }

    public void setThumbnailMode(boolean thumbnailMode) {
        this.thumbnailMode = thumbnailMode;
        syncEdgeAnimation();
    }

    public void setFrostedButtonSpots(@Nullable List<RectF> spots) {
        if (spots == null) {
            if (!frostedButtonSpots.isEmpty()) {
                frostedButtonSpots.clear();
                if (theme == CallThemeOption.FROSTED_GLASS) {
                    invalidate();
                }
            }
            return;
        }
        if (frostedButtonSpots.size() == spots.size() && frostedButtonSpots.equals(spots)) {
            return;
        }
        frostedButtonSpots.clear();
        for (RectF r : spots) {
            if (r != null) {
                frostedButtonSpots.add(new RectF(r));
            }
        }
        if (theme == CallThemeOption.FROSTED_GLASS) {
            invalidate();
        }
    }

    private void syncEdgeAnimation() {
        boolean shouldAnimate = !thumbnailMode
                && isAttachedToWindow()
                && (theme == CallThemeOption.NEON_CYBER || theme == CallThemeOption.RAINBOW_BLOOM);
        if (shouldAnimate) {
            if (edgeAnimator == null) {
                edgeAnimator = ValueAnimator.ofFloat(0f, 360f);
                edgeAnimator.setDuration(3000L);
                edgeAnimator.setRepeatCount(ValueAnimator.INFINITE);
                edgeAnimator.setInterpolator(new LinearInterpolator());
                edgeAnimator.addUpdateListener(anim -> {
                    edgeAnimPhase = (float) anim.getAnimatedValue();
                    invalidate();
                });
            }
            if (!edgeAnimator.isStarted()) {
                edgeAnimator.start();
            }
        } else if (edgeAnimator != null) {
            edgeAnimator.cancel();
            edgeAnimPhase = 0f;
        }
    }

    private static boolean isContextValid(@Nullable Context context) {
        if (context == null) {
            return false;
        }
        Context curr = context;
        while (curr instanceof ContextWrapper) {
            if (curr instanceof Activity) {
                Activity a = (Activity) curr;
                return !a.isFinishing() && !a.isDestroyed();
            }
            curr = ((ContextWrapper) curr).getBaseContext();
        }
        return true;
    }

    public void setThemeState(
            @NonNull CallThemeOption theme,
            @Nullable String photoUri,
            boolean isIncoming) {
        boolean visualChanged = this.theme != theme || this.isIncoming != isIncoming;
        boolean photoChanged = !TextUtils.equals(this.photoUri, photoUri);
        if (!visualChanged && !photoChanged) {
            return;
        }
        this.theme = theme;
        this.photoUri = photoUri;
        this.isIncoming = isIncoming;
        if (visualChanged) {
            this.cachedW = -1;
        }
        loadPortraitBitmap();
        syncEdgeAnimation();
        invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        syncEdgeAnimation();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        cachedW = -1;
        if (w > 0 && h > 0) {
            loadPortraitBitmap();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        if (edgeAnimator != null) {
            edgeAnimator.cancel();
        }
        clearGlideTarget();
        if (blurredBitmap != null) {
            blurredBitmap.recycle();
            blurredBitmap = null;
        }
        super.onDetachedFromWindow();
    }

    private void clearGlideTarget() {
        if (activeGlideTarget != null) {
            try {
                if (isContextValid(getContext())) {
                    Glide.with(getContext().getApplicationContext()).clear(activeGlideTarget);
                }
            } catch (Exception ignored) {
            }
            activeGlideTarget = null;
        }
    }

    private void updatePortraitBitmap(@Nullable Bitmap resource) {
        portraitBitmap = resource;
        if (blurredBitmap != null) {
            blurredBitmap.recycle();
            blurredBitmap = null;
        }
        if (resource != null && theme == CallThemeOption.FROSTED_GLASS) {
            blurredBitmap = createFastBlurBitmap(resource);
        }
    }

    @Nullable
    private static Bitmap createFastBlurBitmap(@NonNull Bitmap src) {
        int sw = Math.max(14, Math.min(30, src.getWidth() / 16));
        int sh = Math.max(14, Math.min(30, src.getHeight() / 16));
        Bitmap tiny = Bitmap.createScaledBitmap(src, sw, sh, true);
        int[] pixels = new int[sw * sh];
        int[] out = new int[sw * sh];
        tiny.getPixels(pixels, 0, sw, 0, 0, sw, sh);
        for (int pass = 0; pass < 3; pass++) {
            for (int y = 0; y < sh; y++) {
                for (int x = 0; x < sw; x++) {
                    int r = 0, g = 0, b = 0, a = 0, count = 0;
                    for (int dy = -2; dy <= 2; dy++) {
                        int ny = Math.max(0, Math.min(sh - 1, y + dy));
                        for (int dx = -2; dx <= 2; dx++) {
                            int nx = Math.max(0, Math.min(sw - 1, x + dx));
                            int c = pixels[ny * sw + nx];
                            a += (c >>> 24) & 0xFF;
                            r += (c >>> 16) & 0xFF;
                            g += (c >>> 8) & 0xFF;
                            b += c & 0xFF;
                            count++;
                        }
                    }
                    out[y * sw + x] = Color.argb(a / count, r / count, g / count, b / count);
                }
            }
            System.arraycopy(out, 0, pixels, 0, pixels.length);
        }
        tiny.setPixels(pixels, 0, sw, 0, 0, sw, sh);
        return tiny;
    }

    private void loadPortraitBitmap() {
        if (theme == CallThemeOption.DEFAULT
                || theme == CallThemeOption.AMOLED_PURE
                || (theme == CallThemeOption.NEON_CYBER && TextUtils.isEmpty(photoUri))) {
            clearGlideTarget();
            updatePortraitBitmap(null);
            lastLoadKey = theme.id;
            return;
        }
        if (!isContextValid(getContext())) {
            return;
        }
        String resolvedUri = !TextUtils.isEmpty(photoUri) ? photoUri : ("res:" + theme.fallbackAvatarRes);
        int maxCap = thumbnailMode ? 320 : 720;
        int viewMax = Math.max(getWidth(), getHeight());
        int targetPx = viewMax > 0 ? Math.max(160, Math.min(maxCap, viewMax)) : (thumbnailMode ? 240 : 600);
        String key = resolvedUri + "@" + targetPx;
        if (key.equals(lastLoadKey) && (portraitBitmap != null || activeGlideTarget != null)) {
            if (portraitBitmap != null && theme == CallThemeOption.FROSTED_GLASS && blurredBitmap == null) {
                blurredBitmap = createFastBlurBitmap(portraitBitmap);
            }
            return;
        }
        lastLoadKey = key;
        clearGlideTarget();

        final int fallbackRes = theme.fallbackAvatarRes;
        activeGlideTarget = new CustomTarget<Bitmap>(targetPx, targetPx) {
            @Override
            public void onResourceReady(
                    @NonNull Bitmap resource,
                    @Nullable Transition<? super Bitmap> transition) {
                updatePortraitBitmap(resource);
                invalidate();
            }

            @Override
            public void onLoadFailed(@Nullable Drawable errorDrawable) {
                if (!TextUtils.isEmpty(photoUri) && fallbackRes != 0) {
                    loadFallbackResource(fallbackRes, targetPx);
                }
            }

            @Override
            public void onLoadCleared(@Nullable Drawable placeholder) {
            }
        };

        if (!TextUtils.isEmpty(photoUri)) {
            Glide.with(getContext().getApplicationContext())
                    .asBitmap()
                    .disallowHardwareConfig()
                    .load(Uri.parse(photoUri))
                    .centerCrop()
                    .into(activeGlideTarget);
        } else if (fallbackRes != 0) {
            Glide.with(getContext().getApplicationContext())
                    .asBitmap()
                    .disallowHardwareConfig()
                    .load(fallbackRes)
                    .centerCrop()
                    .into(activeGlideTarget);
        }
    }

    private void loadFallbackResource(int fallbackRes, int targetPx) {
        if (!isContextValid(getContext())) {
            return;
        }
        clearGlideTarget();
        activeGlideTarget = new CustomTarget<Bitmap>(targetPx, targetPx) {
            @Override
            public void onResourceReady(
                    @NonNull Bitmap resource,
                    @Nullable Transition<? super Bitmap> transition) {
                updatePortraitBitmap(resource);
                invalidate();
            }

            @Override
            public void onLoadCleared(@Nullable Drawable placeholder) {
            }
        };
        Glide.with(getContext().getApplicationContext())
                .asBitmap()
                .disallowHardwareConfig()
                .load(fallbackRes)
                .centerCrop()
                .into(activeGlideTarget);
    }

    private void ensureShaders(int w, int h) {
        if (cachedW == w && cachedH == h && cachedTheme == theme && cachedIncoming == isIncoming) {
            return;
        }
        cachedW = w;
        cachedH = h;
        cachedTheme = theme;
        cachedIncoming = isIncoming;
        cachedBgShader = null;
        cachedGlowShader = null;

        switch (theme) {
            case DEFAULT:
                cachedBgShader = new LinearGradient(
                        0f, 0f, 0f, h,
                        new int[]{0xFF282B3A, 0xFF1E2230, 0xFF141722},
                        new float[]{0f, 0.55f, 1f},
                        Shader.TileMode.CLAMP);
                cachedGlowShader = new RadialGradient(
                        w * 0.5f, h * 0.25f, Math.max(1f, w * 0.7f),
                        0x3058628E, 0x0058628E, Shader.TileMode.CLAMP);
                break;

            case CRIMSON_HEXAGON:
                cachedBgShader = new LinearGradient(
                        0f, 0f, 0f, h,
                        new int[]{0xFF8C0B1B, 0xFF6B0713, 0xFF3E030A, 0xFF2B0207},
                        new float[]{0f, 0.36f, 0.74f, 1f},
                        Shader.TileMode.CLAMP);
                cachedGlowShader = new RadialGradient(
                        w * 0.50f, h * 0.42f, Math.max(1f, w * 0.50f),
                        new int[]{0x88FF4769, 0x33D9183B, 0x00D9183B},
                        new float[]{0f, 0.58f, 1f},
                        Shader.TileMode.CLAMP);
                break;

            case NOIR_WAVE:
                cachedBgShader = new LinearGradient(
                        0f, h * 0.46f, 0f, h,
                        new int[]{0xFF232426, 0xFF17181A, 0xFF0D0E10},
                        new float[]{0f, 0.45f, 1f},
                        Shader.TileMode.CLAMP);
                break;

            case PASTEL_BLOOM:
                cachedBgShader = new LinearGradient(
                        0f, 0f, w * 0.65f, h,
                        new int[]{0xFFFCE3F2, 0xFFF2DDFB, 0xFFE0D2FE, 0xFFC8BEFB},
                        new float[]{0f, 0.34f, 0.68f, 1f},
                        Shader.TileMode.CLAMP);
                break;

            case ORBITAL_DARK:
                cachedBgShader = new LinearGradient(
                        0f, 0f, 0f, h,
                        new int[]{0xFF23252A, 0xFF1B1C20, 0xFF15161A},
                        new float[]{0f, 0.55f, 1f},
                        Shader.TileMode.CLAMP);
                break;

            case MIDNIGHT_GLASS:
                cachedBgShader = new LinearGradient(
                        0f, 0f, w * 0.7f, h,
                        new int[]{0xFF2B313A, 0xFF181B21, 0xFF0E1014},
                        new float[]{0f, 0.5f, 1f},
                        Shader.TileMode.CLAMP);
                break;

            case AMBER_HORIZON:
                cachedBgShader = new LinearGradient(
                        0f, h * 0.36f, 0f, h,
                        new int[]{0x001B0202, 0xCC1E0303, 0xF7160202, 0xFF140202},
                        new float[]{0f, 0.32f, 0.58f, 1f},
                        Shader.TileMode.CLAMP);
                break;

            case NEON_CYBER:
                cachedBgShader = new SweepGradient(
                        w * 0.5f, h * 0.5f,
                        new int[]{0xFF00E5FF, 0xFF7B61FF, 0xFFF725B8, 0xFF00E5FF},
                        null);
                break;

            case RAINBOW_BLOOM:
                cachedBgShader = new LinearGradient(
                        0f, 0f, 0f, h,
                        new int[]{0xFF282828, 0xFF565656, 0xFF8C8C8C, 0xFFA2A2A2},
                        new float[]{0f, 0.35f, 0.72f, 1f},
                        Shader.TileMode.CLAMP);
                cachedGlowShader = new SweepGradient(
                        w * 0.5f, h * 0.5f,
                        new int[]{0xFFFF006E, 0xFFFF3B30, 0xFFFF9500, 0xFFC5F018, 0xFF34C759, 0xFF00E5FF, 0xFF7B2CBF, 0xFFFF006E},
                        null);
                break;

            default:
                break;
        }
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        ensureShaders(w, h);

        switch (theme) {
            case DEFAULT:
                drawDefaultBackdrop(canvas, w, h);
                break;
            case CRIMSON_HEXAGON:
                drawCrimsonHexagon(canvas, w, h);
                break;
            case NOIR_WAVE:
                drawNoirWave(canvas, w, h);
                break;
            case SUNNY_ARC:
                drawSunnyArc(canvas, w, h);
                break;
            case PRISM_MOSAIC:
                drawPrismMosaic(canvas, w, h);
                break;
            case SCARLET_RIPPLE:
                drawScarletRipple(canvas, w, h);
                break;
            case HONEYCOMB_WHITE:
                drawHoneycombWhite(canvas, w, h);
                break;
            case PASTEL_BLOOM:
                drawPastelBloom(canvas, w, h);
                break;
            case ORBITAL_DARK:
                drawOrbitalDark(canvas, w, h);
                break;
            case FROSTED_GLASS:
                drawFrostedGlass(canvas, w, h);
                break;
            case NEUMORPHIC_WHITE:
                drawNeumorphicWhite(canvas, w, h);
                break;
            case MIDNIGHT_GLASS:
                drawMidnightGlass(canvas, w, h);
                break;
            case AMBER_HORIZON:
                drawAmberHorizon(canvas, w, h);
                break;
            case WHITE_SIDE_DOCK:
                drawWhiteSideDock(canvas, w, h);
                break;
            case NEON_CYBER:
                drawNeonCyber(canvas, w, h);
                break;
            case RAINBOW_BLOOM:
                drawRainbowBloom(canvas, w, h);
                break;
            case AMOLED_PURE:
                drawAmoledPure(canvas, w, h);
                break;
        }
    }

    private void drawDefaultBackdrop(@NonNull Canvas canvas, int w, int h) {
        fillPaint.setShader(cachedBgShader);
        canvas.drawRect(0, 0, w, h, fillPaint);
        fillPaint.setShader(cachedGlowShader);
        canvas.drawRect(0, 0, w, h, fillPaint);
        fillPaint.setShader(null);
    }

    private void drawCrimsonHexagon(@NonNull Canvas canvas, int w, int h) {
        fillPaint.setShader(cachedBgShader);
        canvas.drawRect(0, 0, w, h, fillPaint);

        float cx = w * 0.50f;
        float cy = h * 0.42f;

        // Soft radial neon crimson aura behind hexagon
        fillPaint.setShader(cachedGlowShader);
        canvas.drawCircle(cx, cy, w * 0.50f, fillPaint);
        fillPaint.setShader(null);

        // Subtle dark crimson chevron panel at the bottom
        workPath.reset();
        workPath.moveTo(0f, h * 0.71f);
        workPath.lineTo(w * 0.50f, h * 0.65f);
        workPath.lineTo(w, h * 0.71f);
        workPath.lineTo(w, h);
        workPath.lineTo(0f, h);
        workPath.close();
        fillPaint.setColor(0x661C0105);
        canvas.drawPath(workPath, fillPaint);

        // Floating faceted ruby hearts
        float heartScale = w / 360f;
        drawFacetedHeart(canvas, w * 0.20f, h * 0.25f, 18f * heartScale, -18f, 0.72f);
        drawFacetedHeart(canvas, w * 0.80f, h * 0.28f, 15f * heartScale, 20f, 0.65f);
        drawFacetedHeart(canvas, w * 0.23f, h * 0.56f, 14f * heartScale, -22f, 0.58f);
        drawFacetedHeart(canvas, w * 0.79f, h * 0.56f, 19f * heartScale, 14f, 0.74f);

        // Concentric rounded hexagon rings
        float hexR = w * 0.305f;
        float cornerR = hexR * 0.22f;
        PathEffect cornerEffect = new CornerPathEffect(cornerR);

        strokePaint.setPathEffect(cornerEffect);
        strokePaint.setStrokeWidth(Math.max(1f, w * 0.004f));
        strokePaint.setColor(0x45FF7594);
        buildHexagonPath(workPath, cx, cy, hexR * 1.19f, true);
        canvas.drawPath(workPath, strokePaint);

        strokePaint.setColor(0x28FF7594);
        buildHexagonPath(workPath, cx, cy, hexR * 1.38f, true);
        canvas.drawPath(workPath, strokePaint);

        // Inner glowing hexagon rim (hardware-safe multi-pass glow)
        buildHexagonPath(clipPath, cx, cy, hexR, true);
        strokePaint.setPathEffect(cornerEffect);
        strokePaint.setStrokeWidth(Math.max(4f, w * 0.055f));
        strokePaint.setColor(0x2EFF3B66);
        canvas.drawPath(clipPath, strokePaint);
        strokePaint.setStrokeWidth(Math.max(2.5f, w * 0.025f));
        strokePaint.setColor(0x66FF4268);
        canvas.drawPath(clipPath, strokePaint);
        strokePaint.setPathEffect(null);

        // Rounded clip path for the portrait inside the hexagon
        buildHexagonPath(clipPath, cx, cy, hexR, true);
        clipPath.setFillType(Path.FillType.WINDING);
        // Bake the corner effect into a smooth rounded hexagon by clipping on a rounded rect/path
        Path roundedHex = createRoundedHexagonPath(cx, cy, hexR, cornerR);
        drawBitmapInPath(canvas, roundedHex, cx - hexR, cy - hexR, hexR * 2f, hexR * 2f, false);

        strokePaint.setPathEffect(cornerEffect);
        strokePaint.setStrokeWidth(Math.max(1.5f, w * 0.007f));
        strokePaint.setColor(0xCCFF6F8E);
        buildHexagonPath(workPath, cx, cy, hexR, true);
        canvas.drawPath(workPath, strokePaint);
        strokePaint.setPathEffect(null);
    }

    private void drawFacetedHeart(
            @NonNull Canvas canvas,
            float cx,
            float cy,
            float r,
            float rotationDeg,
            float alpha) {
        canvas.save();
        canvas.translate(cx, cy);
        canvas.rotate(rotationDeg);

        int a1 = Math.round(alpha * 210);
        int a2 = Math.round(alpha * 160);
        int a3 = Math.round(alpha * 235);

        // Facet 1 (top-left lobe)
        workPath.reset();
        workPath.moveTo(0f, -r * 0.25f);
        workPath.lineTo(-r * 0.55f, -r * 0.85f);
        workPath.lineTo(-r, -r * 0.20f);
        workPath.lineTo(0f, r * 0.15f);
        workPath.close();
        heartPaint.setColor(Color.argb(a1, 232, 34, 78));
        canvas.drawPath(workPath, heartPaint);

        // Facet 2 (top-right lobe)
        workPath.reset();
        workPath.moveTo(0f, -r * 0.25f);
        workPath.lineTo(r * 0.55f, -r * 0.85f);
        workPath.lineTo(r, -r * 0.20f);
        workPath.lineTo(0f, r * 0.15f);
        workPath.close();
        heartPaint.setColor(Color.argb(a3, 255, 76, 120));
        canvas.drawPath(workPath, heartPaint);

        // Facet 3 (bottom-left)
        workPath.reset();
        workPath.moveTo(-r, -r * 0.20f);
        workPath.lineTo(0f, r * 0.15f);
        workPath.lineTo(0f, r * 0.95f);
        workPath.close();
        heartPaint.setColor(Color.argb(a2, 178, 16, 52));
        canvas.drawPath(workPath, heartPaint);

        // Facet 4 (bottom-right)
        workPath.reset();
        workPath.moveTo(r, -r * 0.20f);
        workPath.lineTo(0f, r * 0.15f);
        workPath.lineTo(0f, r * 0.95f);
        workPath.close();
        heartPaint.setColor(Color.argb(a1, 212, 26, 70));
        canvas.drawPath(workPath, heartPaint);

        canvas.restore();
    }

    private void drawNoirWave(@NonNull Canvas canvas, int w, int h) {
        fillPaint.setShader(null);
        fillPaint.setColor(0xFF0F1012);
        canvas.drawRect(0, 0, w, h, fillPaint);

        // Full-bleed top portrait (~58% height)
        if (portraitBitmap != null) {
            drawBitmapCenterCrop(canvas, portraitBitmap, 0f, 0f, w, h * 0.60f, false);
        }

        // Bottom organic wave shape with subtle top shadow + textured grain
        workPath.reset();
        workPath.moveTo(0f, h * 0.535f);
        workPath.cubicTo(
                w * 0.22f, h * 0.455f,
                w * 0.44f, h * 0.575f,
                w * 0.72f, h * 0.525f);
        workPath.cubicTo(
                w * 0.85f, h * 0.500f,
                w * 0.93f, h * 0.465f,
                w, h * 0.475f);
        workPath.lineTo(w, h);
        workPath.lineTo(0f, h);
        workPath.close();

        // Subtle top drop shadow along wave edge (hardware-safe)
        canvas.save();
        canvas.translate(0f, -w * 0.012f);
        fillPaint.setColor(0x38000000);
        canvas.drawPath(workPath, fillPaint);
        canvas.restore();

        fillPaint.setShader(cachedBgShader);
        canvas.drawPath(workPath, fillPaint);
        fillPaint.setShader(null);

        // Subtle tactile matte grain texture inside the wave
        canvas.drawPath(workPath, grainPaint);
    }

    private void drawSunnyArc(@NonNull Canvas canvas, int w, int h) {
        // Darkened portrait top backdrop
        fillPaint.setShader(null);
        fillPaint.setColor(0xFF1B1508);
        canvas.drawRect(0, 0, w, h * 0.52f, fillPaint);
        if (portraitBitmap != null) {
            drawBitmapCenterCrop(canvas, portraitBitmap, 0f, 0f, w, h * 0.52f, true);
        }

        // Crisp white lower region separated by a concave arc with a bold black stroke
        float edgeY = h * 0.415f;
        float dipY = h * 0.505f;
        workPath.reset();
        workPath.moveTo(0f, edgeY);
        workPath.quadTo(w * 0.50f, dipY, w, edgeY);
        workPath.lineTo(w, h);
        workPath.lineTo(0f, h);
        workPath.close();

        fillPaint.setColor(Color.WHITE);
        canvas.drawPath(workPath, fillPaint);

        // Bold black curve separator
        workPath.reset();
        workPath.moveTo(-4f, edgeY);
        workPath.quadTo(w * 0.50f, dipY, w + 4f, edgeY);
        strokePaint.setColor(0xFF111214);
        strokePaint.setStrokeWidth(Math.max(2.5f, w * 0.018f));
        canvas.drawPath(workPath, strokePaint);

        // Centered circular avatar straddling the arc
        float cx = w * 0.50f;
        float cy = h * 0.44f;
        float r = w * 0.215f;

        fillPaint.setColor(0xFF111214);
        canvas.drawCircle(cx, cy, r + Math.max(3f, w * 0.022f), fillPaint);

        clipPath.reset();
        clipPath.addCircle(cx, cy, r, Path.Direction.CW);
        drawBitmapInPath(canvas, clipPath, cx - r, cy - r, r * 2f, r * 2f, false);
    }

    private void drawPrismMosaic(@NonNull Canvas canvas, int w, int h) {
        fillPaint.setShader(null);
        fillPaint.setColor(Color.WHITE);
        canvas.drawRect(0, 0, w, h, fillPaint);

        // Bounding region for the portrait aligned behind all tilted mosaic pieces
        float pLeft = w * 0.06f;
        float pTop = h * 0.04f;
        float pW = w * 0.88f;
        float pH = h * 0.49f;

        // 8 staggered tilted rectangular mosaic tiles (angle ~ -35 deg) matching Reference 4
        float[][] tiles = new float[][]{
                // {centerX_frac, centerY_frac, halfW_frac, halfH_frac}
                {0.34f, 0.125f, 0.18f, 0.055f},
                {0.55f, 0.185f, 0.21f, 0.072f},
                {0.20f, 0.255f, 0.17f, 0.068f},
                {0.68f, 0.265f, 0.14f, 0.055f},
                {0.46f, 0.305f, 0.17f, 0.088f},
                {0.18f, 0.395f, 0.22f, 0.082f},
                {0.66f, 0.385f, 0.20f, 0.068f},
                {0.37f, 0.448f, 0.18f, 0.065f}
        };

        float angleDeg = -34f;
        double rad = Math.toRadians(angleDeg);
        float cos = (float) Math.cos(rad);
        float sin = (float) Math.sin(rad);
        float cornerPx = Math.max(1.5f, w * 0.008f);

        clipPath.reset();
        for (float[] t : tiles) {
            float tx = w * t[0];
            float ty = h * t[1];
            float hw = w * t[2];
            float hh = h * t[3];
            Path tilePath = createRotatedRectPath(tx, ty, hw, hh, cos, sin, cornerPx);

            // Soft drop shadow per tile (hardware-safe)
            canvas.save();
            canvas.translate(0f, w * 0.008f);
            fillPaint.setColor(0x22000000);
            canvas.drawPath(tilePath, fillPaint);
            canvas.restore();

            clipPath.addPath(tilePath);
        }

        // Draw the unified portrait across all mosaic tiles
        drawBitmapInPath(canvas, clipPath, pLeft, pTop, pW, pH, false);

        // Crisp hairline border on each tile
        strokePaint.setColor(0x28000000);
        strokePaint.setStrokeWidth(Math.max(0.8f, w * 0.0025f));
        for (float[] t : tiles) {
            Path tilePath = createRotatedRectPath(
                    w * t[0], h * t[1], w * t[2], h * t[3], cos, sin, cornerPx);
            canvas.drawPath(tilePath, strokePaint);
        }
    }

    private void drawScarletRipple(@NonNull Canvas canvas, int w, int h) {
        // Dark charcoal base
        fillPaint.setShader(null);
        fillPaint.setColor(0xFF161618);
        canvas.drawRect(0, 0, w, h, fillPaint);

        // Concentric sweeping curved bands radiating from upper-right
        float originX = w * 0.86f;
        float originY = -h * 0.05f;
        float baseR = (float) Math.hypot(w, h) * 0.56f;

        fillPaint.setColor(0xFF3A081D);
        canvas.drawCircle(originX, originY, baseR * 1.12f, fillPaint);

        fillPaint.setColor(0xFF6B0B24);
        canvas.drawCircle(originX, originY, baseR * 0.99f, fillPaint);

        fillPaint.setColor(0xFFA60B26);
        canvas.drawCircle(originX, originY, baseR * 0.86f, fillPaint);

        fillPaint.setColor(0xFFF61D29);
        canvas.drawCircle(originX, originY, baseR * 0.72f, fillPaint);

        // Centered circular avatar with thick black border
        float cx = w * 0.50f;
        float cy = h * 0.36f;
        float r = w * 0.195f;

        fillPaint.setColor(0xFF101012);
        canvas.drawCircle(cx, cy, r + Math.max(3f, w * 0.020f), fillPaint);

        clipPath.reset();
        clipPath.addCircle(cx, cy, r, Path.Direction.CW);
        drawBitmapInPath(canvas, clipPath, cx - r, cy - r, r * 2f, r * 2f, false);
    }

    private void drawHoneycombWhite(@NonNull Canvas canvas, int w, int h) {
        fillPaint.setShader(null);
        fillPaint.setColor(Color.WHITE);
        canvas.drawRect(0, 0, w, h, fillPaint);

        // Honeycomb cluster of pointy-top hexagons in upper-right area
        float hexR = w * 0.195f;
        float dx = (float) (Math.sqrt(3.0) * hexR);
        float dy = hexR * 1.5f;
        float anchorX = w * 0.69f;
        float anchorY = h * 0.21f;

        // 7-cell cluster centered on upper-right (anchor + 5 neighbors matching Reference 6)
        float[][] offsets = new float[][]{
                {0f, 0f},          // center eye cell
                {-0.5f, -1f},      // top-left hair cell
                {0.5f, -1f},       // top-right hair cell
                {-1f, 0f},         // mid-left dark cell
                {1f, 0f},          // mid-right edge cell
                {-0.5f, 1f},       // bottom-left neck/shoulder cell
                {0.5f, 1f}         // bottom-right shoulder cell
        };

        float strokeW = Math.max(2f, w * 0.015f);
        clipPath.reset();

        // First draw outer soft shadows behind each hexagon tile (hardware-safe)
        for (float[] off : offsets) {
            float hx = anchorX + off[0] * dx;
            float hy = anchorY + off[1] * dy;
            buildHexagonPath(workPath, hx, hy, hexR, false);
            canvas.save();
            canvas.translate(-w * 0.005f, w * 0.010f);
            fillPaint.setColor(0x24000000);
            canvas.drawPath(workPath, fillPaint);
            canvas.restore();
            clipPath.addPath(workPath);
        }

        // Draw unified portrait clipped into the honeycomb cells
        float pLeft = w * 0.22f;
        float pTop = 0f;
        float pW = w * 0.82f;
        float pH = h * 0.44f;
        drawBitmapInPath(canvas, clipPath, pLeft, pTop, pW, pH, false);

        // Crisp thick white borders separating the honeycomb cells
        strokePaint.setColor(Color.WHITE);
        strokePaint.setStrokeWidth(strokeW);
        for (float[] off : offsets) {
            float hx = anchorX + off[0] * dx;
            float hy = anchorY + off[1] * dy;
            buildHexagonPath(workPath, hx, hy, hexR, false);
            canvas.drawPath(workPath, strokePaint);
        }
    }

    private void drawPastelBloom(@NonNull Canvas canvas, int w, int h) {
        fillPaint.setShader(cachedBgShader);
        canvas.drawRect(0, 0, w, h, fillPaint);
        fillPaint.setShader(null);

        // Soft luminous blurred pastel orbs
        fillPaint.setColor(0x55FFFFFF);
        canvas.drawCircle(w * 0.18f, h * 0.58f, w * 0.26f, fillPaint);
        fillPaint.setColor(0x38FFFFFF);
        canvas.drawCircle(w * 0.85f, h * 0.28f, w * 0.30f, fillPaint);
        fillPaint.setColor(0x45E5D9FF);
        canvas.drawCircle(w * 0.55f, h * 0.78f, w * 0.32f, fillPaint);

        // Centered circular avatar
        float cx = w * 0.50f;
        float cy = isIncoming ? h * 0.435f : h * 0.365f;
        float r = w * 0.245f;

        fillPaint.setColor(0x448E7CC3);
        canvas.drawCircle(cx, cy + w * 0.010f, r + w * 0.018f, fillPaint);

        clipPath.reset();
        clipPath.addCircle(cx, cy, r, Path.Direction.CW);
        drawBitmapInPath(canvas, clipPath, cx - r, cy - r, r * 2f, r * 2f, false);
    }

    private void drawOrbitalDark(@NonNull Canvas canvas, int w, int h) {
        fillPaint.setShader(cachedBgShader);
        canvas.drawRect(0, 0, w, h, fillPaint);
        fillPaint.setShader(null);

        float cx = w * 0.50f;
        if (isIncoming) {
            float cy = h * 0.435f;
            float outerR = w * 0.37f;
            float midR = w * 0.30f;

            // Sculpted concentric dark orbital track
            fillPaint.setColor(0x66000000);
            canvas.drawCircle(cx, cy + w * 0.008f, outerR + w * 0.014f, fillPaint);
            fillPaint.setColor(0xFF25272D);
            canvas.drawCircle(cx, cy, outerR, fillPaint);

            fillPaint.setColor(0xFF2B2D34);
            canvas.drawCircle(cx, cy, midR, fillPaint);

            // Keyhole extension curving down around the Accept button slot
            float acceptY = cy + w * 0.37f;
            float keyholeR = w * 0.135f;
            fillPaint.setColor(0xFF25272D);
            canvas.drawCircle(cx, acceptY, keyholeR, fillPaint);

            // Subtle dark bottom sheet behind 3 bottom buttons (matching Reference 2)
            workRect.set(0f, h * 0.78f, w, h + w * 0.05f);
            fillPaint.setColor(0xFF1A1B20);
            canvas.drawRoundRect(workRect, w * 0.06f, w * 0.06f, fillPaint);

            // 11 subtle glowing lavender LED dots around the orbital arc
            float dotOrbitR = w * 0.255f;
            float dotR = Math.max(1.5f, w * 0.007f);
            for (int i = 0; i < 11; i++) {
                float angleDeg = -218f + i * (256f / 10f);
                double rad = Math.toRadians(angleDeg);
                float dx = cx + (float) (dotOrbitR * Math.cos(rad));
                float dy = cy + (float) (dotOrbitR * Math.sin(rad));
                fillPaint.setColor(0x48BA84FF);
                canvas.drawCircle(dx, dy, dotR * 2.4f, fillPaint);
                fillPaint.setColor(0xFFEBD9FF);
                canvas.drawCircle(dx, dy, dotR, fillPaint);
            }

            // Inner circular portrait
            float avatarR = w * 0.145f;
            fillPaint.setColor(0xFF1A1B20);
            canvas.drawCircle(cx, cy, avatarR + w * 0.014f, fillPaint);
            clipPath.reset();
            clipPath.addCircle(cx, cy, avatarR, Path.Direction.CW);
            drawBitmapInPath(canvas, clipPath, cx - avatarR, cy - avatarR, avatarR * 2f, avatarR * 2f, false);
        } else {
            float cy = h * 0.265f;
            float avatarR = w * 0.125f;
            fillPaint.setColor(0x66000000);
            canvas.drawCircle(cx, cy + w * 0.008f, avatarR + w * 0.022f, fillPaint);
            fillPaint.setColor(0xFF2A2C32);
            canvas.drawCircle(cx, cy, avatarR + w * 0.012f, fillPaint);
            clipPath.reset();
            clipPath.addCircle(cx, cy, avatarR, Path.Direction.CW);
            drawBitmapInPath(canvas, clipPath, cx - avatarR, cy - avatarR, avatarR * 2f, avatarR * 2f, false);
        }
    }

    private void drawFrostedGlass(@NonNull Canvas canvas, int w, int h) {
        fillPaint.setShader(null);
        fillPaint.setColor(0xFF261E1A);
        canvas.drawRect(0, 0, w, h, fillPaint);
        if (portraitBitmap != null) {
            drawBitmapCenterCrop(canvas, portraitBitmap, 0f, 0f, w, h, false);
        }

        Bitmap blurSrc = blurredBitmap != null ? blurredBitmap : portraitBitmap;

        // Translucent frosted glass info card with blurred portrait backdrop
        float top = h * (isIncoming ? 0.50f : 0.37f);
        float bottom = h * (isIncoming ? 0.775f : 0.615f);
        workRect.set(w * 0.075f, top, w * 0.925f, bottom);
        float cr = w * 0.048f;

        if (blurSrc != null) {
            clipPath.reset();
            clipPath.addRoundRect(workRect, cr, cr, Path.Direction.CW);
            canvas.save();
            canvas.clipPath(clipPath);
            drawBitmapCenterCrop(canvas, blurSrc, 0f, 0f, w, h, false);
            canvas.restore();
        }

        fillPaint.setShader(new LinearGradient(
                0f, top, 0f, bottom,
                new int[]{0x58D6CCC4, 0x429A8E86},
                null,
                Shader.TileMode.CLAMP));
        canvas.drawRoundRect(workRect, cr, cr, fillPaint);
        fillPaint.setShader(null);

        workPath.reset();
        workPath.addRoundRect(workRect, cr, cr, Path.Direction.CW);
        canvas.drawPath(workPath, grainPaint);

        // Subtle horizontal divider inside glass card under status
        float divY = top + (bottom - top) * 0.27f;
        strokePaint.setColor(0x44FFFFFF);
        strokePaint.setStrokeWidth(Math.max(1f, w * 0.0025f));
        canvas.drawLine(workRect.left + w * 0.06f, divY, workRect.right - w * 0.06f, divY, strokePaint);

        // Crisp glass rim
        strokePaint.setColor(0x70FFFFFF);
        strokePaint.setStrokeWidth(Math.max(1f, w * 0.003f));
        canvas.drawRoundRect(workRect, cr, cr, strokePaint);

        // Draw blurred portrait circles behind bottom frosted control buttons so buttons show real blur!
        if (blurSrc != null) {
            if (!frostedButtonSpots.isEmpty()) {
                for (RectF spot : frostedButtonSpots) {
                    float btnR = Math.min(spot.width(), spot.height()) * 0.5f;
                    if (btnR > 1f) {
                        drawBlurredGlassSpot(canvas, blurSrc, w, h, spot.centerX(), spot.centerY(), btnR);
                    }
                }
            } else {
                float btnR = w * 0.082f;
                if (isIncoming) {
                    float by = h - Math.max(w * 0.145f, bottom * 0.08f);
                    drawBlurredGlassSpot(canvas, blurSrc, w, h, w * 0.39f, by, btnR);
                    drawBlurredGlassSpot(canvas, blurSrc, w, h, w * 0.61f, by, btnR);
                } else {
                    float r1Y = h * 0.695f;
                    float r2Y = h * 0.835f;
                    drawBlurredGlassSpot(canvas, blurSrc, w, h, w * 0.27f, r1Y, btnR);
                    drawBlurredGlassSpot(canvas, blurSrc, w, h, w * 0.50f, r1Y, btnR);
                    drawBlurredGlassSpot(canvas, blurSrc, w, h, w * 0.73f, r1Y, btnR);
                    drawBlurredGlassSpot(canvas, blurSrc, w, h, w * 0.50f, r2Y, btnR);
                }
            }
        }
    }

    private void drawBlurredGlassSpot(
            @NonNull Canvas canvas,
            @NonNull Bitmap blurSrc,
            int w,
            int h,
            float cx,
            float cy,
            float r) {
        clipPath.reset();
        clipPath.addCircle(cx, cy, r, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(clipPath);
        drawBitmapCenterCrop(canvas, blurSrc, 0f, 0f, w, h, false);
        canvas.restore();
    }

    private void drawNeumorphicWhite(@NonNull Canvas canvas, int w, int h) {
        fillPaint.setShader(null);
        fillPaint.setColor(0xFFE4E7EE);
        canvas.drawRect(0, 0, w, h, fillPaint);

        float cx = w * 0.50f;
        float cy = isIncoming ? h * 0.27f : h * 0.23f;
        float rOuter = w * (isIncoming ? 0.305f : 0.245f);
        float rMid = w * (isIncoming ? 0.215f : 0.175f);
        float rAvatar = w * (isIncoming ? 0.132f : 0.125f);

        // Outer raised neumorphic ring
        drawNeumorphicCircle(canvas, cx, cy, rOuter, w);
        drawNeumorphicCircle(canvas, cx, cy, rMid, w);

        // Subtle recessed ring around avatar
        fillPaint.setColor(0xFFD5DAE6);
        canvas.drawCircle(cx, cy, rAvatar + w * 0.012f, fillPaint);
        clipPath.reset();
        clipPath.addCircle(cx, cy, rAvatar, Path.Direction.CW);
        drawBitmapInPath(canvas, clipPath, cx - rAvatar, cy - rAvatar, rAvatar * 2f, rAvatar * 2f, false);

        if (isIncoming) {
            // Hexagonal chamfered neumorphic bezel behind Slide to Answer
            float hexCenterY = h * 0.855f;
            float halfW = w * 0.38f;
            float halfH = w * 0.095f;
            float bevel = halfH * 0.72f;
            workPath.reset();
            workPath.moveTo(cx - halfW + bevel, hexCenterY - halfH);
            workPath.lineTo(cx + halfW - bevel, hexCenterY - halfH);
            workPath.lineTo(cx + halfW, hexCenterY);
            workPath.lineTo(cx + halfW - bevel, hexCenterY + halfH);
            workPath.lineTo(cx - halfW + bevel, hexCenterY + halfH);
            workPath.lineTo(cx - halfW, hexCenterY);
            workPath.close();

            canvas.save();
            canvas.translate(-w * 0.010f, -w * 0.010f);
            fillPaint.setColor(0xEEFFFFFF);
            canvas.drawPath(workPath, fillPaint);
            canvas.restore();
            canvas.save();
            canvas.translate(w * 0.012f, w * 0.014f);
            fillPaint.setColor(0x888E99AF);
            canvas.drawPath(workPath, fillPaint);
            canvas.restore();
            fillPaint.setColor(0xFFDCE1EC);
            canvas.drawPath(workPath, fillPaint);
            strokePaint.setColor(0x668B96AC);
            strokePaint.setStrokeWidth(Math.max(1.2f, w * 0.004f));
            canvas.drawPath(workPath, strokePaint);
        }
    }

    private void drawNeumorphicCircle(@NonNull Canvas canvas, float cx, float cy, float r, int w) {
        fillPaint.setColor(0xD0FFFFFF);
        canvas.drawCircle(cx - w * 0.010f, cy - w * 0.010f, r, fillPaint);
        fillPaint.setColor(0x55B2BACB);
        canvas.drawCircle(cx + w * 0.010f, cy + w * 0.012f, r, fillPaint);
        fillPaint.setColor(0xFFE6E9F0);
        canvas.drawCircle(cx, cy, r, fillPaint);
    }

    private void drawMidnightGlass(@NonNull Canvas canvas, int w, int h) {
        fillPaint.setShader(cachedBgShader);
        canvas.drawRect(0, 0, w, h, fillPaint);
        fillPaint.setShader(null);

        // Soft background bokeh circles
        fillPaint.setColor(0x18FFFFFF);
        canvas.drawCircle(w * 0.16f, h * 0.42f, w * 0.24f, fillPaint);
        fillPaint.setColor(0x1298A2B3);
        canvas.drawCircle(w * 0.86f, h * 0.20f, w * 0.28f, fillPaint);
        fillPaint.setColor(0x14FFFFFF);
        canvas.drawCircle(w * 0.78f, h * 0.72f, w * 0.22f, fillPaint);

        // Tall dark frosted card
        float cardTop = h * 0.105f;
        float cardBottom = h * 0.775f;
        workRect.set(w * 0.095f, cardTop, w * 0.905f, cardBottom);
        float cr = w * 0.068f;

        fillPaint.setColor(0x40000000);
        workRect.offset(0f, w * 0.012f);
        canvas.drawRoundRect(workRect, cr, cr, fillPaint);
        workRect.offset(0f, -w * 0.012f);

        fillPaint.setShader(new LinearGradient(
                0f, cardTop, 0f, cardBottom,
                new int[]{0x32FFFFFF, 0x1AFFFFFF},
                null,
                Shader.TileMode.CLAMP));
        canvas.drawRoundRect(workRect, cr, cr, fillPaint);
        fillPaint.setShader(null);

        strokePaint.setColor(0x28FFFFFF);
        strokePaint.setStrokeWidth(Math.max(1f, w * 0.003f));
        canvas.drawRoundRect(workRect, cr, cr, strokePaint);

        // Circular avatar inside card
        float cx = w * 0.50f;
        float cy = isIncoming ? h * 0.27f : h * 0.435f;
        float avatarR = w * 0.18f;
        clipPath.reset();
        clipPath.addCircle(cx, cy, avatarR, Path.Direction.CW);
        drawBitmapInPath(canvas, clipPath, cx - avatarR, cy - avatarR, avatarR * 2f, avatarR * 2f, false);
    }

    private void drawAmberHorizon(@NonNull Canvas canvas, int w, int h) {
        fillPaint.setShader(null);
        fillPaint.setColor(0xFF140202);
        canvas.drawRect(0, 0, w, h, fillPaint);
        if (portraitBitmap != null) {
            drawBitmapCenterCrop(canvas, portraitBitmap, 0f, 0f, w, h * 0.72f, false);
        }
        fillPaint.setShader(cachedBgShader);
        canvas.drawRect(0, 0, w, h, fillPaint);
        fillPaint.setShader(null);
    }

    private void drawWhiteSideDock(@NonNull Canvas canvas, int w, int h) {
        fillPaint.setShader(null);
        fillPaint.setColor(0xFFECEEF2);
        canvas.drawRect(0, 0, w, h, fillPaint);

        if (isIncoming) {
            float cx = w * 0.50f;
            float cy = h * 0.275f;
            float outerR = w * 0.28f;
            float avatarR = w * 0.225f;

            drawNeumorphicCircle(canvas, cx, cy, outerR, w);
            clipPath.reset();
            clipPath.addCircle(cx, cy, avatarR, Path.Direction.CW);
            drawBitmapInPath(canvas, clipPath, cx - avatarR, cy - avatarR, avatarR * 2f, avatarR * 2f, false);
        } else {
            // Left-edge docked large avatar with crisp red inner ring
            float cx = w * 0.14f;
            float cy = h * 0.455f;
            float outerR = w * 0.385f;
            float redRingR = w * 0.328f;
            float avatarR = w * 0.312f;

            drawNeumorphicCircle(canvas, cx, cy, outerR, w);

            strokePaint.setColor(0xFFE53935);
            strokePaint.setStrokeWidth(Math.max(1.5f, w * 0.007f));
            canvas.drawCircle(cx, cy, redRingR, strokePaint);

            clipPath.reset();
            clipPath.addCircle(cx, cy, avatarR, Path.Direction.CW);
            drawBitmapInPath(canvas, clipPath, cx - avatarR, cy - avatarR, avatarR * 2f, avatarR * 2f, false);
        }
    }

    private void drawNeonCyber(@NonNull Canvas canvas, int w, int h) {
        // Futuristic synthwave highway sunset backdrop
        float horizonY = h * 0.355f;
        fillPaint.setShader(new LinearGradient(
                0f, 0f, 0f, horizonY,
                new int[]{0xFF0A163C, 0xFF172C68, 0xFFB8326A, 0xFFFF7A4C},
                new float[]{0f, 0.45f, 0.80f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawRect(0f, 0f, w, horizonY, fillPaint);
        fillPaint.setShader(null);

        // Dark night asphalt road below horizon
        fillPaint.setShader(new LinearGradient(
                0f, horizonY, 0f, h,
                new int[]{0xFF110C24, 0xFF070712, 0xFF04040A},
                new float[]{0f, 0.45f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawRect(0f, horizonY, w, h, fillPaint);
        fillPaint.setShader(null);

        // Glowing horizon sunset bloom
        fillPaint.setShader(new RadialGradient(
                w * 0.50f, horizonY, w * 0.55f,
                new int[]{0x88FF6C5C, 0x33D9328E, 0x00110C24},
                new float[]{0f, 0.5f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawCircle(w * 0.50f, horizonY, w * 0.55f, fillPaint);
        fillPaint.setShader(null);

        // Glowing cyan highway perspective light trails curving toward center
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        for (int i = -2; i <= 2; i++) {
            if (i == 0) {
                continue;
            }
            float startX = w * (0.50f + i * 0.20f);
            workPath.reset();
            workPath.moveTo(startX, h);
            workPath.quadTo(w * (0.50f + i * 0.05f), h * 0.54f, w * 0.50f, horizonY + h * 0.02f);

            strokePaint.setColor(0x441CD8FF);
            strokePaint.setStrokeWidth(Math.max(4f, w * 0.026f));
            canvas.drawPath(workPath, strokePaint);

            strokePaint.setColor(0xDD6CF0FF);
            strokePaint.setStrokeWidth(Math.max(1.5f, w * 0.007f));
            canvas.drawPath(workPath, strokePaint);
        }

        // Sleek rear-view sports car silhouette + glowing crimson-magenta tail lights
        float carCx = w * 0.50f;
        float carCy = h * 0.515f;
        float carW = w * 0.24f;
        float carH = w * 0.095f;

        // Magenta rear road glow under car
        fillPaint.setShader(new RadialGradient(
                carCx, carCy + carH * 1.4f, carW * 1.4f,
                new int[]{0x88FF1E6E, 0x22FF1E6E, 0x00000000},
                null,
                Shader.TileMode.CLAMP));
        canvas.drawCircle(carCx, carCy + carH * 1.4f, carW * 1.4f, fillPaint);
        fillPaint.setShader(null);

        // Car body silhouette
        workPath.reset();
        workPath.moveTo(carCx - carW * 0.55f, carCy + carH * 0.55f);
        workPath.lineTo(carCx - carW * 0.45f, carCy - carH * 0.15f);
        workPath.lineTo(carCx - carW * 0.28f, carCy - carH * 0.55f);
        workPath.lineTo(carCx + carW * 0.28f, carCy - carH * 0.55f);
        workPath.lineTo(carCx + carW * 0.45f, carCy - carH * 0.15f);
        workPath.lineTo(carCx + carW * 0.55f, carCy + carH * 0.55f);
        workPath.close();
        fillPaint.setColor(0xFF0A0D18);
        canvas.drawPath(workPath, fillPaint);

        // Tail lights
        fillPaint.setColor(0xFFFF2448);
        workRect.set(carCx - carW * 0.44f, carCy, carCx - carW * 0.22f, carCy + carH * 0.14f);
        canvas.drawRoundRect(workRect, 4f, 4f, fillPaint);
        workRect.set(carCx + carW * 0.22f, carCy, carCx + carW * 0.44f, carCy + carH * 0.14f);
        canvas.drawRoundRect(workRect, 4f, 4f, fillPaint);

        // Softened dimmed overlay during ongoing call (matches Reference 14)
        if (!isIncoming) {
            fillPaint.setColor(0x78090B16);
            canvas.drawRect(0f, 0f, w, h, fillPaint);
        }

        // Animated cyan-to-magenta neon perimeter border frame
        float borderStroke = Math.max(3.5f, w * 0.025f);
        float inset = borderStroke * 0.5f;
        workRect.set(inset, inset, w - inset, h - inset);
        float borderR = w * 0.065f;
        if (cachedBgShader != null) {
            sweepMatrix.setRotate(edgeAnimPhase, w * 0.5f, h * 0.5f);
            cachedBgShader.setLocalMatrix(sweepMatrix);
        }
        strokePaint.setShader(cachedBgShader);
        strokePaint.setAlpha(95);
        strokePaint.setStrokeWidth(borderStroke * 1.9f);
        canvas.drawRoundRect(workRect, borderR, borderR, strokePaint);
        strokePaint.setAlpha(255);
        strokePaint.setStrokeWidth(borderStroke);
        canvas.drawRoundRect(workRect, borderR, borderR, strokePaint);
        strokePaint.setShader(null);
    }

    private void drawRainbowBloom(@NonNull Canvas canvas, int w, int h) {
        fillPaint.setShader(cachedBgShader);
        canvas.drawRect(0f, 0f, w, h, fillPaint);
        fillPaint.setShader(null);

        // Soft studio glow behind the lupine flower cluster
        fillPaint.setShader(new RadialGradient(
                w * 0.42f, h * 0.56f, Math.max(1f, w * 0.58f),
                new int[]{0x44FFFFFF, 0x18FFFFFF, 0x00FFFFFF},
                new float[]{0f, 0.55f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawCircle(w * 0.42f, h * 0.56f, w * 0.58f, fillPaint);
        fillPaint.setShader(null);

        // Main green flower stem curving gracefully from bottom-center to upper-left
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        workPath.reset();
        workPath.moveTo(w * 0.47f, h * 0.92f);
        workPath.quadTo(w * 0.43f, h * 0.58f, w * 0.11f, h * 0.27f);
        strokePaint.setColor(0xFF4F7A1C);
        strokePaint.setStrokeWidth(Math.max(4f, w * 0.036f));
        canvas.drawPath(workPath, strokePaint);
        strokePaint.setColor(0xFF8BC34A);
        strokePaint.setStrokeWidth(Math.max(2f, w * 0.018f));
        canvas.drawPath(workPath, strokePaint);

        // Green palmate leaves extending lower-right
        drawLeafBlade(canvas, w * 0.48f, h * 0.78f, w * 0.84f, h * 0.65f, w * 0.055f, 0xFF6DA62B, 0xFF8ED13E);
        drawLeafBlade(canvas, w * 0.50f, h * 0.81f, w * 0.80f, h * 0.74f, w * 0.048f, 0xFF53841F, 0xFF7CB832);
        drawLeafBlade(canvas, w * 0.45f, h * 0.84f, w * 0.34f, h * 0.91f, w * 0.045f, 0xFF53841F, 0xFF7CB832);

        // Layered lupine florets along the stem curve (golden-cream buds at tip -> vivid violet-purple lower petals)
        int tiers = 22;
        for (int i = 0; i <= tiers; i++) {
            float t = i / (float) tiers;
            float inv = 1f - t;
            // Quadratic Bezier point along the stem
            float sx = inv * inv * (w * 0.11f) + 2f * inv * t * (w * 0.43f) + t * t * (w * 0.47f);
            float sy = inv * inv * (h * 0.27f) + 2f * inv * t * (h * 0.58f) + t * t * (h * 0.92f);

            float sizeScale = 0.38f + 0.88f * (float) Math.sin(Math.min(1f, t * 1.15f) * Math.PI * 0.68f);
            float petalR = w * 0.046f * sizeScale;
            int shadowColor = t < 0.24f ? 0xFF8C7A2B : 0xFF3E1268;
            int mainPurple = t < 0.20f ? 0xFFF2D272 : (t < 0.36f ? 0xFF9C66D6 : 0xFF6E22B5);
            int highlightCream = t < 0.22f ? 0xFFFFF8DC : (t < 0.55f ? 0xFFEAD9FF : 0xFFD2A8FF);

            int florets = t < 0.18f ? 2 : 4;
            for (int f = 0; f < florets; f++) {
                float angle = (f - (florets - 1) * 0.5f) * 0.75f + (i % 2 == 0 ? 0.22f : -0.18f);
                float fx = sx + (float) Math.sin(angle) * petalR * 1.15f;
                float fy = sy + (float) Math.cos(angle) * petalR * 0.45f;

                fillPaint.setColor(shadowColor);
                canvas.drawCircle(fx, fy + petalR * 0.18f, petalR * 0.92f, fillPaint);

                fillPaint.setColor(mainPurple);
                canvas.save();
                canvas.translate(fx, fy);
                canvas.rotate((float) Math.toDegrees(angle) * 0.6f);
                workRect.set(-petalR * 0.82f, -petalR * 1.12f, petalR * 0.82f, petalR * 0.72f);
                canvas.drawOval(workRect, fillPaint);

                fillPaint.setColor(highlightCream);
                workRect.set(-petalR * 0.46f, -petalR * 1.05f, petalR * 0.46f, -petalR * 0.15f);
                canvas.drawOval(workRect, fillPaint);
                canvas.restore();
            }
        }

        // Two red spotted ladybugs perched on the upper-middle curve of the lupine bloom
        drawLadybug(canvas, w * 0.485f, h * 0.420f, w * 0.056f, 22f);
        drawLadybug(canvas, w * 0.455f, h * 0.382f, w * 0.060f, -12f);

        // Top subtle vignette so caller text stays crisp against the upper gray backdrop
        fillPaint.setShader(new LinearGradient(
                0f, 0f, 0f, h * 0.34f,
                new int[]{0x70000000, 0x00000000},
                null,
                Shader.TileMode.CLAMP));
        canvas.drawRect(0f, 0f, w, h * 0.34f, fillPaint);
        fillPaint.setShader(null);

        // Small white-ringed circular caller avatar below "Incoming Call" / timer
        float cx = w * 0.50f;
        float cy = h * 0.252f;
        float avatarR = w * 0.054f;
        fillPaint.setColor(Color.WHITE);
        canvas.drawCircle(cx, cy, avatarR + Math.max(2f, w * 0.009f), fillPaint);
        clipPath.reset();
        clipPath.addCircle(cx, cy, avatarR, Path.Direction.CW);
        drawBitmapInPath(canvas, clipPath, cx - avatarR, cy - avatarR, avatarR * 2f, avatarR * 2f, false);

        // Animated rainbow perimeter border frame
        float borderStroke = Math.max(4f, w * 0.032f);
        float inset = borderStroke * 0.5f;
        workRect.set(inset, inset, w - inset, h - inset);
        float borderR = w * 0.072f;
        if (cachedGlowShader != null) {
            sweepMatrix.setRotate(edgeAnimPhase, w * 0.5f, h * 0.5f);
            cachedGlowShader.setLocalMatrix(sweepMatrix);
        }
        strokePaint.setShader(cachedGlowShader);
        strokePaint.setAlpha(90);
        strokePaint.setStrokeWidth(borderStroke * 1.8f);
        canvas.drawRoundRect(workRect, borderR, borderR, strokePaint);
        strokePaint.setAlpha(255);
        strokePaint.setStrokeWidth(borderStroke);
        canvas.drawRoundRect(workRect, borderR, borderR, strokePaint);
        strokePaint.setShader(null);
    }

    private void drawLeafBlade(
            @NonNull Canvas canvas,
            float sx,
            float sy,
            float ex,
            float ey,
            float thickness,
            int darkGreen,
            int lightGreen) {
        float mx = (sx + ex) * 0.5f;
        float my = (sy + ey) * 0.5f;
        float dx = ex - sx;
        float dy = ey - sy;
        float len = (float) Math.hypot(dx, dy);
        if (len < 1f) {
            return;
        }
        float nx = (-dy / len) * thickness;
        float ny = (dx / len) * thickness;

        workPath.reset();
        workPath.moveTo(sx, sy);
        workPath.quadTo(mx + nx, my + ny, ex, ey);
        workPath.quadTo(mx - nx, my - ny, sx, sy);
        workPath.close();
        fillPaint.setColor(darkGreen);
        canvas.drawPath(workPath, fillPaint);

        workPath.reset();
        workPath.moveTo(sx, sy);
        workPath.quadTo(mx + nx * 0.8f, my + ny * 0.8f, ex, ey);
        workPath.quadTo(mx, my, sx, sy);
        workPath.close();
        fillPaint.setColor(lightGreen);
        canvas.drawPath(workPath, fillPaint);
    }

    private void drawLadybug(@NonNull Canvas canvas, float cx, float cy, float r, float angleDeg) {
        canvas.save();
        canvas.translate(cx, cy);
        canvas.rotate(angleDeg);

        // Drop shadow
        fillPaint.setColor(0x45000000);
        canvas.drawCircle(r * 0.12f, r * 0.18f, r * 1.02f, fillPaint);

        // Head / pronotum at left
        fillPaint.setColor(0xFF141414);
        canvas.drawCircle(-r * 0.72f, 0f, r * 0.45f, fillPaint);

        // Scarlet domed elytra
        fillPaint.setShader(new RadialGradient(
                -r * 0.15f, -r * 0.25f, r * 1.2f,
                new int[]{0xFFFF5938, 0xFFE02412, 0xFF8C0D05},
                new float[]{0f, 0.58f, 1f},
                Shader.TileMode.CLAMP));
        workRect.set(-r * 0.85f, -r * 0.85f, r * 0.95f, r * 0.85f);
        canvas.drawOval(workRect, fillPaint);
        fillPaint.setShader(null);

        // Black wing split line & characteristic spots
        strokePaint.setColor(0xFF1A0805);
        strokePaint.setStrokeWidth(Math.max(1f, r * 0.08f));
        canvas.drawLine(-r * 0.45f, 0f, r * 0.92f, 0f, strokePaint);

        fillPaint.setColor(0xFF181818);
        canvas.drawCircle(-r * 0.18f, -r * 0.36f, r * 0.15f, fillPaint);
        canvas.drawCircle(r * 0.28f, -r * 0.42f, r * 0.14f, fillPaint);
        canvas.drawCircle(r * 0.56f, -r * 0.18f, r * 0.11f, fillPaint);
        canvas.drawCircle(-r * 0.12f, r * 0.38f, r * 0.14f, fillPaint);
        canvas.drawCircle(r * 0.36f, r * 0.34f, r * 0.13f, fillPaint);

        // Glossy specular sheen
        fillPaint.setColor(0x55FFFFFF);
        workRect.set(-r * 0.35f, -r * 0.62f, r * 0.22f, -r * 0.34f);
        canvas.drawOval(workRect, fillPaint);

        canvas.restore();
    }

    private void drawAmoledPure(@NonNull Canvas canvas, int w, int h) {
        fillPaint.setShader(null);
        fillPaint.setColor(Color.BLACK);
        canvas.drawRect(0f, 0f, w, h, fillPaint);
    }

    private void drawBitmapInPath(
            @NonNull Canvas canvas,
            @NonNull Path path,
            float left,
            float top,
            float width,
            float height,
            boolean darken) {
        canvas.save();
        canvas.clipPath(path);
        if (portraitBitmap != null) {
            drawBitmapCenterCrop(canvas, portraitBitmap, left, top, width, height, darken);
        } else {
            fillPaint.setShader(null);
            fillPaint.setColor(0xFF282B36);
            canvas.drawRect(left, top, left + width, top + height, fillPaint);
        }
        canvas.restore();
    }

    private void drawBitmapCenterCrop(
            @NonNull Canvas canvas,
            @NonNull Bitmap bmp,
            float left,
            float top,
            float targetW,
            float targetH,
            boolean darken) {
        int bw = bmp.getWidth();
        int bh = bmp.getHeight();
        if (bw <= 0 || bh <= 0 || targetW <= 0f || targetH <= 0f) {
            return;
        }
        float scale = Math.max(targetW / bw, targetH / bh);
        float dx = left + (targetW - bw * scale) * 0.5f;
        float dy = top + (targetH - bh * scale) * 0.35f;
        bitmapMatrix.reset();
        bitmapMatrix.setScale(scale, scale);
        bitmapMatrix.postTranslate(dx, dy);
        bitmapPaint.setColorFilter(darken ? darkenFilter : null);
        canvas.drawBitmap(bmp, bitmapMatrix, bitmapPaint);
        bitmapPaint.setColorFilter(null);
    }

    private void buildHexagonPath(
            @NonNull Path out,
            float cx,
            float cy,
            float radius,
            boolean pointyTop) {
        out.reset();
        float startAngle = pointyTop ? -90f : -60f;
        for (int i = 0; i < 6; i++) {
            double rad = Math.toRadians(startAngle + i * 60f);
            float x = cx + (float) (radius * Math.cos(rad));
            float y = cy + (float) (radius * Math.sin(rad));
            if (i == 0) {
                out.moveTo(x, y);
            } else {
                out.lineTo(x, y);
            }
        }
        out.close();
    }

    @NonNull
    private Path createRoundedHexagonPath(float cx, float cy, float radius, float cornerRadius) {
        Path p = new Path();
        float[] vx = new float[6];
        float[] vy = new float[6];
        for (int i = 0; i < 6; i++) {
            double rad = Math.toRadians(-90f + i * 60f);
            vx[i] = cx + (float) (radius * Math.cos(rad));
            vy[i] = cy + (float) (radius * Math.sin(rad));
        }
        for (int i = 0; i < 6; i++) {
            int prev = (i + 5) % 6;
            int next = (i + 1) % 6;
            float dx1 = vx[prev] - vx[i];
            float dy1 = vy[prev] - vy[i];
            float len1 = (float) Math.hypot(dx1, dy1);
            float dx2 = vx[next] - vx[i];
            float dy2 = vy[next] - vy[i];
            float len2 = (float) Math.hypot(dx2, dy2);
            float inset = Math.min(cornerRadius, Math.min(len1, len2) * 0.35f);
            float p1x = vx[i] + (dx1 / len1) * inset;
            float p1y = vy[i] + (dy1 / len1) * inset;
            float p2x = vx[i] + (dx2 / len2) * inset;
            float p2y = vy[i] + (dy2 / len2) * inset;
            if (i == 0) {
                p.moveTo(p1x, p1y);
            } else {
                p.lineTo(p1x, p1y);
            }
            p.quadTo(vx[i], vy[i], p2x, p2y);
        }
        p.close();
        return p;
    }

    @NonNull
    private Path createRotatedRectPath(
            float cx,
            float cy,
            float hw,
            float hh,
            float cos,
            float sin,
            float cornerPx) {
        Path p = new Path();
        float[][] corners = new float[][]{
                {-hw, -hh},
                {hw, -hh},
                {hw, hh},
                {-hw, hh}
        };
        float[] rx = new float[4];
        float[] ry = new float[4];
        for (int i = 0; i < 4; i++) {
            rx[i] = cx + corners[i][0] * cos - corners[i][1] * sin;
            ry[i] = cy + corners[i][0] * sin + corners[i][1] * cos;
        }
        for (int i = 0; i < 4; i++) {
            int prev = (i + 3) % 4;
            int next = (i + 1) % 4;
            float dx1 = rx[prev] - rx[i];
            float dy1 = ry[prev] - ry[i];
            float len1 = (float) Math.hypot(dx1, dy1);
            float dx2 = rx[next] - rx[i];
            float dy2 = ry[next] - ry[i];
            float len2 = (float) Math.hypot(dx2, dy2);
            float inset = Math.min(cornerPx, Math.min(len1, len2) * 0.25f);
            float p1x = rx[i] + (dx1 / len1) * inset;
            float p1y = ry[i] + (dy1 / len1) * inset;
            float p2x = rx[i] + (dx2 / len2) * inset;
            float p2y = ry[i] + (dy2 / len2) * inset;
            if (i == 0) {
                p.moveTo(p1x, p1y);
            } else {
                p.lineTo(p1x, p1y);
            }
            p.quadTo(rx[i], ry[i], p2x, p2y);
        }
        p.close();
        return p;
    }
}
