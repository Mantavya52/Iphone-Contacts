package com.example.iphonecontacts.ui.call;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.core.widget.ImageViewCompat;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.util.ButtonStyleHelper;
import com.example.iphonecontacts.util.CallerButtonsConfig;
import com.example.iphonecontacts.util.CallerButtonsConfig.ButtonLayoutStyle;
import com.example.iphonecontacts.util.IosAnimHelper;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Shared ongoing-call buttons stage rendering all 5 {@link ButtonLayoutStyle} layouts
 * (Default Liquid Glass, Enlarge, Classic, Sleek, Compact) and optional animated rainbow
 * LED borders around every button. Used identically in {@code InCallActivity} and
 * {@code CustomizeCallActivity} (mini and full-screen previews).
 */
public class CallerButtonsStageView extends LinearLayout {

    public enum Action {
        MANAGE,
        ADD,
        HOLD,
        SPEAKER,
        MUTE,
        KEYPAD,
        MERGE,
        FACETIME,
        END
    }

    public interface ActionListener {
        void onActionClicked(@NonNull Action action);
    }

    private static final class ButtonBinding {
        final Action action;
        final LedButtonRingView ringView;
        final ImageView iconView;

        ButtonBinding(
                @NonNull Action action,
                @NonNull LedButtonRingView ringView,
                @NonNull ImageView iconView) {
            this.action = action;
            this.ringView = ringView;
            this.iconView = iconView;
        }
    }

    private static final long LED_CYCLE_DURATION_MS = 2600L;

    private final List<ButtonBinding> activeButtons = new ArrayList<>();
    private final Map<Action, ButtonBinding> buttonMap = new EnumMap<>(Action.class);

    @Nullable
    private ActionListener actionListener;
    @Nullable
    private ValueAnimator ledAnimator;

    private CallerButtonsConfig currentConfig = CallerButtonsConfig.defaults();
    private ButtonStyleHelper.ButtonStyle currentEndButtonStyle = ButtonStyleHelper.ButtonStyle.DEFAULT;
    private float previewScale = 1.0f;
    private boolean interactive = true;
    private float animationPhase = 0f;

    private boolean isMuted = false;
    private boolean isSpeakerOn = false;
    private boolean isOnHold = false;
    private boolean isRecording = false;
    private boolean canMerge = false;
    private boolean canHold = true;

    @Nullable
    private ButtonLayoutStyle builtStyle = null;
    private float builtScale = -1f;
    private boolean builtInteractive = false;

    public CallerButtonsStageView(@NonNull Context context) {
        this(context, null);
    }

    public CallerButtonsStageView(@NonNull Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public CallerButtonsStageView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        setClipChildren(false);
        setClipToPadding(false);
    }

    public void setActionListener(@Nullable ActionListener listener) {
        this.actionListener = listener;
    }

    public void setInteractive(boolean interactive) {
        if (this.interactive != interactive) {
            this.interactive = interactive;
            builtStyle = null;
            rebuildIfNeeded();
            updateButtonStates();
        }
    }

    public void setPreviewScale(float scale) {
        float clamped = Math.max(0.3f, Math.min(1.5f, scale));
        if (Math.abs(this.previewScale - clamped) > 0.001f) {
            this.previewScale = clamped;
            builtStyle = null;
            rebuildIfNeeded();
            updateButtonStates();
            syncLedAnimationState();
        }
    }

    public void setConfig(
            @NonNull CallerButtonsConfig config,
            @NonNull ButtonStyleHelper.ButtonStyle endButtonStyle) {
        boolean endStyleChanged = this.currentEndButtonStyle != endButtonStyle;
        this.currentConfig = config;
        this.currentEndButtonStyle = endButtonStyle;
        rebuildIfNeeded();
        if (endStyleChanged) {
            updateButtonStates();
        } else {
            updateButtonStates();
        }
        syncLedAnimationState();
    }

    public void setCallControlStates(
            boolean isMuted,
            boolean isSpeakerOn,
            boolean isOnHold,
            boolean canMerge,
            boolean canHold) {
        setCallControlStates(isMuted, isSpeakerOn, isOnHold, isRecording, canMerge, canHold);
    }

