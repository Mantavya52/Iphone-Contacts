package com.example.iphonecontacts.ui.call;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.widget.ImageViewCompat;

import com.example.iphonecontacts.R;

/**
 * iOS-inspired Liquid Glass "slide to answer" pill slider matching the reference incoming-call UI.
 */
public class SlideToAnswerView extends FrameLayout {

    public interface OnSlideCompleteListener {
        void onSlideComplete();
    }

    private final FrameLayout thumbView;
    private final ImageView thumbIcon;
    private final TextView labelView;

    @Nullable
    private OnSlideCompleteListener slideCompleteListener;
    private float downRawX = 0f;
    private float startTranslationX = 0f;
    private boolean isDragging = false;
    private boolean completed = false;
    private int trackPaddingPx;

    public SlideToAnswerView(@NonNull Context context) {
        this(context, null);
    }

    public SlideToAnswerView(@NonNull Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public SlideToAnswerView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        float density = context.getResources().getDisplayMetrics().density;
        this.trackPaddingPx = Math.round(5f * density);

        setBackgroundResource(R.drawable.bg_slide_to_answer_track);
        setClipChildren(false);
        setClipToPadding(false);

        labelView = new TextView(context);
        labelView.setText(R.string.slide_to_answer);
        labelView.setTextColor(0xD9FFFFFF);
        labelView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
        labelView.setGravity(Gravity.CENTER);
        LayoutParams labelLp = new LayoutParams(
                LayoutParams.WRAP_CONTENT,
                LayoutParams.WRAP_CONTENT,
                Gravity.CENTER);
        labelLp.setMarginStart(Math.round(28f * density));
        addView(labelView, labelLp);

        int thumbSize = Math.round(58f * density);
        thumbView = new FrameLayout(context);
        thumbView.setBackgroundResource(R.drawable.bg_slide_thumb_white);
        thumbView.setElevation(4f * density);
        LayoutParams thumbLp = new LayoutParams(thumbSize, thumbSize, Gravity.START | Gravity.CENTER_VERTICAL);
        thumbLp.setMarginStart(trackPaddingPx);
        addView(thumbView, thumbLp);

        thumbIcon = new ImageView(context);
        thumbIcon.setImageResource(R.drawable.ic_phone);
        ImageViewCompat.setImageTintList(
                thumbIcon,
                ColorStateList.valueOf(ContextCompat.getColor(context, R.color.ios_green)));
        int iconSize = Math.round(26f * density);
        LayoutParams iconLp = new LayoutParams(iconSize, iconSize, Gravity.CENTER);
        thumbView.addView(thumbIcon, iconLp);
    }

    public void setOnSlideCompleteListener(@Nullable OnSlideCompleteListener listener) {
        this.slideCompleteListener = listener;
    }

    public void reset() {
        completed = false;
        isDragging = false;
        thumbView.animate().cancel();
        thumbView.setTranslationX(0f);
        labelView.setAlpha(1f);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (h > 0) {
            float density = getResources().getDisplayMetrics().density;
            int pad = Math.max(Math.round(4f * density), h / 14);
            trackPaddingPx = pad;
            int thumbSize = Math.max(1, h - pad * 2);
            LayoutParams lp = (LayoutParams) thumbView.getLayoutParams();
            if (lp.width != thumbSize || lp.height != thumbSize || lp.getMarginStart() != pad) {
                lp.width = thumbSize;
                lp.height = thumbSize;
                lp.setMarginStart(pad);
                thumbView.setLayoutParams(lp);
            }
            int iconSize = Math.max(1, Math.round(thumbSize * 0.44f));
            LayoutParams iconLp = (LayoutParams) thumbIcon.getLayoutParams();
            if (iconLp.width != iconSize || iconLp.height != iconSize) {
                iconLp.width = iconSize;
                iconLp.height = iconSize;
                thumbIcon.setLayoutParams(iconLp);
            }
            LayoutParams labelLp = (LayoutParams) labelView.getLayoutParams();
            int labelOffset = Math.round(thumbSize * 0.48f);
            if (labelLp.getMarginStart() != labelOffset) {
                labelLp.setMarginStart(labelOffset);
                labelView.setLayoutParams(labelLp);
            }
        }
    }

    private float getMaxSlideDistance() {
        int max = getWidth() - thumbView.getWidth() - trackPaddingPx * 2;
        return Math.max(0f, max);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled() || completed) {
            return super.onTouchEvent(event);
        }
        float maxSlide = getMaxSlideDistance();
        if (maxSlide <= 0f) {
            return super.onTouchEvent(event);
        }

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                float hitSlop = thumbView.getWidth() + trackPaddingPx * 3;
                if (event.getX() <= thumbView.getX() + hitSlop) {
                    isDragging = true;
                    downRawX = event.getRawX();
                    startTranslationX = thumbView.getTranslationX();
                    thumbView.animate().cancel();
                    thumbView.animate().scaleX(1.05f).scaleY(1.05f).setDuration(90).start();
                    getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                }
                return false;

            case MotionEvent.ACTION_MOVE:
                if (!isDragging) {
                    return false;
                }
                float dx = event.getRawX() - downRawX;
                float nextX = Math.max(0f, Math.min(maxSlide, startTranslationX + dx));
                thumbView.setTranslationX(nextX);
                float progress = nextX / maxSlide;
                labelView.setAlpha(Math.max(0f, 1f - progress * 1.45f));
                if (progress >= 0.94f) {
                    completeSlide(maxSlide);
                }
                return true;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (!isDragging) {
                    return false;
                }
                isDragging = false;
                getParent().requestDisallowInterceptTouchEvent(false);
                float currentProgress = thumbView.getTranslationX() / maxSlide;
                if (event.getActionMasked() == MotionEvent.ACTION_UP && currentProgress >= 0.78f) {
                    completeSlide(maxSlide);
                } else {
                    thumbView.animate()
                            .translationX(0f)
                            .scaleX(1f)
                            .scaleY(1f)
                            .setDuration(240)
                            .setInterpolator(new OvershootInterpolator(0.9f))
                            .start();
                    labelView.animate()
                            .alpha(1f)
                            .setDuration(200)
                            .setInterpolator(new DecelerateInterpolator())
                            .start();
                }
                return true;
        }
        return super.onTouchEvent(event);
    }

    private void completeSlide(float maxSlide) {
        if (completed) {
            return;
        }
        completed = true;
        isDragging = false;
        thumbView.animate()
                .translationX(maxSlide)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(110)
                .withEndAction(() -> {
                    if (slideCompleteListener != null) {
                        slideCompleteListener.onSlideComplete();
                    }
                })
                .start();
        labelView.animate().alpha(0f).setDuration(90).start();
    }
}
