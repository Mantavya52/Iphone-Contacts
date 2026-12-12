package com.example.iphonecontacts.ui.call;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.CornerPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.ColorInt;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.ImageViewCompat;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.databinding.ViewCallThemeStageBinding;
import com.example.iphonecontacts.util.CallThemeCatalog.CallThemeOption;
import com.example.iphonecontacts.util.IosAnimHelper;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Shared Call Theme stage rendering the procedural backdrop, geometric portrait frame
 * (with contact profile photo or theme cartoon fallback), themed typography, and interactive
 * incoming / outgoing call controls for all {@link CallThemeOption} themes.
 */
public class CallThemeStageView extends FrameLayout {

    public interface ThemeActionListener {
        void onAcceptClicked();
        void onDeclineClicked();
        void onMessageClicked();
        void onVoicemailClicked();
        void onMuteClicked();
        void onKeypadClicked();
        void onSpeakerClicked();
        void onHoldClicked();
        void onEndClicked();
    }

    private enum ButtonShape {
        DARK_TRANSLUCENT_CIRCLE,
        SOLID_BLACK_CIRCLE,
        WHITE_OUTLINED_CIRCLE,
        WHITE_SQUIRCLE,
        DARK_OUTLINED_CIRCLE,
        FROSTED_LIGHT_CIRCLE,
        ORBITAL_DARK_CIRCLE,
        FROSTED_DARK_CIRCLE,
        NEUMORPHIC_LIGHT_CIRCLE,
        DARK_GLASS_CIRCLE,
        HEXAGON_SOLID,
        NEON_RIM_WHITE_CIRCLE,
        RAINBOW_RIM_WHITE_CIRCLE,
        SOLID_WHITE_CIRCLE,
        BORDERLESS_ICON
    }

    private enum OngoingAction {
        NONE,
        MUTE,
        KEYPAD,
        SPEAKER,
        HOLD,
        END
    }

    private final ViewCallThemeStageBinding binding;
    @Nullable
    private ThemeActionListener actionListener;
    private boolean thumbnailMode = false;
    private boolean controlsVisible = true;
    private int lastLaidOutW = -1;
    private int lastLaidOutH = -1;

    private CallThemeOption currentTheme = CallThemeOption.CRIMSON_HEXAGON;
    private boolean currentIncoming = true;
    private String currentName = "";
    private String currentStatus = "";
    @Nullable
    private String currentPhotoUri = null;
    @Nullable
    private String currentNumber = null;
    private boolean currentMuted = false;
    private boolean currentSpeaker = false;
    private boolean currentOnHold = false;
    private boolean currentRecording = false;
    private int topInsetPx = 0;
    private int bottomInsetPx = 0;

    private OngoingAction slotAAction = OngoingAction.NONE;
    private OngoingAction slotBAction = OngoingAction.NONE;
    private OngoingAction slotCAction = OngoingAction.NONE;
    private OngoingAction slotDAction = OngoingAction.NONE;
    private OngoingAction slotEAction = OngoingAction.NONE;
    private OngoingAction slotFAction = OngoingAction.NONE;
    private OngoingAction slotGAction = OngoingAction.NONE;

    private OngoingAction leftIncomingAction = OngoingAction.NONE;
    private OngoingAction centerIncomingAction = OngoingAction.NONE;
    private OngoingAction extraIncomingAction = OngoingAction.NONE;
    private OngoingAction rightIncomingAction = OngoingAction.NONE;

    private final List<NeonGradientRimDrawable> activeAnimatedRims = new ArrayList<>();
    @Nullable
    private ValueAnimator buttonLedAnimator;
    private float buttonLedPhase = 0f;

    public CallThemeStageView(@NonNull Context context) {
        this(context, null);
    }

    public CallThemeStageView(@NonNull Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public CallThemeStageView(
            @NonNull Context context,
            @Nullable AttributeSet attrs,
            int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        binding = ViewCallThemeStageBinding.inflate(LayoutInflater.from(context), this, true);
        setupClickListeners();
    }

    public void setActionListener(@Nullable ThemeActionListener listener) {
        this.actionListener = listener;
    }

    public void setThumbnailMode(boolean thumbnailMode) {
        this.thumbnailMode = thumbnailMode;
        binding.callThemeCanvas.setThumbnailMode(thumbnailMode);
        if (thumbnailMode) {
            binding.pastelSlideToAnswer.setEnabled(false);
        } else {
            binding.pastelSlideToAnswer.setEnabled(true);
            applySpringTouches();
        }
        syncButtonLedAnimation();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        syncButtonLedAnimation();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (buttonLedAnimator != null) {
            buttonLedAnimator.cancel();
        }
        super.onDetachedFromWindow();
    }

    private void syncButtonLedAnimation() {
        boolean shouldAnimate = !thumbnailMode
                && controlsVisible
                && isAttachedToWindow()
                && (currentTheme == CallThemeOption.NEON_CYBER
                || currentTheme == CallThemeOption.RAINBOW_BLOOM)
                && (!activeAnimatedRims.isEmpty()
                || (currentTheme == CallThemeOption.NEON_CYBER && currentIncoming));
        if (shouldAnimate) {
            if (buttonLedAnimator == null) {
                buttonLedAnimator = ValueAnimator.ofFloat(0f, 360f);
                buttonLedAnimator.setDuration(2200L);
                buttonLedAnimator.setRepeatCount(ValueAnimator.INFINITE);
                buttonLedAnimator.setInterpolator(new LinearInterpolator());
                buttonLedAnimator.addUpdateListener(anim -> {
                    buttonLedPhase = (float) anim.getAnimatedValue();
                    for (NeonGradientRimDrawable rim : activeAnimatedRims) {
                        rim.setPhase(buttonLedPhase);
                    }
                    if (currentTheme == CallThemeOption.NEON_CYBER && currentIncoming) {
                        binding.pastelSlideToAnswer.setLedPhase(buttonLedPhase);
                    }
                });
            }
            if (!buttonLedAnimator.isStarted()) {
                buttonLedAnimator.start();
            }
        } else if (buttonLedAnimator != null && buttonLedAnimator.isStarted()) {
            buttonLedAnimator.cancel();
        }
    }

    public void setControlsVisible(boolean visible) {
        if (this.controlsVisible != visible) {
            this.controlsVisible = visible;
            applyLayout();
        }
    }

    public void setInsets(int topPx, int bottomPx) {
        if (this.topInsetPx != topPx || this.bottomInsetPx != bottomPx) {
            this.topInsetPx = topPx;
            this.bottomInsetPx = bottomPx;
            applyLayout();
        }
    }

    public void setRecording(boolean isRecording) {
        if (this.currentRecording != isRecording) {
            this.currentRecording = isRecording;
            applyLayout();
        }
    }

    public void resetSlideToAnswer() {
        binding.pastelSlideToAnswer.reset();
    }

    public void bind(
            @NonNull CallThemeOption theme,
            boolean isIncoming,
            @NonNull String callerName,
            @NonNull String statusText,
            @Nullable String photoUri,
            @Nullable String phoneNumber,
            boolean isMuted,
            boolean isSpeakerOn,
            boolean isOnHold) {
        this.currentTheme = theme;
        this.currentIncoming = isIncoming;
        this.currentName = callerName;
        this.currentStatus = statusText;
        this.currentPhotoUri = photoUri;
        this.currentNumber = phoneNumber;
        this.currentMuted = isMuted;
        this.currentSpeaker = isSpeakerOn;
        this.currentOnHold = isOnHold;

        binding.callThemeCanvas.setThemeState(theme, photoUri, isIncoming);
        applyLayout();
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        return thumbnailMode || super.onInterceptTouchEvent(ev);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w > 0 && h > 0 && (w != lastLaidOutW || h != lastLaidOutH)) {
            lastLaidOutW = w;
            lastLaidOutH = h;
            post(this::applyLayout);
        }
    }

    private void applySpringTouches() {
        IosAnimHelper.applySpringTouch(binding.btnOrbitalAccept);
        IosAnimHelper.applySpringTouch(binding.btnAmberVoicemail);
        IosAnimHelper.applySpringTouch(binding.btnAmberMessage);
        IosAnimHelper.applySpringTouch(binding.btnThemeDecline);
        IosAnimHelper.applySpringTouch(binding.btnThemeMessage);
        IosAnimHelper.applySpringTouch(binding.btnThemeExtra);
        IosAnimHelper.applySpringTouch(binding.btnThemeAccept);
        IosAnimHelper.applySpringTouch(binding.llBottomMessageWrap);
        IosAnimHelper.applySpringTouch(binding.btnPastelVoicemail);
        IosAnimHelper.applySpringTouch(binding.btnPastelMessage);
        IosAnimHelper.applySpringTouch(binding.btnPastelDismiss);
        IosAnimHelper.applySpringTouch(binding.btnOngoingA);
        IosAnimHelper.applySpringTouch(binding.btnOngoingB);
        IosAnimHelper.applySpringTouch(binding.btnOngoingC);
        IosAnimHelper.applySpringTouch(binding.btnOngoingD);
        IosAnimHelper.applySpringTouch(binding.btnOngoingE);
        IosAnimHelper.applySpringTouch(binding.btnOngoingF);
        IosAnimHelper.applySpringTouch(binding.btnOngoingG);
        IosAnimHelper.applySpringTouch(binding.btnPastelEndPill);
        IosAnimHelper.applySpringTouch(binding.btnBottomEndCircle);
        IosAnimHelper.applySpringTouch(binding.btnDockMute);
        IosAnimHelper.applySpringTouch(binding.btnDockKeypad);
        IosAnimHelper.applySpringTouch(binding.btnDockSpeaker);
        IosAnimHelper.applySpringTouch(binding.btnDockHold);
    }

    private void setupClickListeners() {
        binding.btnOrbitalAccept.setOnClickListener(v -> {
            if (!thumbnailMode && actionListener != null) {
                actionListener.onAcceptClicked();
            }
        });
        binding.btnAmberVoicemail.setOnClickListener(v -> {
            if (!thumbnailMode && actionListener != null) {
                actionListener.onVoicemailClicked();
            }
        });
        binding.btnAmberMessage.setOnClickListener(v -> {
            if (!thumbnailMode && actionListener != null) {
                actionListener.onMessageClicked();
            }
        });
        binding.btnThemeDecline.setOnClickListener(v -> dispatchIncomingButton(leftIncomingAction, false));
        binding.btnThemeMessage.setOnClickListener(v -> dispatchIncomingButton(centerIncomingAction, true));
        binding.btnThemeExtra.setOnClickListener(v -> dispatchIncomingButton(extraIncomingAction, true));
        binding.btnThemeAccept.setOnClickListener(v -> dispatchIncomingButton(rightIncomingAction, false));
        binding.llBottomMessageWrap.setOnClickListener(v -> {
            if (!thumbnailMode && actionListener != null) {
                actionListener.onMessageClicked();
            }
        });

        binding.btnPastelVoicemail.setOnClickListener(v -> {
            if (!thumbnailMode && actionListener != null) {
                actionListener.onVoicemailClicked();
            }
        });
        binding.btnPastelMessage.setOnClickListener(v -> {
            if (!thumbnailMode && actionListener != null) {
                actionListener.onMessageClicked();
            }
        });
        binding.btnPastelDismiss.setOnClickListener(v -> {
            if (!thumbnailMode && actionListener != null) {
                actionListener.onDeclineClicked();
            }
        });
        binding.pastelSlideToAnswer.setOnSlideCompleteListener(() -> {
            if (!thumbnailMode && actionListener != null) {
                actionListener.onAcceptClicked();
            }
        });
        binding.btnPastelEndPill.setOnClickListener(v -> {
            if (!thumbnailMode && actionListener != null) {
                actionListener.onEndClicked();
            }
        });
        binding.btnBottomEndCircle.setOnClickListener(v -> {
            if (!thumbnailMode && actionListener != null) {
                actionListener.onEndClicked();
            }
        });

        binding.btnDockMute.setOnClickListener(v -> dispatchOngoingAction(OngoingAction.MUTE));
        binding.btnDockKeypad.setOnClickListener(v -> dispatchOngoingAction(OngoingAction.KEYPAD));
        binding.btnDockSpeaker.setOnClickListener(v -> dispatchOngoingAction(OngoingAction.SPEAKER));
        binding.btnDockHold.setOnClickListener(v -> dispatchOngoingAction(OngoingAction.HOLD));

        binding.btnOngoingA.setOnClickListener(v -> dispatchOngoingAction(slotAAction));
        binding.btnOngoingB.setOnClickListener(v -> dispatchOngoingAction(slotBAction));
        binding.btnOngoingC.setOnClickListener(v -> dispatchOngoingAction(slotCAction));
        binding.btnOngoingD.setOnClickListener(v -> dispatchOngoingAction(slotDAction));
        binding.btnOngoingE.setOnClickListener(v -> dispatchOngoingAction(slotEAction));
        binding.btnOngoingF.setOnClickListener(v -> dispatchOngoingAction(slotFAction));
        binding.btnOngoingG.setOnClickListener(v -> dispatchOngoingAction(slotGAction));
    }

    private void dispatchIncomingButton(@NonNull OngoingAction mapped, boolean isNeutral) {
        if (thumbnailMode || actionListener == null) {
            return;
        }
        if (mapped == OngoingAction.END) {
            actionListener.onDeclineClicked();
        } else if (mapped == OngoingAction.SPEAKER) {
            actionListener.onAcceptClicked();
        } else if (mapped == OngoingAction.MUTE) {
            actionListener.onVoicemailClicked();
        } else if (mapped == OngoingAction.HOLD) {
            actionListener.onMessageClicked();
        } else if (isNeutral) {
            actionListener.onMessageClicked();
        }
    }

    private void dispatchOngoingAction(@NonNull OngoingAction action) {
        if (thumbnailMode || actionListener == null) {
            return;
        }
        switch (action) {
            case MUTE:
                actionListener.onMuteClicked();
                break;
            case KEYPAD:
                actionListener.onKeypadClicked();
                break;
            case SPEAKER:
                actionListener.onSpeakerClicked();
                break;
            case HOLD:
                actionListener.onHoldClicked();
                break;
            case END:
                actionListener.onEndClicked();
                break;
            case NONE:
                break;
        }
    }