    public void setCallControlStates(
            boolean isMuted,
            boolean isSpeakerOn,
            boolean isOnHold,
            boolean isRecording,
            boolean canMerge,
            boolean canHold) {
        this.isMuted = isMuted;
        this.isSpeakerOn = isSpeakerOn;
        this.isOnHold = isOnHold;
        this.isRecording = isRecording;
        this.canMerge = canMerge;
        this.canHold = canHold;
        updateButtonStates();
    }

    public void startAnimation() {
        syncLedAnimationState();
    }

    public void stopAnimation() {
        if (ledAnimator != null) {
            ledAnimator.cancel();
            ledAnimator.removeAllUpdateListeners();
            ledAnimator = null;
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        syncLedAnimationState();
    }

    @Override
    protected void onDetachedFromWindow() {
        stopAnimation();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onVisibilityChanged(@NonNull View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        syncLedAnimationState();
    }

    private void rebuildIfNeeded() {
        if (builtStyle == currentConfig.style
                && Math.abs(builtScale - previewScale) < 0.001f
                && builtInteractive == interactive) {
            return;
        }
        builtStyle = currentConfig.style;
        builtScale = previewScale;
        builtInteractive = interactive;

        removeAllViews();
        activeButtons.clear();
        buttonMap.clear();

        Action[][] rows = getRowsForStyle(currentConfig.style);
        float density = getResources().getDisplayMetrics().density;
        int rowGapPx = Math.round(getRowGapDp(currentConfig.style) * previewScale * density);

        for (int r = 0; r < rows.length; r++) {
            Action[] rowActions = rows[r];
            LinearLayout rowLayout = new LinearLayout(getContext());
            rowLayout.setOrientation(HORIZONTAL);
            rowLayout.setGravity(Gravity.CENTER);
            rowLayout.setClipChildren(false);
            rowLayout.setClipToPadding(false);

            LayoutParams rowLp = new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            if (r < rows.length - 1) {
                rowLp.bottomMargin = rowGapPx;
            }
            addView(rowLayout, rowLp);

            for (Action action : rowActions) {
                View cell = createButtonCell(action);
                LayoutParams cellLp = new LayoutParams(
                        0,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        1f);
                rowLayout.addView(cell, cellLp);
            }
        }
    }

    @NonNull
    private Action[][] getRowsForStyle(@NonNull ButtonLayoutStyle style) {
        switch (style) {
            case ENLARGE:
            case CLASSIC:
                return new Action[][]{
                        {Action.MANAGE, Action.ADD, Action.HOLD},
                        {Action.SPEAKER, Action.MUTE, Action.KEYPAD},
                        {Action.END}
                };
            case SLEEK:
                return new Action[][]{
                        {Action.ADD, Action.HOLD, Action.MUTE},
                        {Action.SPEAKER, Action.END, Action.KEYPAD}
                };
            case COMPACT:
                return new Action[][]{
                        {Action.MANAGE, Action.HOLD, Action.ADD, Action.MERGE},
                        {Action.KEYPAD, Action.MUTE, Action.SPEAKER, Action.END}
                };
            case DEFAULT:
            default:
                return new Action[][]{
                        {Action.SPEAKER, Action.FACETIME, Action.MUTE},
                        {Action.HOLD, Action.END, Action.KEYPAD}
                };
        }
    }

    private float getButtonDiameterDp(@NonNull ButtonLayoutStyle style) {
        switch (style) {
            case ENLARGE:
                return 72f;
            case CLASSIC:
                return 58f;
            case SLEEK:
                return 64f;
            case COMPACT:
                return 54f;
            case DEFAULT:
            default:
                return 70f;
        }
    }

    private float getIconSizeDp(@NonNull ButtonLayoutStyle style, boolean isEnd) {
        switch (style) {
            case ENLARGE:
                return isEnd ? 31f : 29f;
            case CLASSIC:
                return isEnd ? 26f : 24f;
            case SLEEK:
                return isEnd ? 28f : 26f;
            case COMPACT:
                return isEnd ? 24f : 22f;
            case DEFAULT:
            default:
                return isEnd ? 30f : 28f;
        }
    }

    private float getRowGapDp(@NonNull ButtonLayoutStyle style) {
        switch (style) {
            case ENLARGE:
                return 18f;
            case CLASSIC:
                return 16f;
            case SLEEK:
                return 22f;
            case COMPACT:
                return 20f;
            case DEFAULT:
            default:
                return 22f;
        }
    }

    @NonNull
    private View createButtonCell(@NonNull Action action) {
        Context context = getContext();
        float density = context.getResources().getDisplayMetrics().density;
        ButtonLayoutStyle style = currentConfig.style;

        LinearLayout cell = new LinearLayout(context);
        cell.setOrientation(VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setClipChildren(false);
        cell.setClipToPadding(false);

        int btnSizePx = Math.max(
                Math.round(24f * density),
                Math.round(getButtonDiameterDp(style) * previewScale * density));
        int iconSizePx = Math.max(
                Math.round(12f * density),
                Math.round(getIconSizeDp(style, action == Action.END) * previewScale * density));

        LedButtonRingView ringView = new LedButtonRingView(context);
        ringView.setPreviewScale(previewScale);
        ringView.setLayoutParams(new LayoutParams(btnSizePx, btnSizePx));

        ImageView iconView = new ImageView(context);
        FrameLayout.LayoutParams iconLp = new FrameLayout.LayoutParams(
                iconSizePx,
                iconSizePx,
                Gravity.CENTER);
        iconView.setLayoutParams(iconLp);
        iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iconView.setImageResource(getIconRes(action));
        iconView.setContentDescription(context.getString(getLabelRes(action)));
        ringView.addView(iconView);

        if (interactive) {
            ringView.setClickable(true);
            ringView.setFocusable(true);
            if (action != Action.FACETIME) {
                IosAnimHelper.applySpringTouch(ringView);
                ringView.setOnClickListener(v -> {
                    if (actionListener != null) {
                        actionListener.onActionClicked(action);
                    }
                });
            } else {
                ringView.setAlpha(0.55f);
            }
        } else {
            ringView.setClickable(false);
            ringView.setFocusable(false);
        }

        cell.addView(ringView);

        TextView label = new TextView(context);
        label.setText(getLabelRes(action));
        label.setTextColor(Color.WHITE);
        label.setMaxLines(1);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setGravity(Gravity.CENTER);
        float labelSp = (style == ButtonLayoutStyle.COMPACT ? 12f : 13f) * previewScale;
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(7.5f, labelSp));
        label.setShadowLayer(2f * previewScale, 0f, 1f * previewScale, 0x80000000);
        if (interactive && action == Action.FACETIME) {
            label.setAlpha(0.7f);
        }

        LayoutParams labelLp = new LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        labelLp.topMargin = Math.max(
                Math.round(3f * density),
                Math.round(7f * previewScale * density));
        cell.addView(label, labelLp);

        ButtonBinding binding = new ButtonBinding(action, ringView, iconView);
        activeButtons.add(binding);
        buttonMap.put(action, binding);
        return cell;
    }

    private void updateButtonStates() {
        Context context = getContext();
        boolean whiteCircleStyle = currentConfig.style.usesWhiteCircleAppearance();
        int white = ContextCompat.getColor(context, R.color.white);
        int black = 0xFF14151A;

        for (ButtonBinding b : activeButtons) {
            b.ringView.setLedEnabled(currentConfig.ledBorderEnabled);
            b.ringView.setAnimationPhase(animationPhase);

            if (b.action == Action.END) {
                if (whiteCircleStyle) {
                    b.ringView.setBackgroundResource(R.drawable.bg_caller_button_red);
                    b.ringView.setElevation(0f);
                    int iconSizePx = Math.max(
                            Math.round(12f * getResources().getDisplayMetrics().density),
                            Math.round(getIconSizeDp(currentConfig.style, true)
                                    * previewScale
                                    * getResources().getDisplayMetrics().density));
                    FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) b.iconView.getLayoutParams();
                    lp.width = iconSizePx;
                    lp.height = iconSizePx;
                    lp.gravity = Gravity.CENTER;
                    b.iconView.setLayoutParams(lp);
                    b.iconView.setImageResource(R.drawable.ic_phone_decline);
                    ImageViewCompat.setImageTintList(b.iconView, ColorStateList.valueOf(white));
                } else {
                    int iconDp = Math.max(12, Math.round(getIconSizeDp(currentConfig.style, true) * previewScale));
                    ButtonStyleHelper.applyEndCallButtonStyle(
                            b.ringView,
                            b.iconView,
                            currentEndButtonStyle,
                            iconDp,
                            6f * previewScale);
                }
                continue;
            }

            boolean toggledActive = isActionActive(b.action);
            if (whiteCircleStyle) {
                b.ringView.setBackgroundResource(
                        toggledActive ? R.drawable.bg_caller_button_active : R.drawable.bg_caller_button_white);
                ImageViewCompat.setImageTintList(
                        b.iconView,
                        ColorStateList.valueOf(toggledActive ? white : black));
            } else {
                b.ringView.setBackgroundResource(
                        toggledActive ? R.drawable.bg_in_call_circle_active : R.drawable.bg_detail_circle);
                ImageViewCompat.setImageTintList(
                        b.iconView,
                        ColorStateList.valueOf(toggledActive ? black : white));
            }

            if (interactive) {
                if (b.action == Action.MERGE) {
                    b.ringView.setAlpha(canMerge ? 1.0f : 0.48f);
                } else if (b.action == Action.FACETIME) {
                    b.ringView.setAlpha(0.55f);
                } else {
                    b.ringView.setAlpha(1.0f);
                }
            } else {
                b.ringView.setAlpha(b.action == Action.FACETIME ? 0.65f : 1.0f);
            }
        }
    }

    private boolean isActionActive(@NonNull Action action) {
        switch (action) {
            case SPEAKER:
                return isSpeakerOn;
            case MUTE:
                return isMuted;
            case HOLD:
                return isOnHold || isRecording;
            default:
                return false;
        }
    }

    private void syncLedAnimationState() {
        boolean shouldAnimate = currentConfig.ledBorderEnabled
                && isAttachedToWindow()
                && getVisibility() == VISIBLE;
        if (!shouldAnimate) {
            stopAnimation();
            for (ButtonBinding b : activeButtons) {
                b.ringView.setLedEnabled(currentConfig.ledBorderEnabled);
                b.ringView.invalidate();
            }
            return;
        }

        if (ledAnimator != null) {
            if (!ledAnimator.isRunning()) {
                ledAnimator.start();
            }
            return;
        }

        ledAnimator = ValueAnimator.ofFloat(0f, 1f);
        ledAnimator.setDuration(LED_CYCLE_DURATION_MS);
        ledAnimator.setRepeatCount(ValueAnimator.INFINITE);
        ledAnimator.setRepeatMode(ValueAnimator.RESTART);
        ledAnimator.setInterpolator(new LinearInterpolator());
        ledAnimator.addUpdateListener(anim -> {
            animationPhase = (float) anim.getAnimatedValue();
            for (ButtonBinding b : activeButtons) {
                b.ringView.setAnimationPhase(animationPhase);
            }
        });
        ledAnimator.start();
    }

    @DrawableRes
    private int getIconRes(@NonNull Action action) {
        switch (action) {
            case MANAGE:
                return R.drawable.ic_people;
            case ADD:
                return R.drawable.ic_add_call;
            case HOLD:
                return R.drawable.ic_more_dots;
            case SPEAKER:
                return R.drawable.ic_speaker;
            case MUTE:
                return R.drawable.ic_mute;
            case KEYPAD:
                return R.drawable.ic_keypad;
            case MERGE:
                return R.drawable.ic_merge_calls;
            case FACETIME:
                return R.drawable.ic_video;
            case END:
            default:
                return R.drawable.ic_phone_decline;
        }
    }

    @StringRes
    private int getLabelRes(@NonNull Action action) {
        switch (action) {
            case MANAGE:
                return R.string.in_call_manage;
            case ADD:
                return R.string.in_call_add;
            case HOLD:
                return R.string.in_call_more;
            case SPEAKER:
                return R.string.in_call_speaker;
            case MUTE:
                return R.string.in_call_mute;
            case KEYPAD:
                return R.string.in_call_keypad;
            case MERGE:
                return R.string.in_call_merge;
            case FACETIME:
                return R.string.in_call_facetime;
            case END:
            default:
                return R.string.in_call_end;
        }
    }
}
