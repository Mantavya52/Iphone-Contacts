package com.example.iphonecontacts.util;

import android.animation.ArgbEvaluator;
import android.animation.TimeAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.iphonecontacts.R;

/**
 * Reusable iOS 26 Liquid Glass morphing popover controller.
 * Morphs smoothly between a circular/pill anchor button and a rounded popover card
 * with damped spring physics, organic liquid neck curvature, clipped content cross-fade,
 * and seamless mid-animation reversal.
 */
public final class LiquidMorphPopoverHelper {

    public interface MorphListener {
        default void onOpenStart() {}
        default void onOpenEnd() {}
        default void onCloseStart() {}
        default void onCloseEnd() {}
    }

    private static final float DEFAULT_CARD_CORNER_DP = 28f;
    private static final float OPEN_STIFFNESS = 1100f;
    private static final float OPEN_DAMPING_RATIO = 0.80f;
    private static final float CLOSE_STIFFNESS = 1450f;
    private static final float CLOSE_DAMPING_RATIO = 0.94f;
    private static final float CIRCLE_KAPPA = 0.55228475f;

    private final ViewGroup scrim;
    private final View popoverCard;
    private View anchorView;
    @Nullable
    private View anchorIconView;
    @Nullable
    private final Drawable originalCardBackground;
    @Nullable
    private final Drawable scrimBackground;
    private final LiquidMorphOverlayView overlayView;

    private boolean hasCustomAnchorColors = false;
    private int customAnchorTop;
    private int customAnchorBottom;
    private int customAnchorRimTop;
    private int customAnchorRimMid;
    private int customAnchorRimBot;

    @Nullable
    private LiquidGlassHelper.GlassButtonTintController anchorTintController;
    @Nullable
    private MorphListener morphListener;

    private final RectF anchorRect = new RectF();
    private final RectF targetRect = new RectF();
    private final int[] tmpAnchorLoc = new int[2];
    private final int[] tmpTargetLoc = new int[2];
    private final int[] tmpScrimLoc = new int[2];
    private final int[] tmpSourceLoc = new int[2];

    @Nullable
    private View backdropSource;
    @Nullable
    private BackdropBlurContainer backdropBlurContainer;
    private float sourceOffsetX = 0f;
    private float sourceOffsetY = 0f;

    private float openStiffness = OPEN_STIFFNESS;
    private float openDampingRatio = OPEN_DAMPING_RATIO;
    private float closeStiffness = CLOSE_STIFFNESS;
    private float closeDampingRatio = CLOSE_DAMPING_RATIO;

    private TimeAnimator springAnimator;
    private ViewTreeObserver.OnPreDrawListener pendingPreDrawListener;

    private float currentProgress = 0f;
    private float targetProgress = 0f;
    private float velocity = 0f;
    private boolean isCardSuppressed = false;
    private boolean openStartedWithTint = false;
    private boolean released = false;

    private final View.OnLayoutChangeListener popoverLayoutChangeListener =
            (v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
                if (!released && isShowingOrOpening()) {
                    refreshTargetBounds();
                }
            };

