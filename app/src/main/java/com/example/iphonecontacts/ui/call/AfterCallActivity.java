package com.example.iphonecontacts.ui.call;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Outline;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.WindowManager;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.bumptech.glide.Glide;
import com.example.iphonecontacts.R;
import com.example.iphonecontacts.call.AfterCallLauncher;
import com.example.iphonecontacts.call.AfterCallStateTracker;
import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.data.repository.BlockedNumbersRepository;
import com.example.iphonecontacts.data.repository.ContactsRepository;
import com.example.iphonecontacts.databinding.ActivityAfterCallBinding;
import com.example.iphonecontacts.ui.create.CreateEditContactActivity;
import com.example.iphonecontacts.ui.detail.ContactDetailActivity;
import com.example.iphonecontacts.ui.main.MainActivity;
import com.example.iphonecontacts.util.ButtonStyleHelper;
import com.example.iphonecontacts.util.ContactActionHelper;
import com.example.iphonecontacts.util.ExternalAppActionHelper;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.LiquidGlassHelper;
import com.example.iphonecontacts.util.PhoneFormatUtils;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Liquid Glass After-Call screen shown automatically after a completed, missed,
 * or unanswered call with quick actions (Call Again, Message, Save Contact / Caller Info,
 * WhatsApp, Block) and navigation back to {@link MainActivity}.
 */
public class AfterCallActivity extends AppCompatActivity {

    public static final String EXTRA_PHONE_NUMBER = "extra_phone_number";
    public static final String EXTRA_CALLER_NAME = "extra_caller_name";
    public static final String EXTRA_PHOTO_URI = "extra_photo_uri";
    public static final String EXTRA_CONTACT_ID = "extra_contact_id";
    public static final String EXTRA_DURATION_SECONDS = "extra_duration_seconds";
    public static final String EXTRA_CALL_TIMESTAMP_MS = "extra_call_timestamp_ms";
    public static final String EXTRA_CALL_OUTCOME = "extra_call_outcome";

    private ActivityAfterCallBinding binding;
    private final ExecutorService lookupExecutor = Executors.newSingleThreadExecutor();
    private ContactsRepository contactsRepository;
    private BlockedNumbersRepository blockedNumbersRepository;

    @NonNull
    private String phoneNumber = "";
    @NonNull
    private String callerName = "";
    @Nullable
    private String photoUri = null;
    private long contactId = -1L;
    private long durationSeconds = 0L;
    private long callTimestampMs = 0L;
    @NonNull
    private String callOutcome = AfterCallStateTracker.OUTCOME_COMPLETED;
    private boolean isNumberBlocked = false;
    private boolean hasResumedOnce = false;
    @Nullable
    private Contact loadedContact = null;

