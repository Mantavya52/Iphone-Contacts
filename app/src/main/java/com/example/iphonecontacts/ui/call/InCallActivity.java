package com.example.iphonecontacts.ui.call;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.telecom.Call;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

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

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.call.AfterCallLauncher;
import com.example.iphonecontacts.call.CallManager;
import com.example.iphonecontacts.call.OngoingCallNotificationState;
import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.data.repository.ContactsRepository;
import com.example.iphonecontacts.databinding.ActivityInCallBinding;
import com.example.iphonecontacts.ui.main.MainActivity;
import com.example.iphonecontacts.util.ButtonStyleHelper;
import com.example.iphonecontacts.util.CallThemeCatalog;
import com.example.iphonecontacts.util.CallerButtonsConfig;
import com.example.iphonecontacts.util.CallerDisplayConfig;
import com.example.iphonecontacts.util.CallerDisplayRenderer;
import com.example.iphonecontacts.util.ContactActionHelper;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.LedLightConfig;
import com.example.iphonecontacts.util.LiquidGlassHelper;
import com.example.iphonecontacts.util.PhoneFormatUtils;
import com.example.iphonecontacts.util.QuickRepliesStore;
import com.example.iphonecontacts.util.WallpaperCatalog;

import java.util.List;
import java.util.Locale;

/**
 * Full-screen iOS-inspired Call Screen driven by {@link com.example.iphonecontacts.call.PhoneInCallService}.
 * Renders incoming call controls using the user's persisted {@link ButtonStyleHelper.ButtonStyle}
 * (including Slide to Answer and all 7 reference button styles) and ongoing call controls.
 */
public class InCallActivity extends AppCompatActivity implements CallManager.CallListener {

    public static final String EXTRA_ANSWER_CALL = "extra_answer_call";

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
    private boolean lastUiWasIncoming = false;
    private boolean consumedVolumeKeyDuringRing = false;
    @Nullable
    private AlertDialog manageCallsDialog;
    @Nullable
    private LinearLayout manageCallsContainer;
    @Nullable
    private CallManager.AfterCallSummary pendingAfterCallSummary;

    private final Runnable timerRunnable = new Runnable() {
        @Override
        public void run() {
            updateCallTimerText();
            if (currentCallState == Call.STATE_ACTIVE) {
                timerHandler.postDelayed(this, 1000L);
            }
        }
    };

