package com.example.iphonecontacts.util;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

import androidx.annotation.Nullable;

import com.example.iphonecontacts.R;

/**
 * iOS-inspired spring touch animations, micro-interactions, and Activity transitions.
 */
public final class IosAnimHelper {

    /**
     * Optional callback notified on spring press/release transitions.
     */
    public interface OnSpringTouchListener {
        void onTouchStateChanged(boolean pressed);
    }

    private IosAnimHelper() {
    }

    @SuppressLint("ClickableViewAccessibility")
    public static void applySpringTouch(View view) {
        applySpringTouch(view, null);
    }

    @SuppressLint("ClickableViewAccessibility")
    public static void applySpringTouch(View view, @Nullable OnSpringTouchListener listener) {
        if (view == null) {
            return;
        }
        view.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (listener != null) {
                        listener.onTouchStateChanged(true);
                    }
                    v.animate()
                            .scaleX(0.94f)
                            .scaleY(0.94f)
                            .alpha(0.86f)
                            .setDuration(90)
                            .setInterpolator(new DecelerateInterpolator(1.2f))
                            .start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (listener != null) {
                        listener.onTouchStateChanged(false);
                    }
                    v.animate()
                            .scaleX(1.0f)
                            .scaleY(1.0f)
                            .alpha(1.0f)
                            .setDuration(220)
                            .setInterpolator(new OvershootInterpolator(1.3f))
                            .start();
                    break;
            }
            return false;
        });
    }

    public static void animateBubbleShow(View bubble) {
        if (bubble == null) {
            return;
        }
        if (bubble.getVisibility() != View.VISIBLE) {
            bubble.setVisibility(View.VISIBLE);
            bubble.setScaleX(0.76f);
            bubble.setScaleY(0.76f);
            bubble.setAlpha(0f);
            bubble.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .alpha(1f)
                    .setDuration(150)
                    .setInterpolator(new OvershootInterpolator(1.2f))
                    .start();
        }
    }

    public static void animateBubbleHide(View bubble) {
        if (bubble == null || bubble.getVisibility() != View.VISIBLE) {
            return;
        }
        bubble.animate()
                .scaleX(0.82f)
                .scaleY(0.82f)
                .alpha(0f)
                .setDuration(120)
                .withEndAction(() -> {
                    bubble.setVisibility(View.GONE);
                    bubble.setScaleX(1f);
                    bubble.setScaleY(1f);
                    bubble.setAlpha(1f);
                })
                .start();
    }

    public static void animateSearchFocus(View pillView, boolean focused) {
        if (pillView == null) {
            return;
        }
        pillView.setBackgroundResource(focused
                ? R.drawable.bg_glass_search_pill_focused
                : R.drawable.bg_glass_search_pill);
        pillView.animate()
                .scaleX(focused ? 1.015f : 1.0f)
                .scaleY(focused ? 1.02f : 1.0f)
                .setDuration(180)
                .setInterpolator(new DecelerateInterpolator(1.5f))
                .start();
    }

    public static void animateEntranceStagger(View... views) {
        if (views == null) {
            return;
        }
        float offset = 0f;
        for (int i = 0; i < views.length; i++) {
            View v = views[i];
            if (v == null || v.getVisibility() != View.VISIBLE) {
                continue;
            }
            if (offset == 0f) {
                offset = 18f * v.getResources().getDisplayMetrics().density;
            }
            v.setAlpha(0f);
            v.setTranslationY(offset);
            v.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setStartDelay(i * 35L)
                    .setDuration(260)
                    .setInterpolator(new DecelerateInterpolator(1.6f))
                    .start();
        }
    }

    public static void animateFadeSlideIn(View view) {
        if (view == null) {
            return;
        }
        float offset = 12f * view.getResources().getDisplayMetrics().density;
        view.setAlpha(0f);
        view.setTranslationY(offset);
        view.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(210)
                .setInterpolator(new DecelerateInterpolator(1.6f))
                .start();
    }

    @SuppressWarnings("deprecation")
    public static void applyOpenTransition(Activity activity) {
        if (activity == null) {
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            activity.overrideActivityTransition(
                    Activity.OVERRIDE_TRANSITION_OPEN,
                    R.anim.slide_in_right,
                    R.anim.slide_out_left);
        } else {
            activity.overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left);
        }
    }

    @SuppressWarnings("deprecation")
    public static void applyCloseTransition(Activity activity) {
        if (activity == null) {
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            activity.overrideActivityTransition(
                    Activity.OVERRIDE_TRANSITION_CLOSE,
                    R.anim.slide_in_left,
                    R.anim.slide_out_right);
        } else {
            activity.overridePendingTransition(R.anim.slide_in_left, R.anim.slide_out_right);
        }
    }
}
