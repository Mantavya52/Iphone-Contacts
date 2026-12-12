package com.example.iphonecontacts.ui.call;

import android.Manifest;
import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.telecom.Call;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.DrawableRes;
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

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.call.CallManager;
import com.example.iphonecontacts.call.CallRecorderManager;
import com.example.iphonecontacts.call.CallRecordingAnnouncementHelper;
import com.example.iphonecontacts.data.model.CallRecording;
import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.data.repository.ContactsRepository;
import com.example.iphonecontacts.databinding.ActivityInCallBinding;
import com.example.iphonecontacts.util.ButtonStyleHelper;
import com.example.iphonecontacts.util.CallThemeCatalog;
import com.example.iphonecontacts.util.CallerButtonsConfig;
import com.example.iphonecontacts.util.CallerDisplayConfig;
import com.example.iphonecontacts.util.CallerDisplayRenderer;
import com.example.iphonecontacts.util.ContactActionHelper;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.LedLightConfig;
import com.example.iphonecontacts.util.LiquidGlassHelper;
import com.example.iphonecontacts.util.PermissionHelper;
import com.example.iphonecontacts.util.PhoneFormatUtils;
import com.example.iphonecontacts.util.WallpaperCatalog;

import java.util.List;
import java.util.Locale;

/**
 * Full-screen iOS-inspired Call Screen driven by {@link com.example.iphonecontacts.call.PhoneInCallService}.
 * Renders incoming call controls using the user's persisted {@link ButtonStyleHelper.ButtonStyle}
 * (including Slide to Answer and all 7 reference button styles) and ongoing call controls.
 */