    private int getTabletExtraHorizPad(float density) {
        if (thumbnailMode) {
            return 0;
        }
        int w = getWidth();
        if (w <= 0) {
            return 0;
        }
        int maxStageWidth = Math.round(460f * density);
        return Math.max(0, (w - maxStageWidth) / 2);
    }

    private float computeScale() {
        float density = getResources().getDisplayMetrics().density;
        int w = getWidth();
        if (w <= 0) {
            return thumbnailMode ? 0.44f : 1.0f;
        }
        return Math.max(0.32f, Math.min(1.18f, w / (360f * density)));
    }

    private void applyLayout() {
        float density = getResources().getDisplayMetrics().density;
        float scale = computeScale();
        int h = getHeight();
        if (h <= 0) {
            h = Math.round((thumbnailMode ? 270f : 720f) * density);
        }

        String displayName = TextUtils.isEmpty(currentName) ? "Unknown" : currentName;
        String resolvedStatus = !TextUtils.isEmpty(currentStatus)
                ? currentStatus
                : getContext().getString(
                currentIncoming ? R.string.button_style_incoming_call : R.string.in_call_calling);
        boolean hasNumber = !TextUtils.isEmpty(currentNumber)
                && !currentNumber.trim().equalsIgnoreCase(displayName.trim());

        applyInfoSection(displayName, resolvedStatus, hasNumber ? currentNumber : null, scale, density, h);
        applyControlsSection(scale, density, h);
        if (currentTheme == CallThemeOption.FROSTED_GLASS && controlsVisible) {
            post(this::syncFrostedButtonSpots);
        } else {
            binding.callThemeCanvas.setFrostedButtonSpots(null);
        }
    }

    private void syncFrostedButtonSpots() {
        if (currentTheme != CallThemeOption.FROSTED_GLASS || !controlsVisible) {
            binding.callThemeCanvas.setFrostedButtonSpots(null);
            return;
        }
        List<RectF> spots = new ArrayList<>();
        if (currentIncoming) {
            addFrostedSpot(spots, binding.btnThemeMessage);
            addFrostedSpot(spots, binding.btnThemeExtra);
        } else {
            if (slotAAction != OngoingAction.NONE && slotAAction != OngoingAction.END) {
                addFrostedSpot(spots, binding.btnOngoingA);
            }
            if (slotBAction != OngoingAction.NONE && slotBAction != OngoingAction.END) {
                addFrostedSpot(spots, binding.btnOngoingB);
            }
            if (slotCAction != OngoingAction.NONE && slotCAction != OngoingAction.END) {
                addFrostedSpot(spots, binding.btnOngoingC);
            }
            if (slotDAction != OngoingAction.NONE && slotDAction != OngoingAction.END) {
                addFrostedSpot(spots, binding.btnOngoingD);
            }
        }
        binding.callThemeCanvas.setFrostedButtonSpots(spots);
    }

    private void addFrostedSpot(@NonNull List<RectF> spots, @NonNull View target) {
        if (target.getVisibility() != View.VISIBLE || target.getWidth() <= 0 || target.getHeight() <= 0) {
            return;
        }
        Rect r = new Rect(0, 0, target.getWidth(), target.getHeight());
        offsetDescendantRectToMyCoords(target, r);
        int canvasLeft = binding.callThemeCanvas.getLeft();
        int canvasTop = binding.callThemeCanvas.getTop();
        spots.add(new RectF(
                r.left - canvasLeft,
                r.top - canvasTop,
                r.right - canvasLeft,
                r.bottom - canvasTop));
    }

    private void applyInfoSection(
            @NonNull String name,
            @NonNull String status,
            @Nullable String number,
            float scale,
            float density,
            int containerHeight) {
        // Reset visibility & styling
        binding.llThemeTopInfo.setVisibility(View.GONE);
        binding.llThemeMidInfo.setVisibility(View.GONE);
        binding.tvThemeTopStatus.setVisibility(View.GONE);
        binding.tvThemeTopName.setVisibility(View.VISIBLE);
        binding.tvThemeTopSub.setVisibility(View.GONE);
        binding.llThemeTopSimRow.setVisibility(View.GONE);
        binding.tvThemeMidStatus.setVisibility(View.GONE);
        binding.tvThemeMidName.setVisibility(View.VISIBLE);
        binding.llThemeMidNumberRow.setVisibility(View.GONE);
        binding.viewThemeMidLineLeft.setVisibility(View.GONE);
        binding.viewThemeMidLineRight.setVisibility(View.GONE);
        binding.tvThemeMidSub.setBackground(null);
        binding.tvThemeMidSub.setPadding(0, 0, 0, 0);
        binding.tvThemeTopStatus.setLetterSpacing(0f);
        binding.tvThemeTopName.setLetterSpacing(0f);
        binding.tvThemeTopSim.setLetterSpacing(0f);
        binding.tvThemeMidName.setLetterSpacing(0f);
        setTopMargin(binding.tvThemeTopName, 0);
        setTopMargin(binding.llThemeTopSimRow, Math.round(3f * scale * density));
        setTopMargin(binding.tvThemeMidName, Math.round(2f * scale * density));

        int extraHorizPad = getTabletExtraHorizPad(density);
        int horizPad = Math.round(18f * scale * density) + extraHorizPad;
        binding.llThemeTopInfo.setPadding(horizPad, 0, horizPad, 0);
        binding.llThemeMidInfo.setPadding(horizPad, 0, horizPad, 0);

        switch (currentTheme) {
            case DEFAULT:
                binding.llThemeTopInfo.setVisibility(View.VISIBLE);
                setTopMargin(binding.llThemeTopInfo, topInsetPx + Math.round(containerHeight * 0.14f));
                binding.tvThemeTopStatus.setVisibility(View.VISIBLE);
                binding.tvThemeTopStatus.setText(status);
                binding.tvThemeTopStatus.setTextColor(0xCCFFFFFF);
                binding.tvThemeTopStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f * scale);
                binding.tvThemeTopName.setText(name);
                binding.tvThemeTopName.setTypeface(Typeface.DEFAULT_BOLD);
                binding.tvThemeTopName.setTextColor(Color.WHITE);
                binding.tvThemeTopName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f * scale);
                break;