    private final Runnable finishCallScreenRunnable = () -> {
        if (CallManager.getInstance().hasAnyLiveCall()) {
            return;
        }
        dispatchPendingAfterCallIfNeeded(false);
        if (!isFinishing()) {
            finish();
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
        handleActionIntent(getIntent());

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (isKeypadOpen) {
                    toggleDtmfKeypad(false);
                    return;
                }
                if (canNavigateToMainScreen()) {
                    navigateToMainScreen();
                }
            }
        });
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleActionIntent(intent);
        CallManager.getInstance().setListener(this);
    }

    private void handleActionIntent(@Nullable Intent intent) {
        if (intent != null && intent.getBooleanExtra(EXTRA_ANSWER_CALL, false)) {
            intent.removeExtra(EXTRA_ANSWER_CALL);
            stopIncomingLedBorder();
            CallManager.getInstance().answerRingingCall();
        }
    }

    private boolean canNavigateToMainScreen() {
        CallManager callManager = CallManager.getInstance();
        if (callManager.hasRingingCall() || currentCallState == Call.STATE_RINGING) {
            return false;
        }
        return callManager.hasAnyLiveCall()
                || OngoingCallNotificationState.isOngoingCallState(currentCallState);
    }

    private void navigateToMainScreen() {
        Intent mainIntent = new Intent(this, MainActivity.class);
        mainIntent.addFlags(
                Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(mainIntent);
        finish();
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
    }

    @Override
    protected void onStop() {
        consumedVolumeKeyDuringRing = false;
        stopIncomingLedBorder();
        if (binding != null) {
            binding.callerButtonsStage.stopAnimation();
        }
        CallManager.getInstance().setListener(null);
        timerHandler.removeCallbacks(timerRunnable);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        stopIncomingLedBorder();
        if (binding != null) {
            binding.getRoot().removeCallbacks(finishCallScreenRunnable);
            binding.callerButtonsStage.stopAnimation();
        }
        if (manageCallsDialog != null && manageCallsDialog.isShowing()) {
            manageCallsDialog.dismiss();
        }
        dispatchPendingAfterCallIfNeeded(true);
        super.onDestroy();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int keyCode = event.getKeyCode();
        boolean isVolumeKey = keyCode == KeyEvent.KEYCODE_VOLUME_UP
                || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
                || keyCode == KeyEvent.KEYCODE_VOLUME_MUTE;
        if (isVolumeKey) {
            boolean ringing = currentCallState == Call.STATE_RINGING
                    || CallManager.getInstance().hasRingingCall();
            if (event.getAction() == KeyEvent.ACTION_DOWN && ringing) {
                if (event.getRepeatCount() == 0) {
                    CallManager.getInstance().silenceRinger();
                }
                consumedVolumeKeyDuringRing = true;
                return true;
            }
            if (event.getAction() == KeyEvent.ACTION_UP && (consumedVolumeKeyDuringRing || ringing)) {
                consumedVolumeKeyDuringRing = false;
                return true;
            }
        } else if (keyCode == KeyEvent.KEYCODE_POWER
                && event.getAction() == KeyEvent.ACTION_DOWN
                && event.getRepeatCount() == 0
                && (currentCallState == Call.STATE_RINGING
                || CallManager.getInstance().hasRingingCall())) {
            CallManager.getInstance().silenceRinger();
        }
        return super.dispatchKeyEvent(event);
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

        binding.callerButtonsStage.setActionListener(action -> {
            switch (action) {
                case SPEAKER:
                    CallManager.getInstance().toggleSpeaker();
                    break;
                case MUTE:
                    CallManager.getInstance().toggleMute();
                    break;
                case HOLD:
                    CallManager.getInstance().toggleHold();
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
                CallManager.getInstance().toggleHold();
            }

            @Override
            public void onEndClicked() {
                CallManager.getInstance().disconnectCall();
            }
        });
    }

    private void showQuickReplyDialog() {
        List<String> selectedReplies = QuickRepliesStore.getSelectedTexts(this);
        String customOption = getString(R.string.in_call_quick_reply_custom);
        String[] options = new String[selectedReplies.size() + 1];
        for (int i = 0; i < selectedReplies.size(); i++) {
            options[i] = selectedReplies.get(i);
        }
        options[selectedReplies.size()] = customOption;

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.in_call_quick_reply_title)
                .setItems(options, (d, which) -> {
                    if (which == selectedReplies.size()) {
                        showCustomMessageDialog();
                    } else {
                        stopIncomingLedBorder();
                        CallManager.getInstance().rejectWithMessage(options[which]);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .create();
        LiquidGlassHelper.showGlassDialog(dialog);
    }

    private void showCustomMessageDialog() {
        // Silence ringtone while typing so the user can compose comfortably.
        CallManager.getInstance().silenceRinger();

        float density = getResources().getDisplayMetrics().density;
        int pad = Math.round(18f * density);
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(pad, Math.round(10f * density), pad, 0);

        EditText input = new EditText(this);
        input.setHint(R.string.in_call_custom_message_hint);
        input.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMinLines(2);
        input.setMaxLines(4);
        input.setBackgroundResource(R.drawable.bg_glass_search_pill);
        input.setTextColor(getColor(R.color.ios_text_primary));
        input.setHintTextColor(getColor(R.color.ios_text_secondary));
        input.setPadding(
                Math.round(14f * density),
                Math.round(12f * density),
                Math.round(14f * density),
                Math.round(12f * density));
        container.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.in_call_custom_message_title)
                .setView(container)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.in_call_custom_message_send, null)
                .create();
        LiquidGlassHelper.showGlassDialog(dialog);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(
                    ContextCompat.getDrawable(this, R.drawable.bg_glass_dialog_opaque));
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String message = input.getText().toString().trim();
            if (TextUtils.isEmpty(message)) {
                Toast.makeText(this, R.string.in_call_custom_message_empty, Toast.LENGTH_SHORT).show();
                return;
            }
            dialog.dismiss();
            stopIncomingLedBorder();
            CallManager.getInstance().rejectWithMessage(message);
        });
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
            if (CallManager.getInstance().hasAnyLiveCall()) {
                return;
            }
            stopIncomingLedBorder();
            currentStatusText = getString(R.string.in_call_ended);
            renderCallerDisplayHeader();
            CallManager.AfterCallSummary summary =
                    CallManager.getInstance().consumePendingAfterCallSummary();
            if (summary != null) {
                pendingAfterCallSummary = summary;
            }
            binding.getRoot().removeCallbacks(finishCallScreenRunnable);
            binding.getRoot().postDelayed(finishCallScreenRunnable, 450L);
            return;
        }
        binding.getRoot().removeCallbacks(finishCallScreenRunnable);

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
        currentCallerName = TextUtils.isEmpty(displayName) ? getString(R.string.unknown) : displayName;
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

    private void dispatchPendingAfterCallIfNeeded(boolean fromDestroy) {
        CallManager.AfterCallSummary summary = pendingAfterCallSummary;
        if (summary == null) {
            return;
        }
        pendingAfterCallSummary = null;
        android.content.Context launchCtx = fromDestroy ? getApplicationContext() : this;
        AfterCallLauncher.launchAfterCall(
                launchCtx,
                summary.phoneNumber,
                summary.callerName,
                summary.photoUri,
                summary.contactId,
                summary.durationSeconds,
                summary.timestampMillis,
                summary.outcome);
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
                cm.canMergeCalls(),
                cm.canHoldCurrentCall());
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
        if (call == null) {
            return;
        }
        long connectTime = CallManager.getInstance().getEffectiveConnectTimeMillis(call);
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
