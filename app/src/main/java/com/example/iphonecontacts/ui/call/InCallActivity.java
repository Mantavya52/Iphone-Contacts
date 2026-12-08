package com.example.iphonecontacts.ui.call;

import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.telecom.Call;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.core.widget.ImageViewCompat;

import com.bumptech.glide.Glide;
import com.example.iphonecontacts.R;
import com.example.iphonecontacts.call.CallManager;
import com.example.iphonecontacts.databinding.ActivityInCallBinding;
import com.example.iphonecontacts.util.ButtonStyleHelper;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.LedLightConfig;
import com.example.iphonecontacts.util.LiquidGlassHelper;
import com.example.iphonecontacts.util.WallpaperCatalog;

import java.util.Locale;

/**
 * Full-screen iOS-inspired Call Screen driven by {@link com.example.iphonecontacts.call.PhoneInCallService}.
 * Renders incoming call controls using the user's persisted {@link ButtonStyleHelper.ButtonStyle}
 * (including Slide to Answer and all 7 reference button styles) and ongoing call controls.
 */
public class InCallActivity extends AppCompatActivity implements CallManager.CallListener {

    private ActivityInCallBinding binding;
    private final Handler timerHandler = new Handler(Looper.getMainLooper());
    private final StringBuilder dtmfBuffer = new StringBuilder();
    private boolean isKeypadOpen = false;
    private int currentCallState = Call.STATE_NEW;
    @Nullable
    private String appliedWallpaperKey = null;

    private final Runnable timerRunnable = new Runnable() {
        @Override
        public void run() {
            updateCallTimerText();
            if (currentCallState == Call.STATE_ACTIVE) {
                timerHandler.postDelayed(this, 1000L);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        configureLockscreenWindow();
        WindowCompat.enableEdgeToEdge(getWindow());
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(false);
        controller.setAppearanceLightNavigationBars(false);

        binding = ActivityInCallBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        setupBackdropAndInsets();
        applySavedButtonStyle();
        buildDtmfKeypad();
        setupListeners();

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (isKeypadOpen) {
                    toggleDtmfKeypad(false);
                }
            }
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        applySavedButtonStyle();
        applySavedCallWallpaper(CallManager.getInstance().isIncomingCall());
        CallManager.getInstance().setListener(this);
    }

    @Override
    protected void onStop() {
        stopIncomingLedBorder();
        CallManager.getInstance().setListener(null);
        timerHandler.removeCallbacks(timerRunnable);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        stopIncomingLedBorder();
        super.onDestroy();
    }

    @SuppressWarnings("deprecation")
    private void configureLockscreenWindow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        }
        getWindow().addFlags(
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                        | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                        | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
    }