    private final ActivityResultLauncher<Intent> childContactLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result ->
                    refreshContactAndBlockState());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ButtonStyleHelper.applySavedTheme(this);
        super.onCreate(savedInstanceState);
        configureLockscreenWindow();

        WindowCompat.enableEdgeToEdge(getWindow());
        boolean isNight = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(!isNight);
        controller.setAppearanceLightNavigationBars(!isNight);

        binding = ActivityAfterCallBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        AfterCallLauncher.cancelAfterCallNotification(this);
        contactsRepository = new ContactsRepository(this);
        blockedNumbersRepository = BlockedNumbersRepository.getInstance(this);

        setupInsets();
        setupCircularAppIcon();
        setupListeners();

        readIntentExtras(getIntent());
        bindAllUi();
        refreshContactAndBlockState();

        IosAnimHelper.animateEntranceStagger(
                binding.afterCallHeroContainer,
                binding.tvAfterCallName,
                binding.cardAfterCallSummary,
                binding.layoutAfterCallActions,
                binding.cardAfterCallBlock,
                binding.afterCallBottomContainer);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                navigateToMainScreen();
            }
        });
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        AfterCallLauncher.cancelAfterCallNotification(this);
        readIntentExtras(intent);
        bindAllUi();
        refreshContactAndBlockState();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (hasResumedOnce) {
            refreshContactAndBlockState();
        }
        hasResumedOnce = true;
    }

    @Override
    protected void onDestroy() {
        lookupExecutor.shutdownNow();
        super.onDestroy();
    }

    @SuppressWarnings("deprecation")
    private void configureLockscreenWindow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        }
        getWindow().addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                        | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
    }

    private void setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            float density = getResources().getDisplayMetrics().density;
            int horizPad = getResources().getDimensionPixelSize(R.dimen.ios_screen_horizontal_padding);
            binding.afterCallTopBar.setPadding(
                    sys.left + horizPad,
                    sys.top + Math.round(10f * density),
                    sys.right + horizPad,
                    Math.round(8f * density));
            binding.afterCallBottomContainer.setPadding(
                    sys.left + horizPad,
                    Math.round(8f * density),
                    sys.right + horizPad,
                    sys.bottom + Math.round(16f * density));
            return insets;
        });
    }

    private void setupCircularAppIcon() {
        binding.ivAfterCallAppIcon.setClipToOutline(true);
        binding.ivAfterCallAppIcon.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setOval(0, 0, view.getWidth(), view.getHeight());
            }
        });
    }

    private void setupListeners() {
        IosAnimHelper.applySpringTouch(binding.btnAfterCallBack);
        IosAnimHelper.applySpringTouch(binding.btnAfterCallApps);
        IosAnimHelper.applySpringTouch(binding.btnAfterCallAgain);
        IosAnimHelper.applySpringTouch(binding.btnAfterCallMessage);
        IosAnimHelper.applySpringTouch(binding.btnAfterCallContact);
        IosAnimHelper.applySpringTouch(binding.btnAfterCallWhatsapp);
        IosAnimHelper.applySpringTouch(binding.btnAfterCallBlock);
        IosAnimHelper.applySpringTouch(binding.btnAfterCallBackToCalls);

        binding.btnAfterCallBack.setOnClickListener(v -> navigateToMainScreen());
        binding.btnAfterCallApps.setOnClickListener(v -> navigateToMainScreen());
        binding.btnAfterCallBackToCalls.setOnClickListener(v -> navigateToMainScreen());

        binding.btnAfterCallAgain.setOnClickListener(v -> {
            if (TextUtils.isEmpty(phoneNumber)) {
                Toast.makeText(this, R.string.toast_no_phone_number, Toast.LENGTH_SHORT).show();
                return;
            }
            PhoneFormatUtils.placeCall(this, phoneNumber);
        });

        binding.btnAfterCallMessage.setOnClickListener(v -> {
            if (TextUtils.isEmpty(phoneNumber)) {
                Toast.makeText(this, R.string.toast_no_phone_number, Toast.LENGTH_SHORT).show();
                return;
            }
            ContactActionHelper.launchSms(this, phoneNumber);
        });

        binding.btnAfterCallContact.setOnClickListener(v -> handleContactInfoOrSaveClick());

        binding.btnAfterCallWhatsapp.setOnClickListener(v ->
                ExternalAppActionHelper.performWhatsAppCallAction(
                        this,
                        ExternalAppActionHelper.ActionCategory.MESSAGE,
                        contactId,
                        phoneNumber));

        binding.btnAfterCallBlock.setOnClickListener(v -> handleBlockButtonClick());
    }

    private void readIntentExtras(@Nullable Intent intent) {
        if (intent == null) {
            return;
        }
        String extraPhone = intent.getStringExtra(EXTRA_PHONE_NUMBER);
        String extraName = intent.getStringExtra(EXTRA_CALLER_NAME);
        String extraPhoto = intent.getStringExtra(EXTRA_PHOTO_URI);
        long extraContactId = intent.getLongExtra(EXTRA_CONTACT_ID, -1L);
        long extraDuration = intent.getLongExtra(EXTRA_DURATION_SECONDS, 0L);
        long extraTimestamp = intent.getLongExtra(EXTRA_CALL_TIMESTAMP_MS, System.currentTimeMillis());
        String extraOutcome = intent.getStringExtra(EXTRA_CALL_OUTCOME);

        phoneNumber = extraPhone != null ? extraPhone.trim() : "";
        callerName = extraName != null ? extraName.trim() : "";
        photoUri = !TextUtils.isEmpty(extraPhoto) ? extraPhoto : null;
        contactId = extraContactId;
        durationSeconds = Math.max(0L, extraDuration);
        callTimestampMs = extraTimestamp > 0L ? extraTimestamp : System.currentTimeMillis();
        callOutcome = !TextUtils.isEmpty(extraOutcome)
                ? extraOutcome
                : AfterCallStateTracker.OUTCOME_COMPLETED;
        loadedContact = null;
    }

    private void bindAllUi() {
        if (binding == null) {
            return;
        }
        boolean isMissedOrUnanswered = AfterCallStateTracker.OUTCOME_MISSED.equals(callOutcome)
                || AfterCallStateTracker.OUTCOME_UNANSWERED.equals(callOutcome);

        if (AfterCallStateTracker.OUTCOME_MISSED.equals(callOutcome)) {
            binding.tvAfterCallStatus.setText(R.string.after_call_missed);
        } else if (AfterCallStateTracker.OUTCOME_UNANSWERED.equals(callOutcome)) {
            binding.tvAfterCallStatus.setText(R.string.after_call_unanswered);
        } else {
            binding.tvAfterCallStatus.setText(R.string.after_call_ended);
        }

        binding.afterCallBadgeCircle.setBackgroundResource(
                isMissedOrUnanswered ? R.drawable.bg_glass_red_circle : R.drawable.bg_call_green_circle);
        binding.ivAfterCallBadgeIcon.setImageResource(
                isMissedOrUnanswered ? R.drawable.ic_close : R.drawable.ic_check);
        binding.afterCallDurationIconBg.setBackgroundResource(
                isMissedOrUnanswered ? R.drawable.bg_glass_red_circle : R.drawable.bg_call_green_circle);

        bindAvatarAndIdentity();
        bindSummaryCard();
        bindContactActionTile();
        bindBlockCard();
    }

    private void bindAvatarAndIdentity() {
        String formattedNumber = !TextUtils.isEmpty(phoneNumber)
                ? PhoneFormatUtils.formatPhoneDisplay(phoneNumber)
                : "";
        boolean hasDistinctName = !TextUtils.isEmpty(callerName)
                && !TextUtils.equals(callerName, phoneNumber)
                && !TextUtils.equals(callerName, formattedNumber);

        String displayTitle;
        String displaySubtitle;
        if (hasDistinctName) {
            displayTitle = callerName;
            displaySubtitle = formattedNumber;
        } else if (!TextUtils.isEmpty(formattedNumber)) {
            displayTitle = formattedNumber;
            displaySubtitle = getString(R.string.after_call_unsaved_number);
        } else {
            displayTitle = getString(R.string.unknown);
            displaySubtitle = "";
        }

        binding.tvAfterCallName.setText(displayTitle);
        binding.tvAfterCallNumber.setText(displaySubtitle);
        binding.tvAfterCallNumber.setVisibility(
                TextUtils.isEmpty(displaySubtitle) ? View.GONE : View.VISIBLE);

        if (!TextUtils.isEmpty(photoUri)) {
            binding.ivAfterCallAvatar.setVisibility(View.VISIBLE);
            binding.ivAfterCallPlaceholder.setVisibility(View.GONE);
            binding.tvAfterCallInitials.setVisibility(View.GONE);
            Glide.with(this)
                    .load(Uri.parse(photoUri))
                    .circleCrop()
                    .into(binding.ivAfterCallAvatar);
        } else {
            binding.ivAfterCallAvatar.setVisibility(View.GONE);
            String initials = hasDistinctName ? extractInitials(callerName) : "";
            if (contactId > 0L && !TextUtils.isEmpty(initials)) {
                binding.tvAfterCallInitials.setText(initials);
                binding.tvAfterCallInitials.setVisibility(View.VISIBLE);
                binding.ivAfterCallPlaceholder.setVisibility(View.GONE);
            } else {
                binding.tvAfterCallInitials.setVisibility(View.GONE);
                binding.ivAfterCallPlaceholder.setVisibility(View.VISIBLE);
            }
        }
    }

    private void bindSummaryCard() {
        binding.tvAfterCallDuration.setText(
                AfterCallStateTracker.formatClockDuration(durationSeconds));
        binding.tvAfterCallDate.setText(formatSummaryDate(callTimestampMs));
        binding.tvAfterCallTime.setText(
                DateFormat.getTimeFormat(this).format(new Date(callTimestampMs)));
    }

    private void bindContactActionTile() {
        boolean isSavedContact = contactId > 0L;
        if (isSavedContact) {
            binding.ivAfterCallContactIcon.setImageResource(R.drawable.ic_info);
            binding.tvAfterCallContactLabel.setText(R.string.after_call_caller_info);
            binding.ivAfterCallContactIcon.setContentDescription(getString(R.string.after_call_caller_info));
            binding.btnAfterCallContact.setAlpha(1f);
        } else {
            binding.ivAfterCallContactIcon.setImageResource(R.drawable.ic_contact_add_badge);
            binding.tvAfterCallContactLabel.setText(R.string.after_call_save_contact);
            binding.ivAfterCallContactIcon.setContentDescription(getString(R.string.after_call_save_contact));
            binding.btnAfterCallContact.setAlpha(TextUtils.isEmpty(phoneNumber) ? 0.45f : 1f);
        }

        boolean hasNumber = !TextUtils.isEmpty(phoneNumber);
        binding.btnAfterCallAgain.setAlpha(hasNumber ? 1f : 0.45f);
        binding.btnAfterCallMessage.setAlpha(hasNumber ? 1f : 0.45f);
        binding.btnAfterCallWhatsapp.setAlpha(hasNumber || isSavedContact ? 1f : 0.45f);
    }

    private void bindBlockCard() {
        boolean hasNumber = !TextUtils.isEmpty(phoneNumber);
        binding.cardAfterCallBlock.setVisibility(hasNumber ? View.VISIBLE : View.GONE);
        if (!hasNumber) {
            return;
        }
        if (isNumberBlocked) {
            binding.tvAfterCallBlockTitle.setText(R.string.after_call_blocked_title);
            binding.tvAfterCallBlockSubtitle.setText(R.string.after_call_blocked_subtitle);
            binding.btnAfterCallBlock.setText(R.string.unblock_confirm_action);
            binding.btnAfterCallBlock.setBackgroundResource(R.drawable.bg_glass_red_pill);
            binding.ivAfterCallBlockIcon.setColorFilter(getColor(R.color.ios_red));
        } else {
            binding.tvAfterCallBlockTitle.setText(R.string.after_call_block_title);
            binding.tvAfterCallBlockSubtitle.setText(R.string.after_call_block_subtitle);
            binding.btnAfterCallBlock.setText(R.string.block_action);
            binding.btnAfterCallBlock.setBackgroundResource(R.drawable.bg_glass_primary_pill);
            binding.ivAfterCallBlockIcon.setColorFilter(getColor(R.color.ios_blue));
        }
    }

    private void refreshContactAndBlockState() {
        final String targetNumber = phoneNumber;
        final long previousContactId = contactId;
        contactsRepository.loadContactDetail(previousContactId, targetNumber, contact -> {
            long resolvedId = contact != null ? contact.id : -1L;
            String resolvedName = contact != null ? contact.displayName : null;
            String resolvedPhoto = contact != null ? contact.photoUri : null;

            boolean blocked;
            if (contact != null) {
                blocked = blockedNumbersRepository.isContactBlocked(contact, targetNumber);
            } else if (!TextUtils.isEmpty(targetNumber)) {
                blocked = blockedNumbersRepository.isNumberBlocked(targetNumber);
            } else {
                blocked = false;
            }

            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                contactId = resolvedId;
                loadedContact = contact;
                if (resolvedId > 0L) {
                    if (!TextUtils.isEmpty(resolvedName)) {
                        callerName = resolvedName;
                    }
                    photoUri = !TextUtils.isEmpty(resolvedPhoto) ? resolvedPhoto : null;
                } else if (previousContactId > 0L) {
                    callerName = !TextUtils.isEmpty(phoneNumber)
                            ? PhoneFormatUtils.formatPhoneDisplay(phoneNumber)
                            : "";
                    photoUri = null;
                }
                isNumberBlocked = blocked;
                bindAvatarAndIdentity();
                bindContactActionTile();
                bindBlockCard();
            });
        });
    }

    private void handleContactInfoOrSaveClick() {
        if (contactId > 0L) {
            Intent detailIntent = new Intent(this, ContactDetailActivity.class);
            detailIntent.putExtra(ContactDetailActivity.EXTRA_CONTACT_ID, contactId);
            if (!TextUtils.isEmpty(phoneNumber)) {
                detailIntent.putExtra(ContactDetailActivity.EXTRA_PHONE_NUMBER, phoneNumber);
            }
            childContactLauncher.launch(detailIntent);
            IosAnimHelper.applyOpenTransition(this);
            return;
        }
        if (TextUtils.isEmpty(phoneNumber)) {
            Toast.makeText(this, R.string.toast_no_phone_number, Toast.LENGTH_SHORT).show();
            return;
        }
        Intent createIntent = new Intent(this, CreateEditContactActivity.class);
        createIntent.putExtra(CreateEditContactActivity.EXTRA_PREFILLED_PHONE, phoneNumber);
        childContactLauncher.launch(createIntent);
        IosAnimHelper.applyOpenTransition(this);
    }

    private void handleBlockButtonClick() {
        if (TextUtils.isEmpty(phoneNumber)) {
            return;
        }
        if (isNumberBlocked) {
            AlertDialog dialog = new AlertDialog.Builder(this)
                    .setTitle(R.string.unblock_contact)
                    .setMessage(R.string.unblock_contact_confirm_msg)
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.unblock_confirm_action, (d, w) ->
                            performBlockToggle(false))
                    .create();
            LiquidGlassHelper.showGlassDialog(dialog);
        } else {
            AlertDialog dialog = new AlertDialog.Builder(this)
                    .setTitle(R.string.block_contact)
                    .setMessage(R.string.block_contact_confirm_msg)
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.block_action, (d, w) ->
                            performBlockToggle(true))
                    .create();
            LiquidGlassHelper.showGlassDialog(dialog);
        }
    }

    private void performBlockToggle(boolean block) {
        final Contact contactSnapshot = loadedContact;
        final String numberSnapshot = phoneNumber;
        lookupExecutor.execute(() -> {
            if (block) {
                blockedNumbersRepository.blockContact(contactSnapshot, numberSnapshot);
            } else {
                blockedNumbersRepository.unblockContact(contactSnapshot, numberSnapshot);
            }
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                isNumberBlocked = block;
                bindBlockCard();
                Toast.makeText(
                        this,
                        block ? R.string.contact_blocked_toast : R.string.contact_unblocked_toast,
                        Toast.LENGTH_SHORT).show();
            });
        });
    }

    private void navigateToMainScreen() {
        Intent mainIntent = new Intent(this, MainActivity.class);
        mainIntent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        mainIntent.putExtra(MainActivity.EXTRA_OPEN_CALLS_TAB, true);
        startActivity(mainIntent);
        finish();
        IosAnimHelper.applyCloseTransition(this);
    }

    @NonNull
    private String formatSummaryDate(long timeMillis) {
        if (timeMillis <= 0L) {
            return getString(R.string.after_call_today);
        }
        if (DateUtils.isToday(timeMillis)) {
            return getString(R.string.after_call_today);
        }
        Calendar now = Calendar.getInstance();
        Calendar target = Calendar.getInstance();
        target.setTimeInMillis(timeMillis);
        now.add(Calendar.DAY_OF_YEAR, -1);
        if (now.get(Calendar.YEAR) == target.get(Calendar.YEAR)
                && now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)) {
            return getString(R.string.after_call_yesterday);
        }
        return new SimpleDateFormat("dd MMM", Locale.getDefault()).format(new Date(timeMillis));
    }

    @NonNull
    private static String extractInitials(@NonNull String name) {
        String[] parts = name.trim().split("\\s+");
        if (parts.length >= 2) {
            char a = firstAlphaNum(parts[0]);
            char b = firstAlphaNum(parts[1]);
            if (a != 0 && b != 0) {
                return ("" + a + b).toUpperCase(Locale.getDefault());
            }
        }
        char a = firstAlphaNum(name);
        return a == 0 ? "" : String.valueOf(a).toUpperCase(Locale.getDefault());
    }

    private static char firstAlphaNum(@NonNull String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                return c;
            }
        }
        return 0;
    }
}