    private LiquidMorphPopoverHelper(
            @NonNull ViewGroup scrim,
            @NonNull View popoverCard,
            @NonNull View anchorView,
            @Nullable View anchorIconView) {
        this.scrim = scrim;
        this.popoverCard = popoverCard;
        this.anchorView = anchorView;
        this.anchorIconView = anchorIconView != null ? anchorIconView : findFirstImageView(anchorView);
        this.originalCardBackground = popoverCard.getBackground();

        Drawable bg = scrim.getBackground();
        if (bg != null) {
            this.scrimBackground = bg.mutate();
            scrim.setBackground(this.scrimBackground);
        } else {
            this.scrimBackground = null;
        }

        this.overlayView = new LiquidMorphOverlayView(scrim.getContext(), this);
        ViewGroup.LayoutParams lp = new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT);
        scrim.addView(overlayView, lp);
        overlayView.setVisibility(View.GONE);
        popoverCard.addOnLayoutChangeListener(popoverLayoutChangeListener);
    }

    /**
     * Attaches a reusable liquid-morph transition between {@code anchorView} and {@code popoverCard}
     * hosted inside {@code scrim}.
     */
    @NonNull
    public static LiquidMorphPopoverHelper attach(
            @NonNull ViewGroup scrim,
            @NonNull View popoverCard,
            @NonNull View anchorView) {
        return new LiquidMorphPopoverHelper(scrim, popoverCard, anchorView, null);
    }

    public void setAnchorTintController(@Nullable LiquidGlassHelper.GlassButtonTintController controller) {
        this.anchorTintController = controller;
    }

    public void setMorphListener(@Nullable MorphListener listener) {
        this.morphListener = listener;
    }

    public void setCardCornerRadiusDp(float cornerRadiusDp) {
        overlayView.setCardCornerRadiusDp(cornerRadiusDp);
    }

    public void setSpringParams(
            float openStiffness,
            float openDampingRatio,
            float closeStiffness,
            float closeDampingRatio) {
        this.openStiffness = openStiffness;
        this.openDampingRatio = openDampingRatio;
        this.closeStiffness = closeStiffness;
        this.closeDampingRatio = closeDampingRatio;
    }

    /**
     * Updates the anchor view (e.g. a per-row circular swipe button) before calling {@link #show()}.
     */
    public void setAnchorView(@NonNull View anchorView) {
        if (this.anchorView != null && this.anchorView != anchorView) {
            this.anchorView.setAlpha(1f);
        }
        this.anchorView = anchorView;
        this.anchorIconView = findFirstImageView(anchorView);
    }

    /**
     * Overrides the starting glass gradient colors used at progress = 0 when morphing from a
     * colored circular button (such as the blue Remind Me action).
     */
    public void setCustomAnchorColors(
            int startTop,
            int startBottom,
            int rimTop,
            int rimMid,
            int rimBottom) {
        this.hasCustomAnchorColors = true;
        this.customAnchorTop = startTop;
        this.customAnchorBottom = startBottom;
        this.customAnchorRimTop = rimTop;
        this.customAnchorRimMid = rimMid;
        this.customAnchorRimBot = rimBottom;
    }

    /**
     * Enables a localized live backdrop blur strictly clipped behind the morphing/open popover
     * card without blurring the rest of the screen.
     */
    public void setBackdropSource(@Nullable View backdropSource) {
        this.backdropSource = backdropSource;
        if (backdropSource != null && backdropBlurContainer == null) {
            backdropBlurContainer = new BackdropBlurContainer(scrim.getContext(), this);
            ViewGroup.LayoutParams lp = new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT);
            scrim.addView(backdropBlurContainer, 0, lp);
            backdropBlurContainer.setVisibility(View.GONE);
        } else if (backdropSource == null && backdropBlurContainer != null) {
            backdropBlurContainer.setVisibility(View.GONE);
        }
    }

    public boolean isShowingOrOpening() {
        return targetProgress > 0.5f;
    }

    public boolean isAnimating() {
        return springAnimator != null && springAnimator.isRunning();
    }

    /**
     * Opens (or smoothly reverses an in-progress close into an open) from the current progress.
     */
    public void show() {
        if (released) {
            return;
        }
        boolean wasAlreadyOpening = targetProgress > 0.5f && (isAnimating() || currentProgress >= 0.999f);
        if (wasAlreadyOpening) {
            return;
        }

        targetProgress = 1f;
        if (currentProgress <= 0.001f) {
            openStartedWithTint = anchorTintController != null && anchorTintController.isTinted();
        }

        if (morphListener != null) {
            morphListener.onOpenStart();
        }

        clearPendingPreDraw();
        scrim.setVisibility(View.VISIBLE);
        scrim.setAlpha(1f);
        updateScrimDimAlpha(currentProgress);

        setCardSuppressedForMorph(true);
        if (backdropBlurContainer != null && backdropSource != null) {
            backdropBlurContainer.setVisibility(View.VISIBLE);
            backdropBlurContainer.setAlpha(computeBlurAlpha(currentProgress));
        }
        overlayView.setVisibility(View.VISIBLE);

        if (!ValueAnimator.areAnimatorsEnabled()) {
            cancelSpringAnimator();
            currentProgress = 1f;
            velocity = 0f;
            finalizeOpen();
            return;
        }

        if (popoverCard.getWidth() == 0 || popoverCard.getHeight() == 0
                || !scrim.isLaidOut() || popoverCard.isLayoutRequested()) {
            pendingPreDrawListener = new ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    clearPendingPreDraw();
                    if (released || targetProgress < 0.5f) {
                        return true;
                    }
                    measureBounds();
                    anchorView.setAlpha(0f);
                    overlayView.invalidate();
                    startOrContinueSpring();
                    return true;
                }
            };
            scrim.getViewTreeObserver().addOnPreDrawListener(pendingPreDrawListener);
            return;
        }

        measureBounds();
        anchorView.setAlpha(0f);
        overlayView.invalidate();
        startOrContinueSpring();
    }

    /**
     * Dismisses (or smoothly reverses an in-progress open into a close) from the current progress.
     */
    public void dismiss() {
        if (released) {
            return;
        }
        clearPendingPreDraw();

        if (currentProgress <= 0.0005f && targetProgress < 0.5f && scrim.getVisibility() != View.VISIBLE) {
            return;
        }

        targetProgress = 0f;
        if (morphListener != null) {
            morphListener.onCloseStart();
        }

        if (!ValueAnimator.areAnimatorsEnabled() || popoverCard.getWidth() == 0 || popoverCard.getHeight() == 0) {
            dismissImmediate();
            return;
        }

        measureBounds();
        setCardSuppressedForMorph(true);
        anchorView.setAlpha(0f);
        if (backdropBlurContainer != null && backdropSource != null) {
            backdropBlurContainer.setVisibility(View.VISIBLE);
            backdropBlurContainer.setAlpha(computeBlurAlpha(currentProgress));
        }
        overlayView.setVisibility(View.VISIBLE);
        overlayView.invalidate();
        startOrContinueSpring();
    }

    /**
     * Immediately resets the popover to closed state without animation.
     */
    public void dismissImmediate() {
        clearPendingPreDraw();
        cancelSpringAnimator();
        currentProgress = 0f;
        targetProgress = 0f;
        velocity = 0f;
        finalizeClose();
    }

    public void release() {
        released = true;
        clearPendingPreDraw();
        cancelSpringAnimator();
        popoverCard.removeOnLayoutChangeListener(popoverLayoutChangeListener);
        setCardSuppressedForMorph(false);
        anchorView.setAlpha(1f);
        overlayView.setVisibility(View.GONE);
        if (backdropBlurContainer != null) {
            backdropBlurContainer.release();
            backdropBlurContainer.setVisibility(View.GONE);
        }
        backdropSource = null;
        if (scrimBackground != null) {
            scrimBackground.setAlpha(255);
        }
        morphListener = null;
    }

    private void startOrContinueSpring() {
        if (springAnimator == null) {
            springAnimator = new TimeAnimator();
            springAnimator.setTimeListener((animation, totalTime, deltaTime) -> stepSpring(deltaTime));
        }
        if (!springAnimator.isRunning()) {
            springAnimator.start();
        }
    }

    private void stepSpring(long deltaTimeMs) {
        if (released) {
            cancelSpringAnimator();
            return;
        }
        float dt = Math.min(Math.max(deltaTimeMs, 1L), 32L) / 1000f;
        boolean opening = targetProgress > 0.5f;
        float stiffness = opening ? openStiffness : closeStiffness;
        float dampingRatio = opening ? openDampingRatio : closeDampingRatio;
        float damping = (float) (2.0 * dampingRatio * Math.sqrt(stiffness));

        int subSteps = dt > 0.006f ? 4 : 2;
        float subDt = dt / subSteps;
        for (int i = 0; i < subSteps; i++) {
            float displacement = targetProgress - currentProgress;
            float acceleration = stiffness * displacement - damping * velocity;
            velocity += acceleration * subDt;
            currentProgress += velocity * subDt;
        }

        if (!opening && currentProgress < 0f) {
            currentProgress = 0f;
            velocity = 0f;
        }

        updateScrimDimAlpha(currentProgress);
        if (backdropBlurContainer != null && backdropSource != null) {
            backdropBlurContainer.setAlpha(computeBlurAlpha(currentProgress));
            backdropBlurContainer.invalidate();
        }
        overlayView.invalidate();

        boolean settled = Math.abs(targetProgress - currentProgress) < 0.004f
                && Math.abs(velocity) < 0.05f;
        if (settled) {
            cancelSpringAnimator();
            currentProgress = targetProgress;
            velocity = 0f;
            if (opening) {
                finalizeOpen();
            } else {
                finalizeClose();
            }
        }
    }

    private void finalizeOpen() {
        overlayView.setVisibility(View.GONE);
        setCardSuppressedForMorph(false);
        popoverCard.setAlpha(1f);
        popoverCard.setScaleX(1f);
        popoverCard.setScaleY(1f);
        updateScrimDimAlpha(1f);
        if (backdropBlurContainer != null && backdropSource != null) {
            backdropBlurContainer.setVisibility(View.VISIBLE);
            backdropBlurContainer.setAlpha(1f);
            backdropBlurContainer.updateBlurRegion();
        }
        anchorView.setAlpha(0f);
        if (morphListener != null) {
            morphListener.onOpenEnd();
        }
    }

    private void finalizeClose() {
        overlayView.setVisibility(View.GONE);
        if (backdropBlurContainer != null) {
            backdropBlurContainer.setVisibility(View.GONE);
        }
        setCardSuppressedForMorph(false);
        scrim.setVisibility(View.GONE);
        if (scrimBackground != null) {
            scrimBackground.setAlpha(255);
        }
        anchorView.setAlpha(1f);
        if (morphListener != null) {
            morphListener.onCloseEnd();
        }
    }

    private void setCardSuppressedForMorph(boolean suppressed) {
        if (isCardSuppressed != suppressed) {
            isCardSuppressed = suppressed;
            int padL = popoverCard.getPaddingLeft();
            int padT = popoverCard.getPaddingTop();
            int padR = popoverCard.getPaddingRight();
            int padB = popoverCard.getPaddingBottom();
            popoverCard.setBackground(suppressed ? null : originalCardBackground);
            popoverCard.setPadding(padL, padT, padR, padB);
        }
        popoverCard.setVisibility(suppressed ? View.INVISIBLE : View.VISIBLE);
    }

    private void measureBounds() {
        // Cancel any touch-spring scale on anchorView so bounds match its resting geometry.
        anchorView.animate().cancel();
        anchorView.setScaleX(1f);
        anchorView.setScaleY(1f);

        scrim.getLocationInWindow(tmpScrimLoc);
        anchorView.getLocationInWindow(tmpAnchorLoc);
        popoverCard.getLocationInWindow(tmpTargetLoc);

        float anchorLeft = tmpAnchorLoc[0] - tmpScrimLoc[0];
        float anchorTop = tmpAnchorLoc[1] - tmpScrimLoc[1];
        anchorRect.set(
                anchorLeft,
                anchorTop,
                anchorLeft + anchorView.getWidth(),
                anchorTop + anchorView.getHeight());

        float targetLeft = tmpTargetLoc[0] - tmpScrimLoc[0];
        float targetTop = tmpTargetLoc[1] - tmpScrimLoc[1];
        targetRect.set(
                targetLeft,
                targetTop,
                targetLeft + popoverCard.getWidth(),
                targetTop + popoverCard.getHeight());

        if (backdropSource != null && backdropBlurContainer != null) {
            backdropSource.getLocationInWindow(tmpSourceLoc);
            sourceOffsetX = tmpSourceLoc[0] - tmpScrimLoc[0];
            sourceOffsetY = tmpSourceLoc[1] - tmpScrimLoc[1];
            backdropBlurContainer.updateBlurRegion();
        }
    }

    /**
     * Re-measures target card bounds (used when popover content dynamically resizes while open).
     */
    public void refreshTargetBounds() {
        if (released || scrim.getVisibility() != View.VISIBLE || popoverCard.getWidth() == 0) {
            return;
        }
        scrim.getLocationInWindow(tmpScrimLoc);
        popoverCard.getLocationInWindow(tmpTargetLoc);
        float targetLeft = tmpTargetLoc[0] - tmpScrimLoc[0];
        float targetTop = tmpTargetLoc[1] - tmpScrimLoc[1];
        targetRect.set(
                targetLeft,
                targetTop,
                targetLeft + popoverCard.getWidth(),
                targetTop + popoverCard.getHeight());
        if (backdropSource != null && backdropBlurContainer != null) {
            backdropSource.getLocationInWindow(tmpSourceLoc);
            sourceOffsetX = tmpSourceLoc[0] - tmpScrimLoc[0];
            sourceOffsetY = tmpSourceLoc[1] - tmpScrimLoc[1];
            backdropBlurContainer.updateBlurRegion();
        }
    }

    private float computeBlurAlpha(float progress) {
        return smoothstep(0.04f, 0.28f, clamp(progress, 0f, 1f));
    }

    private void updateScrimDimAlpha(float progress) {
        if (scrimBackground != null) {
            float clamped = clamp(progress, 0f, 1f);
            scrimBackground.setAlpha(Math.round(clamped * 255f));
        }
    }

    private void clearPendingPreDraw() {
        if (pendingPreDrawListener != null) {
            ViewTreeObserver vto = scrim.getViewTreeObserver();
            if (vto.isAlive()) {
                vto.removeOnPreDrawListener(pendingPreDrawListener);
            }
            pendingPreDrawListener = null;
        }
    }

    private void cancelSpringAnimator() {
        if (springAnimator != null) {
            springAnimator.cancel();
        }
    }

    private boolean shouldUseTintedAnchorAppearance() {
        if (targetProgress > 0.5f) {
            return openStartedWithTint || (anchorTintController != null && anchorTintController.isTinted());
        }
        return anchorTintController != null && anchorTintController.isActive();
    }

    @Nullable
    private static View findFirstImageView(View root) {
        if (root instanceof ImageView) {
            return root;
        }
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View found = findFirstImageView(vg.getChildAt(i));
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static float clamp(float val, float min, float max) {
        return Math.max(min, Math.min(max, val));
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float easeOutCubic(float t) {
        float inv = 1f - clamp(t, 0f, 1f);
        return 1f - inv * inv * inv;
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        float t = clamp((x - edge0) / (edge1 - edge0), 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    /**
     * Hardware-accelerated overlay view rendering the organic liquid-glass morphing silhouette,
     * specular rim, soft drop shadow, and clipped cross-fading menu content.
     */
    private static final class LiquidMorphOverlayView extends View {

        private final LiquidMorphPopoverHelper owner;
        private final float density;
        float cardCornerRadiusPx;

        private final Path morphPath = new Path();
        private final Path shadowPath = new Path();
        private final Path sheenPath = new Path();
        private final RectF morphBounds = new RectF();
        private final RectF sheenBounds = new RectF();

        private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint outerBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final ArgbEvaluator argbEvaluator = new ArgbEvaluator();

        // Resolved theme colors (Light / Dark)
        private final int capsuleTop;
        private final int capsuleBottom;
        private final int rimTop;
        private final int rimMid;
        private final int rimBottom;

        private final int tintTop;
        private final int tintBottom;
        private final int tintRimTop;
        private final int tintRimMid;
        private final int tintRimBottom;

        private final int popoverTop;
        private final int popoverBottom;
        private final int popoverStroke;
        private final int outerBorderColor;
        private final int sheenTop;
        private final int sheenBottom;

        LiquidMorphOverlayView(@NonNull Context context, @NonNull LiquidMorphPopoverHelper owner) {
            super(context);
            this.owner = owner;
            this.density = context.getResources().getDisplayMetrics().density;
            this.cardCornerRadiusPx = DEFAULT_CARD_CORNER_DP * density;

            setClickable(false);
            setFocusable(false);

            shadowPaint.setStyle(Paint.Style.FILL);
            fillPaint.setStyle(Paint.Style.FILL);
            rimPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStrokeWidth(1.25f * density);
            outerBorderPaint.setStyle(Paint.Style.STROKE);
            outerBorderPaint.setStrokeWidth(0.75f * density);
            sheenPaint.setStyle(Paint.Style.FILL);

            capsuleTop = ContextCompat.getColor(context, R.color.glass_capsule_top);
            capsuleBottom = ContextCompat.getColor(context, R.color.glass_capsule_bottom);
            rimTop = ContextCompat.getColor(context, R.color.glass_rim_top);
            rimMid = ContextCompat.getColor(context, R.color.glass_rim_mid);
            rimBottom = ContextCompat.getColor(context, R.color.glass_rim_bottom);

            tintTop = ContextCompat.getColor(context, R.color.glass_filter_tint_top);
            tintBottom = ContextCompat.getColor(context, R.color.glass_filter_tint_bottom);
            tintRimTop = ContextCompat.getColor(context, R.color.glass_filter_tint_rim_top);
            tintRimMid = ContextCompat.getColor(context, R.color.glass_filter_tint_rim_mid);
            tintRimBottom = ContextCompat.getColor(context, R.color.glass_filter_tint_rim_bottom);

            popoverTop = ContextCompat.getColor(context, R.color.glass_popover_top);
            popoverBottom = ContextCompat.getColor(context, R.color.glass_popover_bottom);
            popoverStroke = ContextCompat.getColor(context, R.color.glass_popover_stroke);
            outerBorderColor = ContextCompat.getColor(context, R.color.glass_card_outer_border);
            sheenTop = ContextCompat.getColor(context, R.color.glass_sheen_top);
            sheenBottom = ContextCompat.getColor(context, R.color.glass_sheen_bottom);
        }

        void setCardCornerRadiusDp(float cornerRadiusDp) {
            this.cardCornerRadiusPx = cornerRadiusDp * density;
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            owner.cancelSpringAnimator();
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            float progress = owner.currentProgress;
            if (progress <= 0.0005f && owner.targetProgress < 0.5f) {
                return;
            }
            if (owner.anchorRect.isEmpty() || owner.targetRect.isEmpty()) {
                return;
            }

            float t = clamp(progress, 0f, 1f);
            float overshoot = Math.max(0f, progress - 1f);
            boolean anchorOnRight = owner.anchorRect.centerX() >= owner.targetRect.centerX();
            boolean anchorBelow = owner.anchorRect.centerY() > owner.targetRect.centerY();

            buildLiquidMorphPath(
                    morphPath,
                    morphBounds,
                    owner.anchorRect,
                    owner.targetRect,
                    t,
                    overshoot,
                    cardCornerRadiusPx,
                    anchorOnRight,
                    anchorBelow);

            // 1. Soft morphing ambient shadow (hardware-accelerated on API 24+)
            drawMorphShadow(canvas, t);

            // 2. Interpolated Liquid Glass surface fill + specular rim
            boolean tintedAnchor = owner.shouldUseTintedAnchorAppearance();
            float glassBlend = smoothstep(0.06f, 0.52f, t);
            int startTop = owner.hasCustomAnchorColors
                    ? owner.customAnchorTop
                    : (tintedAnchor ? tintTop : capsuleTop);
            int startBottom = owner.hasCustomAnchorColors
                    ? owner.customAnchorBottom
                    : (tintedAnchor ? tintBottom : capsuleBottom);
            int startRimTop = owner.hasCustomAnchorColors
                    ? owner.customAnchorRimTop
                    : (tintedAnchor ? tintRimTop : rimTop);
            int startRimMid = owner.hasCustomAnchorColors
                    ? owner.customAnchorRimMid
                    : (tintedAnchor ? tintRimMid : rimMid);
            int startRimBot = owner.hasCustomAnchorColors
                    ? owner.customAnchorRimBot
                    : (tintedAnchor ? tintRimBottom : rimBottom);

            int curFillTop = (int) argbEvaluator.evaluate(glassBlend, startTop, popoverTop);
            int curFillBot = (int) argbEvaluator.evaluate(glassBlend, startBottom, popoverBottom);
            int curRimTop = (int) argbEvaluator.evaluate(glassBlend, startRimTop, popoverStroke);
            int curRimMid = (int) argbEvaluator.evaluate(glassBlend, startRimMid, rimMid);
            int curRimBot = (int) argbEvaluator.evaluate(glassBlend, startRimBot, rimBottom);

            fillPaint.setShader(new LinearGradient(
                    0f, morphBounds.top,
                    0f, morphBounds.bottom,
                    curFillTop,
                    curFillBot,
                    Shader.TileMode.CLAMP));
            canvas.drawPath(morphPath, fillPaint);

            // 3. Top specular sheen inside clipped morph shape
            int clipSave = canvas.save();
            canvas.clipPath(morphPath);

            float sheenHeight = lerp(18f * density, 26f * density, t);
            sheenBounds.set(
                    morphBounds.left + 4f * density,
                    morphBounds.top + 1.5f * density,
                    morphBounds.right - 4f * density,
                    morphBounds.top + sheenHeight);
            sheenPath.reset();
            sheenPath.addOval(sheenBounds, Path.Direction.CW);
            sheenPaint.setShader(new LinearGradient(
                    0f, sheenBounds.top,
                    0f, sheenBounds.bottom,
                    sheenTop,
                    sheenBottom,
                    Shader.TileMode.CLAMP));
            canvas.drawPath(sheenPath, sheenPaint);

            // 4. Fading anchor icon in the upper neck (early phase)
            if (t < 0.34f && owner.anchorIconView != null) {
                float iconProgress = clamp(t / 0.28f, 0f, 1f);
                float iconAlpha = 1f - iconProgress;
                float iconScale = 1f - 0.22f * iconProgress;
                View icon = owner.anchorIconView;
                if (icon.getWidth() > 0 && icon.getHeight() > 0 && iconAlpha > 0.01f) {
                    float cx = owner.anchorRect.centerX();
                    float cy = owner.anchorRect.centerY() + 4f * density * iconProgress;
                    int iconSave = canvas.saveLayerAlpha(
                            owner.anchorRect.left - 4f * density,
                            owner.anchorRect.top - 4f * density,
                            owner.anchorRect.right + 4f * density,
                            owner.anchorRect.bottom + 12f * density,
                            Math.round(iconAlpha * 255f));
                    canvas.translate(cx, cy);
                    canvas.scale(iconScale, iconScale);
                    canvas.translate(-icon.getWidth() * 0.5f, -icon.getHeight() * 0.5f);
                    icon.draw(canvas);
                    canvas.restoreToCount(iconSave);
                }
            }

            // 5. Clipped popover content cross-fade + gentle scale/flow settle
            if (t > 0.12f) {
                float contentAlpha = smoothstep(0.12f, 0.66f, t);
                float contentScale = lerp(0.84f, 1.0f, easeOutCubic(clamp(t * 1.06f, 0f, 1f)))
                        * (1f + overshoot * 0.25f);
                float pivotX = anchorOnRight ? owner.targetRect.right : owner.targetRect.left;
                float pivotY = anchorBelow ? owner.targetRect.bottom : owner.targetRect.top;
                float translateY = (anchorBelow ? 8f : -8f) * density * (1f - easeOutCubic(t));

                int contentSave = canvas.saveLayerAlpha(
                        owner.targetRect.left - 8f * density,
                        owner.targetRect.top - 8f * density,
                        owner.targetRect.right + 8f * density,
                        owner.targetRect.bottom + 16f * density,
                        Math.round(contentAlpha * 255f));
                canvas.translate(pivotX, pivotY + translateY);
                canvas.scale(contentScale, contentScale);
                canvas.translate(-pivotX, -pivotY);
                canvas.translate(owner.targetRect.left, owner.targetRect.top);
                owner.popoverCard.draw(canvas);
                canvas.restoreToCount(contentSave);
            }

            canvas.restoreToCount(clipSave);

            // 6. Specular rim highlight & hairline outer border
            rimPaint.setShader(new LinearGradient(
                    0f, morphBounds.top,
                    0f, morphBounds.bottom,
                    new int[]{curRimTop, curRimMid, curRimBot},
                    new float[]{0f, 0.45f, 1f},
                    Shader.TileMode.CLAMP));
            canvas.drawPath(morphPath, rimPaint);

            int baseBorderAlpha = Color.alpha(outerBorderColor);
            int borderColorWithAlpha = (outerBorderColor & 0x00FFFFFF)
                    | (Math.round(baseBorderAlpha * smoothstep(0.25f, 1f, t)) << 24);
            outerBorderPaint.setColor(borderColorWithAlpha);
            canvas.drawPath(morphPath, outerBorderPaint);
        }

        private void drawMorphShadow(Canvas canvas, float t) {
            float shadowScale = 0.35f + 0.65f * t;
            int[] alphas = {10, 14, 18};
            float[] dyDp = {6.5f, 4.0f, 2.0f};
            for (int i = 0; i < alphas.length; i++) {
                shadowPath.set(morphPath);
                shadowPath.offset(0f, dyDp[i] * density * shadowScale);
                shadowPaint.setColor(Color.argb(Math.round(alphas[i] * shadowScale), 0, 0, 0));
                canvas.drawPath(shadowPath, shadowPaint);
            }
        }

        static void buildLiquidMorphPath(
                Path outPath,
                RectF outBounds,
                RectF anchor,
                RectF target,
                float t,
                float overshoot,
                float endCornerRadius,
                boolean anchorOnRight,
                boolean anchorBelow) {
            float vy = easeOutCubic(clamp(t * 1.16f, 0f, 1f));
            float hxFar = easeOutCubic(clamp((t - 0.02f) / 0.90f, 0f, 1f));
            float hxNear = (float) Math.pow(clamp(t, 0f, 1f), 1.80f);
            float yEased = easeOutCubic(t);

            float top = lerp(anchor.top, target.top, anchorBelow ? vy : yEased);
            float bottom = lerp(anchor.bottom, target.bottom, anchorBelow ? yEased : vy);
            if (overshoot > 0f) {
                if (anchorBelow) {
                    top -= target.height() * overshoot * 0.36f;
                } else {
                    bottom += target.height() * overshoot * 0.36f;
                }
            }

            float hxTop = anchorBelow ? hxFar : hxNear;
            float hxBot = anchorBelow ? hxNear : hxFar;

            float rStart = Math.min(anchor.width(), anchor.height()) * 0.5f;
            float rBase = lerp(rStart, endCornerRadius, smoothstep(0.22f, 1.0f, t));
            float halfH = Math.max(1f, (bottom - top) * 0.5f);

            outPath.reset();
            if (anchorOnRight) {
                float right = lerp(anchor.right, target.right, yEased);
                float topLeft = lerp(anchor.left, target.left, hxTop);
                float botLeft = lerp(anchor.left, target.left, hxBot);
                if (overshoot > 0f) {
                    float dx = target.width() * overshoot * 0.36f;
                    topLeft -= dx;
                    botLeft -= dx;
                }

                float rTR = Math.min(rBase, Math.min((right - topLeft) * 0.5f, halfH));
                float rBR = Math.min(rBase, Math.min((right - botLeft) * 0.5f, halfH));
                float rTL = Math.min(rBase, Math.min((right - topLeft) * 0.5f, halfH));
                float rBL = Math.min(rBase, Math.min((right - botLeft) * 0.5f, halfH));

                outPath.moveTo(botLeft + rBL, bottom);
                outPath.lineTo(right - rBR, bottom);
                outPath.cubicTo(
                        right - rBR * (1f - CIRCLE_KAPPA), bottom,
                        right, bottom - rBR * (1f - CIRCLE_KAPPA),
                        right, bottom - rBR);
                outPath.lineTo(right, top + rTR);
                outPath.cubicTo(
                        right, top + rTR * (1f - CIRCLE_KAPPA),
                        right - rTR * (1f - CIRCLE_KAPPA), top,
                        right - rTR, top);
                outPath.lineTo(topLeft + rTL, top);
                outPath.cubicTo(
                        topLeft + rTL * (1f - CIRCLE_KAPPA), top,
                        topLeft, top + rTL * (1f - CIRCLE_KAPPA),
                        topLeft, top + rTL);

                float y1 = top + rTL;
                float y2 = bottom - rBL;
                if (Math.abs(topLeft - botLeft) < 0.5f || y2 <= y1) {
                    outPath.lineTo(botLeft, y2);
                } else {
                    float span = y2 - y1;
                    outPath.cubicTo(
                            topLeft, y1 + span * 0.44f,
                            botLeft, y1 + span * 0.52f,
                            botLeft, y2);
                }

                outPath.cubicTo(
                        botLeft, bottom - rBL * (1f - CIRCLE_KAPPA),
                        botLeft + rBL * (1f - CIRCLE_KAPPA), bottom,
                        botLeft + rBL, bottom);
                outPath.close();

                outBounds.set(Math.min(topLeft, botLeft), top, right, bottom);
            } else {
                float left = lerp(anchor.left, target.left, yEased);
                float topRight = lerp(anchor.right, target.right, hxTop);
                float botRight = lerp(anchor.right, target.right, hxBot);
                if (overshoot > 0f) {
                    float dx = target.width() * overshoot * 0.36f;
                    topRight += dx;
                    botRight += dx;
                }

                float rTL = Math.min(rBase, Math.min((topRight - left) * 0.5f, halfH));
                float rBL = Math.min(rBase, Math.min((botRight - left) * 0.5f, halfH));
                float rTR = Math.min(rBase, Math.min((topRight - left) * 0.5f, halfH));
                float rBR = Math.min(rBase, Math.min((botRight - left) * 0.5f, halfH));

                outPath.moveTo(left + rBL, bottom);
                outPath.lineTo(botRight - rBR, bottom);
                outPath.cubicTo(
                        botRight - rBR * (1f - CIRCLE_KAPPA), bottom,
                        botRight, bottom - rBR * (1f - CIRCLE_KAPPA),
                        botRight, bottom - rBR);

                float y2 = bottom - rBR;
                float y1 = top + rTR;
                if (Math.abs(topRight - botRight) < 0.5f || y2 <= y1) {
                    outPath.lineTo(topRight, y1);
                } else {
                    float span = y2 - y1;
                    outPath.cubicTo(
                            botRight, y2 - span * 0.48f,
                            topRight, y2 - span * 0.56f,
                            topRight, y1);
                }

                outPath.cubicTo(
                        topRight, top + rTR * (1f - CIRCLE_KAPPA),
                        topRight - rTR * (1f - CIRCLE_KAPPA), top,
                        topRight - rTR, top);
                outPath.lineTo(left + rTL, top);
                outPath.cubicTo(
                        left + rTL * (1f - CIRCLE_KAPPA), top,
                        left, top + rTL * (1f - CIRCLE_KAPPA),
                        left, top + rTL);
                outPath.lineTo(left, bottom - rBL);
                outPath.cubicTo(
                        left, bottom - rBL * (1f - CIRCLE_KAPPA),
                        left + rBL * (1f - CIRCLE_KAPPA), bottom,
                        left + rBL, bottom);
                outPath.close();

                outBounds.set(left, top, Math.max(topRight, botRight), bottom);
            }
        }
    }

    /**
     * Localized frosted backdrop container clipped strictly to the popover's morphing silhouette
     * or settled rounded-card bounds so the rest of the screen remains sharp.
     */
    private static final class BackdropBlurContainer extends FrameLayout {

        private static final float BLUR_RADIUS_PX = 48f;
        private static final int FALLBACK_DOWNSCALE = 8;

        private final LiquidMorphPopoverHelper owner;
        private final float density;
        private final BackdropBlurContentView blurContentView;
        private final Path clipPath = new Path();
        private final RectF clipBounds = new RectF();
        private int contentLeft = 0;
        private int contentTop = 0;
        private int contentRight = 0;
        private int contentBottom = 0;

        BackdropBlurContainer(@NonNull Context context, @NonNull LiquidMorphPopoverHelper owner) {
            super(context);
            this.owner = owner;
            this.density = context.getResources().getDisplayMetrics().density;
            this.blurContentView = new BackdropBlurContentView(context, owner);
            addView(blurContentView, new LayoutParams(0, 0));
            setClickable(false);
            setFocusable(false);
        }

        void updateBlurRegion() {
            int scrimW = owner.scrim.getWidth();
            int scrimH = owner.scrim.getHeight();
            if (scrimW <= 0 || scrimH <= 0 || owner.targetRect.isEmpty()) {
                return;
            }
            int margin = Math.round(56f * density);
            float minLeft = owner.anchorRect.isEmpty()
                    ? owner.targetRect.left
                    : Math.min(owner.anchorRect.left, owner.targetRect.left);
            float minTop = owner.anchorRect.isEmpty()
                    ? owner.targetRect.top
                    : Math.min(owner.anchorRect.top, owner.targetRect.top);
            float maxRight = owner.anchorRect.isEmpty()
                    ? owner.targetRect.right
                    : Math.max(owner.anchorRect.right, owner.targetRect.right);
            float maxBottom = owner.anchorRect.isEmpty()
                    ? owner.targetRect.bottom
                    : Math.max(owner.anchorRect.bottom, owner.targetRect.bottom);

            int l = Math.max(0, Math.round(minLeft) - margin);
            int t = Math.max(0, Math.round(minTop) - margin);
            int r = Math.min(scrimW, Math.round(maxRight) + margin);
            int b = Math.min(scrimH, Math.round(maxBottom) + margin);

            if (r > l && b > t && (l != contentLeft || t != contentTop || r != contentRight || b != contentBottom)) {
                contentLeft = l;
                contentTop = t;
                contentRight = r;
                contentBottom = b;
                blurContentView.measure(
                        MeasureSpec.makeMeasureSpec(r - l, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(b - t, MeasureSpec.EXACTLY));
                blurContentView.layout(l, t, r, b);
            }
            blurContentView.invalidate();
            invalidate();
        }

        void release() {
            blurContentView.release();
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            if (contentRight > contentLeft && contentBottom > contentTop) {
                blurContentView.measure(
                        MeasureSpec.makeMeasureSpec(contentRight - contentLeft, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(contentBottom - contentTop, MeasureSpec.EXACTLY));
                blurContentView.layout(contentLeft, contentTop, contentRight, contentBottom);
            }
        }

        @Override
        protected void dispatchDraw(@NonNull Canvas canvas) {
            if (owner.backdropSource == null || owner.targetRect.isEmpty()) {
                return;
            }
            if (owner.overlayView.getVisibility() == View.VISIBLE && !owner.anchorRect.isEmpty()) {
                float t = clamp(owner.currentProgress, 0f, 1f);
                float overshoot = Math.max(0f, owner.currentProgress - 1f);
                boolean anchorOnRight = owner.anchorRect.centerX() >= owner.targetRect.centerX();
                boolean anchorBelow = owner.anchorRect.centerY() > owner.targetRect.centerY();
                LiquidMorphOverlayView.buildLiquidMorphPath(
                        clipPath,
                        clipBounds,
                        owner.anchorRect,
                        owner.targetRect,
                        t,
                        overshoot,
                        owner.overlayView.cardCornerRadiusPx,
                        anchorOnRight,
                        anchorBelow);
            } else {
                float inset = 0.5f * density;
                clipBounds.set(
                        owner.targetRect.left + inset,
                        owner.targetRect.top + inset,
                        owner.targetRect.right - inset,
                        owner.targetRect.bottom - inset);
                float radius = Math.max(0f, owner.overlayView.cardCornerRadiusPx - inset);
                clipPath.reset();
                clipPath.addRoundRect(clipBounds, radius, radius, Path.Direction.CW);
            }

            int save = canvas.save();
            canvas.clipPath(clipPath);
            super.dispatchDraw(canvas);
            canvas.restoreToCount(save);
        }

        private static final class BackdropBlurContentView extends View {

            private final LiquidMorphPopoverHelper owner;
            private final int bgColor;
            private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            private final Rect srcRect = new Rect();
            private final Rect dstRect = new Rect();

            @Nullable
            private Bitmap fallbackBitmap;
            @Nullable
            private Canvas fallbackCanvas;
            private boolean isDrawingSource = false;

            BackdropBlurContentView(@NonNull Context context, @NonNull LiquidMorphPopoverHelper owner) {
                super(context);
                this.owner = owner;
                this.bgColor = ContextCompat.getColor(context, R.color.ios_bg_primary);
                setClickable(false);
                setFocusable(false);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRenderEffect(RenderEffect.createBlurEffect(
                            BLUR_RADIUS_PX, BLUR_RADIUS_PX, Shader.TileMode.CLAMP));
                }
            }

            void release() {
                if (fallbackBitmap != null) {
                    fallbackBitmap.recycle();
                    fallbackBitmap = null;
                    fallbackCanvas = null;
                }
            }

            @Override
            protected void onDetachedFromWindow() {
                release();
                super.onDetachedFromWindow();
            }

            @Override
            protected void onDraw(@NonNull Canvas canvas) {
                if (owner.backdropSource == null || isDrawingSource) {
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
                        canvas.translate(owner.sourceOffsetX - getLeft(), owner.sourceOffsetY - getTop());
                        owner.backdropSource.draw(canvas);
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
                            fallbackCanvas.translate(owner.sourceOffsetX - getLeft(), owner.sourceOffsetY - getTop());
                            owner.backdropSource.draw(fallbackCanvas);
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
        }
    }
}