    private void setupBackdropAndInsets() {
        LiquidGlassHelper.applyDetailGradient(
                binding.inCallRoot,
                0xFF282B3A,
                0xFF1E2230,
                0xFF141722,
                0x3058628E);
        applySavedCallWallpaper(CallManager.getInstance().isIncomingCall());

        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            float density = getResources().getDisplayMetrics().density;
            binding.inCallHeader.setPadding(
                    sys.left + Math.round(24f * density),
                    sys.top + Math.round(40f * density),
                    sys.right + Math.round(24f * density),
                    0);
            int bottomPad = sys.bottom + Math.round(32f * density);
            int horizPad = Math.round(28f * density);
            binding.layoutIncomingControls.setPadding(
                    sys.left + horizPad, 0, sys.right + horizPad, bottomPad);
            binding.layoutOngoingControls.setPadding(
                    sys.left + horizPad, 0, sys.right + horizPad, bottomPad);
            binding.layoutInCallKeypad.setPadding(
                    sys.left + horizPad, 0, sys.right + horizPad, bottomPad);
            return insets;
        });
    }

    private void applySavedCallWallpaper(boolean isIncoming) {
        // Retrieve saved incoming_call_wallpaper or outgoing_call_wallpaper from SharedPreferences.
        WallpaperCatalog.WallpaperOption wallpaper =
                WallpaperCatalog.getSavedWallpaper(this, isIncoming);
        String key = (isIncoming ? "in:" : "out:") + wallpaper.id;
        if (key.equals(appliedWallpaperKey)) {
            return;
        }
        appliedWallpaperKey = key;
        WallpaperCatalog.applyCallScreenBackdrop(
                binding.inCallRoot,
                binding.ivCallWallpaperBg,
                binding.viewCallWallpaperScrim,
                wallpaper);
    }

    private void applySavedButtonStyle() {
        ButtonStyleHelper.ButtonStyle style = ButtonStyleHelper.getSavedStyle(this);
        if (style == ButtonStyleHelper.ButtonStyle.SLIDE_TO_ANSWER) {
            binding.incomingTwoButtonRow.setVisibility(View.GONE);
            binding.slideToAnswerView.setVisibility(View.VISIBLE);
            binding.slideToAnswerView.reset();
        } else {
            binding.incomingTwoButtonRow.setVisibility(View.VISIBLE);
            binding.slideToAnswerView.setVisibility(View.GONE);
            ButtonStyleHelper.applyPreviewButtonPair(
                    binding.btnIncomingAccept,
                    binding.ivIncomingAccept,
                    binding.btnIncomingDecline,
                    binding.ivIncomingDecline,
                    style,
                    34,
                    8f);
        }

        ButtonStyleHelper.applyEndCallButtonStyle(
                binding.btnCallEnd,
                binding.ivCallEnd,
                style,
                30,
                6f);
        ButtonStyleHelper.applyEndCallButtonStyle(
                binding.btnKeypadEnd,
                binding.ivKeypadEnd,
                style,
                30,
                6f);
    }

    private void setupListeners() {
        IosAnimHelper.applySpringTouch(binding.btnIncomingDecline);
        IosAnimHelper.applySpringTouch(binding.btnIncomingAccept);
        IosAnimHelper.applySpringTouch(binding.btnIncomingMessage);
        IosAnimHelper.applySpringTouch(binding.btnIncomingVoicemail);
        IosAnimHelper.applySpringTouch(binding.btnCallSpeaker);
        IosAnimHelper.applySpringTouch(binding.btnCallMute);
        IosAnimHelper.applySpringTouch(binding.btnCallHold);
        IosAnimHelper.applySpringTouch(binding.btnCallEnd);
        IosAnimHelper.applySpringTouch(binding.btnCallKeypad);
        IosAnimHelper.applySpringTouch(binding.btnKeypadEnd);

        binding.btnIncomingDecline.setOnClickListener(v -> {
            stopIncomingLedBorder();
            CallManager.getInstance().rejectCall();
        });
        binding.btnIncomingAccept.setOnClickListener(v -> {
            stopIncomingLedBorder();
            CallManager.getInstance().answerCall();
        });
        binding.slideToAnswerView.setOnSlideCompleteListener(() -> {
            stopIncomingLedBorder();
            CallManager.getInstance().answerCall();
        });
        binding.btnIncomingMessage.setOnClickListener(v -> showQuickReplyDialog());
        binding.btnIncomingVoicemail.setOnClickListener(v -> {
            stopIncomingLedBorder();
            CallManager.getInstance().rejectCall();
        });

        binding.btnCallSpeaker.setOnClickListener(v -> CallManager.getInstance().toggleSpeaker());
        binding.btnCallMute.setOnClickListener(v -> CallManager.getInstance().toggleMute());
        binding.btnCallHold.setOnClickListener(v -> CallManager.getInstance().toggleHold());
        binding.btnCallEnd.setOnClickListener(v -> CallManager.getInstance().disconnectCall());
        binding.btnCallKeypad.setOnClickListener(v -> toggleDtmfKeypad(true));
        binding.btnKeypadEnd.setOnClickListener(v -> CallManager.getInstance().disconnectCall());
        binding.btnHideKeypad.setOnClickListener(v -> toggleDtmfKeypad(false));
    }

    private void showQuickReplyDialog() {
        String[] replies = {
                getString(R.string.in_call_quick_reply_1),
                getString(R.string.in_call_quick_reply_2),
                getString(R.string.in_call_quick_reply_3)
        };
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.in_call_quick_reply_title)
                .setItems(replies, (d, which) -> {
                    stopIncomingLedBorder();
                    CallManager.getInstance().rejectWithMessage(replies[which]);
                })
                .setNegativeButton(R.string.cancel, null)
                .create();
        LiquidGlassHelper.showGlassDialog(dialog);
    }

    private void buildDtmfKeypad() {
        char[] digits = {'1', '2', '3', '4', '5', '6', '7', '8', '9', '*', '0', '#'};
        float density = getResources().getDisplayMetrics().density;
        int sizePx = Math.round(70f * density);
        int gapPx = Math.round(14f * density);

        binding.dtmfGrid.removeAllViews();
        for (int i = 0; i < digits.length; i++) {
            char digit = digits[i];
            TextView key = new TextView(this);
            key.setText(String.valueOf(digit));
            key.setTextColor(Color.WHITE);
            key.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f);
            key.setGravity(Gravity.CENTER);
            key.setBackgroundResource(R.drawable.bg_detail_circle);
            key.setClickable(true);
            key.setFocusable(true);
            IosAnimHelper.applySpringTouch(key);
            key.setOnTouchListener((v, event) -> {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    CallManager.getInstance().playDtmf(digit);
                    dtmfBuffer.append(digit);
                    binding.tvDtmfDigits.setText(dtmfBuffer.toString());
                } else if (event.getActionMasked() == MotionEvent.ACTION_UP
                        || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    CallManager.getInstance().stopDtmf();
                }
                return false;
            });

            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = sizePx;
            lp.height = sizePx;
            int col = i % 3;
            int row = i / 3;
            lp.setMargins(
                    col == 0 ? 0 : gapPx / 2,
                    row == 0 ? 0 : gapPx / 2,
                    col == 2 ? 0 : gapPx / 2,
                    row == 3 ? 0 : gapPx / 2);
            binding.dtmfGrid.addView(key, lp);
        }
    }

    private void toggleDtmfKeypad(boolean show) {
        isKeypadOpen = show;
        binding.layoutInCallKeypad.setVisibility(show ? View.VISIBLE : View.GONE);
        binding.layoutOngoingControls.setVisibility(show ? View.GONE : View.VISIBLE);
    }

    @Override
    public void onCallChanged(@Nullable Call call, int state) {
        currentCallState = state;
        timerHandler.removeCallbacks(timerRunnable);

        if (call == null || state == Call.STATE_DISCONNECTED) {
            stopIncomingLedBorder();
            binding.tvCallStatusOrLabel.setText(R.string.in_call_ended);
            binding.getRoot().postDelayed(() -> {
                if (!isFinishing()) {
                    finish();
                }
            }, 450L);
            return;
        }

        // Apply the independent incoming or outgoing wallpaper for the active call direction.
        boolean isIncoming = state == Call.STATE_RINGING || CallManager.getInstance().isIncomingCall();
        applySavedCallWallpaper(isIncoming);

        if (state == Call.STATE_RINGING) {
            isKeypadOpen = false;
            binding.layoutIncomingControls.setVisibility(View.VISIBLE);
            binding.layoutOngoingControls.setVisibility(View.GONE);
            binding.layoutInCallKeypad.setVisibility(View.GONE);
            binding.tvCallStatusOrLabel.setText(CallManager.getInstance().getCallerLabel());
            syncIncomingLedBorder();
        } else {
            stopIncomingLedBorder();
            binding.layoutIncomingControls.setVisibility(View.GONE);
            binding.layoutOngoingControls.setVisibility(isKeypadOpen ? View.GONE : View.VISIBLE);
            binding.layoutInCallKeypad.setVisibility(isKeypadOpen ? View.VISIBLE : View.GONE);
            updateHoldButtonUi(state == Call.STATE_HOLDING);

            if (state == Call.STATE_ACTIVE) {
                updateCallTimerText();
                timerHandler.postDelayed(timerRunnable, 1000L);
            } else if (state == Call.STATE_HOLDING) {
                binding.tvCallStatusOrLabel.setText(R.string.in_call_on_hold);
            } else if (state == Call.STATE_CONNECTING) {
                binding.tvCallStatusOrLabel.setText(R.string.in_call_connecting);
            } else {
                binding.tvCallStatusOrLabel.setText(R.string.in_call_calling);
            }
        }
    }

    @Override
    public void onCallerInfoResolved(
            @NonNull String displayName,
            @NonNull String label,
            @Nullable String photoUri) {
        binding.tvCallCallerName.setText(TextUtils.isEmpty(displayName) ? "Unknown" : displayName);
        if (currentCallState == Call.STATE_RINGING) {
            binding.tvCallStatusOrLabel.setText(label);
        }
        if (!TextUtils.isEmpty(photoUri)) {
            binding.ivCallCallerPhoto.setVisibility(View.VISIBLE);
            Glide.with(this)
                    .load(Uri.parse(photoUri))
                    .circleCrop()
                    .into(binding.ivCallCallerPhoto);
        } else {
            binding.ivCallCallerPhoto.setVisibility(View.GONE);
        }
    }

    @Override
    public void onAudioStateChanged(boolean isMuted, boolean isSpeakerOn) {
        updateControlToggleUi(binding.btnCallMute, binding.ivCallMute, isMuted);
        updateControlToggleUi(binding.btnCallSpeaker, binding.ivCallSpeaker, isSpeakerOn);
    }

    private void updateHoldButtonUi(boolean onHold) {
        updateControlToggleUi(binding.btnCallHold, binding.ivCallHold, onHold);
    }

    private void updateControlToggleUi(
            @NonNull View container,
            @NonNull ImageView icon,
            boolean active) {
        container.setBackgroundResource(
                active ? R.drawable.bg_in_call_circle_active : R.drawable.bg_detail_circle);
        int tint = active
                ? ContextCompat.getColor(this, R.color.black)
                : ContextCompat.getColor(this, R.color.white);
        ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(tint));
    }

    private void updateCallTimerText() {
        Call call = CallManager.getInstance().getCurrentCall();
        if (call == null || call.getDetails() == null) {
            return;
        }
        long connectTime = call.getDetails().getConnectTimeMillis();
        if (connectTime <= 0L) {
            binding.tvCallStatusOrLabel.setText("00:00");
            return;
        }
        long elapsedSec = Math.max(0L, (System.currentTimeMillis() - connectTime) / 1000L);
        long mins = elapsedSec / 60L;
        long secs = elapsedSec % 60L;
        binding.tvCallStatusOrLabel.setText(String.format(Locale.US, "%02d:%02d", mins, secs));
    }

    /**
     * Checks saved LED Light configuration from SharedPreferences and starts the visual
     * edge-light border animation if enabled while an incoming call is ringing.
     */
    private void syncIncomingLedBorder() {
        if (binding == null) {
            return;
        }
        LedLightConfig config = ButtonStyleHelper.getLedLightConfig(this);
        if (!config.enabled) {
            stopIncomingLedBorder();
            return;
        }
        binding.ledBorderView.setPreviewScale(1.0f);
        binding.ledBorderView.setConfig(config);
    }

    /**
     * Stops and hides the incoming call LED border animation immediately when the call
     * is answered, rejected, ended, dismissed, disabled, or when the Activity stops.
     */
    private void stopIncomingLedBorder() {
        if (binding != null) {
            binding.ledBorderView.stopAnimation();
        }
    }
}