public class InCallActivity extends AppCompatActivity
        implements CallManager.CallListener, CallRecorderManager.RecordingListener {

    private ActivityInCallBinding binding;
    private final Handler timerHandler = new Handler(Looper.getMainLooper());
    private final StringBuilder dtmfBuffer = new StringBuilder();
    private boolean isKeypadOpen = false;
    private int currentCallState = Call.STATE_NEW;
    @Nullable
    private String appliedWallpaperKey = null;
    private CallerDisplayConfig currentDisplayConfig;
    private String currentCallerName = "";
    private String currentCallerLabel = "mobile";
    @Nullable
    private String currentCallerPhotoUri = null;
    private String currentPhoneNumber = "";
    private String currentSimLabel = "";
    private String currentStatusText = "";
    private CallThemeCatalog.CallThemeOption activeCallTheme =
            CallThemeCatalog.CallThemeOption.DEFAULT;
    private boolean currentMuted = false;
    private boolean currentSpeakerOn = false;
    private boolean currentOnHold = false;
    private boolean currentRecording = false;
    private long recordingStartedElapsedMs = 0L;
    private boolean lastUiWasIncoming = false;
    @Nullable
    private AlertDialog manageCallsDialog;
    @Nullable
    private LinearLayout manageCallsContainer;
    @Nullable
    private Dialog moreOptionsDialog;
    @Nullable
    private TextView moreRecordTitleView;

    private final ActivityResultLauncher<String> recordAudioPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (Boolean.TRUE.equals(granted)) {
                    CallRecorderManager.getInstance().startRecording(
                            this,
                            CallManager.getInstance().getCurrentCall(),
                            currentPhoneNumber);
                } else {
                    Toast.makeText(
                            this,
                            R.string.in_call_record_permission_required,
                            Toast.LENGTH_SHORT).show();
                }
            });

    private final Runnable recordingTimerRunnable = new Runnable() {
        @Override
        public void run() {
            updateRecordingIndicatorText();
            if (currentRecording) {
                timerHandler.postDelayed(this, 500L);
            }
        }
    };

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
        applySavedCallTheme();
        applySavedCallerDisplayConfig();
        applySavedButtonStyle();
        buildDtmfKeypad();
        setupListeners();
        CallRecordingAnnouncementHelper.getInstance(this).warmUp();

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
        applySavedCallTheme();
        applySavedCallerDisplayConfig();
        applySavedButtonStyle();
        if (!activeCallTheme.isCustomTheme()) {
            applySavedCallWallpaper(CallManager.getInstance().isIncomingCall());
        }
        CallManager.getInstance().setListener(this);
        CallRecorderManager.getInstance().addListener(this);
    }

    @Override
    protected void onStop() {
        stopIncomingLedBorder();
        if (binding != null) {
            binding.callerButtonsStage.stopAnimation();
        }
        CallManager.getInstance().setListener(null);
        CallRecorderManager.getInstance().removeListener(this);
        timerHandler.removeCallbacks(timerRunnable);
        timerHandler.removeCallbacks(recordingTimerRunnable);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        stopIncomingLedBorder();
        if (binding != null) {
            binding.callerButtonsStage.stopAnimation();
        }
        if (manageCallsDialog != null && manageCallsDialog.isShowing()) {
            manageCallsDialog.dismiss();
        }
        if (moreOptionsDialog != null && moreOptionsDialog.isShowing()) {
            moreOptionsDialog.dismiss();
        }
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
            binding.callThemeStage.setInsets(sys.top, sys.bottom);
            ViewGroup.MarginLayoutParams recLp =
                    (ViewGroup.MarginLayoutParams) binding.llRecordingIndicator.getLayoutParams();
            if (recLp != null) {
                recLp.topMargin = sys.top + Math.round(8f * density);
                binding.llRecordingIndicator.setLayoutParams(recLp);
            }
            return insets;
        });
    }

    private void applySavedCallTheme() {
        activeCallTheme = CallThemeCatalog.getSavedCallTheme(this);
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(
                activeCallTheme.isCustomTheme() && activeCallTheme.usesLightStatusBar);

        if (activeCallTheme.isCustomTheme()) {
            binding.callThemeStage.setVisibility(View.VISIBLE);
            binding.callThemeStage.setThumbnailMode(false);
            binding.inCallHeader.setVisibility(View.GONE);
            binding.layoutIncomingControls.setVisibility(View.GONE);
            binding.layoutOngoingControls.setVisibility(View.GONE);
            binding.ivCallWallpaperBg.setVisibility(View.GONE);
            binding.viewCallWallpaperScrim.setVisibility(View.GONE);
        } else {
            binding.callThemeStage.setVisibility(View.GONE);
            binding.inCallHeader.setVisibility(View.VISIBLE);
        }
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

        CallerButtonsConfig buttonsConfig = ButtonStyleHelper.getCallerButtonsConfig(this);
        binding.callerButtonsStage.setInteractive(true);
        binding.callerButtonsStage.setPreviewScale(1.0f);
        binding.callerButtonsStage.setConfig(buttonsConfig, style);
        syncOngoingButtonStates();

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
        IosAnimHelper.applySpringTouch(binding.btnKeypadEnd);
        IosAnimHelper.applySpringTouch(binding.llRecordingIndicator);
        binding.llRecordingIndicator.setOnClickListener(v -> showMoreOptionsDialog());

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

        binding.callerButtonsStage.setActionListener(action -> {
            switch (action) {
                case SPEAKER:
                    CallManager.getInstance().toggleSpeaker();
                    break;
                case MUTE:
                    CallManager.getInstance().toggleMute();
                    break;
                case HOLD:
                    showMoreOptionsDialog();
                    break;
                case KEYPAD:
                    toggleDtmfKeypad(true);
                    break;
                case END:
                    CallManager.getInstance().disconnectCall();
                    break;
                case ADD:
                    showAddCallDialog();
                    break;
                case MERGE:
                    handleMergeClicked();
                    break;
                case MANAGE:
                    showManageCallsDialog();
                    break;
                case FACETIME:
                default:
                    break;
            }
        });
        binding.btnKeypadEnd.setOnClickListener(v -> CallManager.getInstance().disconnectCall());
        binding.btnHideKeypad.setOnClickListener(v -> toggleDtmfKeypad(false));

        binding.callThemeStage.setActionListener(new CallThemeStageView.ThemeActionListener() {
            @Override
            public void onAcceptClicked() {
                stopIncomingLedBorder();
                CallManager.getInstance().answerCall();
            }

            @Override
            public void onDeclineClicked() {
                stopIncomingLedBorder();
                CallManager.getInstance().rejectCall();
            }

            @Override
            public void onMessageClicked() {
                showQuickReplyDialog();
            }

            @Override
            public void onVoicemailClicked() {
                stopIncomingLedBorder();
                CallManager.getInstance().rejectCall();
            }

            @Override
            public void onMuteClicked() {
                CallManager.getInstance().toggleMute();
            }

            @Override
            public void onKeypadClicked() {
                toggleDtmfKeypad(true);
            }

            @Override
            public void onSpeakerClicked() {
                CallManager.getInstance().toggleSpeaker();
            }

            @Override
            public void onHoldClicked() {
                showMoreOptionsDialog();
            }

            @Override
            public void onEndClicked() {
                CallManager.getInstance().disconnectCall();
            }
        });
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
        int sizePx = getResources().getDimensionPixelSize(R.dimen.in_call_dtmf_key_size);
        int gapPx = getResources().getDimensionPixelSize(R.dimen.in_call_dtmf_key_gap);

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
        if (activeCallTheme.isCustomTheme()) {
            binding.callThemeStage.setControlsVisible(!show);
            binding.layoutInCallKeypad.setBackgroundColor(show ? 0xEA12141C : Color.TRANSPARENT);
            binding.layoutInCallKeypad.setVisibility(show ? View.VISIBLE : View.GONE);
            binding.layoutOngoingControls.setVisibility(View.GONE);
            if (show) {
                binding.layoutInCallKeypad.bringToFront();
                binding.ledBorderView.bringToFront();
            }
        } else {
            binding.callThemeStage.setControlsVisible(true);
            binding.layoutInCallKeypad.setBackgroundColor(Color.TRANSPARENT);
            binding.layoutInCallKeypad.setVisibility(show ? View.VISIBLE : View.GONE);
            binding.layoutOngoingControls.setVisibility(show ? View.GONE : View.VISIBLE);
        }
    }

    @Override
    public void onCallChanged(@Nullable Call call, int state) {
        currentCallState = state;
        currentOnHold = (state == Call.STATE_HOLDING);
        timerHandler.removeCallbacks(timerRunnable);

        if (call == null || state == Call.STATE_DISCONNECTED) {
            if (moreOptionsDialog != null && moreOptionsDialog.isShowing()) {
                moreOptionsDialog.dismiss();
            }
            stopIncomingLedBorder();
            currentStatusText = getString(R.string.in_call_ended);
            renderCallerDisplayHeader();
            binding.getRoot().postDelayed(() -> {
                if (!isFinishing()) {
                    finish();
                }
            }, 450L);
            return;
        }

        boolean customTheme = activeCallTheme.isCustomTheme();
        if (!customTheme) {
            // Apply the independent incoming or outgoing wallpaper for the active call direction.
            boolean isIncoming = state == Call.STATE_RINGING || CallManager.getInstance().isIncomingCall();
            applySavedCallWallpaper(isIncoming);
        }

        if (state == Call.STATE_RINGING) {
            lastUiWasIncoming = true;
            isKeypadOpen = false;
            binding.layoutInCallKeypad.setVisibility(View.GONE);
            binding.layoutOngoingControls.setVisibility(View.GONE);
            binding.layoutIncomingControls.setVisibility(customTheme ? View.GONE : View.VISIBLE);
            if (customTheme) {
                binding.callThemeStage.setControlsVisible(true);
                binding.callThemeStage.resetSlideToAnswer();
            }
            currentStatusText = resolveIncomingStatusText();
            renderCallerDisplayHeader();
            syncIncomingLedBorder();
        } else {
            lastUiWasIncoming = false;
            stopIncomingLedBorder();
            binding.layoutIncomingControls.setVisibility(View.GONE);
            if (customTheme) {
                binding.layoutOngoingControls.setVisibility(View.GONE);
                binding.layoutInCallKeypad.setVisibility(isKeypadOpen ? View.VISIBLE : View.GONE);
            } else {
                binding.layoutOngoingControls.setVisibility(isKeypadOpen ? View.GONE : View.VISIBLE);
                binding.layoutInCallKeypad.setVisibility(isKeypadOpen ? View.VISIBLE : View.GONE);
                syncOngoingButtonStates();
            }

            if (state == Call.STATE_ACTIVE) {
                updateCallTimerText();
                timerHandler.postDelayed(timerRunnable, 1000L);
            } else if (state == Call.STATE_HOLDING) {
                currentStatusText = getString(R.string.in_call_on_hold);
                renderCallerDisplayHeader();
            } else if (state == Call.STATE_CONNECTING) {
                currentStatusText = getString(R.string.in_call_connecting);
                renderCallerDisplayHeader();
            } else {
                currentStatusText = getString(R.string.in_call_calling);
                renderCallerDisplayHeader();
            }
        }
    }

    @Override
    public void onCallerInfoResolved(
            @NonNull String displayName,
            @NonNull String label,
            @Nullable String photoUri,
            @NonNull String phoneNumber,
            @NonNull String simLabel) {
        if (currentCallState == Call.STATE_DISCONNECTED
                && TextUtils.isEmpty(photoUri)
                && !TextUtils.isEmpty(currentCallerPhotoUri)) {
            return;
        }
        currentCallerName = TextUtils.isEmpty(displayName) ? "Unknown" : displayName;
        currentCallerLabel = label;
        currentCallerPhotoUri = photoUri;
        currentPhoneNumber = phoneNumber;
        currentSimLabel = simLabel;
        if (currentCallState == Call.STATE_RINGING) {
            currentStatusText = resolveIncomingStatusText();
        }
        renderCallerDisplayHeader();
    }

    @Override
    public void onAudioStateChanged(boolean isMuted, boolean isSpeakerOn) {
        currentMuted = isMuted;
        currentSpeakerOn = isSpeakerOn;
        syncOngoingButtonStates();
        if (activeCallTheme.isCustomTheme()) {
            renderCallerDisplayHeader();
        }
    }

    @Override
    public void onMultiCallChanged() {
        syncOngoingButtonStates();
        if (manageCallsDialog != null && manageCallsDialog.isShowing() && manageCallsContainer != null) {
            populateManageCallsRows(manageCallsContainer);
        }
    }

    private void syncOngoingButtonStates() {
        if (binding == null) {
            return;
        }
        CallManager cm = CallManager.getInstance();
        binding.callerButtonsStage.setCallControlStates(
                currentMuted,
                currentSpeakerOn,
                currentOnHold,
                currentRecording,
                cm.canMergeCalls(),
                cm.canHoldCurrentCall());
        if (activeCallTheme.isCustomTheme()) {
            binding.callThemeStage.setRecording(currentRecording);
        }
    }

    @Override
    public void onRecordingStateChanged(boolean recording, long startedElapsedRealtimeMs) {
        currentRecording = recording;
        recordingStartedElapsedMs = startedElapsedRealtimeMs;
        timerHandler.removeCallbacks(recordingTimerRunnable);
        if (binding != null) {
            binding.llRecordingIndicator.setVisibility(recording ? View.VISIBLE : View.GONE);
        }
        updateRecordingIndicatorText();
        if (recording) {
            timerHandler.postDelayed(recordingTimerRunnable, 500L);
        }
        syncOngoingButtonStates();
    }

    @Override
    public void onRecordingSaved(@NonNull CallRecording recording) {
        Toast.makeText(this, R.string.in_call_recording_saved, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onRecordingError(@NonNull String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private void updateRecordingIndicatorText() {
        long elapsedMs = currentRecording && recordingStartedElapsedMs > 0L
                ? Math.max(0L, SystemClock.elapsedRealtime() - recordingStartedElapsedMs)
                : 0L;
        String formatted = CallRecording.formatAudioDuration(elapsedMs);
        if (binding != null) {
            binding.tvRecordingIndicator.setText(
                    getString(R.string.in_call_recording_badge, formatted));
        }
        if (moreRecordTitleView != null) {
            moreRecordTitleView.setText(currentRecording
                    ? getString(R.string.in_call_stop_recording) + " (" + formatted + ")"
                    : getString(R.string.in_call_record));
        }
    }

    private void showMoreOptionsDialog() {
        if (moreOptionsDialog != null && moreOptionsDialog.isShowing()) {
            return;
        }
        float density = getResources().getDisplayMetrics().density;
        LinearLayout sheetRoot = new LinearLayout(this);
        sheetRoot.setOrientation(LinearLayout.VERTICAL);
        sheetRoot.setBackgroundResource(R.drawable.bg_more_results_sheet);
        sheetRoot.setPadding(
                Math.round(20f * density),
                Math.round(12f * density),
                Math.round(20f * density),
                Math.round(24f * density));

        // Top drag handle pill
        View handle = new View(this);
        GradientDrawable handleBg = new GradientDrawable();
        handleBg.setShape(GradientDrawable.RECTANGLE);
        handleBg.setCornerRadius(100f * density);
        handleBg.setColor(ContextCompat.getColor(this, R.color.ios_divider));
        handle.setBackground(handleBg);
        LinearLayout.LayoutParams handleLp = new LinearLayout.LayoutParams(
                Math.round(40f * density), Math.round(4f * density));
        handleLp.gravity = Gravity.CENTER_HORIZONTAL;
        handleLp.bottomMargin = Math.round(14f * density);
        sheetRoot.addView(handle, handleLp);

        TextView tvHeader = new TextView(this);
        tvHeader.setText(R.string.in_call_more_title);
        tvHeader.setTextColor(ContextCompat.getColor(this, R.color.ios_text_primary));
        tvHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
        tvHeader.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams headerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        headerLp.bottomMargin = Math.round(12f * density);
        sheetRoot.addView(tvHeader, headerLp);

        boolean canHold = CallManager.getInstance().canHoldCurrentCall();
        String holdLabel = getString(currentOnHold ? R.string.in_call_resume : R.string.in_call_hold);
        LinearLayout holdRow = createMoreOptionRow(
                R.drawable.ic_hold_pause,
                holdLabel,
                getString(R.string.in_call_hold_hint),
                currentOnHold,
                false,
                canHold,
                null);
        holdRow.setOnClickListener(v -> {
            if (!canHold) {
                return;
            }
            if (moreOptionsDialog != null) {
                moreOptionsDialog.dismiss();
            }
            CallManager.getInstance().toggleHold();
        });
        sheetRoot.addView(holdRow);

        View divider = new View(this);
        divider.setBackgroundColor(ContextCompat.getColor(this, R.color.ios_divider));
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                Math.max(1, Math.round(0.6f * density)));
        divLp.setMarginStart(Math.round(52f * density));
        sheetRoot.addView(divider, divLp);

        TextView[] recordTitleHolder = new TextView[1];
        long elapsedMs = currentRecording && recordingStartedElapsedMs > 0L
                ? Math.max(0L, SystemClock.elapsedRealtime() - recordingStartedElapsedMs)
                : 0L;
        String recordLabel = currentRecording
                ? getString(R.string.in_call_stop_recording)
                        + " (" + CallRecording.formatAudioDuration(elapsedMs) + ")"
                : getString(R.string.in_call_record);
        LinearLayout recordRow = createMoreOptionRow(
                R.drawable.ic_record,
                recordLabel,
                getString(R.string.in_call_record_hint),
                currentRecording,
                true,
                true,
                recordTitleHolder);
        moreRecordTitleView = recordTitleHolder[0];
        recordRow.setOnClickListener(v -> {
            if (moreOptionsDialog != null) {
                moreOptionsDialog.dismiss();
            }
            if (!currentRecording && !PermissionHelper.hasRecordAudio(this)) {
                recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO);
                return;
            }
            CallRecorderManager.getInstance().toggleRecording(
                    this,
                    CallManager.getInstance().getCurrentCall(),
                    currentPhoneNumber);
        });
        sheetRoot.addView(recordRow);

        TextView btnClose = new TextView(this);
        btnClose.setText(R.string.cancel);
        btnClose.setTextColor(ContextCompat.getColor(this, R.color.ios_blue));
        btnClose.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        btnClose.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        btnClose.setGravity(Gravity.CENTER);
        btnClose.setPadding(0, Math.round(14f * density), 0, Math.round(6f * density));
        btnClose.setClickable(true);
        btnClose.setFocusable(true);
        btnClose.setOnClickListener(v -> {
            if (moreOptionsDialog != null) {
                moreOptionsDialog.dismiss();
            }
        });
        sheetRoot.addView(btnClose, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Dialog sheet = new Dialog(this);
        sheet.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        sheet.setContentView(sheetRoot);
        sheet.setCanceledOnTouchOutside(true);
        if (sheet.getWindow() != null) {
            sheet.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            WindowManager.LayoutParams lp = sheet.getWindow().getAttributes();
            lp.gravity = Gravity.BOTTOM;
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            lp.dimAmount = 0.42f;
            sheet.getWindow().setAttributes(lp);
            sheet.getWindow().addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            sheet.getWindow().setWindowAnimations(android.R.style.Animation_InputMethod);
        }
        sheet.setOnDismissListener(d -> {
            moreOptionsDialog = null;
            moreRecordTitleView = null;
        });
        moreOptionsDialog = sheet;
        sheet.show();
    }

    @NonNull
    private LinearLayout createMoreOptionRow(
            @DrawableRes int iconRes,
            @NonNull String title,
            @NonNull String subtitle,
            boolean active,
            boolean accentRed,
            boolean enabled,
            @Nullable TextView[] outTitleView) {
        float density = getResources().getDisplayMetrics().density;
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(
                Math.round(6f * density),
                Math.round(12f * density),
                Math.round(6f * density),
                Math.round(12f * density));
        row.setClickable(enabled);
        row.setFocusable(enabled);
        row.setAlpha(enabled ? 1.0f : 0.45f);
        TypedValue outVal = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, outVal, true);
        row.setBackgroundResource(outVal.resourceId);

        FrameLayout badge = new FrameLayout(this);
        int badgeSize = Math.round(42f * density);
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(badgeSize, badgeSize);
        badgeLp.setMarginEnd(Math.round(14f * density));
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        int activeBg = accentRed
                ? ContextCompat.getColor(this, R.color.ios_red)
                : ContextCompat.getColor(this, R.color.ios_blue);
        bg.setColor(active ? activeBg : ContextCompat.getColor(this, R.color.ios_divider));
        badge.setBackground(bg);

        ImageView iv = new ImageView(this);
        int iconPx = Math.round(20f * density);
        iv.setLayoutParams(new FrameLayout.LayoutParams(iconPx, iconPx, Gravity.CENTER));
        iv.setImageResource(iconRes);
        int iconTint = active
                ? Color.WHITE
                : (accentRed
                        ? ContextCompat.getColor(this, R.color.ios_red)
                        : ContextCompat.getColor(this, R.color.ios_text_primary));
        ImageViewCompat.setImageTintList(iv, android.content.res.ColorStateList.valueOf(iconTint));
        badge.addView(iv);
        row.addView(badge, badgeLp);

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView tvTitle = new TextView(this);
        tvTitle.setText(title);
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        tvTitle.setTextColor(active && accentRed
                ? ContextCompat.getColor(this, R.color.ios_red)
                : ContextCompat.getColor(this, R.color.ios_text_primary));
        if (active) {
            tvTitle.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        }
        textCol.addView(tvTitle);

        TextView tvSub = new TextView(this);
        tvSub.setText(subtitle);
        tvSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tvSub.setTextColor(ContextCompat.getColor(this, R.color.ios_text_secondary));
        textCol.addView(tvSub);

        row.addView(textCol, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (outTitleView != null && outTitleView.length > 0) {
            outTitleView[0] = tvTitle;
        }
        return row;
    }

    private void handleMergeClicked() {
        if (!CallManager.getInstance().mergeCalls()) {
            Toast.makeText(this, R.string.in_call_merge_unavailable, Toast.LENGTH_SHORT).show();
        }
    }

    private void showAddCallDialog() {
        float density = getResources().getDisplayMetrics().density;
        int pad = Math.round(16f * density);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, Math.round(8f * density), pad, Math.round(4f * density));

        EditText input = new EditText(this);
        input.setHint(R.string.in_call_add_call_hint);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PERSON_NAME);
        input.setSingleLine(true);
        input.setTextColor(ContextCompat.getColor(this, R.color.ios_text_primary));
        input.setHintTextColor(ContextCompat.getColor(this, R.color.ios_text_secondary));
        input.setBackgroundResource(R.drawable.bg_glass_search_pill);
        input.setPadding(
                Math.round(14f * density),
                Math.round(10f * density),
                Math.round(14f * density),
                Math.round(10f * density));
        root.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView contactsLabel = new TextView(this);
        contactsLabel.setText(R.string.in_call_add_call_contacts);
        contactsLabel.setTextColor(ContextCompat.getColor(this, R.color.ios_text_secondary));
        contactsLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        contactsLabel.setPadding(0, Math.round(12f * density), 0, Math.round(6f * density));
        root.addView(contactsLabel);

        ScrollView scrollView = new ScrollView(this);
        scrollView.setVerticalScrollBarEnabled(false);
        LinearLayout listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        scrollView.addView(listContainer, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        int maxListH = Math.min(
                Math.round(220f * density),
                Math.round(getResources().getDisplayMetrics().heightPixels * 0.35f));
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                maxListH);
        root.addView(scrollView, scrollLp);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.in_call_add_call_title)
                .setView(root)
                .setPositiveButton(R.string.in_call_add_call_btn, (d, which) -> {
                    String typed = input.getText() != null ? input.getText().toString().trim() : "";
                    if (!TextUtils.isEmpty(typed)) {
                        PhoneFormatUtils.placeCall(this, typed, false);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .create();

        ContactsRepository repo = new ContactsRepository(this);
        repo.loadAllContacts(snapshot -> runOnUiThread(() -> {
            if (isFinishing() || isDestroyed() || !dialog.isShowing()) {
                return;
            }
            renderAddCallContacts(listContainer, snapshot.contacts, input.getText().toString(), dialog);
            input.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                }

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                    renderAddCallContacts(
                            listContainer,
                            snapshot.contacts,
                            s != null ? s.toString() : "",
                            dialog);
                }

                @Override
                public void afterTextChanged(Editable s) {
                }
            });
        }));

        LiquidGlassHelper.showGlassDialog(dialog);
    }

    private void renderAddCallContacts(
            @NonNull LinearLayout container,
            @NonNull List<Contact> contacts,
            @NonNull String query,
            @NonNull AlertDialog dialog) {
        container.removeAllViews();
        String trimmed = query.trim().toLowerCase(Locale.getDefault());
        float density = getResources().getDisplayMetrics().density;
        int added = 0;

        for (Contact contact : contacts) {
            String phone = contact.getPrimaryPhone();
            if (TextUtils.isEmpty(phone)) {
                continue;
            }
            String name = TextUtils.isEmpty(contact.displayName) ? phone : contact.displayName;
            if (!trimmed.isEmpty()
                    && !name.toLowerCase(Locale.getDefault()).contains(trimmed)
                    && !phone.toLowerCase(Locale.getDefault()).contains(trimmed)) {
                continue;
            }
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(
                    Math.round(6f * density),
                    Math.round(9f * density),
                    Math.round(6f * density),
                    Math.round(9f * density));
            row.setClickable(true);
            row.setFocusable(true);
            TypedValue outVal = new TypedValue();
            getTheme().resolveAttribute(android.R.attr.selectableItemBackground, outVal, true);
            row.setBackgroundResource(outVal.resourceId);

            TextView tvName = new TextView(this);
            tvName.setText(name);
            tvName.setTextColor(ContextCompat.getColor(this, R.color.ios_text_primary));
            tvName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            tvName.setMaxLines(1);
            tvName.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(tvName);

            TextView tvPhone = new TextView(this);
            tvPhone.setText(PhoneFormatUtils.formatPhoneDisplay(phone));
            tvPhone.setTextColor(ContextCompat.getColor(this, R.color.ios_text_secondary));
            tvPhone.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            row.addView(tvPhone);

            row.setOnClickListener(v -> {
                dialog.dismiss();
                ContactActionHelper.callContact(this, contact, phone, false, null);
            });

            container.addView(row);
            added++;
            if (added >= 25) {
                break;
            }
        }
    }

    private void showManageCallsDialog() {
        float density = getResources().getDisplayMetrics().density;
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(
                Math.round(16f * density),
                Math.round(8f * density),
                Math.round(16f * density),
                Math.round(8f * density));

        manageCallsContainer = container;
        populateManageCallsRows(container);

        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(R.string.in_call_manage_calls_title)
                .setView(container)
                .setPositiveButton(R.string.in_call_add, (d, w) -> showAddCallDialog())
                .setNegativeButton(R.string.led_full_preview_close, null);

        if (CallManager.getInstance().canMergeCalls()) {
            builder.setNeutralButton(R.string.in_call_merge, (d, w) -> handleMergeClicked());
        }

        manageCallsDialog = builder.create();
        manageCallsDialog.setOnDismissListener(d -> {
            manageCallsDialog = null;
            manageCallsContainer = null;
        });
        LiquidGlassHelper.showGlassDialog(manageCallsDialog);
    }

    private void populateManageCallsRows(@NonNull LinearLayout container) {
        container.removeAllViews();
        CallManager cm = CallManager.getInstance();
        Call primary = cm.getCurrentCall();
        List<Call> children = cm.getConferenceChildren(primary);
        List<Call> targets = !children.isEmpty() ? children : cm.getTopLevelCalls();
        boolean isConferenceList = !children.isEmpty();

        float density = getResources().getDisplayMetrics().density;
        if (targets.isEmpty() && primary != null) {
            targets = java.util.Collections.singletonList(primary);
        }

        for (Call call : targets) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, Math.round(8f * density), 0, Math.round(8f * density));

            LinearLayout infoCol = new LinearLayout(this);
            infoCol.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams infoLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            infoLp.setMarginEnd(Math.round(8f * density));

            TextView tvTitle = new TextView(this);
            tvTitle.setText(cm.resolveDisplayTitleForCall(this, call));
            tvTitle.setTextColor(ContextCompat.getColor(this, R.color.ios_text_primary));
            tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            tvTitle.setMaxLines(1);
            tvTitle.setEllipsize(TextUtils.TruncateAt.END);
            infoCol.addView(tvTitle);

            TextView tvState = new TextView(this);
            tvState.setText(formatCallStateLabel(call.getState()));
            tvState.setTextColor(ContextCompat.getColor(this, R.color.ios_text_secondary));
            tvState.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            infoCol.addView(tvState);

            row.addView(infoCol, infoLp);

            if (isConferenceList && cm.canSplitFromConference(call)) {
                TextView btnSplit = createDialogActionChip(
                        getString(R.string.in_call_manage_split),
                        ContextCompat.getColor(this, R.color.ios_blue));
                btnSplit.setOnClickListener(v -> {
                    cm.splitFromConference(call);
                    if (manageCallsDialog != null) {
                        manageCallsDialog.dismiss();
                    }
                });
                row.addView(btnSplit);
            } else if (!isConferenceList && targets.size() > 1 && call != primary) {
                TextView btnSwitch = createDialogActionChip(
                        getString(R.string.in_call_manage_swap),
                        ContextCompat.getColor(this, R.color.ios_blue));
                btnSwitch.setOnClickListener(v -> {
                    cm.switchToCall(call);
                    if (manageCallsDialog != null) {
                        manageCallsDialog.dismiss();
                    }
                });
                row.addView(btnSwitch);
            } else if (!isConferenceList && targets.size() == 1) {
                boolean held = call.getState() == Call.STATE_HOLDING;
                TextView btnHold = createDialogActionChip(
                        getString(held ? R.string.in_call_manage_resume : R.string.in_call_manage_hold),
                        ContextCompat.getColor(this, R.color.ios_blue));
                btnHold.setOnClickListener(v -> cm.toggleHold());
                row.addView(btnHold);
            }

            TextView btnEnd = createDialogActionChip(
                    getString(R.string.in_call_manage_end),
                    ContextCompat.getColor(this, R.color.ios_red));
            btnEnd.setOnClickListener(v -> cm.disconnectSpecificCall(call));
            row.addView(btnEnd);

            container.addView(row);
        }
    }

    @NonNull
    private TextView createDialogActionChip(@NonNull String label, int textColor) {
        float density = getResources().getDisplayMetrics().density;
        TextView btn = new TextView(this);
        btn.setText(label);
        btn.setTextColor(textColor);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        btn.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        btn.setPadding(
                Math.round(10f * density),
                Math.round(6f * density),
                Math.round(10f * density),
                Math.round(6f * density));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(Math.round(6f * density));
        btn.setLayoutParams(lp);
        return btn;
    }

    @NonNull
    private String formatCallStateLabel(int state) {
        switch (state) {
            case Call.STATE_HOLDING:
                return getString(R.string.in_call_state_holding);
            case Call.STATE_DIALING:
            case Call.STATE_CONNECTING:
                return getString(R.string.in_call_state_dialing);
            case Call.STATE_ACTIVE:
            default:
                return getString(R.string.in_call_state_active);
        }
    }

    private void updateCallTimerText() {
        Call call = CallManager.getInstance().getCurrentCall();
        if (call == null || call.getDetails() == null) {
            return;
        }
        long connectTime = call.getDetails().getConnectTimeMillis();
        if (connectTime <= 0L) {
            currentStatusText = "00:00";
            renderCallerDisplayHeader();
            return;
        }
        long elapsedSec = Math.max(0L, (System.currentTimeMillis() - connectTime) / 1000L);
        long mins = elapsedSec / 60L;
        long secs = elapsedSec % 60L;
        currentStatusText = String.format(Locale.US, "%02d:%02d", mins, secs);
        renderCallerDisplayHeader();
    }

    private void applySavedCallerDisplayConfig() {
        currentDisplayConfig = ButtonStyleHelper.getCallerDisplayConfig(this);
        renderCallerDisplayHeader();
    }

    @NonNull
    private String resolveIncomingStatusText() {
        if (activeCallTheme.isCustomTheme()) {
            return getString(R.string.button_style_incoming_call);
        }
        if (currentDisplayConfig != null
                && currentDisplayConfig.style == CallerDisplayConfig.DisplayStyle.APPLE) {
            String label = !TextUtils.isEmpty(currentCallerLabel)
                    ? currentCallerLabel
                    : CallManager.getInstance().getCallerLabel();
            return !TextUtils.isEmpty(label) ? label : getString(R.string.label_mobile);
        }
        return getString(R.string.caller_display_sample_status);
    }

    private void renderCallerDisplayHeader() {
        if (binding == null) {
            return;
        }
        String status = !TextUtils.isEmpty(currentStatusText)
                ? currentStatusText
                : resolveIncomingStatusText();

        if (activeCallTheme.isCustomTheme()) {
            boolean isIncoming = currentCallState == Call.STATE_RINGING
                    || (currentCallState == Call.STATE_DISCONNECTED && lastUiWasIncoming);
            binding.callThemeStage.bind(
                    activeCallTheme,
                    isIncoming,
                    currentCallerName,
                    status,
                    currentCallerPhotoUri,
                    currentPhoneNumber,
                    currentMuted,
                    currentSpeakerOn,
                    currentOnHold);
            return;
        }

        if (currentDisplayConfig == null) {
            currentDisplayConfig = ButtonStyleHelper.getCallerDisplayConfig(this);
        }
        CallerDisplayRenderer.bind(
                binding.inCallDisplayStage.getRoot(),
                currentDisplayConfig,
                currentCallerName,
                status,
                currentCallerPhotoUri,
                currentPhoneNumber,
                currentSimLabel,
                1.0f,
                false);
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