            case CRIMSON_HEXAGON:
                binding.llThemeTopInfo.setVisibility(View.VISIBLE);
                setTopMargin(binding.llThemeTopInfo, topInsetPx + Math.round(containerHeight * 0.085f));
                binding.tvThemeTopName.setText(name);
                binding.tvThemeTopName.setTypeface(Typeface.DEFAULT_BOLD);
                binding.tvThemeTopName.setLetterSpacing(-0.01f);
                binding.tvThemeTopName.setTextColor(Color.WHITE);
                binding.tvThemeTopName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f * scale);

                String crimsonSub = currentIncoming && !TextUtils.isEmpty(number) ? number : status;
                binding.tvThemeTopSub.setVisibility(View.VISIBLE);
                binding.tvThemeTopSub.setText(crimsonSub);
                binding.tvThemeTopSub.setTextColor(0xE6FFFFFF);
                binding.tvThemeTopSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f * scale);
                break;

            case PASTEL_BLOOM:
                binding.llThemeTopInfo.setVisibility(View.VISIBLE);
                setTopMargin(binding.llThemeTopInfo, topInsetPx + Math.round(containerHeight * 0.055f));
                binding.tvThemeTopStatus.setVisibility(View.VISIBLE);
                binding.tvThemeTopStatus.setText(status);
                binding.tvThemeTopStatus.setTextColor(0xFF34343D);
                binding.tvThemeTopStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f * scale);

                binding.tvThemeTopName.setText(name);
                binding.tvThemeTopName.setTypeface(Typeface.create(Typeface.SERIF, Typeface.NORMAL));
                binding.tvThemeTopName.setLetterSpacing(-0.01f);
                binding.tvThemeTopName.setTextColor(0xFF1F1F26);
                binding.tvThemeTopName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 33f * scale);

                if (currentIncoming && !TextUtils.isEmpty(number)) {
                    binding.tvThemeTopSub.setVisibility(View.VISIBLE);
                    binding.tvThemeTopSub.setText(number);
                    binding.tvThemeTopSub.setTextColor(0xFF34343D);
                    binding.tvThemeTopSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f * scale);
                }
                break;

            case NOIR_WAVE:
                binding.llThemeMidInfo.setVisibility(View.VISIBLE);
                setTopMargin(binding.llThemeMidInfo, Math.round(containerHeight * 0.56f));
                binding.tvThemeMidStatus.setVisibility(View.VISIBLE);
                binding.tvThemeMidStatus.setText(
                        currentIncoming ? status : getContext().getString(R.string.in_call_calling));
                binding.tvThemeMidStatus.setTextColor(0xCCFFFFFF);
                binding.tvThemeMidStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f * scale);

                binding.tvThemeMidName.setText(name);
                binding.tvThemeMidName.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
                binding.tvThemeMidName.setLetterSpacing(0.03f);
                binding.tvThemeMidName.setTextColor(Color.WHITE);
                binding.tvThemeMidName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f * scale);

                String noirSub = currentIncoming ? number : status;
                if (!TextUtils.isEmpty(noirSub)) {
                    binding.llThemeMidNumberRow.setVisibility(View.VISIBLE);
                    binding.tvThemeMidSub.setText(noirSub);
                    binding.tvThemeMidSub.setTextColor(0xD9FFFFFF);
                    binding.tvThemeMidSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f * scale);
                }
                break;

            case SUNNY_ARC:
                binding.llThemeMidInfo.setVisibility(View.VISIBLE);
                setTopMargin(binding.llThemeMidInfo, Math.round(containerHeight * 0.575f));
                if (currentIncoming) {
                    binding.tvThemeMidStatus.setVisibility(View.VISIBLE);
                    binding.tvThemeMidStatus.setText(status);
                    binding.tvThemeMidStatus.setTextColor(0xFF565A63);
                    binding.tvThemeMidStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f * scale);
                }

                binding.tvThemeMidName.setText(name);
                binding.tvThemeMidName.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
                binding.tvThemeMidName.setLetterSpacing(-0.01f);
                binding.tvThemeMidName.setTextColor(0xFF222429);
                binding.tvThemeMidName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 27f * scale);

                String sunnySub = currentIncoming ? number : status;
                if (!TextUtils.isEmpty(sunnySub)) {
                    binding.llThemeMidNumberRow.setVisibility(View.VISIBLE);
                    binding.tvThemeMidSub.setText(sunnySub);
                    binding.tvThemeMidSub.setTextColor(0xFF4A4D55);
                    binding.tvThemeMidSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f * scale);
                }
                break;

            case PRISM_MOSAIC:
                binding.llThemeMidInfo.setVisibility(View.VISIBLE);
                setTopMargin(binding.llThemeMidInfo, Math.round(containerHeight * 0.545f));
                if (currentIncoming) {
                    binding.tvThemeMidStatus.setVisibility(View.VISIBLE);
                    binding.tvThemeMidStatus.setText(status);
                    binding.tvThemeMidStatus.setTextColor(0xFF9396A0);
                    binding.tvThemeMidStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f * scale);
                }

                binding.tvThemeMidName.setText(name);
                binding.tvThemeMidName.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
                binding.tvThemeMidName.setLetterSpacing(0.03f);
                binding.tvThemeMidName.setTextColor(0xFF15161A);
                binding.tvThemeMidName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 23f * scale);

                String prismSub = currentIncoming ? number : status;
                if (!TextUtils.isEmpty(prismSub)) {
                    binding.llThemeMidNumberRow.setVisibility(View.VISIBLE);
                    binding.tvThemeMidSub.setText(prismSub);
                    binding.tvThemeMidSub.setTextColor(0xFF7D818B);
                    binding.tvThemeMidSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f * scale);
                }
                break;

            case SCARLET_RIPPLE:
                if (!currentIncoming) {
                    binding.llThemeTopInfo.setVisibility(View.VISIBLE);
                    setTopMargin(binding.llThemeTopInfo, topInsetPx + Math.round(containerHeight * 0.055f));
                    binding.tvThemeTopName.setVisibility(View.GONE);
                    binding.tvThemeTopStatus.setVisibility(View.VISIBLE);
                    binding.tvThemeTopStatus.setText(status);
                    binding.tvThemeTopStatus.setTextColor(0xE6FFFFFF);
                    binding.tvThemeTopStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f * scale);
                }

                binding.llThemeMidInfo.setVisibility(View.VISIBLE);
                setTopMargin(binding.llThemeMidInfo, Math.round(containerHeight * 0.50f));
                binding.tvThemeMidName.setText(name);
                binding.tvThemeMidName.setTypeface(Typeface.create("cursive", Typeface.BOLD));
                binding.tvThemeMidName.setLetterSpacing(0.01f);
                binding.tvThemeMidName.setTextColor(Color.WHITE);
                binding.tvThemeMidName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f * scale);

                if (currentIncoming && !TextUtils.isEmpty(number)) {
                    binding.llThemeMidNumberRow.setVisibility(View.VISIBLE);
                    binding.viewThemeMidLineLeft.setVisibility(View.VISIBLE);
                    binding.viewThemeMidLineRight.setVisibility(View.VISIBLE);
                    binding.tvThemeMidSub.setText(number);
                    binding.tvThemeMidSub.setTextColor(0xFFDADCE2);
                    binding.tvThemeMidSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f * scale);
                    int padH = Math.round(12f * scale * density);
                    int padV = Math.round(5f * scale * density);
                    binding.tvThemeMidSub.setPadding(padH, padV, padH, padV);
                    GradientDrawable pill = new GradientDrawable();
                    pill.setCornerRadius(6f * scale * density);
                    pill.setColor(0x14FFFFFF);
                    pill.setStroke(Math.max(1, Math.round(1f * scale * density)), 0x33FFFFFF);
                    binding.tvThemeMidSub.setBackground(pill);
                }
                break;

            case HONEYCOMB_WHITE:
                binding.llThemeMidInfo.setVisibility(View.VISIBLE);
                setTopMargin(binding.llThemeMidInfo, Math.round(containerHeight * 0.495f));
                if (currentIncoming) {
                    binding.tvThemeMidStatus.setVisibility(View.VISIBLE);
                    binding.tvThemeMidStatus.setText(status);
                    binding.tvThemeMidStatus.setTextColor(0xFF9EA2AB);
                    binding.tvThemeMidStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f * scale);
                }

                binding.tvThemeMidName.setText(name);
                binding.tvThemeMidName.setTypeface(Typeface.create(Typeface.SERIF, Typeface.NORMAL));
                binding.tvThemeMidName.setLetterSpacing(-0.01f);
                binding.tvThemeMidName.setTextColor(0xFF17181C);
                binding.tvThemeMidName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 27f * scale);

                String honeySub = currentIncoming ? number : status;
                if (!TextUtils.isEmpty(honeySub)) {
                    binding.llThemeMidNumberRow.setVisibility(View.VISIBLE);
                    binding.tvThemeMidSub.setText(honeySub);
                    binding.tvThemeMidSub.setTextColor(0xFF8C909A);
                    binding.tvThemeMidSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f * scale);
                }
                break;

            case ORBITAL_DARK:
                binding.llThemeTopInfo.setVisibility(View.VISIBLE);
                setTopMargin(binding.llThemeTopInfo, topInsetPx + Math.round(containerHeight * 0.055f));
                if (currentIncoming) {
                    binding.tvThemeTopStatus.setVisibility(View.VISIBLE);
                    binding.tvThemeTopStatus.setText(status);
                    binding.tvThemeTopStatus.setTextColor(0xCCFFFFFF);
                    binding.tvThemeTopStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f * scale);
                }
                binding.tvThemeTopName.setText(name);
                binding.tvThemeTopName.setTypeface(Typeface.DEFAULT_BOLD);
                binding.tvThemeTopName.setTextColor(Color.WHITE);
                binding.tvThemeTopName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f * scale);

                String orbitalSub = currentIncoming ? number : status;
                if (!TextUtils.isEmpty(orbitalSub)) {
                    binding.tvThemeTopSub.setVisibility(View.VISIBLE);
                    binding.tvThemeTopSub.setText(orbitalSub);
                    binding.tvThemeTopSub.setTextColor(0xD0FFFFFF);
                    binding.tvThemeTopSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f * scale);
                }
                break;

            case FROSTED_GLASS:
                binding.llThemeMidInfo.setVisibility(View.VISIBLE);
                binding.llThemeMidInfo.setPadding(
                        Math.round(36f * scale * density), 0, Math.round(36f * scale * density), 0);
                setTopMargin(
                        binding.llThemeMidInfo,
                        Math.round(containerHeight * (currentIncoming ? 0.515f : 0.388f)));
                binding.tvThemeMidStatus.setVisibility(View.VISIBLE);
                binding.tvThemeMidStatus.setText(
                        currentIncoming ? status : getContext().getString(R.string.in_call_calling));
                binding.tvThemeMidStatus.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
                binding.tvThemeMidStatus.setTextColor(Color.WHITE);
                binding.tvThemeMidStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f * scale);

                binding.tvThemeMidName.setText(name);
                binding.tvThemeMidName.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
                binding.tvThemeMidName.setTextColor(Color.WHITE);
                binding.tvThemeMidName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 27f * scale);
                setTopMargin(
                        binding.tvThemeMidName,
                        Math.round(containerHeight * (currentIncoming ? 0.062f : 0.036f)));

                String glassSub = currentIncoming ? number : status;
                if (!TextUtils.isEmpty(glassSub)) {
                    binding.llThemeMidNumberRow.setVisibility(View.VISIBLE);
                    binding.tvThemeMidSub.setText(glassSub);
                    binding.tvThemeMidSub.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
                    binding.tvThemeMidSub.setTextColor(0xF0FFFFFF);
                    binding.tvThemeMidSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f * scale);
                }
                break;

            case NEUMORPHIC_WHITE:
                binding.llThemeMidInfo.setVisibility(View.VISIBLE);
                setTopMargin(
                        binding.llThemeMidInfo,
                        Math.round(containerHeight * (currentIncoming ? 0.46f : 0.385f)));
                if (currentIncoming) {
                    binding.tvThemeMidStatus.setVisibility(View.VISIBLE);
                    binding.tvThemeMidStatus.setText(status);
                    binding.tvThemeMidStatus.setTextColor(0xFF7B8292);
                    binding.tvThemeMidStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f * scale);
                }
                binding.tvThemeMidName.setText(name);
                binding.tvThemeMidName.setTypeface(Typeface.DEFAULT_BOLD);
                binding.tvThemeMidName.setTextColor(0xFF6B7282);
                binding.tvThemeMidName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 27f * scale);

                String neuroSub = currentIncoming ? number : status;
                if (!TextUtils.isEmpty(neuroSub)) {
                    binding.llThemeMidNumberRow.setVisibility(View.VISIBLE);
                    binding.tvThemeMidSub.setText(neuroSub);
                    binding.tvThemeMidSub.setTextColor(0xFF7B8292);
                    binding.tvThemeMidSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f * scale);
                }
                break;

            case MIDNIGHT_GLASS:
                if (currentIncoming) {
                    binding.llThemeMidInfo.setVisibility(View.VISIBLE);
                    binding.llThemeMidInfo.setPadding(
                            Math.round(42f * scale * density), 0, Math.round(42f * scale * density), 0);
                    setTopMargin(binding.llThemeMidInfo, Math.round(containerHeight * 0.405f));
                    binding.tvThemeMidStatus.setVisibility(View.VISIBLE);
                    binding.tvThemeMidStatus.setText(status);
                    binding.tvThemeMidStatus.setTextColor(0xFFAAB0BC);
                    binding.tvThemeMidStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f * scale);

                    binding.tvThemeMidName.setText(name.toUpperCase(Locale.getDefault()));
                    binding.tvThemeMidName.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
                    binding.tvThemeMidName.setLetterSpacing(0.03f);
                    binding.tvThemeMidName.setTextColor(0xFFC8CDD6);
                    binding.tvThemeMidName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f * scale);

                    if (!TextUtils.isEmpty(number)) {
                        binding.llThemeMidNumberRow.setVisibility(View.VISIBLE);
                        binding.tvThemeMidSub.setText(number);
                        binding.tvThemeMidSub.setTextColor(0xFFAAB0BC);
                        binding.tvThemeMidSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f * scale);
                    }
                } else {
                    binding.llThemeTopInfo.setVisibility(View.VISIBLE);
                    binding.llThemeTopInfo.setPadding(
                            Math.round(42f * scale * density), 0, Math.round(42f * scale * density), 0);
                    setTopMargin(
                            binding.llThemeTopInfo,
                            Math.max(topInsetPx + Math.round(14f * scale * density), Math.round(containerHeight * 0.145f)));
                    binding.tvThemeTopStatus.setVisibility(View.VISIBLE);
                    binding.tvThemeTopStatus.setText(status);
                    binding.tvThemeTopStatus.setTextColor(0xFFAAB0BC);
                    binding.tvThemeTopStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f * scale);

                    binding.tvThemeTopName.setText(name.toUpperCase(Locale.getDefault()));
                    binding.tvThemeTopName.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
                    binding.tvThemeTopName.setLetterSpacing(0.03f);
                    binding.tvThemeTopName.setTextColor(0xFFC8CDD6);
                    binding.tvThemeTopName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f * scale);
                }
                break;

            case AMBER_HORIZON:
                binding.llThemeTopInfo.setVisibility(View.VISIBLE);
                setTopMargin(binding.llThemeTopInfo, topInsetPx + Math.round(containerHeight * 0.045f));
                binding.tvThemeTopName.setVisibility(View.GONE);
                binding.tvThemeTopStatus.setVisibility(View.VISIBLE);
                binding.tvThemeTopStatus.setText(status);
                binding.tvThemeTopStatus.setTypeface(Typeface.DEFAULT_BOLD);
                binding.tvThemeTopStatus.setTextColor(Color.WHITE);
                binding.tvThemeTopStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f * scale);

                binding.llThemeMidInfo.setVisibility(View.VISIBLE);
                setTopMargin(binding.llThemeMidInfo, Math.round(containerHeight * 0.47f));
                binding.tvThemeMidName.setText(name.toUpperCase(Locale.getDefault()));
                binding.tvThemeMidName.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
                binding.tvThemeMidName.setLetterSpacing(0.04f);
                binding.tvThemeMidName.setTextColor(Color.WHITE);
                binding.tvThemeMidName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 25f * scale);

                if (!TextUtils.isEmpty(number)) {
                    binding.llThemeMidNumberRow.setVisibility(View.VISIBLE);
                    binding.tvThemeMidSub.setText(number);
                    binding.tvThemeMidSub.setTextColor(0xE6FFFFFF);
                    binding.tvThemeMidSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f * scale);
                }
                break;

            case WHITE_SIDE_DOCK:
                if (currentIncoming) {
                    binding.llThemeMidInfo.setVisibility(View.VISIBLE);
                    setTopMargin(binding.llThemeMidInfo, Math.round(containerHeight * 0.475f));
                    binding.tvThemeMidName.setText(name);
                    binding.tvThemeMidName.setTypeface(Typeface.DEFAULT_BOLD);
                    binding.tvThemeMidName.setTextColor(0xFF7B8394);
                    binding.tvThemeMidName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f * scale);

                    if (!TextUtils.isEmpty(number)) {
                        binding.llThemeMidNumberRow.setVisibility(View.VISIBLE);
                        binding.tvThemeMidSub.setText(number);
                        binding.tvThemeMidSub.setTextColor(0xFF838A9B);
                        binding.tvThemeMidSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f * scale);
                    }
                } else {
                    binding.llThemeTopInfo.setVisibility(View.VISIBLE);
                    setTopMargin(binding.llThemeTopInfo, topInsetPx + Math.round(containerHeight * 0.055f));
                    binding.tvThemeTopName.setText(name);
                    binding.tvThemeTopName.setTypeface(Typeface.DEFAULT_BOLD);
                    binding.tvThemeTopName.setTextColor(0xFF7B8394);
                    binding.tvThemeTopName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 27f * scale);

                    binding.tvThemeTopSub.setVisibility(View.VISIBLE);
                    binding.tvThemeTopSub.setText(status);
                    binding.tvThemeTopSub.setTextColor(0xFF838A9B);
                    binding.tvThemeTopSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f * scale);
                }
                break;

            case NEON_CYBER:
                binding.llThemeTopInfo.setVisibility(View.VISIBLE);
                setTopMargin(binding.llThemeTopInfo, topInsetPx + Math.round(containerHeight * 0.055f));
                binding.tvThemeTopStatus.setVisibility(View.VISIBLE);
                binding.tvThemeTopStatus.setText(
                        currentIncoming ? status.toUpperCase(Locale.getDefault()) : status);
                binding.tvThemeTopStatus.setTypeface(Typeface.DEFAULT_BOLD);
                binding.tvThemeTopStatus.setTextColor(0xEEFFFFFF);
                binding.tvThemeTopStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f * scale);

                binding.tvThemeTopName.setText(name.toUpperCase(Locale.getDefault()));
                binding.tvThemeTopName.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
                binding.tvThemeTopName.setLetterSpacing(0.05f);
                binding.tvThemeTopName.setTextColor(Color.WHITE);
                binding.tvThemeTopName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f * scale);

                binding.llThemeTopSimRow.setVisibility(View.VISIBLE);
                binding.tvThemeTopSim.setText(
                        currentIncoming && !TextUtils.isEmpty(number)
                                ? number
                                : getContext().getString(R.string.caller_display_sim_fallback).toUpperCase(Locale.getDefault()));
                binding.tvThemeTopSim.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f * scale);
                int simPx = Math.round(12f * scale * density);
                resizeSquare(binding.ivThemeTopSim, simPx);
                break;

            case RAINBOW_BLOOM:
                binding.llThemeTopInfo.setVisibility(View.VISIBLE);
                setTopMargin(
                        binding.llThemeTopInfo,
                        Math.max(topInsetPx + Math.round(8f * scale * density), Math.round(containerHeight * 0.145f)));
                binding.tvThemeTopStatus.setVisibility(View.VISIBLE);
                binding.tvThemeTopStatus.setText(status);
                binding.tvThemeTopStatus.setTypeface(Typeface.DEFAULT_BOLD);
                binding.tvThemeTopStatus.setTextColor(0xF2FFFFFF);
                binding.tvThemeTopStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f * scale);

                // Push Name + Number + SIM safely below the small centered white-ringed avatar at 0.252h
                setTopMargin(binding.tvThemeTopName, Math.round(containerHeight * 0.125f));
                binding.tvThemeTopName.setText(name);
                binding.tvThemeTopName.setTypeface(Typeface.DEFAULT_BOLD);
                binding.tvThemeTopName.setTextColor(Color.WHITE);
                binding.tvThemeTopName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17.5f * scale);

                if (currentIncoming && !TextUtils.isEmpty(number)) {
                    binding.tvThemeTopSub.setVisibility(View.VISIBLE);
                    binding.tvThemeTopSub.setText(number);
                    binding.tvThemeTopSub.setTextColor(0xEEFFFFFF);
                    binding.tvThemeTopSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f * scale);
                }

                binding.llThemeTopSimRow.setVisibility(View.VISIBLE);
                binding.tvThemeTopSim.setText(getContext().getString(R.string.caller_display_sim_fallback));
                binding.tvThemeTopSim.setTextColor(0xEEFFFFFF);
                binding.tvThemeTopSim.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f * scale);
                resizeSquare(binding.ivThemeTopSim, Math.round(12f * scale * density));
                break;

            case AMOLED_PURE:
                binding.llThemeTopInfo.setVisibility(View.VISIBLE);
                setTopMargin(
                        binding.llThemeTopInfo,
                        Math.max(topInsetPx + Math.round(12f * scale * density), Math.round(containerHeight * 0.132f)));
                binding.tvThemeTopStatus.setVisibility(View.VISIBLE);
                binding.tvThemeTopStatus.setText(status.toUpperCase(Locale.getDefault()));
                binding.tvThemeTopStatus.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
                binding.tvThemeTopStatus.setLetterSpacing(0.05f);
                binding.tvThemeTopStatus.setTextColor(0xEEFFFFFF);
                binding.tvThemeTopStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f * scale);

                setTopMargin(binding.tvThemeTopName, Math.round(7f * scale * density));
                binding.tvThemeTopName.setText(name.toUpperCase(Locale.getDefault()));
                binding.tvThemeTopName.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
                binding.tvThemeTopName.setLetterSpacing(0.04f);
                binding.tvThemeTopName.setTextColor(Color.WHITE);
                binding.tvThemeTopName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f * scale);

                setTopMargin(binding.llThemeTopSimRow, Math.round(8f * scale * density));
                binding.llThemeTopSimRow.setVisibility(View.VISIBLE);
                binding.tvThemeTopSim.setText(
                        getContext().getString(R.string.caller_display_sim_fallback).toUpperCase(Locale.getDefault()));
                binding.tvThemeTopSim.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
                binding.tvThemeTopSim.setLetterSpacing(0.04f);
                binding.tvThemeTopSim.setTextColor(Color.WHITE);
                binding.tvThemeTopSim.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f * scale);
                resizeSquare(binding.ivThemeTopSim, Math.round(13f * scale * density));
                break;
        }
    }

    private void applyControlsSection(float scale, float density, int containerHeight) {
        int bottomPad = bottomInsetPx + Math.round((thumbnailMode ? 14f : 28f) * scale * density);
        activeAnimatedRims.clear();
        binding.llWhiteSideDock.setVisibility(View.GONE);
        if (!controlsVisible) {
            binding.llThemeIncomingMulti.setVisibility(View.GONE);
            binding.llThemeIncomingPastel.setVisibility(View.GONE);
            binding.llThemeOngoing.setVisibility(View.GONE);
            syncButtonLedAnimation();
            return;
        }

        if (currentIncoming) {
            binding.llThemeOngoing.setVisibility(View.GONE);
            if (isSlideIncomingTheme(currentTheme)) {
                binding.llThemeIncomingMulti.setVisibility(View.GONE);
                binding.llThemeIncomingPastel.setVisibility(View.VISIBLE);
                styleSlideIncoming(scale, density, bottomPad);
            } else {
                binding.llThemeIncomingPastel.setVisibility(View.GONE);
                binding.llThemeIncomingMulti.setVisibility(View.VISIBLE);
                styleMultiIncoming(scale, density, bottomPad);
            }
            syncButtonLedAnimation();
            return;
        }

        binding.llThemeIncomingMulti.setVisibility(View.GONE);
        binding.llThemeIncomingPastel.setVisibility(View.GONE);
        binding.llThemeOngoing.setVisibility(View.VISIBLE);
        styleOngoingControls(scale, density, bottomPad, containerHeight);
        syncButtonLedAnimation();
    }

    private boolean isSlideIncomingTheme(@NonNull CallThemeOption theme) {
        return theme == CallThemeOption.PASTEL_BLOOM
                || theme == CallThemeOption.NEUMORPHIC_WHITE
                || theme == CallThemeOption.MIDNIGHT_GLASS
                || theme == CallThemeOption.WHITE_SIDE_DOCK
                || theme == CallThemeOption.NEON_CYBER;
    }

    private void ensureIncomingButtonOrder(boolean acceptOnLeft) {
        int acceptIdx = binding.llThemeIncomingThree.indexOfChild(binding.btnThemeAccept);
        int declineIdx = binding.llThemeIncomingThree.indexOfChild(binding.btnThemeDecline);
        if (acceptOnLeft) {
            if (acceptIdx > declineIdx) {
                binding.llThemeIncomingThree.removeView(binding.btnThemeAccept);
                binding.llThemeIncomingThree.addView(binding.btnThemeAccept, 0);
                binding.llThemeIncomingThree.removeView(binding.btnThemeDecline);
                binding.llThemeIncomingThree.addView(binding.btnThemeDecline);
            }
        } else {
            if (declineIdx > acceptIdx) {
                binding.llThemeIncomingThree.removeView(binding.btnThemeDecline);
                binding.llThemeIncomingThree.addView(binding.btnThemeDecline, 0);
                binding.llThemeIncomingThree.removeView(binding.btnThemeAccept);
                binding.llThemeIncomingThree.addView(binding.btnThemeAccept);
            }
        }
    }

    private void styleMultiIncoming(float scale, float density, int bottomPad) {
        ensureIncomingButtonOrder(
                currentTheme == CallThemeOption.RAINBOW_BLOOM
                        || currentTheme == CallThemeOption.AMOLED_PURE);
        int extraHorizPad = getTabletExtraHorizPad(density);
        binding.llThemeIncomingMulti.setPadding(extraHorizPad, 0, extraHorizPad, bottomPad);
        binding.btnOrbitalAccept.setVisibility(View.GONE);
        binding.llAmberQuickRow.setVisibility(View.GONE);
        binding.llRainbowChevrons.setVisibility(View.GONE);
        binding.llBottomMessageWrap.setVisibility(View.GONE);
        binding.btnThemeExtra.setVisibility(View.GONE);
        binding.tvAmberChevronsLeft.setVisibility(View.GONE);
        binding.tvAmberChevronsRight.setVisibility(View.GONE);
        binding.btnThemeMessage.setVisibility(View.VISIBLE);
        setSideMargins(binding.btnThemeDecline, 0);
        setSideMargins(binding.btnThemeAccept, 0);
        setSideMargins(binding.btnThemeExtra, 0);

        if (currentTheme == CallThemeOption.RAINBOW_BLOOM) {
            // Upward double chevrons + [Green Accept, Red Decline] + bottom Message icon/label
            binding.btnThemeMessage.setVisibility(View.GONE);
            binding.llRainbowChevrons.setVisibility(View.VISIBLE);
            binding.llBottomMessageWrap.setVisibility(View.VISIBLE);

            int btnSize = Math.round(58f * scale * density);
            int iconSize = Math.round(25f * scale * density);
            int gap = Math.round(58f * scale * density);
            resizeSquare(binding.btnThemeAccept, btnSize);
            resizeSquare(binding.btnThemeDecline, btnSize);
            resizeSquare(binding.ivThemeAccept, iconSize);
            resizeSquare(binding.ivThemeDecline, iconSize);
            setEndMargin(binding.btnThemeAccept, gap);
            setStartMargin(binding.btnThemeDecline, 0);

            ViewGroup.LayoutParams spLp = binding.viewRainbowChevronSpacer.getLayoutParams();
            spLp.width = gap + Math.round(34f * scale * density);
            binding.viewRainbowChevronSpacer.setLayoutParams(spLp);
            setBottomMargin(binding.llRainbowChevrons, Math.round(8f * scale * density));
            binding.tvRainbowChevronLeft.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f * scale);
            binding.tvRainbowChevronRight.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f * scale);

            leftIncomingAction = OngoingAction.END;
            rightIncomingAction = OngoingAction.SPEAKER;
            binding.ivThemeAccept.setImageResource(R.drawable.ic_phone);
            binding.ivThemeDecline.setImageResource(R.drawable.ic_phone_decline);
            applyNeonRimCircle(
                    binding.btnThemeAccept,
                    binding.ivThemeAccept,
                    0xFF28A745,
                    Color.WHITE,
                    scale,
                    density,
                    new int[]{0xFF00FF87, 0xFF34C759, 0xFFB8FF2C, 0xFF00E5FF, 0xFF00FF87});
            applyNeonRimCircle(
                    binding.btnThemeDecline,
                    binding.ivThemeDecline,
                    0xFFE53935,
                    Color.WHITE,
                    scale,
                    density,
                    new int[]{0xFFFF1744, 0xFFFF6D00, 0xFFFF007F, 0xFFFF1744});

            setTopMargin(binding.llBottomMessageWrap, Math.round(14f * scale * density));
            resizeSquare(binding.ivBottomMessage, Math.round(22f * scale * density));
            ImageViewCompat.setImageTintList(binding.ivBottomMessage, ColorStateList.valueOf(Color.WHITE));
            binding.tvBottomMessageLabel.setTextColor(Color.WHITE);
            binding.tvBottomMessageLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f * scale);
            return;
        }

        if (currentTheme == CallThemeOption.AMOLED_PURE) {
            // [Dark-ringed Green Accept, Dark-ringed Red Decline] + bottom Message icon/label
            binding.btnThemeMessage.setVisibility(View.GONE);
            binding.llBottomMessageWrap.setVisibility(View.VISIBLE);

            int btnSize = Math.round(74f * scale * density);
            int iconSize = Math.round(25f * scale * density);
            int gap = Math.round(44f * scale * density);
            resizeSquare(binding.btnThemeAccept, btnSize);
            resizeSquare(binding.btnThemeDecline, btnSize);
            resizeSquare(binding.ivThemeAccept, iconSize);
            resizeSquare(binding.ivThemeDecline, iconSize);
            setEndMargin(binding.btnThemeAccept, gap);
            setStartMargin(binding.btnThemeDecline, 0);

            leftIncomingAction = OngoingAction.END;
            rightIncomingAction = OngoingAction.SPEAKER;
            binding.ivThemeAccept.setImageResource(R.drawable.ic_phone);
            binding.ivThemeDecline.setImageResource(R.drawable.ic_phone_decline);
            applyDarkRingedCircle(binding.btnThemeAccept, binding.ivThemeAccept, 0xFF2E703E, Color.WHITE, scale, density);
            applyDarkRingedCircle(binding.btnThemeDecline, binding.ivThemeDecline, 0xFF9E2620, Color.WHITE, scale, density);

            setTopMargin(binding.llBottomMessageWrap, Math.round(18f * scale * density));
            resizeSquare(binding.ivBottomMessage, Math.round(20f * scale * density));
            ImageViewCompat.setImageTintList(binding.ivBottomMessage, ColorStateList.valueOf(0xE6FFFFFF));
            binding.tvBottomMessageLabel.setTextColor(0xE6FFFFFF);
            binding.tvBottomMessageLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f * scale);
            return;
        }

        if (currentTheme == CallThemeOption.ORBITAL_DARK) {
            // Top glowing green Accept circle + bottom row [Message, Red Decline, Voicemail]
            int acceptSize = Math.round(68f * scale * density);
            resizeSquare(binding.btnOrbitalAccept, acceptSize);
            resizeSquare(binding.ivOrbitalAccept, Math.round(24f * scale * density));
            setBottomMargin(binding.btnOrbitalAccept, Math.round(26f * scale * density));
            binding.btnOrbitalAccept.setVisibility(View.VISIBLE);
            applyNeonHaloCircle(binding.btnOrbitalAccept, binding.ivOrbitalAccept, 0xFF1CE84A, 0xFF1CE84A, scale, density);

            int btnSize = Math.round(52f * scale * density);
            int iconSize = Math.round(21f * scale * density);
            int gap = Math.round(26f * scale * density);
            resizeSquare(binding.btnThemeDecline, btnSize);
            resizeSquare(binding.btnThemeMessage, btnSize);
            resizeSquare(binding.btnThemeAccept, btnSize);
            setSideMargins(binding.btnThemeMessage, gap);
            resizeSquare(binding.ivThemeDecline, iconSize);
            resizeSquare(binding.ivThemeMessage, iconSize);
            resizeSquare(binding.ivThemeAccept, iconSize);

            leftIncomingAction = OngoingAction.HOLD; // Message
            centerIncomingAction = OngoingAction.END; // Decline
            rightIncomingAction = OngoingAction.MUTE; // Voicemail
            binding.ivThemeDecline.setImageResource(R.drawable.ic_message_outline);
            binding.ivThemeMessage.setImageResource(R.drawable.ic_phone_decline);
            binding.ivThemeAccept.setImageResource(R.drawable.ic_voicemail);

            applyOrbitalInteractiveButton(binding.btnThemeDecline, binding.ivThemeDecline,
                    0xFFD4D6DC, 0xFF8B1FFF, scale, density, false);
            applyOrbitalInteractiveButton(binding.btnThemeMessage, binding.ivThemeMessage,
                    0xFFE53935, 0xFFFF2B2B, scale, density, false);
            applyOrbitalInteractiveButton(binding.btnThemeAccept, binding.ivThemeAccept,
                    0xFFD4D6DC, 0xFF8B1FFF, scale, density, false);
            return;
        }

        if (currentTheme == CallThemeOption.FROSTED_GLASS) {
            // 4-button row: [Blue Accept, Frosted Voicemail, Frosted Message, Red Decline]
            int btnSize = Math.round(54f * scale * density);
            int iconSize = Math.round(22f * scale * density);
            int gap = Math.round(16f * scale * density);
            binding.btnThemeExtra.setVisibility(View.VISIBLE);

            resizeSquare(binding.btnThemeDecline, btnSize);
            resizeSquare(binding.btnThemeMessage, btnSize);
            resizeSquare(binding.btnThemeExtra, btnSize);
            resizeSquare(binding.btnThemeAccept, btnSize);
            setSideMargins(binding.btnThemeMessage, gap);
            setEndMargin(binding.btnThemeExtra, gap);
            setStartMargin(binding.btnThemeDecline, 0);
            setEndMargin(binding.btnThemeDecline, 0);

            resizeSquare(binding.ivThemeDecline, iconSize);
            resizeSquare(binding.ivThemeMessage, iconSize);
            resizeSquare(binding.ivThemeExtra, iconSize);
            resizeSquare(binding.ivThemeAccept, iconSize);

            leftIncomingAction = OngoingAction.SPEAKER; // Accept
            centerIncomingAction = OngoingAction.MUTE; // Voicemail
            extraIncomingAction = OngoingAction.HOLD; // Message
            rightIncomingAction = OngoingAction.END; // Decline

            binding.ivThemeDecline.setImageResource(R.drawable.ic_phone);
            binding.ivThemeMessage.setImageResource(R.drawable.ic_voicemail);
            binding.ivThemeExtra.setImageResource(R.drawable.ic_message_outline);
            binding.ivThemeAccept.setImageResource(R.drawable.ic_phone_decline);

            applySolidCircle(binding.btnThemeDecline, binding.ivThemeDecline, 0xFF1F66FF, Color.WHITE, scale, density);
            applyThemedButtonVisual(binding.btnThemeMessage, binding.ivThemeMessage,
                    ButtonShape.FROSTED_DARK_CIRCLE, Color.WHITE, 0x77FFFFFF, scale, density, false);
            applyThemedButtonVisual(binding.btnThemeExtra, binding.ivThemeExtra,
                    ButtonShape.FROSTED_DARK_CIRCLE, Color.WHITE, 0x77FFFFFF, scale, density, false);
            applySolidCircle(binding.btnThemeAccept, binding.ivThemeAccept, 0xFFFF2B20, Color.WHITE, scale, density);
            return;
        }

        if (currentTheme == CallThemeOption.AMBER_HORIZON) {
            // Quick row (Voicemail | Message) + [Green Hex Accept >>>> <<<< Red Hex Decline]
            binding.llAmberQuickRow.setVisibility(View.VISIBLE);
            binding.btnThemeMessage.setVisibility(View.GONE);
            binding.tvAmberChevronsLeft.setVisibility(View.VISIBLE);
            binding.tvAmberChevronsRight.setVisibility(View.VISIBLE);

            int quickSize = Math.round(46f * scale * density);
            int quickIcon = Math.round(24f * scale * density);
            resizeSquare(binding.btnAmberVoicemail, quickSize);
            resizeSquare(binding.btnAmberMessage, quickSize);
            resizeSquare(binding.ivAmberVoicemail, quickIcon);
            resizeSquare(binding.ivAmberMessage, quickIcon);
            ImageViewCompat.setImageTintList(binding.ivAmberVoicemail, ColorStateList.valueOf(Color.WHITE));
            ImageViewCompat.setImageTintList(binding.ivAmberMessage, ColorStateList.valueOf(0xFFE0E2E6));
            setBottomMargin(binding.llAmberQuickRow, Math.round(18f * scale * density));

            int hexSize = Math.round(66f * scale * density);
            int hexIcon = Math.round(30f * scale * density);
            resizeSquare(binding.btnThemeDecline, hexSize);
            resizeSquare(binding.btnThemeAccept, hexSize);
            resizeSquare(binding.ivThemeDecline, hexIcon);
            resizeSquare(binding.ivThemeAccept, hexIcon);

            binding.tvAmberChevronsLeft.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f * scale);
            binding.tvAmberChevronsRight.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f * scale);
            setSideMargins(binding.tvAmberChevronsLeft, Math.round(10f * scale * density));
            setSideMargins(binding.tvAmberChevronsRight, Math.round(10f * scale * density));

            leftIncomingAction = OngoingAction.SPEAKER; // Accept
            rightIncomingAction = OngoingAction.END; // Decline
            binding.ivThemeDecline.setImageResource(R.drawable.ic_phone);
            binding.ivThemeAccept.setImageResource(R.drawable.ic_phone_decline);
            applyHexagonSolid(binding.btnThemeDecline, binding.ivThemeDecline, 0xFF19A82B, Color.WHITE, scale, density);
            applyHexagonSolid(binding.btnThemeAccept, binding.ivThemeAccept, 0xFFAC0E0E, Color.WHITE, scale, density);
            return;
        }

        // Standard 3-button incoming row for Themes 1-6
        leftIncomingAction = OngoingAction.END;
        centerIncomingAction = OngoingAction.HOLD;
        rightIncomingAction = OngoingAction.SPEAKER;
        binding.ivThemeDecline.setImageResource(R.drawable.ic_phone_decline);
        binding.ivThemeMessage.setImageResource(R.drawable.ic_message_outline);
        binding.ivThemeAccept.setImageResource(R.drawable.ic_phone);

        ButtonShape shape = resolveButtonShape(currentTheme);
        float dpSize;
        float dpGap;
        float dpIcon;
        float dpMsgIcon;
        switch (currentTheme) {
            case CRIMSON_HEXAGON:
                dpSize = 66f;
                dpGap = 28f;
                dpIcon = 26f;
                dpMsgIcon = 22f;
                break;
            case PRISM_MOSAIC:
            case HONEYCOMB_WHITE:
                dpSize = 58f;
                dpGap = 26f;
                dpIcon = 22f;
                dpMsgIcon = 19f;
                break;
            case SUNNY_ARC:
                dpSize = 62f;
                dpGap = 30f;
                dpIcon = 24f;
                dpMsgIcon = 20f;
                break;
            case SCARLET_RIPPLE:
            case NOIR_WAVE:
            default:
                dpSize = 62f;
                dpGap = 28f;
                dpIcon = 24f;
                dpMsgIcon = 20f;
                break;
        }

        int btnSize = Math.round(dpSize * scale * density);
        int gap = Math.round(dpGap * scale * density);
        int iconSize = Math.round(dpIcon * scale * density);
        int msgIconSize = Math.round(dpMsgIcon * scale * density);

        resizeSquare(binding.btnThemeDecline, btnSize);
        resizeSquare(binding.btnThemeMessage, btnSize);
        resizeSquare(binding.btnThemeAccept, btnSize);
        setSideMargins(binding.btnThemeMessage, gap);

        resizeSquare(binding.ivThemeDecline, iconSize);
        resizeSquare(binding.ivThemeMessage, msgIconSize);
        resizeSquare(binding.ivThemeAccept, iconSize);

        boolean whiteCallIcons = currentTheme == CallThemeOption.SCARLET_RIPPLE;
        int declineIconTint = whiteCallIcons ? Color.WHITE : 0xFFE53935;
        int acceptIconTint = whiteCallIcons ? Color.WHITE : 0xFF21B54A;
        int msgRingTint = currentTheme == CallThemeOption.SCARLET_RIPPLE ? 0xFF4C4D54 : 0xFF9EA3AE;

        applyThemedButtonVisual(
                binding.btnThemeDecline, binding.ivThemeDecline,
                shape, declineIconTint, 0xFFE53935, scale, density, false);
        applyThemedButtonVisual(
                binding.btnThemeMessage, binding.ivThemeMessage,
                shape, resolveNeutralIconColor(shape), msgRingTint, scale, density, false);
        applyThemedButtonVisual(
                binding.btnThemeAccept, binding.ivThemeAccept,
                shape, acceptIconTint, 0xFF21B54A, scale, density, false);
    }

    private void styleSlideIncoming(float scale, float density, int bottomPad) {
        int horizPad = Math.round((currentTheme == CallThemeOption.MIDNIGHT_GLASS ? 42f : 26f) * scale * density)
                + getTabletExtraHorizPad(density);
        binding.llThemeIncomingPastel.setPadding(horizPad, 0, horizPad, bottomPad);

        boolean isNeonCyber = currentTheme == CallThemeOption.NEON_CYBER;
        boolean isMidnight = currentTheme == CallThemeOption.MIDNIGHT_GLASS;
        boolean isNeumorphic = currentTheme == CallThemeOption.NEUMORPHIC_WHITE;
        boolean isWhiteDock = currentTheme == CallThemeOption.WHITE_SIDE_DOCK;

        binding.btnPastelVoicemail.setVisibility(isNeonCyber ? View.GONE : View.VISIBLE);
        binding.tvPastelMessageLabel.setVisibility(isNeonCyber ? View.VISIBLE : View.GONE);

        int smallSize = Math.round((isNeonCyber ? 42f : 48f) * scale * density);
        int smallIcon = Math.round(20f * scale * density);
        resizeSquare(binding.btnPastelVoicemail, smallSize);
        resizeSquare(binding.btnPastelMessage, smallSize);
        resizeSquare(binding.ivPastelVoicemail, smallIcon);
        resizeSquare(binding.ivPastelMessage, smallIcon);
        setEndMargin(binding.btnPastelVoicemail, isNeonCyber ? 0 : Math.round(38f * scale * density));

        if (isNeonCyber) {
            setBottomMargin(binding.llPastelQuickRow, Math.round(14f * scale * density));
            binding.btnPastelMessage.setBackground(null);
            binding.btnPastelMessage.setElevation(0f);
            ImageViewCompat.setImageTintList(binding.ivPastelMessage, ColorStateList.valueOf(Color.WHITE));
            binding.tvPastelMessageLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f * scale);
        } else if (isMidnight) {
            setBottomMargin(binding.llPastelQuickRow, Math.round(48f * scale * density));
            applyThemedButtonVisual(binding.btnPastelVoicemail, binding.ivPastelVoicemail,
                    ButtonShape.DARK_GLASS_CIRCLE, 0xFFB0B4BE, 0x26FFFFFF, scale, density, false);
            applyThemedButtonVisual(binding.btnPastelMessage, binding.ivPastelMessage,
                    ButtonShape.DARK_GLASS_CIRCLE, 0xFFB0B4BE, 0x26FFFFFF, scale, density, false);
        } else if (isNeumorphic || isWhiteDock) {
            setBottomMargin(binding.llPastelQuickRow, Math.round(34f * scale * density));
            applyThemedButtonVisual(binding.btnPastelVoicemail, binding.ivPastelVoicemail,
                    ButtonShape.NEUMORPHIC_LIGHT_CIRCLE, 0xFF6B7282, 0xAAFFFFFF, scale, density, false);
            applyThemedButtonVisual(binding.btnPastelMessage, binding.ivPastelMessage,
                    ButtonShape.NEUMORPHIC_LIGHT_CIRCLE, 0xFF6B7282, 0xAAFFFFFF, scale, density, false);
        } else {
            // Pastel Bloom
            setBottomMargin(binding.llPastelQuickRow, Math.round((thumbnailMode ? 18f : 44f) * scale * density));
            applyThemedButtonVisual(binding.btnPastelVoicemail, binding.ivPastelVoicemail,
                    ButtonShape.FROSTED_LIGHT_CIRCLE, 0xFF25252D, 0x99FFFFFF, scale, density, false);
            applyThemedButtonVisual(binding.btnPastelMessage, binding.ivPastelMessage,
                    ButtonShape.FROSTED_LIGHT_CIRCLE, 0xFF4A4A55, 0x99FFFFFF, scale, density, false);
        }

        ViewGroup.LayoutParams slideLp = binding.pastelSlideToAnswer.getLayoutParams();
        slideLp.height = Math.round(60f * scale * density);
        binding.pastelSlideToAnswer.setLayoutParams(slideLp);

        binding.btnPastelDismiss.setBackground(null);
        binding.btnPastelDismiss.setElevation(0f);
        binding.btnPastelDismiss.setPadding(0, 0, 0, 0);
        binding.btnPastelDismiss.setTypeface(Typeface.DEFAULT);
        binding.pastelSlideToAnswer.setNeonLedBorder(false);

        if (isMidnight) {
            binding.pastelSlideToAnswer.setCustomTrackStyle(0xCC1E222A, 0x28FFFFFF, 0xFF14171D, 0xFFE6E9F0, false);
            binding.btnPastelDismiss.setTextColor(0xFFD0D5E0);
        } else if (isNeumorphic) {
            binding.pastelSlideToAnswer.setCustomTrackStyle(0xFFD5DCE8, 0xFF939EB2, 0xFFFFFFFF, 0xFF3E4554, false);
            GradientDrawable dismissPill = new GradientDrawable();
            dismissPill.setShape(GradientDrawable.RECTANGLE);
            dismissPill.setCornerRadius(100f * scale * density);
            dismissPill.setColor(0xFFF2F5FA);
            dismissPill.setStroke(Math.max(1, Math.round(1.2f * scale * density)), 0xFF9AA5B8);
            binding.btnPastelDismiss.setBackground(dismissPill);
            binding.btnPastelDismiss.setElevation(7f * scale * density);
            binding.btnPastelDismiss.setPadding(
                    Math.round(28f * scale * density),
                    Math.round(9f * scale * density),
                    Math.round(28f * scale * density),
                    Math.round(9f * scale * density));
            binding.btnPastelDismiss.setTextColor(0xFF3E4554);
            binding.btnPastelDismiss.setTypeface(Typeface.DEFAULT_BOLD);
        } else if (isWhiteDock) {
            binding.pastelSlideToAnswer.setCustomTrackStyle(0xFFF3F5F8, 0xFFFFFFFF, 0xFFFFFFFF, 0xFF7B8394, true);
            binding.btnPastelDismiss.setTextColor(0xFF7B8394);
        } else if (isNeonCyber) {
            binding.pastelSlideToAnswer.setCustomTrackStyle(0xE8D6D8DE, 0xFFFFFFFF, 0xFFFFFFFF, 0xFF1A1C24, true);
            binding.pastelSlideToAnswer.setNeonLedBorder(true);
            binding.btnPastelDismiss.setTextColor(Color.WHITE);
        } else {
            binding.pastelSlideToAnswer.setPastelStyle(true);
            binding.btnPastelDismiss.setTextColor(0xFF22222A);
        }
        binding.pastelSlideToAnswer.setLabelTextSizeSp(14.5f * scale);
        binding.btnPastelDismiss.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f * scale);
        setTopMargin(binding.btnPastelDismiss, Math.round(10f * scale * density));
    }

    private void styleOngoingControls(
            float scale,
            float density,
            int bottomPad,
            int containerHeight) {
        int horizPad = Math.round(20f * scale * density) + getTabletExtraHorizPad(density);
        binding.llThemeOngoing.setPadding(horizPad, 0, horizPad, bottomPad);

        binding.divOngoingAb.setVisibility(View.GONE);
        binding.divOngoingBc.setVisibility(View.GONE);
        binding.divOngoingCg.setVisibility(View.GONE);
        binding.slotOngoingG.setVisibility(View.GONE);
        binding.llThemeOngoingRow1.setVisibility(View.VISIBLE);
        binding.llThemeOngoingRow2.setVisibility(View.VISIBLE);
        binding.btnPastelEndPill.setVisibility(View.GONE);
        binding.btnBottomEndCircle.setVisibility(View.GONE);

        // Special Case: WHITE_SIDE_DOCK has vertical right-side capsule dock + wide white End pill
        if (currentTheme == CallThemeOption.WHITE_SIDE_DOCK) {
            binding.llThemeOngoingRow1.setVisibility(View.GONE);
            binding.llThemeOngoingRow2.setVisibility(View.GONE);
            binding.btnPastelEndPill.setVisibility(View.VISIBLE);
            styleWideEndPill(scale, density, false);
            styleWhiteSideDock(scale, density, containerHeight);
            return;
        }

        // Special Case: AMBER_HORIZON has horizontal hairline-divided icon bar + red hexagon End
        if (currentTheme == CallThemeOption.AMBER_HORIZON) {
            binding.llThemeOngoingRow2.setVisibility(View.GONE);
            binding.divOngoingAb.setVisibility(View.VISIBLE);
            binding.divOngoingBc.setVisibility(View.VISIBLE);
            binding.divOngoingCg.setVisibility(View.VISIBLE);
            binding.btnBottomEndCircle.setVisibility(View.VISIBLE);
            setBottomMargin(binding.llThemeOngoingRow1, Math.round(26f * scale * density));

            slotAAction = OngoingAction.MUTE;
            slotBAction = OngoingAction.KEYPAD;
            slotCAction = OngoingAction.SPEAKER;
            slotGAction = OngoingAction.HOLD;
            slotDAction = OngoingAction.NONE;
            slotEAction = OngoingAction.NONE;
            slotFAction = OngoingAction.NONE;

            int barBtn = Math.round(52f * scale * density);
            int divH = Math.round(22f * scale * density);
            resizeHeight(binding.divOngoingAb, divH);
            resizeHeight(binding.divOngoingBc, divH);
            resizeHeight(binding.divOngoingCg, divH);
            setSideMargins(binding.divOngoingAb, Math.round(6f * scale * density));
            setSideMargins(binding.divOngoingBc, Math.round(6f * scale * density));
            setSideMargins(binding.divOngoingCg, Math.round(6f * scale * density));

            bindOngoingSlot(binding.slotOngoingA, binding.btnOngoingA, binding.ivOngoingA, binding.tvOngoingA,
                    slotAAction, ButtonShape.BORDERLESS_ICON, barBtn, 0, false, Color.WHITE, scale, density);
            bindOngoingSlot(binding.slotOngoingB, binding.btnOngoingB, binding.ivOngoingB, binding.tvOngoingB,
                    slotBAction, ButtonShape.BORDERLESS_ICON, barBtn, 0, false, Color.WHITE, scale, density);
            bindOngoingSlot(binding.slotOngoingC, binding.btnOngoingC, binding.ivOngoingC, binding.tvOngoingC,
                    slotCAction, ButtonShape.BORDERLESS_ICON, barBtn, 0, false, Color.WHITE, scale, density);
            bindOngoingSlot(binding.slotOngoingG, binding.btnOngoingG, binding.ivOngoingG, binding.tvOngoingG,
                    slotGAction, ButtonShape.BORDERLESS_ICON, barBtn, 0, false, Color.WHITE, scale, density);

            int hexSize = Math.round(68f * scale * density);
            resizeSquare(binding.btnBottomEndCircle, hexSize);
            resizeSquare(binding.ivBottomEndCircle, Math.round(30f * scale * density));
            applyHexagonSolid(binding.btnBottomEndCircle, binding.ivBottomEndCircle, 0xFFAC0E0E, Color.WHITE, scale, density);
            return;
        }

        ButtonShape shape = resolveButtonShape(currentTheme);
        boolean isCrimson = currentTheme == CallThemeOption.CRIMSON_HEXAGON;
        boolean isOrbital = currentTheme == CallThemeOption.ORBITAL_DARK;
        boolean isNeonCyber = currentTheme == CallThemeOption.NEON_CYBER;
        boolean isRainbowBloom = currentTheme == CallThemeOption.RAINBOW_BLOOM;
        boolean isAmoledPure = currentTheme == CallThemeOption.AMOLED_PURE;
        boolean isPillEndTheme = currentTheme == CallThemeOption.PASTEL_BLOOM
                || currentTheme == CallThemeOption.NEUMORPHIC_WHITE
                || currentTheme == CallThemeOption.MIDNIGHT_GLASS;
        boolean showLabels = currentTheme == CallThemeOption.PASTEL_BLOOM
                || isOrbital
                || isNeonCyber
                || isRainbowBloom
                || isAmoledPure;
        int labelColor = (isOrbital || isNeonCyber || isRainbowBloom || isAmoledPure) ? Color.WHITE : 0xFF23232B;

        float dpStd;
        float dpEnd;
        float dpColGap;
        float dpRowGap;
        if (isCrimson) {
            dpStd = 54f;
            dpEnd = 72f;
            dpColGap = 16f;
            dpRowGap = 10f;
        } else if (isOrbital) {
            dpStd = 54f;
            dpEnd = 68f;
            dpColGap = 24f;
            dpRowGap = 16f;
        } else if (isNeonCyber) {
            dpStd = 56f;
            dpEnd = 62f;
            dpColGap = 32f;
            dpRowGap = 16f;
        } else if (isRainbowBloom) {
            dpStd = 52f;
            dpEnd = 52f;
            dpColGap = 26f;
            dpRowGap = 18f;
        } else if (isAmoledPure) {
            dpStd = 56f;
            dpEnd = 56f;
            dpColGap = 28f;
            dpRowGap = 22f;
        } else if (isPillEndTheme) {
            dpStd = currentTheme == CallThemeOption.MIDNIGHT_GLASS ? 54f : 60f;
            dpEnd = dpStd;
            dpColGap = 34f;
            dpRowGap = 14f;
        } else {
            dpStd = 58f;
            dpEnd = 58f;
            dpColGap = (shape == ButtonShape.WHITE_SQUIRCLE) ? 24f : 26f;
            dpRowGap = 18f;
        }

        int stdSize = Math.round(dpStd * scale * density);
        int centerEndSize = Math.round(dpEnd * scale * density);
        int colGap = Math.round(dpColGap * scale * density);
        int rowGap = Math.round(dpRowGap * scale * density);
        setBottomMargin(binding.llThemeOngoingRow1, rowGap);

        if (isCrimson) {
            slotAAction = OngoingAction.KEYPAD;
            slotBAction = OngoingAction.SPEAKER;
            slotCAction = OngoingAction.NONE;
            slotDAction = OngoingAction.MUTE;
            slotEAction = OngoingAction.END;
            slotFAction = OngoingAction.HOLD;

            binding.slotOngoingC.setVisibility(View.GONE);
            binding.slotOngoingF.setVisibility(View.VISIBLE);
            setBottomMargin(binding.llThemeOngoingRow2, 0);
        } else if (isOrbital || isRainbowBloom) {
            // 3 on Row 1 (Mute, Keypad, Speaker), Hold centered on Row 2 + bottom red End
            slotAAction = OngoingAction.MUTE;
            slotBAction = OngoingAction.KEYPAD;
            slotCAction = OngoingAction.SPEAKER;
            slotDAction = OngoingAction.HOLD;
            slotEAction = OngoingAction.NONE;
            slotFAction = OngoingAction.NONE;

            binding.slotOngoingC.setVisibility(View.VISIBLE);
            binding.slotOngoingF.setVisibility(View.GONE);
            setBottomMargin(binding.llThemeOngoingRow2, Math.round(22f * scale * density));

            binding.btnBottomEndCircle.setVisibility(View.VISIBLE);
            resizeSquare(binding.btnBottomEndCircle, centerEndSize);
            resizeSquare(binding.ivBottomEndCircle, Math.round(centerEndSize * 0.42f));
            if (isRainbowBloom) {
                applyNeonRimCircle(
                        binding.btnBottomEndCircle,
                        binding.ivBottomEndCircle,
                        0xFFE53935,
                        Color.WHITE,
                        scale,
                        density,
                        new int[]{0xFFFF1744, 0xFFFF9100, 0xFFFF007F, 0xFFFF1744});
            } else {
                applyNeonHaloCircle(binding.btnBottomEndCircle, binding.ivBottomEndCircle,
                        0xFFFF2B2B, 0xFFE53935, scale, density);
            }
        } else if (isAmoledPure) {
            // Row 1: Hold & Mute; Row 2: Speaker, centered Red End, Keypad
            slotAAction = OngoingAction.HOLD;
            slotBAction = OngoingAction.MUTE;
            slotCAction = OngoingAction.NONE;
            slotDAction = OngoingAction.SPEAKER;
            slotEAction = OngoingAction.END;
            slotFAction = OngoingAction.KEYPAD;

            binding.slotOngoingC.setVisibility(View.GONE);
            binding.slotOngoingF.setVisibility(View.VISIBLE);
            setBottomMargin(binding.llThemeOngoingRow2, 0);
        } else if (isPillEndTheme || isNeonCyber) {
            // 2x2 grid + bottom End pill or End neon-rimmed circle
            slotAAction = OngoingAction.MUTE;
            slotBAction = OngoingAction.KEYPAD;
            slotCAction = OngoingAction.NONE;
            slotDAction = OngoingAction.SPEAKER;
            slotEAction = OngoingAction.HOLD;
            slotFAction = OngoingAction.NONE;

            binding.slotOngoingC.setVisibility(View.GONE);
            binding.slotOngoingF.setVisibility(View.GONE);
            setBottomMargin(binding.llThemeOngoingRow2, Math.round(20f * scale * density));

            if (isNeonCyber) {
                binding.btnBottomEndCircle.setVisibility(View.VISIBLE);
                resizeSquare(binding.btnBottomEndCircle, centerEndSize);
                resizeSquare(binding.ivBottomEndCircle, Math.round(centerEndSize * 0.42f));
                applyNeonRimCircle(binding.btnBottomEndCircle, binding.ivBottomEndCircle,
                        0xFFE53935, Color.WHITE, scale, density, false);
            } else {
                binding.btnPastelEndPill.setVisibility(View.VISIBLE);
                styleWideEndPill(scale, density, currentTheme == CallThemeOption.MIDNIGHT_GLASS);
            }
        } else {
            // Themes 2-6, Frosted Glass: 3 on Row 1, 2 centered on Row 2
            slotAAction = OngoingAction.MUTE;
            slotBAction = OngoingAction.KEYPAD;
            slotCAction = OngoingAction.SPEAKER;
            slotDAction = OngoingAction.HOLD;
            slotEAction = OngoingAction.END;
            slotFAction = OngoingAction.NONE;

            binding.slotOngoingC.setVisibility(View.VISIBLE);
            binding.slotOngoingF.setVisibility(View.GONE);
            setBottomMargin(binding.llThemeOngoingRow2, 0);
        }

        bindOngoingSlot(binding.slotOngoingA, binding.btnOngoingA, binding.ivOngoingA, binding.tvOngoingA,
                slotAAction, shape, stdSize, colGap / 2, showLabels, labelColor, scale, density);
        bindOngoingSlot(binding.slotOngoingB, binding.btnOngoingB, binding.ivOngoingB, binding.tvOngoingB,
                slotBAction, shape, stdSize, colGap / 2, showLabels, labelColor, scale, density);
        bindOngoingSlot(binding.slotOngoingC, binding.btnOngoingC, binding.ivOngoingC, binding.tvOngoingC,
                slotCAction, shape, stdSize, colGap / 2, showLabels, labelColor, scale, density);
        bindOngoingSlot(binding.slotOngoingD, binding.btnOngoingD, binding.ivOngoingD, binding.tvOngoingD,
                slotDAction, shape, stdSize, colGap / 2, showLabels, labelColor, scale, density);
        bindOngoingSlot(binding.slotOngoingE, binding.btnOngoingE, binding.ivOngoingE, binding.tvOngoingE,
                slotEAction, shape, slotEAction == OngoingAction.END ? centerEndSize : stdSize,
                colGap / 2, showLabels, labelColor, scale, density);
        bindOngoingSlot(binding.slotOngoingF, binding.btnOngoingF, binding.ivOngoingF, binding.tvOngoingF,
                slotFAction, shape, stdSize, colGap / 2, showLabels, labelColor, scale, density);
    }

    private void styleWhiteSideDock(float scale, float density, int containerHeight) {
        binding.llWhiteSideDock.setVisibility(View.VISIBLE);
        int topM = Math.round(containerHeight * 0.255f);
        setTopMargin(binding.llWhiteSideDock, topM);
        setEndMargin(binding.llWhiteSideDock,
                Math.round(20f * scale * density) + getTabletExtraHorizPad(density));
        int padV = Math.round(14f * scale * density);
        int padH = Math.round(10f * scale * density);
        binding.llWhiteSideDock.setPadding(padH, padV, padH, padV);

        GradientDrawable dockBg = new GradientDrawable();
        dockBg.setShape(GradientDrawable.RECTANGLE);
        dockBg.setCornerRadius(100f * scale * density);
        dockBg.setColor(0xFFF3F5F8);
        dockBg.setStroke(Math.max(1, Math.round(1f * scale * density)), 0xFFFFFFFF);
        binding.llWhiteSideDock.setBackground(dockBg);
        binding.llWhiteSideDock.setElevation(8f * scale * density);

        int itemSize = Math.round(42f * scale * density);
        int iconSize = Math.round(19f * scale * density);
        int gap = Math.round(12f * scale * density);

        styleDockItem(binding.btnDockMute, binding.ivDockMute, itemSize, iconSize, 0, currentMuted, scale, density);
        styleDockItem(binding.btnDockKeypad, binding.ivDockKeypad, itemSize, iconSize, gap, false, scale, density);
        styleDockItem(binding.btnDockSpeaker, binding.ivDockSpeaker, itemSize, iconSize, gap, currentSpeaker, scale, density);
        styleDockItem(binding.btnDockHold, binding.ivDockHold, itemSize, iconSize, gap,
                currentOnHold || currentRecording, scale, density);
    }

    private void styleDockItem(
            @NonNull FrameLayout btn,
            @NonNull ImageView icon,
            int sizePx,
            int iconPx,
            int topGapPx,
            boolean active,
            float scale,
            float density) {
        resizeSquare(btn, sizePx);
        resizeSquare(icon, iconPx);
        setTopMargin(btn, topGapPx);
        if (active) {
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            bg.setColor(0xFF1A1C22);
            btn.setBackground(bg);
            ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(Color.WHITE));
        } else {
            btn.setBackground(null);
            ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(0xFF6B7282));
        }
    }

    private void bindOngoingSlot(
            @NonNull LinearLayout slot,
            @NonNull FrameLayout btn,
            @NonNull ImageView icon,
            @NonNull TextView label,
            @NonNull OngoingAction action,
            @NonNull ButtonShape shape,
            int btnSizePx,
            int halfGapPx,
            boolean showLabel,
            @ColorInt int labelColor,
            float scale,
            float density) {
        if (action == OngoingAction.NONE) {
            slot.setVisibility(View.GONE);
            return;
        }
        slot.setVisibility(View.VISIBLE);
        slot.setClipChildren(false);
        slot.setClipToPadding(false);
        setSideMargins(slot, halfGapPx);
        resizeSquare(btn, btnSizePx);
        float iconRatio = (shape == ButtonShape.BORDERLESS_ICON)
                ? 0.56f
                : (shape == ButtonShape.WHITE_SQUIRCLE ? 0.38f : 0.42f);
        int iconPx = Math.round(btnSizePx * iconRatio);
        resizeSquare(icon, iconPx);

        boolean active = false;
        @DrawableRes int iconRes = R.drawable.ic_mute;
        String labelText = "";

        switch (action) {
            case MUTE:
                iconRes = R.drawable.ic_mute;
                labelText = getContext().getString(R.string.in_call_mute);
                active = currentMuted;
                break;
            case KEYPAD:
                iconRes = R.drawable.ic_keypad;
                labelText = getContext().getString(R.string.in_call_keypad);
                break;
            case SPEAKER:
                iconRes = R.drawable.ic_speaker;
                labelText = getContext().getString(R.string.in_call_speaker);
                active = currentSpeaker;
                break;
            case HOLD:
                iconRes = R.drawable.ic_more_dots;
                labelText = getContext().getString(R.string.in_call_more);
                active = currentOnHold || currentRecording;
                break;
            case END:
                iconRes = R.drawable.ic_phone_decline;
                labelText = getContext().getString(R.string.in_call_end);
                break;
        }

        icon.setImageResource(iconRes);
        if (action == OngoingAction.END) {
            if (currentTheme == CallThemeOption.FROSTED_GLASS) {
                applySolidCircle(btn, icon, 0xFFFF2B20, Color.WHITE, scale, density);
            } else if (currentTheme == CallThemeOption.AMOLED_PURE) {
                applySolidCircle(btn, icon, 0xFFB5261E, Color.WHITE, scale, density);
            } else {
                int endIconTint = currentTheme == CallThemeOption.SCARLET_RIPPLE ? Color.WHITE : 0xFFE53935;
                applyThemedButtonVisual(btn, icon, shape, endIconTint, 0xFFE53935, scale, density, false);
            }
        } else {
            applyThemedButtonVisual(
                    btn,
                    icon,
                    shape,
                    resolveNeutralIconColor(shape),
                    resolveNeutralRingColor(shape),
                    scale,
                    density,
                    active);
        }

        if (showLabel) {
            label.setVisibility(View.VISIBLE);
            boolean upper = currentTheme == CallThemeOption.NEON_CYBER
                    || currentTheme == CallThemeOption.AMOLED_PURE;
            label.setText(upper ? labelText.toUpperCase(Locale.getDefault()) : labelText);
            label.setTextColor(labelColor);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f * scale);
            setTopMargin(label, Math.round(5f * scale * density));
        } else {
            label.setVisibility(View.GONE);
        }
    }

    private void styleWideEndPill(float scale, float density, boolean darkGlass) {
        ViewGroup.LayoutParams lp = binding.btnPastelEndPill.getLayoutParams();
        lp.height = Math.round(54f * scale * density);
        binding.btnPastelEndPill.setLayoutParams(lp);
        setSideMargins(binding.btnPastelEndPill, Math.round(8f * scale * density));

        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setShape(GradientDrawable.RECTANGLE);
        pillBg.setCornerRadius(100f * scale * density);
        if (darkGlass) {
            pillBg.setColor(0xD81D2027);
            pillBg.setStroke(Math.max(1, Math.round(1f * scale * density)), 0x2AFFFFFF);
            binding.tvPastelEndLabel.setTextColor(0xFFDCE0E8);
        } else if (currentTheme == CallThemeOption.NEUMORPHIC_WHITE
                || currentTheme == CallThemeOption.WHITE_SIDE_DOCK) {
            pillBg.setColor(0xFFF3F5F8);
            pillBg.setStroke(Math.max(1, Math.round(1f * scale * density)), 0xFFFFFFFF);
            binding.tvPastelEndLabel.setTextColor(0xFF7B8394);
        } else {
            pillBg.setColor(Color.WHITE);
            binding.tvPastelEndLabel.setTextColor(0xFF22222A);
        }
        binding.btnPastelEndPill.setBackground(pillBg);
        binding.btnPastelEndPill.setElevation(6f * scale * density);

        int iconSize = Math.round(20f * scale * density);
        resizeSquare(binding.ivPastelEndIcon, iconSize);
        ImageViewCompat.setImageTintList(binding.ivPastelEndIcon, ColorStateList.valueOf(0xFFE53935));
        binding.tvPastelEndLabel.setText(
                currentTheme == CallThemeOption.WHITE_SIDE_DOCK
                        ? getContext().getString(R.string.in_call_end).toUpperCase(Locale.getDefault())
                        : getContext().getString(R.string.in_call_end));
        binding.tvPastelEndLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f * scale);
        setStartMargin(binding.tvPastelEndLabel, Math.round(8f * scale * density));
    }

    @NonNull
    private ButtonShape resolveButtonShape(@NonNull CallThemeOption theme) {
        switch (theme) {
            case NOIR_WAVE:
                return ButtonShape.SOLID_BLACK_CIRCLE;
            case SUNNY_ARC:
                return ButtonShape.WHITE_OUTLINED_CIRCLE;
            case PRISM_MOSAIC:
            case HONEYCOMB_WHITE:
                return ButtonShape.WHITE_SQUIRCLE;
            case SCARLET_RIPPLE:
                return ButtonShape.DARK_OUTLINED_CIRCLE;
            case PASTEL_BLOOM:
                return ButtonShape.FROSTED_LIGHT_CIRCLE;
            case ORBITAL_DARK:
                return ButtonShape.ORBITAL_DARK_CIRCLE;
            case FROSTED_GLASS:
                return ButtonShape.FROSTED_DARK_CIRCLE;
            case NEUMORPHIC_WHITE:
                return ButtonShape.NEUMORPHIC_LIGHT_CIRCLE;
            case MIDNIGHT_GLASS:
                return ButtonShape.DARK_GLASS_CIRCLE;
            case AMBER_HORIZON:
                return ButtonShape.BORDERLESS_ICON;
            case WHITE_SIDE_DOCK:
                return ButtonShape.NEUMORPHIC_LIGHT_CIRCLE;
            case NEON_CYBER:
                return ButtonShape.NEON_RIM_WHITE_CIRCLE;
            case RAINBOW_BLOOM:
                return ButtonShape.RAINBOW_RIM_WHITE_CIRCLE;
            case AMOLED_PURE:
                return ButtonShape.SOLID_WHITE_CIRCLE;
            case CRIMSON_HEXAGON:
            case DEFAULT:
            default:
                return ButtonShape.DARK_TRANSLUCENT_CIRCLE;
        }
    }

    @ColorInt
    private int resolveNeutralIconColor(@NonNull ButtonShape shape) {
        switch (shape) {
            case WHITE_OUTLINED_CIRCLE:
                return 0xFF2B2D33;
            case WHITE_SQUIRCLE:
                return 0xFF8A8E98;
            case FROSTED_LIGHT_CIRCLE:
                return 0xFF23232B;
            case NEUMORPHIC_LIGHT_CIRCLE:
                return 0xFF6B7282;
            case NEON_RIM_WHITE_CIRCLE:
            case RAINBOW_RIM_WHITE_CIRCLE:
            case SOLID_WHITE_CIRCLE:
                return 0xFF14161D;
            case DARK_OUTLINED_CIRCLE:
            case ORBITAL_DARK_CIRCLE:
                return 0xFFD4D6DC;
            case DARK_GLASS_CIRCLE:
                return 0xFFB8BDC8;
            case DARK_TRANSLUCENT_CIRCLE:
            case SOLID_BLACK_CIRCLE:
            case FROSTED_DARK_CIRCLE:
            case BORDERLESS_ICON:
            default:
                return Color.WHITE;
        }
    }

    @ColorInt
    private int resolveNeutralRingColor(@NonNull ButtonShape shape) {
        switch (shape) {
            case WHITE_OUTLINED_CIRCLE:
                return 0xFF3A3C42;
            case DARK_OUTLINED_CIRCLE:
                return 0xFF45464E;
            case FROSTED_LIGHT_CIRCLE:
                return 0xAAFFFFFF;
            case FROSTED_DARK_CIRCLE:
                return 0x77FFFFFF;
            default:
                return 0x80FFFFFF;
        }
    }

    private void applyThemedButtonVisual(
            @NonNull FrameLayout btn,
            @NonNull ImageView icon,
            @NonNull ButtonShape shape,
            @ColorInt int iconTint,
            @ColorInt int ringColor,
            float scale,
            float density,
            boolean active) {
        if (shape == ButtonShape.NEON_RIM_WHITE_CIRCLE
                || shape == ButtonShape.RAINBOW_RIM_WHITE_CIRCLE) {
            applyNeonRimCircle(
                    btn,
                    icon,
                    active ? 0xFF161A26 : Color.WHITE,
                    active ? Color.WHITE : iconTint,
                    scale,
                    density,
                    shape == ButtonShape.RAINBOW_RIM_WHITE_CIRCLE);
            return;
        }
        if (shape == ButtonShape.SOLID_WHITE_CIRCLE) {
            applySolidCircle(
                    btn,
                    icon,
                    active ? 0xFF343844 : Color.WHITE,
                    active ? Color.WHITE : iconTint,
                    scale,
                    density);
            return;
        }
        if (shape == ButtonShape.BORDERLESS_ICON) {
            if (active) {
                GradientDrawable bg = new GradientDrawable();
                bg.setShape(GradientDrawable.OVAL);
                bg.setColor(0x55FFFFFF);
                btn.setBackground(bg);
            } else {
                btn.setBackground(null);
            }
            btn.setElevation(0f);
            ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(iconTint));
            return;
        }

        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        float radius = (shape == ButtonShape.WHITE_SQUIRCLE)
                ? 14f * scale * density
                : 200f * scale * density;
        bg.setCornerRadius(radius);

        int strokePx = Math.max(1, Math.round(1.6f * scale * density));
        float elevationPx = 0f;
        int resolvedIconTint = iconTint;

        switch (shape) {
            case DARK_TRANSLUCENT_CIRCLE:
                bg.setColor(active ? Color.WHITE : 0xA8160205);
                if (active) {
                    resolvedIconTint = 0xFF1A0508;
                }
                break;

            case SOLID_BLACK_CIRCLE:
                bg.setColor(active ? Color.WHITE : 0xF208090B);
                bg.setStroke(Math.max(1, Math.round(1f * scale * density)), 0x22FFFFFF);
                elevationPx = 4f * scale * density;
                if (active) {
                    resolvedIconTint = 0xFF0A0B0D;
                }
                break;

            case ORBITAL_DARK_CIRCLE:
                applyOrbitalInteractiveButton(btn, icon, iconTint, 0xFF8B1FFF, scale, density, active);
                return;

            case DARK_GLASS_CIRCLE:
                bg.setColor(active ? Color.WHITE : 0xCC1E2128);
                bg.setStroke(Math.max(1, Math.round(1f * scale * density)), 0x28FFFFFF);
                elevationPx = 4f * scale * density;
                if (active) {
                    resolvedIconTint = 0xFF1A1C22;
                }
                break;

            case FROSTED_DARK_CIRCLE: {
                if (active) {
                    bg.setColor(Color.WHITE);
                    bg.setStroke(Math.max(1, Math.round(1.2f * scale * density)), Color.WHITE);
                    btn.setBackground(bg);
                    btn.setElevation(4f * scale * density);
                    ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(0xFF1F1C1A));
                } else {
                    GradientDrawable glassFill = new GradientDrawable(
                            GradientDrawable.Orientation.TOP_BOTTOM,
                            new int[]{0x58FFFFFF, 0x302A221E});
                    glassFill.setShape(GradientDrawable.OVAL);
                    glassFill.setStroke(Math.max(1, Math.round(1.3f * scale * density)), 0x8CFFFFFF);

                    GradientDrawable innerSheen = new GradientDrawable(
                            GradientDrawable.Orientation.TOP_BOTTOM,
                            new int[]{0x38FFFFFF, 0x00FFFFFF});
                    innerSheen.setShape(GradientDrawable.OVAL);

                    LayerDrawable frostedLayer = new LayerDrawable(new Drawable[]{glassFill, innerSheen});
                    int inset = Math.max(1, Math.round(1.5f * scale * density));
                    frostedLayer.setLayerInset(1, inset, inset, inset, inset * 2);
                    btn.setBackground(frostedLayer);
                    btn.setElevation(3f * scale * density);
                    ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(iconTint));
                }
                return;
            }

            case NEUMORPHIC_LIGHT_CIRCLE:
                bg.setColor(active ? 0xFF1A1C22 : 0xFFE9ECF3);
                bg.setStroke(Math.max(1, Math.round(1.1f * scale * density)), active ? 0xFF1A1C22 : 0xD0FFFFFF);
                elevationPx = 7f * scale * density;
                if (active) {
                    resolvedIconTint = Color.WHITE;
                }
                break;

            case WHITE_OUTLINED_CIRCLE:
                bg.setColor(active ? 0xFF1A1B1F : Color.WHITE);
                bg.setStroke(strokePx, active ? 0xFF1A1B1F : ringColor);
                elevationPx = 6f * scale * density;
                if (active) {
                    resolvedIconTint = Color.WHITE;
                }
                break;

            case WHITE_SQUIRCLE: {
                if (active) {
                    bg.setColor(0xFF1A1B1F);
                    bg.setStroke(Math.max(1, Math.round(1f * scale * density)), 0xFF1A1B1F);
                    btn.setBackground(bg);
                    btn.setElevation(8f * scale * density);
                    ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(Color.WHITE));
                } else {
                    float sqR = 14f * scale * density;
                    GradientDrawable outerShadow = new GradientDrawable();
                    outerShadow.setShape(GradientDrawable.RECTANGLE);
                    outerShadow.setCornerRadius(sqR + 2f * scale * density);
                    outerShadow.setColor(0x1E121828);

                    GradientDrawable cardSurface = new GradientDrawable(
                            GradientDrawable.Orientation.TOP_BOTTOM,
                            new int[]{0xFFFFFFFF, 0xFFF2F4F8});
                    cardSurface.setShape(GradientDrawable.RECTANGLE);
                    cardSurface.setCornerRadius(sqR);
                    cardSurface.setStroke(Math.max(1, Math.round(1.1f * scale * density)), 0x3470788A);

                    LayerDrawable layered = new LayerDrawable(new Drawable[]{outerShadow, cardSurface});
                    int pad = Math.max(1, Math.round(1.5f * scale * density));
                    layered.setLayerInset(0, 0, pad, 0, 0);
                    layered.setLayerInset(1, pad, 0, pad, pad * 2);
                    btn.setBackground(layered);
                    btn.setElevation(10f * scale * density);
                    ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(iconTint));
                }
                return;
            }

            case DARK_OUTLINED_CIRCLE:
                bg.setColor(active ? Color.WHITE : 0xFF18181C);
                bg.setStroke(strokePx, active ? Color.WHITE : ringColor);
                if (active) {
                    resolvedIconTint = 0xFF18181C;
                }
                break;

            case FROSTED_LIGHT_CIRCLE:
                bg.setColor(active ? 0xFF22222A : 0x78FFFFFF);
                bg.setStroke(Math.max(1, Math.round(1.1f * scale * density)), 0xAAFFFFFF);
                if (active) {
                    resolvedIconTint = Color.WHITE;
                }
                break;
        }

        btn.setBackground(bg);
        btn.setElevation(elevationPx);
        ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(resolvedIconTint));
    }

    private void applySolidCircle(
            @NonNull FrameLayout btn,
            @NonNull ImageView icon,
            @ColorInt int fillColor,
            @ColorInt int iconTint,
            float scale,
            float density) {
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(fillColor);
        btn.setBackground(bg);
        btn.setElevation(5f * scale * density);
        ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(iconTint));
    }

    private void applyHexagonSolid(
            @NonNull FrameLayout btn,
            @NonNull ImageView icon,
            @ColorInt int fillColor,
            @ColorInt int iconTint,
            float scale,
            float density) {
        btn.setBackground(new HexagonDrawable(fillColor, 4f * scale * density));
        btn.setElevation(4f * scale * density);
        ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(iconTint));
    }

    private void applyOrbitalInteractiveButton(
            @NonNull FrameLayout btn,
            @NonNull ImageView icon,
            @ColorInt int iconTint,
            @ColorInt int glowColor,
            float scale,
            float density,
            boolean active) {
        boolean isRedGlow = glowColor == 0xFFFF2B2B;
        Drawable activeOrPressed = new NeonHaloDrawable(
                isRedGlow ? 0xFF281216 : glowColor,
                (glowColor == 0xFF8B1FFF ? 0xFFB566FF : glowColor),
                2.2f * scale * density,
                !isRedGlow);

        if (active) {
            btn.setBackground(activeOrPressed);
            btn.setElevation(8f * scale * density);
            ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(Color.WHITE));
            return;
        }

        GradientDrawable idleOuter = new GradientDrawable();
        idleOuter.setShape(GradientDrawable.OVAL);
        idleOuter.setColor(0x55000000);

        GradientDrawable idleFill = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF2D2F36, 0xFF22242A});
        idleFill.setShape(GradientDrawable.OVAL);
        idleFill.setStroke(Math.max(1, Math.round(1f * scale * density)), 0x26FFFFFF);

        LayerDrawable idle = new LayerDrawable(new Drawable[]{idleOuter, idleFill});
        int pad = Math.max(1, Math.round(1.5f * scale * density));
        idle.setLayerInset(0, 0, pad, 0, 0);
        idle.setLayerInset(1, pad, pad, pad, pad);

        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, activeOrPressed);
        states.addState(new int[]{}, idle);

        btn.setBackground(states);
        btn.setElevation(5f * scale * density);
        ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(iconTint));
    }

    private void applyNeonHaloCircle(
            @NonNull FrameLayout btn,
            @NonNull ImageView icon,
            @ColorInt int haloColor,
            @ColorInt int iconTint,
            float scale,
            float density) {
        Drawable normal = new NeonHaloDrawable(0xFF212329, haloColor, 2.2f * scale * density, false);
        Drawable pressed = new NeonHaloDrawable(
                (haloColor & 0x00FFFFFF) | 0xCC000000, haloColor, 2.6f * scale * density, true);
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, pressed);
        states.addState(new int[]{}, normal);
        btn.setBackground(states);
        btn.setElevation(8f * scale * density);
        ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(iconTint));
    }

    private void applyDarkRingedCircle(
            @NonNull FrameLayout btn,
            @NonNull ImageView icon,
            @ColorInt int innerFillColor,
            @ColorInt int iconTint,
            float scale,
            float density) {
        GradientDrawable outerRing = new GradientDrawable();
        outerRing.setShape(GradientDrawable.OVAL);
        outerRing.setColor(0xFF060608);
        outerRing.setStroke(Math.max(1, Math.round(1.2f * scale * density)), 0xFF282A30);

        GradientDrawable innerDisk = new GradientDrawable();
        innerDisk.setShape(GradientDrawable.OVAL);
        innerDisk.setColor(innerFillColor);

        LayerDrawable layered = new LayerDrawable(new Drawable[]{outerRing, innerDisk});
        int inset = Math.round(9f * scale * density);
        layered.setLayerInset(1, inset, inset, inset, inset);
        btn.setBackground(layered);
        btn.setElevation(0f);
        ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(iconTint));
    }

    private void applyNeonRimCircle(
            @NonNull FrameLayout btn,
            @NonNull ImageView icon,
            @ColorInt int fillColor,
            @ColorInt int iconTint,
            float scale,
            float density,
            boolean rainbow) {
        int[] colors = rainbow
                ? new int[]{0xFFFF006E, 0xFFFF3B30, 0xFFFF9500, 0xFFB8E91C, 0xFF00E5FF, 0xFF7B2CBF, 0xFFFF006E}
                : new int[]{0xFF00E5FF, 0xFF7B61FF, 0xFFF725B8, 0xFF00E5FF};
        applyNeonRimCircle(btn, icon, fillColor, iconTint, scale, density, colors);
    }

    private void applyNeonRimCircle(
            @NonNull FrameLayout btn,
            @NonNull ImageView icon,
            @ColorInt int fillColor,
            @ColorInt int iconTint,
            float scale,
            float density,
            @NonNull int[] sweepColors) {
        NeonGradientRimDrawable drawable = new NeonGradientRimDrawable(fillColor, 3.2f * scale * density, sweepColors);
        drawable.setPhase(buttonLedPhase);
        activeAnimatedRims.add(drawable);
        btn.setBackground(drawable);
        btn.setElevation(6f * scale * density);
        ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(iconTint));
    }

    private static final class HexagonDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        HexagonDrawable(@ColorInt int color, float cornerRadiusPx) {
            paint.setColor(color);
            paint.setPathEffect(new CornerPathEffect(cornerRadiusPx));
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect b = getBounds();
            float cx = b.exactCenterX();
            float cy = b.exactCenterY();
            float r = Math.min(b.width(), b.height()) * 0.48f;
            path.reset();
            for (int i = 0; i < 6; i++) {
                double rad = Math.toRadians(-90f + i * 60f);
                float x = cx + (float) (r * Math.cos(rad));
                float y = cy + (float) (r * Math.sin(rad));
                if (i == 0) {
                    path.moveTo(x, y);
                } else {
                    path.lineTo(x, y);
                }
            }
            path.close();
            canvas.drawPath(path, paint);
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
            paint.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    private static final class NeonHaloDrawable extends Drawable {
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bloomPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float strokePx;
        private final int haloColor;
        private final boolean filledGlow;
        private int lastSize = -1;

        NeonHaloDrawable(
                @ColorInt int fillColor,
                @ColorInt int haloColor,
                float strokePx,
                boolean filledGlow) {
            this.strokePx = strokePx;
            this.haloColor = haloColor;
            this.filledGlow = filledGlow;
            fillPaint.setColor(fillColor);
            ringPaint.setStyle(Paint.Style.STROKE);
            ringPaint.setStrokeWidth(strokePx);
            ringPaint.setColor(haloColor);
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect b = getBounds();
            int size = Math.min(b.width(), b.height());
            if (size <= 0) {
                return;
            }
            float cx = b.exactCenterX();
            float cy = b.exactCenterY();
            float outerR = size * 0.50f;
            float innerR = size * 0.40f;
            if (size != lastSize) {
                lastSize = size;
                int rgb = haloColor & 0x00FFFFFF;
                bloomPaint.setShader(new android.graphics.RadialGradient(
                        cx, cy, outerR,
                        new int[]{rgb | 0x99000000, rgb | 0x44000000, rgb},
                        new float[]{0.58f, 0.80f, 1f},
                        Shader.TileMode.CLAMP));
            }
            canvas.drawCircle(cx, cy, outerR, bloomPaint);
            canvas.drawCircle(cx, cy, innerR - (filledGlow ? 0f : strokePx * 0.4f), fillPaint);
            if (!filledGlow) {
                canvas.drawCircle(cx, cy, innerR, ringPaint);
            }
        }

        @Override
        public void setAlpha(int alpha) {
            fillPaint.setAlpha(alpha);
            ringPaint.setAlpha(alpha);
            bloomPaint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
            fillPaint.setColorFilter(colorFilter);
            ringPaint.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    private static final class NeonGradientRimDrawable extends Drawable {
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Matrix shaderMatrix = new Matrix();
        private final float strokePx;
        private final int[] sweepColors;
        @Nullable
        private SweepGradient sweepShader;
        private float phaseDegrees = 0f;
        private int lastSize = -1;

        NeonGradientRimDrawable(@ColorInt int fillColor, float strokePx, @NonNull int[] sweepColors) {
            this.strokePx = strokePx;
            this.sweepColors = sweepColors;
            fillPaint.setColor(fillColor);
            glowPaint.setStyle(Paint.Style.STROKE);
            glowPaint.setStrokeWidth(strokePx * 1.9f);
            rimPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStrokeWidth(strokePx);
        }

        void setPhase(float degrees) {
            this.phaseDegrees = degrees;
            invalidateSelf();
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect b = getBounds();
            int size = Math.min(b.width(), b.height());
            if (size <= 0) {
                return;
            }
            float cx = b.exactCenterX();
            float cy = b.exactCenterY();
            if (size != lastSize || sweepShader == null) {
                lastSize = size;
                sweepShader = new SweepGradient(cx, cy, sweepColors, null);
            }
            shaderMatrix.setRotate(phaseDegrees, cx, cy);
            sweepShader.setLocalMatrix(shaderMatrix);

            glowPaint.setShader(sweepShader);
            glowPaint.setAlpha(90);
            rimPaint.setShader(sweepShader);
            rimPaint.setAlpha(255);

            float r = Math.max(4f, size * 0.5f - strokePx * 0.95f);
            canvas.drawCircle(cx, cy, r, glowPaint);
            canvas.drawCircle(cx, cy, r - strokePx * 0.35f, fillPaint);
            canvas.drawCircle(cx, cy, r, rimPaint);
        }

        @Override
        public void setAlpha(int alpha) {
            fillPaint.setAlpha(alpha);
            glowPaint.setAlpha((alpha * 90) / 255);
            rimPaint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
            fillPaint.setColorFilter(colorFilter);
            glowPaint.setColorFilter(colorFilter);
            rimPaint.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    private static void resizeSquare(@NonNull View view, int sizePx) {
        ViewGroup.LayoutParams lp = view.getLayoutParams();
        if (lp.width != sizePx || lp.height != sizePx) {
            lp.width = sizePx;
            lp.height = sizePx;
            view.setLayoutParams(lp);
        }
    }

    private static void resizeHeight(@NonNull View view, int heightPx) {
        ViewGroup.LayoutParams lp = view.getLayoutParams();
        if (lp.height != heightPx) {
            lp.height = heightPx;
            view.setLayoutParams(lp);
        }
    }

    private static void setTopMargin(@NonNull View view, int topPx) {
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) view.getLayoutParams();
        if (lp.topMargin != topPx) {
            lp.topMargin = topPx;
            view.setLayoutParams(lp);
        }
    }

    private static void setBottomMargin(@NonNull View view, int bottomPx) {
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) view.getLayoutParams();
        if (lp.bottomMargin != bottomPx) {
            lp.bottomMargin = bottomPx;
            view.setLayoutParams(lp);
        }
    }

    private static void setSideMargins(@NonNull View view, int sidePx) {
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) view.getLayoutParams();
        if (lp.getMarginStart() != sidePx || lp.getMarginEnd() != sidePx) {
            lp.setMarginStart(sidePx);
            lp.setMarginEnd(sidePx);
            view.setLayoutParams(lp);
        }
    }

    private static void setStartMargin(@NonNull View view, int startPx) {
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) view.getLayoutParams();
        if (lp.getMarginStart() != startPx) {
            lp.setMarginStart(startPx);
            view.setLayoutParams(lp);
        }
    }

    private static void setEndMargin(@NonNull View view, int endPx) {
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) view.getLayoutParams();
        if (lp.getMarginEnd() != endPx) {
            lp.setMarginEnd(endPx);
            view.setLayoutParams(lp);
        }
    }
}
