package com.example.iphonecontacts.ui.detail;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.ContactsContract;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.RelativeLayout;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.palette.graphics.Palette;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DecodeFormat;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.bumptech.glide.signature.ObjectKey;
import com.example.iphonecontacts.R;
import com.example.iphonecontacts.data.model.CallLogItem;
import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.data.repository.BlockedNumbersRepository;
import com.example.iphonecontacts.data.repository.CallLogRepository;
import com.example.iphonecontacts.data.repository.ContactsRepository;
import com.example.iphonecontacts.data.repository.FavoritesRepository;
import com.example.iphonecontacts.databinding.ActivityContactDetailBinding;
import com.example.iphonecontacts.databinding.ItemDetailPhoneCardBinding;
import com.example.iphonecontacts.ui.create.CreateEditContactActivity;
import com.example.iphonecontacts.util.ContactActionHelper;
import com.example.iphonecontacts.util.ContactPhotoUtils;
import com.example.iphonecontacts.util.ExternalAppActionHelper;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.LiquidGlassHelper;
import com.example.iphonecontacts.util.LiquidMorphPopoverHelper;
import com.example.iphonecontacts.util.PermissionHelper;
import com.example.iphonecontacts.util.PhoneFormatUtils;
import com.example.iphonecontacts.util.SimSelector;
import com.example.iphonecontacts.util.VCardHelper;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Contact Profile screen with iOS 26 Contact Poster backdrop for photo contacts,
 * indigo Liquid Glass monogram layout for non-photo contacts, inline editable Notes,
 * Call History screen navigation, Phone cards, Favorites toggle, and vCard Share.
 */
public class ContactDetailActivity extends AppCompatActivity {

    public static final String EXTRA_CONTACT_ID = "extra_contact_id";
    public static final String EXTRA_PHONE_NUMBER = "extra_phone_number";
    public static final String EXTRA_ACTIVE_TAB = "extra_active_tab";
    public static final String EXTRA_SELECTED_TAB = "extra_selected_tab";
    public static final String EXTRA_OPEN_SEARCH = "extra_open_search";

    private static final String PREFS_NAME = "iphone_contacts_prefs";
    private static final String KEY_CALL_LAYOUT_MODE = "call_layout_mode";

    private ActivityContactDetailBinding binding;
    private ContactsRepository contactsRepository;
    private CallLogRepository callLogRepository;
    private BlockedNumbersRepository blockedNumbersRepository;
    private FavoritesRepository favoritesRepository;

    private long contactId = -1;
    private String fallbackPhone = "";
    private String activeTab = "CONTACTS";
    private boolean isClassicMode = true;
    private Contact loadedContact;
    private List<CallLogItem> contactCallHistory = Collections.emptyList();
    private boolean dataChanged = false;
    private boolean hasPlayedEntrance = false;
    private boolean isEditingNotes = false;
    private int lastScrollTopPad = 0;
    private int lastImeBottom = 0;
    private boolean hasContactPhoto = false;
    private int posterScrimColor = Color.BLACK;
    private float posterFadeStart = 0.54f;
    private float posterFadeEnd = 0.65f;
    private PosterScrimDrawable posterScrimDrawable;
    private ViewTreeObserver.OnScrollChangedListener posterScrollListener;
    private LiquidMorphPopoverHelper whatsappPopoverHelper;
    private LiquidMorphPopoverHelper unblockPopoverHelper;
    private boolean isContactBlocked = false;
    private boolean isBlockConfirmVisible = false;
    private boolean isUnblockConfirmMode = false;
    private long photoLoadVersion = 1L;
    private boolean pendingEditLaunchAfterPerm = false;
    private boolean pendingPhotoPickAfterPerm = false;
    private final ExecutorService photoExecutor = Executors.newSingleThreadExecutor();

    private final ActivityResultLauncher<Intent> editLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK) {
                    dataChanged = true;
                    photoLoadVersion++;
                    if (result.getData() != null && result.getData().getBooleanExtra("deleted", false)) {
                        setResult(RESULT_OK);
                        finish();
                        return;
                    }
                    long returnedId = result.getData() != null
                            ? result.getData().getLongExtra(EXTRA_CONTACT_ID, contactId)
                            : contactId;
                    contactId = returnedId;
                    loadContactAndHistory();
                }
            });

    private final ActivityResultLauncher<String> detailPhotoPickerLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) {
                    handlePickedDetailPhoto(uri);
                }
            });

    private final ActivityResultLauncher<String> writeContactsPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                boolean launchEdit = pendingEditLaunchAfterPerm;
                boolean launchPhoto = pendingPhotoPickAfterPerm;
                pendingEditLaunchAfterPerm = false;
                pendingPhotoPickAfterPerm = false;
                if (!granted) {
                    Toast.makeText(this, R.string.toast_write_contacts_edit, Toast.LENGTH_SHORT).show();
                    return;
                }
                if (launchEdit) {
                    openCreateEditContactScreen(null);
                } else if (launchPhoto) {
                    detailPhotoPickerLauncher.launch("image/*");
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(false);
        controller.setAppearanceLightNavigationBars(false);
        binding = ActivityContactDetailBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        contactsRepository = new ContactsRepository(this);
        callLogRepository = new CallLogRepository(this);
        blockedNumbersRepository = BlockedNumbersRepository.getInstance(this);
        favoritesRepository = FavoritesRepository.getInstance(this);

        contactId = getIntent().getLongExtra(EXTRA_CONTACT_ID, -1);
        fallbackPhone = getIntent().getStringExtra(EXTRA_PHONE_NUMBER);
        String passedTab = getIntent().getStringExtra(EXTRA_ACTIVE_TAB);
        if (!TextUtils.isEmpty(passedTab)) {
            activeTab = passedTab;
        }
        String savedMode = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .getString(KEY_CALL_LAYOUT_MODE, "CLASSIC");
        isClassicMode = !"UNIFIED".equals(savedMode);

        LiquidGlassHelper.applySpecularAvatarRing(binding.detailAvatarRing);
        setupInsets();
        setupBottomBar();
        setupWhatsappPopover();
        setupUnblockPopover();
        setupBlockConfirmDialog();
        setupPosterScrollObserver();
        setupListeners();
        applyDefaultGradient();
        loadContactAndHistory();

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (isBlockConfirmVisible) {
                    dismissBlockConfirmDialog();
                } else if (unblockPopoverHelper != null && unblockPopoverHelper.isShowingOrOpening()) {
                    unblockPopoverHelper.dismiss();
                } else if (whatsappPopoverHelper != null && whatsappPopoverHelper.isShowingOrOpening()) {
                    whatsappPopoverHelper.dismiss();
                } else if (isEditingNotes) {
                    finishNotesEditing();
                } else {
                    finishWithResult();
                }
            }
        });
    }

    private void setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            int horizPad = getResources().getDimensionPixelSize(R.dimen.ios_screen_horizontal_padding);
            int topBarPad = getResources().getDimensionPixelSize(R.dimen.detail_top_bar_vertical_padding);
            int extraTop = getResources().getDimensionPixelSize(R.dimen.detail_screen_top_offset);
            binding.detailTopBar.setPadding(
                    sys.left + horizPad,
                    sys.top + topBarPad + extraTop,
                    sys.right + horizPad,
                    topBarPad);
            int scrollTopPad = sys.top + extraTop + getResources().getDimensionPixelSize(R.dimen.detail_scroll_top_padding);
            lastScrollTopPad = scrollTopPad;
            int baseBottom = sys.bottom + getResources().getDimensionPixelSize(R.dimen.ios_list_bottom_clearance);
            int imeBottom = ime.bottom + getResources().getDimensionPixelSize(R.dimen.ios_screen_horizontal_padding);
            int scrollBottomPad = Math.max(baseBottom, imeBottom);
            binding.detailScroll.setPadding(sys.left, scrollTopPad, sys.right, scrollBottomPad);
            int dockHorizPad = getResources().getDimensionPixelSize(R.dimen.ios_bottom_dock_horizontal_padding);
            int dockBottomPad = getResources().getDimensionPixelSize(R.dimen.ios_bottom_dock_bottom_padding) + sys.bottom;
            binding.bottomNavContainer.setPadding(
                    dockHorizPad + sys.left,
                    0,
                    dockHorizPad + sys.right,
                    dockBottomPad);
            binding.bottomNavContainer.setVisibility(ime.bottom > 0 ? View.GONE : View.VISIBLE);
            updatePosterSpacerHeight();
            if (lastImeBottom > 0 && ime.bottom == 0 && isEditingNotes) {
                binding.getRoot().post(this::finishNotesEditing);
            }
            lastImeBottom = ime.bottom;
            return insets;
        });
    }

    private void setupListeners() {
        IosAnimHelper.applySpringTouch(binding.btnDetailBack);
        IosAnimHelper.applySpringTouch(binding.btnDetailEdit);
        IosAnimHelper.applySpringTouch(binding.detailAvatarFrame);
        IosAnimHelper.applySpringTouch(binding.tvDetailAddPhoto);
        IosAnimHelper.applySpringTouch(binding.btnActionMessage);
        IosAnimHelper.applySpringTouch(binding.btnActionCall);
        IosAnimHelper.applySpringTouch(binding.btnActionVideo);
        IosAnimHelper.applySpringTouch(binding.btnActionMail);
        IosAnimHelper.applySpringTouch(binding.cardCallHistory);
        IosAnimHelper.applySpringTouch(binding.btnToggleFavorite);
        IosAnimHelper.applySpringTouch(binding.btnShareContact);
        IosAnimHelper.applySpringTouch(binding.btnBlockContact);
        IosAnimHelper.applySpringTouch(binding.btnDetailBlockedBadge);

        binding.btnDetailBlockedBadge.setOnClickListener(v -> showUnblockPopover());

        binding.btnDetailBack.setOnClickListener(v -> {
            if (isEditingNotes) {
                commitNotesEdit();
                hideKeyboard();
            }
            finishWithResult();
        });

        binding.btnDetailEdit.setOnClickListener(v -> {
            if (isEditingNotes) {
                finishNotesEditing();
                return;
            }
            if (!PermissionHelper.hasWriteContacts(this)) {
                pendingEditLaunchAfterPerm = true;
                pendingPhotoPickAfterPerm = false;
                writeContactsPermissionLauncher.launch(Manifest.permission.WRITE_CONTACTS);
                return;
            }
            openCreateEditContactScreen(null);
        });

        binding.detailAvatarFrame.setOnClickListener(v -> launchDetailPhotoPicker());
        binding.tvDetailAddPhoto.setOnClickListener(v -> launchDetailPhotoPicker());

        binding.btnActionCall.setOnClickListener(v -> {
            if (loadedContact != null) {
                ContactActionHelper.callContact(
                        this, loadedContact, fallbackPhone, false, this::reloadAfterDefaultChange);
            } else if (!TextUtils.isEmpty(fallbackPhone)) {
                PhoneFormatUtils.placeCall(this, fallbackPhone);
            }
        });

        binding.btnActionMessage.setOnClickListener(v -> {
            if (loadedContact != null) {
                ContactActionHelper.messageContact(
                        this, loadedContact, fallbackPhone, this::reloadAfterDefaultChange);
            } else if (!TextUtils.isEmpty(fallbackPhone)) {
                ContactActionHelper.launchSms(this, fallbackPhone);
            }
        });

        binding.btnActionVideo.setOnClickListener(v -> showWhatsappPopover());

        binding.btnActionMail.setOnClickListener(v -> {
            if (loadedContact != null && !TextUtils.isEmpty(loadedContact.getPrimaryEmail())) {
                Intent mail = new Intent(Intent.ACTION_SENDTO,
                        Uri.parse("mailto:" + Uri.encode(loadedContact.getPrimaryEmail())));
                try {
                    startActivity(mail);
                } catch (Exception e) {
                    Toast.makeText(this, R.string.toast_no_email_app, Toast.LENGTH_SHORT).show();
                }
            }
        });

        binding.cardCallHistory.setOnClickListener(v -> showFullCallHistoryDialog());

        binding.cardNotes.setOnClickListener(v -> startNotesEditing());
        binding.tvDetailNotes.setOnClickListener(v -> startNotesEditing());
        binding.tvDetailNotes.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                enterNotesEditMode();
            } else {
                commitNotesEdit();
            }
        });

        binding.btnToggleFavorite.setOnClickListener(v -> {
            if (loadedContact != null && loadedContact.id > 0) {
                handleToggleFavoriteClicked(loadedContact);
            }
        });

        binding.btnShareContact.setOnClickListener(v -> {
            if (loadedContact != null) {
                VCardHelper.shareContact(this, loadedContact);
            }
        });

        binding.btnBlockContact.setOnClickListener(v -> {
            if (isContactBlocked) {
                showUnblockConfirmDialog();
            } else {
                showBlockConfirmDialog();
            }
        });
    }

    private void loadContactAndHistory() {
        contactsRepository.loadContactDetail(contactId, fallbackPhone, contact -> runOnUiThread(() -> {
            if (isDestroyed() || isFinishing()) {
                return;
            }
            if (contact == null) {
                contactId = -1;
                bindFallbackContact();
            } else {
                contactId = contact.id;
                loadedContact = contact;
                bindContact(contact);
                loadCallHistory(contact);
            }
        }));
    }

    private void bindFallbackContact() {
        Contact c = new Contact(-1, "", PhoneFormatUtils.formatPhoneDisplay(fallbackPhone));
        if (!TextUtils.isEmpty(fallbackPhone)) {
            c.phones.add(new Contact.PhoneEntry(fallbackPhone, "mobile", true));
        }
        loadedContact = c;
        updateEditButtonLabel();
        bindContact(c);
        loadCallHistory(c);
    }

    private void bindContact(Contact c) {
        String name = !TextUtils.isEmpty(c.displayName)
                ? c.displayName
                : PhoneFormatUtils.formatPhoneDisplay(c.getPrimaryPhone());
        binding.tvDetailName.setText(TextUtils.isEmpty(name) ? getString(R.string.unknown) : name);

        if (!TextUtils.isEmpty(c.company)) {
            binding.tvDetailCompany.setText(c.company);
            binding.tvDetailCompany.setVisibility(View.VISIBLE);
        } else {
            binding.tvDetailCompany.setVisibility(View.GONE);
        }

        binding.tvDetailInitials.setText(c.getInitials());
        boolean hasPhoto = !TextUtils.isEmpty(c.photoUri);
        hasContactPhoto = hasPhoto;
        applyCardBackgrounds(hasPhoto);
        if (hasPhoto) {
            binding.detailAvatarFrame.setVisibility(View.GONE);
            binding.tvDetailAddPhoto.setVisibility(View.GONE);
            binding.detailPosterSpacer.setVisibility(View.VISIBLE);
            updatePosterSpacerHeight();
            binding.ivDetailPosterBackdrop.setVisibility(View.VISIBLE);
            binding.ivDetailPosterBlur.setVisibility(View.VISIBLE);
            binding.detailPosterScrim.setVisibility(View.VISIBLE);
            posterScrimColor = Color.BLACK;
            applyPosterScrim(posterScrimColor);

            Glide.with(this)
                    .load(Uri.parse(c.photoUri))
                    .signature(new ObjectKey(photoLoadVersion))
                    .format(DecodeFormat.PREFER_ARGB_8888)
                    .centerCrop()
                    .into(binding.ivDetailPosterBackdrop);

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Glide.with(this)
                        .load(Uri.parse(c.photoUri))
                        .signature(new ObjectKey(photoLoadVersion))
                        .format(DecodeFormat.PREFER_ARGB_8888)
                        .centerCrop()
                        .into(binding.ivDetailPosterBlur);
                LiquidGlassHelper.applyBackdropBlur(binding.ivDetailPosterBlur, true, 40f);
            }
            samplePosterColors(c.photoUri);
            binding.detailScroll.post(this::updatePosterCardBlurAndScrim);
        } else {
            binding.detailPosterSpacer.setVisibility(View.GONE);
            binding.detailAvatarFrame.setVisibility(View.VISIBLE);
            binding.tvDetailAddPhoto.setVisibility(View.VISIBLE);
            binding.ivDetailAvatar.setVisibility(View.GONE);
            binding.tvDetailInitials.setVisibility(View.VISIBLE);
            binding.ivDetailPosterBackdrop.setVisibility(View.GONE);
            binding.ivDetailPosterBlur.setVisibility(View.GONE);
            LiquidGlassHelper.applyBackdropBlur(binding.ivDetailPosterBlur, false, 0f);
            binding.detailPosterScrim.setVisibility(View.GONE);
            applyDefaultGradient();
        }

        boolean hasPhone = !TextUtils.isEmpty(getActivePhone());
        boolean hasEmail = !TextUtils.isEmpty(c.getPrimaryEmail());
        binding.btnActionMessage.setAlpha(hasPhone ? 1f : 0.42f);
        binding.btnActionCall.setAlpha(hasPhone ? 1f : 0.42f);
        binding.btnActionVideo.setAlpha(hasPhone ? 1f : 0.42f);
        binding.btnActionMail.setAlpha(hasEmail ? 1f : 0.42f);

        renderPhoneCards(c);
        renderEmailCards(c);

        binding.tvDetailNotes.setText(c.notes == null ? "" : c.notes);
        updateEditButtonLabel();

        binding.btnToggleFavorite.setVisibility(c.id > 0 ? View.VISIBLE : View.GONE);
        updateFavoriteButton();
        updateBlockedUiState();

        if (!hasPlayedEntrance) {
            hasPlayedEntrance = true;
            IosAnimHelper.animateEntranceStagger(
                    hasPhoto ? binding.tvDetailName : binding.detailAvatarFrame,
                    hasPhoto ? binding.detailActionsRow : binding.tvDetailAddPhoto,
                    hasPhoto ? binding.cardCallHistory : binding.tvDetailName,
                    hasPhoto ? binding.phoneCardsContainer : binding.detailActionsRow,
                    hasPhoto ? binding.cardNotes : binding.cardCallHistory,
                    hasPhoto ? null : binding.cardNotes);
        }
    }

    private void updatePosterSpacerHeight() {
        if (binding == null || binding.detailPosterSpacer.getVisibility() != View.VISIBLE) {
            return;
        }
        float density = getResources().getDisplayMetrics().density;
        int screenHeight = getResources().getDisplayMetrics().heightPixels;
        int targetTopOfName = (int) (screenHeight * 0.45f);
        int topPad = lastScrollTopPad > 0 ? lastScrollTopPad : (int) (110 * density);
        int spacerHeight = Math.max((int) (150 * density), targetTopOfName - topPad);
        ViewGroup.LayoutParams lp = binding.detailPosterSpacer.getLayoutParams();
        if (lp.height != spacerHeight) {
            lp.height = spacerHeight;
            binding.detailPosterSpacer.setLayoutParams(lp);
            binding.detailScroll.post(this::updatePosterCardBlurAndScrim);
        }
    }

    private void openCreateEditContactScreen(@Nullable String prefilledPhotoUri) {
        Intent intent = new Intent(this, CreateEditContactActivity.class);
        if (contactId > 0) {
            intent.putExtra(CreateEditContactActivity.EXTRA_CONTACT_ID, contactId);
        } else if (!TextUtils.isEmpty(fallbackPhone)) {
            intent.putExtra(CreateEditContactActivity.EXTRA_PREFILLED_PHONE, fallbackPhone);
        }
        if (!TextUtils.isEmpty(prefilledPhotoUri)) {
            intent.putExtra(CreateEditContactActivity.EXTRA_PREFILLED_PHOTO_URI, prefilledPhotoUri);
        }
        editLauncher.launch(intent);
        IosAnimHelper.applyOpenTransition(this);
    }

    private void launchDetailPhotoPicker() {
        if (isEditingNotes) {
            finishNotesEditing();
        }
        if (!PermissionHelper.hasWriteContacts(this)) {
            pendingEditLaunchAfterPerm = false;
            pendingPhotoPickAfterPerm = true;
            writeContactsPermissionLauncher.launch(Manifest.permission.WRITE_CONTACTS);
            return;
        }
        detailPhotoPickerLauncher.launch("image/*");
    }

    private void handlePickedDetailPhoto(@NonNull Uri uri) {
        if (contactId <= 0) {
            openCreateEditContactScreen(uri.toString());
            return;
        }
        photoExecutor.execute(() -> {
            byte[] photoBytes = ContactPhotoUtils.decodeAndCompressContactPhoto(this, uri);
            if (photoBytes == null || photoBytes.length == 0) {
                runOnUiThread(() -> {
                    if (!isDestroyed() && !isFinishing()) {
                        Toast.makeText(this, R.string.toast_image_load_failed, Toast.LENGTH_SHORT).show();
                    }
                });
                return;
            }
            contactsRepository.updateContactPhoto(contactId, photoBytes, (success, updatedId, error) -> runOnUiThread(() -> {
                if (isDestroyed() || isFinishing()) {
                    return;
                }
                if (success) {
                    dataChanged = true;
                    if (updatedId > 0) {
                        contactId = updatedId;
                    }
                    photoLoadVersion++;
                    loadContactAndHistory();
                } else {
                    Toast.makeText(
                            this,
                            TextUtils.isEmpty(error) ? "Could not save contact photo." : error,
                            Toast.LENGTH_SHORT).show();
                }
            }));
        });
    }

    private void startNotesEditing() {
        if (loadedContact == null || loadedContact.id <= 0) {
            Toast.makeText(this, R.string.toast_save_first_notes, Toast.LENGTH_SHORT).show();
            return;
        }
        binding.tvDetailNotes.setFocusable(true);
        binding.tvDetailNotes.setFocusableInTouchMode(true);
        binding.tvDetailNotes.requestFocus();
        if (binding.tvDetailNotes.getText() != null) {
            binding.tvDetailNotes.setSelection(binding.tvDetailNotes.getText().length());
        }
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.showSoftInput(binding.tvDetailNotes, InputMethodManager.SHOW_IMPLICIT);
        }
    }

    private void enterNotesEditMode() {
        if (loadedContact == null || loadedContact.id <= 0) {
            return;
        }
        isEditingNotes = true;
        updateEditButtonLabel();
        binding.detailScroll.post(() -> {
            if (binding != null) {
                binding.detailScroll.smoothScrollTo(0, binding.cardNotes.getTop());
            }
        });
    }

    private void finishNotesEditing() {
        binding.tvDetailNotes.clearFocus();
        binding.tvDetailNotes.setFocusable(false);
        binding.tvDetailNotes.setFocusableInTouchMode(false);
        binding.detailRoot.requestFocus();
        hideKeyboard();
        commitNotesEdit();
    }

    private void commitNotesEdit() {
        if (isEditingNotes) {
            isEditingNotes = false;
            updateEditButtonLabel();
        }
        if (binding != null) {
            binding.tvDetailNotes.setFocusable(false);
            binding.tvDetailNotes.setFocusableInTouchMode(false);
        }
        if (loadedContact == null || loadedContact.id <= 0 || binding == null) {
            return;
        }
        String updated = binding.tvDetailNotes.getText() == null
                ? ""
                : binding.tvDetailNotes.getText().toString().trim();
        String previous = loadedContact.notes == null ? "" : loadedContact.notes.trim();
        if (!TextUtils.equals(updated, previous)) {
            loadedContact.notes = updated;
            dataChanged = true;
            contactsRepository.updateContactNotes(loadedContact.id, updated, (success, id, error) -> {
                if (!success && !isDestroyed() && !isFinishing()) {
                    runOnUiThread(() -> Toast.makeText(
                            ContactDetailActivity.this,
                            TextUtils.isEmpty(error) ? "Could not save note." : error,
                            Toast.LENGTH_SHORT).show());
                }
            });
        }
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null && binding != null) {
            imm.hideSoftInputFromWindow(binding.tvDetailNotes.getWindowToken(), 0);
        }
    }

    private void updateEditButtonLabel() {
        if (binding == null) {
            return;
        }
        if (isEditingNotes) {
            binding.btnDetailEdit.setText(R.string.done);
        } else if (contactId > 0) {
            binding.btnDetailEdit.setText(R.string.edit);
        } else {
            binding.btnDetailEdit.setText(R.string.save);
        }
    }

    private void renderPhoneCards(Contact c) {
        binding.phoneCardsContainer.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(this);
        int cardBgRes = hasContactPhoto ? R.drawable.bg_detail_card_photo : R.drawable.bg_detail_card;
        boolean hasMultiple = c.hasMultiplePhones();
        boolean hasStoredEntries = favoritesRepository != null
                && !favoritesRepository.getEntriesForContact(c.id).isEmpty();
        String primaryPhone = c.getPrimaryPhone();
        for (int i = 0; i < c.phones.size(); i++) {
            Contact.PhoneEntry entry = c.phones.get(i);
            ItemDetailPhoneCardBinding card = ItemDetailPhoneCardBinding.inflate(
                    inflater, binding.phoneCardsContainer, false);
            setCardBackgroundPreservingPadding(card.getRoot(), cardBgRes);
            card.tvPhoneLabel.setText(entry.label);
            card.tvPhoneNumber.setText(PhoneFormatUtils.formatPhoneDisplay(entry.number));
            boolean isFavPhone = isPhoneEntryFavorite(c, entry, hasStoredEntries, primaryPhone);
            card.ivFavoriteStar.setVisibility(isFavPhone ? View.VISIBLE : View.GONE);
            boolean showBadge = entry.isDefault;
//            card.ivRecentStar.setVisibility(showBadge ? View.VISIBLE : View.GONE);
            card.tvRecentBadge.setText(R.string.default_badge);
            card.tvRecentBadge.setVisibility(showBadge ? View.VISIBLE : View.GONE);
            IosAnimHelper.applySpringTouch(card.getRoot());
            card.getRoot().setOnClickListener(v -> {
                if (hasMultiple && !c.hasExplicitDefaultPhone()) {
                    ContactActionHelper.callContact(
                            this, c, entry.number, false, this::reloadAfterDefaultChange);
                } else {
                    PhoneFormatUtils.placeCall(this, entry.number);
                }
            });
            card.getRoot().setOnLongClickListener(v -> {
                showPhoneOptionsDialog(c, entry, hasMultiple && c.id > 0);
                return true;
            });
            binding.phoneCardsContainer.addView(card.getRoot());
        }
    }

    private void showPhoneOptionsDialog(Contact c, Contact.PhoneEntry entry, boolean canSetDefault) {
        String formatted = PhoneFormatUtils.formatPhoneDisplay(entry.number);
        String title = TextUtils.isEmpty(formatted) ? entry.number : formatted;
        boolean hasName = !TextUtils.isEmpty(c.displayName);

        List<String> labels = new java.util.ArrayList<>();
        List<Runnable> actions = new java.util.ArrayList<>();
        labels.add(getString(R.string.copy_number));
        actions.add(() -> copyToClipboard(getString(R.string.copy_number), entry.number));
        if (hasName) {
            labels.add(getString(R.string.copy_name));
            actions.add(() -> copyToClipboard(getString(R.string.copy_name), c.displayName));
        }
        if (canSetDefault) {
            labels.add(getString(entry.isDefault ? R.string.clear_default : R.string.set_as_default));
            actions.add(() -> showPhoneDefaultOptionsDialog(c, entry));
        }

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(title)
                .setItems(labels.toArray(new String[0]), (d, which) -> actions.get(which).run())
                .setNegativeButton(R.string.cancel, null)
                .create();
        LiquidGlassHelper.showGlassDialog(dialog);
    }

    private void copyToClipboard(String label, String text) {
        android.content.ClipboardManager cm =
                (android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null) {
            return;
        }
        cm.setPrimaryClip(android.content.ClipData.newPlainText(label, text));
        // Android 13+ shows its own clipboard confirmation.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show();
        }
    }

    private void showPhoneDefaultOptionsDialog(Contact c, Contact.PhoneEntry entry) {
        String formatted = PhoneFormatUtils.formatPhoneDisplay(entry.number);
        String title = TextUtils.isEmpty(formatted) ? entry.number : formatted;
        boolean currentlyDefault = entry.isDefault;

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(currentlyDefault
                        ? "This number is currently your default for this contact."
                        : "Use this number as the default when calling or messaging this contact?")
                .setPositiveButton(currentlyDefault ? R.string.clear_default : R.string.set_as_default, (d, w) -> {
                    if (!PermissionHelper.hasWriteContacts(this)) {
                        Toast.makeText(this, R.string.toast_write_contacts, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String target = currentlyDefault ? null : entry.number;
                    contactsRepository.setDefaultPhone(c.id, target, (success, cid, err) -> runOnUiThread(() -> {
                        if (success) {
                            Toast.makeText(this,
                                    currentlyDefault ? R.string.default_number_cleared : R.string.default_number_updated,
                                    Toast.LENGTH_SHORT).show();
                            reloadAfterDefaultChange();
                        } else {
                            Toast.makeText(this,
                                    err != null ? err : "Could not update default number.",
                                    Toast.LENGTH_SHORT).show();
                        }
                    }));
                })
                .setNegativeButton(R.string.cancel, null)
                .create();
        LiquidGlassHelper.showGlassDialog(dialog);
    }

    private void reloadAfterDefaultChange() {
        dataChanged = true;
        setResult(RESULT_OK);
        loadContactAndHistory();
    }

    private void renderEmailCards(Contact c) {
        binding.emailCardsContainer.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(this);
        int cardBgRes = hasContactPhoto ? R.drawable.bg_detail_card_photo : R.drawable.bg_detail_card;
        for (Contact.EmailEntry entry : c.emails) {
            ItemDetailPhoneCardBinding card = ItemDetailPhoneCardBinding.inflate(
                    inflater, binding.emailCardsContainer, false);
            setCardBackgroundPreservingPadding(card.getRoot(), cardBgRes);
            card.tvPhoneLabel.setText(entry.label);
            card.tvPhoneNumber.setText(entry.address);
//            card.ivRecentStar.setVisibility(View.GONE);
            card.tvRecentBadge.setVisibility(View.GONE);
            card.ivPhoneQuickCall.setImageResource(R.drawable.ic_mail);
            IosAnimHelper.applySpringTouch(card.getRoot());
            card.getRoot().setOnClickListener(v -> {
                Intent mail = new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + Uri.encode(entry.address)));
                try {
                    startActivity(mail);
                } catch (Exception ignored) {
                }
            });
            binding.emailCardsContainer.addView(card.getRoot());
        }
    }

    private void loadCallHistory(Contact c) {
        callLogRepository.loadCallsForContact(c, items -> runOnUiThread(() -> {
            contactCallHistory = items;
            if (items.isEmpty()) {
                binding.tvHistoryCallType.setText(R.string.no_calls);
                binding.tvHistoryTimestamp.setText("");
                binding.tvHistorySimBadge.setVisibility(View.GONE);
                binding.tvHistoryDuration.setVisibility(View.GONE);
            } else {
                CallLogItem latest = items.get(0);
                binding.tvHistoryCallType.setText(describeCallType(latest.callType));
                binding.tvHistoryTimestamp.setText(
                        PhoneFormatUtils.formatDetailTimestamp(latest.dateMillis));
                SimSelector.bindSimBadge(binding.tvHistorySimBadge, latest.simSlot);
                binding.tvHistoryDuration.setVisibility(View.VISIBLE);
                binding.tvHistoryDuration.setText(
                        PhoneFormatUtils.formatDuration(latest.durationSeconds, latest.callType));
            }
        }));
    }

    private String describeCallType(int type) {
        return PhoneFormatUtils.describeCallType(type);
    }

    private void showFullCallHistoryDialog() {
        if (contactCallHistory == null || contactCallHistory.isEmpty()) {
            return;
        }
        int count = contactCallHistory.size();
        int[] types = new int[count];
        long[] dates = new long[count];
        long[] durations = new long[count];
        String[] numbers = new String[count];
        int[] simSlots = new int[count];
        for (int i = 0; i < count; i++) {
            CallLogItem item = contactCallHistory.get(i);
            numbers[i] = item.number;
            types[i] = item.callType;
            dates[i] = item.dateMillis;
            durations[i] = item.durationSeconds;
            simSlots[i] = item.simSlot;
        }
        Intent intent = new Intent(this, CallHistoryActivity.class);
        intent.putExtra(CallHistoryActivity.EXTRA_CONTACT_NAME, binding.tvDetailName.getText().toString());
        if (loadedContact != null && !TextUtils.isEmpty(loadedContact.photoUri)) {
            intent.putExtra(CallHistoryActivity.EXTRA_PHOTO_URI, loadedContact.photoUri);
        }
        intent.putExtra(CallHistoryActivity.EXTRA_CALL_TYPES, types);
        intent.putExtra(CallHistoryActivity.EXTRA_CALL_DATES, dates);
        intent.putExtra(CallHistoryActivity.EXTRA_CALL_DURATIONS, durations);
        intent.putExtra(CallHistoryActivity.EXTRA_CALL_NUMBERS, numbers);
        intent.putExtra(CallHistoryActivity.EXTRA_CALL_SIM_SLOTS, simSlots);
        startActivity(intent);
        IosAnimHelper.applyOpenTransition(this);
    }

    private void updateFavoriteButton() {
        boolean isFav = loadedContact != null
                && favoritesRepository != null
                && favoritesRepository.isContactFavorited(loadedContact);
        if (isFav) {
            binding.btnToggleFavorite.setText(R.string.remove_from_favorites);
        } else {
            binding.btnToggleFavorite.setText(R.string.add_to_favorites);
        }
    }

    private void handleToggleFavoriteClicked(@NonNull Contact contact) {
        List<Contact.PhoneEntry> validPhones = contact.getValidPhones();
        if (validPhones.isEmpty()) {
            Toast.makeText(this, R.string.toast_no_phone_number, Toast.LENGTH_SHORT).show();
            return;
        }
        if (validPhones.size() == 1) {
            Contact.PhoneEntry only = validPhones.get(0);
            boolean currentlyFav = favoritesRepository.isContactFavorited(contact);
            if (currentlyFav) {
                favoritesRepository.removeAllForContact(contact.id);
                contact.starred = false;
                contactsRepository.setContactStarred(contact.id, false, null);
            } else {
                favoritesRepository.addFavoriteNumber(contact.id, only.number, only.label);
                contact.starred = true;
                contactsRepository.setContactStarred(contact.id, true, null);
            }
            dataChanged = true;
            setResult(RESULT_OK);
            updateFavoriteButton();
            renderPhoneCards(contact);
            return;
        }
        showMultiNumberFavoritesDialog(contact, validPhones);
    }

    private boolean isPhoneEntryFavorite(
            @NonNull Contact contact,
            @NonNull Contact.PhoneEntry entry,
            boolean hasStoredEntries,
            @Nullable String primaryPhone) {
        if (favoritesRepository == null) {
            return false;
        }
        return favoritesRepository.isFavoriteNumber(contact.id, entry.number)
                || (!hasStoredEntries && contact.starred && TextUtils.equals(entry.number, primaryPhone));
    }

    private void showMultiNumberFavoritesDialog(
            @NonNull Contact contact,
            @NonNull List<Contact.PhoneEntry> validPhones) {
        boolean anyFav = favoritesRepository.isContactFavorited(contact);
        boolean hasStoredEntries = !favoritesRepository.getEntriesForContact(contact.id).isEmpty();
        String primaryPhone = contact.getPrimaryPhone();

        String[] items = new String[validPhones.size()];
        boolean[] checked = new boolean[validPhones.size()];
        for (int i = 0; i < validPhones.size(); i++) {
            Contact.PhoneEntry p = validPhones.get(i);
            items[i] = p.label + " • " + PhoneFormatUtils.formatPhoneDisplay(p.number);
            checked[i] = isPhoneEntryFavorite(contact, p, hasStoredEntries, primaryPhone);
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(anyFav ? R.string.manage_favorite_numbers : R.string.choose_numbers_for_favorites)
                .setMultiChoiceItems(items, checked, (d, which, isChecked) -> checked[which] = isChecked)
                .setPositiveButton(anyFav ? R.string.save : R.string.add, (d, w) -> {
                    List<Contact.PhoneEntry> desired = new java.util.ArrayList<>();
                    for (int i = 0; i < validPhones.size(); i++) {
                        if (checked[i]) {
                            desired.add(validPhones.get(i));
                        }
                    }
                    boolean nowHasAny = favoritesRepository.replaceContactFavorites(contact.id, desired);
                    contact.starred = nowHasAny;
                    contactsRepository.setContactStarred(contact.id, nowHasAny, null);
                    dataChanged = true;
                    setResult(RESULT_OK);
                    updateFavoriteButton();
                    renderPhoneCards(contact);
                })
                .setNegativeButton(R.string.cancel, null);

        if (anyFav) {
            builder.setNeutralButton(R.string.remove_all, (d, w) -> {
                favoritesRepository.removeAllForContact(contact.id);
                contact.starred = false;
                contactsRepository.setContactStarred(contact.id, false, null);
                dataChanged = true;
                setResult(RESULT_OK);
                updateFavoriteButton();
                renderPhoneCards(contact);
            });
        }

        LiquidGlassHelper.showGlassDialog(builder.create());
    }

    private String getActivePhone() {
        if (loadedContact != null && !TextUtils.isEmpty(loadedContact.getPrimaryPhone())) {
            return loadedContact.getPrimaryPhone();
        }
        return fallbackPhone == null ? "" : fallbackPhone;
    }

    private void samplePosterColors(String photoUri) {
        Glide.with(this)
                .asBitmap()
                .load(Uri.parse(photoUri))
                .signature(new ObjectKey(photoLoadVersion))
                .into(new CustomTarget<Bitmap>(160, 160) {
                    @Override
                    public void onResourceReady(@NonNull Bitmap resource,
                                                @Nullable Transition<? super Bitmap> transition) {
                        if (isDestroyed() || isFinishing() || binding == null) {
                            return;
                        }
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                            Bitmap softPoster = LiquidGlassHelper.createSoftPosterFallback(resource);
                            if (softPoster != null) {
                                binding.ivDetailPosterBlur.setImageBitmap(softPoster);
                            }
                        }
                        Palette.from(resource).generate(palette -> {
                            if (palette == null || isDestroyed() || isFinishing() || binding == null) {
                                return;
                            }
                            int fallback = ContextCompat.getColor(
                                    ContactDetailActivity.this, R.color.ios_detail_fallback_bottom);
                            int sampled = palette.getMutedColor(
                                    palette.getDominantColor(palette.getVibrantColor(fallback)));
                            posterScrimColor = ColorUtils.blendARGB(sampled, Color.BLACK, 0.45f);
                            applyPosterScrim(posterScrimColor);
                        });
                    }

                    @Override
                    public void onLoadCleared(@Nullable Drawable placeholder) {
                    }
                });
    }

    private void setupPosterScrollObserver() {
        posterScrollListener = () -> {
            if (hasContactPhoto && binding != null) {
                updatePosterCardBlurAndScrim();
            }
        };
        binding.detailScroll.getViewTreeObserver().addOnScrollChangedListener(posterScrollListener);
    }

    private void updatePosterCardBlurAndScrim() {
        if (binding == null || !hasContactPhoto) {
            return;
        }
        int rootHeight = binding.detailRoot.getHeight();
        if (rootHeight <= 0 || binding.cardCallHistory.getHeight() <= 0) {
            return;
        }
        float density = getResources().getDisplayMetrics().density;
        int cardTopInRoot = binding.detailContentColumn.getTop()
                + binding.cardCallHistory.getTop()
                - binding.detailScroll.getScrollY();
        float fadeStartPx = cardTopInRoot - 26f * density;
        float fadeEndPx = cardTopInRoot + 20f * density;
        float nextStart = Math.max(0.05f, Math.min(0.88f, fadeStartPx / rootHeight));
        float nextEnd = Math.max(nextStart + 0.05f, Math.min(0.96f, fadeEndPx / rootHeight));
        if (Math.abs(nextStart - posterFadeStart) > 0.002f || Math.abs(nextEnd - posterFadeEnd) > 0.002f) {
            posterFadeStart = nextStart;
            posterFadeEnd = nextEnd;
            binding.ivDetailPosterBlur.setFadeRange(posterFadeStart, posterFadeEnd);
            if (posterScrimDrawable != null) {
                posterScrimDrawable.updateRange(posterScrimColor, posterFadeStart, posterFadeEnd);
            }
        }
    }

    private void applyCardBackgrounds(boolean photoMode) {
        int cardBgRes = photoMode ? R.drawable.bg_detail_card_photo : R.drawable.bg_detail_card;
        setCardBackgroundPreservingPadding(binding.cardCallHistory, cardBgRes);
        setCardBackgroundPreservingPadding(binding.cardNotes, cardBgRes);
        setCardBackgroundPreservingPadding(binding.btnToggleFavorite, cardBgRes);
        setCardBackgroundPreservingPadding(binding.btnShareContact, cardBgRes);
        setCardBackgroundPreservingPadding(binding.btnBlockContact, cardBgRes);
    }

    private void setCardBackgroundPreservingPadding(View view, int bgRes) {
        if (view == null) {
            return;
        }
        int padL = view.getPaddingLeft();
        int padT = view.getPaddingTop();
        int padR = view.getPaddingRight();
        int padB = view.getPaddingBottom();
        view.setBackgroundResource(bgRes);
        view.setPadding(padL, padT, padR, padB);
    }

    private void applyPosterScrim(int baseColor) {
        if (posterScrimDrawable == null) {
            posterScrimDrawable = new PosterScrimDrawable(baseColor, posterFadeStart, posterFadeEnd);
            binding.detailPosterScrim.setBackground(posterScrimDrawable);
        } else {
            posterScrimDrawable.updateRange(baseColor, posterFadeStart, posterFadeEnd);
        }
    }

    private static final class PosterScrimDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int baseColor;
        private float startFraction;
        private float endFraction;
        private int lastHeight = -1;
        private boolean dirty = true;

        PosterScrimDrawable(int baseColor, float startFraction, float endFraction) {
            this.baseColor = baseColor;
            this.startFraction = startFraction;
            this.endFraction = endFraction;
        }

        void updateRange(int baseColor, float startFraction, float endFraction) {
            if (this.baseColor != baseColor
                    || Math.abs(this.startFraction - startFraction) > 0.002f
                    || Math.abs(this.endFraction - endFraction) > 0.002f) {
                this.baseColor = baseColor;
                this.startFraction = startFraction;
                this.endFraction = endFraction;
                this.dirty = true;
                invalidateSelf();
            }
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect b = getBounds();
            int h = b.height();
            if (b.width() <= 0 || h <= 0) {
                return;
            }
            if (dirty || lastHeight != h) {
                lastHeight = h;
                dirty = false;
                int clear = ColorUtils.setAlphaComponent(baseColor, 0);
                int soft = ColorUtils.setAlphaComponent(baseColor, 108);
                int cardTint = ColorUtils.setAlphaComponent(baseColor, 158);
                int deep = ColorUtils.setAlphaComponent(baseColor, 188);
                float mid = Math.min(0.98f, (startFraction + endFraction) * 0.5f);
                paint.setShader(new LinearGradient(
                        0f, b.top, 0f, b.bottom,
                        new int[]{clear, clear, soft, cardTint, deep},
                        new float[]{0f, startFraction, mid, endFraction, 1f},
                        Shader.TileMode.CLAMP));
            }
            canvas.drawRect(b, paint);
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
        @SuppressWarnings("deprecation")
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    private void applyDefaultGradient() {
        int top = ContextCompat.getColor(this, R.color.ios_detail_fallback_top);
        int mid = ContextCompat.getColor(this, R.color.ios_detail_fallback_mid);
        int bottom = ContextCompat.getColor(this, R.color.ios_detail_fallback_bottom);
        int glow = ContextCompat.getColor(this, R.color.ios_detail_fallback_glow);
        LiquidGlassHelper.applyDetailGradient(binding.detailRoot, top, mid, bottom, glow);
    }

    private void setupBottomBar() {
        binding.tabFavorites.setVisibility(isClassicMode ? View.VISIBLE : View.GONE);
        binding.tvTabCalls.setText(isClassicMode ? R.string.tab_recents : R.string.tab_calls);
        binding.btnBottomSearch.setVisibility(isClassicMode ? View.GONE : View.VISIBLE);

        ViewGroup.MarginLayoutParams lp =
                (ViewGroup.MarginLayoutParams) binding.bottomPillBar.getLayoutParams();
        int endMargin = isClassicMode ? 0 : (int) (12 * getResources().getDisplayMetrics().density);
        if (lp.getMarginEnd() != endMargin) {
            lp.setMarginEnd(endMargin);
            binding.bottomPillBar.setLayoutParams(lp);
        }

        if (!isClassicMode && "FAVORITES".equals(activeTab)) {
            activeTab = "CALLS";
        }

        IosAnimHelper.applySpringTouch(binding.tabFavorites);
        IosAnimHelper.applySpringTouch(binding.tabCalls);
        IosAnimHelper.applySpringTouch(binding.tabContacts);
        IosAnimHelper.applySpringTouch(binding.tabKeypad);
        IosAnimHelper.applySpringTouch(binding.btnBottomSearch);

        binding.tabFavorites.setOnClickListener(v -> finishWithTab("FAVORITES"));
        binding.tabCalls.setOnClickListener(v -> finishWithTab("CALLS"));
        binding.tabContacts.setOnClickListener(v -> finishWithTab("CONTACTS"));
        binding.tabKeypad.setOnClickListener(v -> finishWithTab("KEYPAD"));
        binding.btnBottomSearch.setOnClickListener(v -> finishWithSearch());

        binding.tabsRow.addOnLayoutChangeListener((v, left, top, right, bottom,
                                                   oldLeft, oldTop, oldRight, oldBottom) -> {
            if ((right - left) != (oldRight - oldLeft)) {
                updateBottomTabIndicator();
            }
        });
        binding.tabsRow.post(this::updateBottomTabIndicator);
    }

    private void updateBottomTabIndicator() {
        if (binding == null) {
            return;
        }
        int tabCount = isClassicMode ? 4 : 3;
        int visualIndex;
        if (isClassicMode) {
            if ("FAVORITES".equals(activeTab)) {
                visualIndex = 0;
            } else if ("CALLS".equals(activeTab)) {
                visualIndex = 1;
            } else if ("CONTACTS".equals(activeTab)) {
                visualIndex = 2;
            } else {
                visualIndex = 3;
            }
        } else {
            if ("CALLS".equals(activeTab) || "FAVORITES".equals(activeTab)) {
                visualIndex = 0;
            } else if ("CONTACTS".equals(activeTab)) {
                visualIndex = 1;
            } else {
                visualIndex = 2;
            }
        }

        int totalWidth = binding.tabsRow.getWidth();
        if (totalWidth > 0) {
            int tabWidth = totalWidth / tabCount;
            ViewGroup.LayoutParams lp = binding.tabActiveIndicator.getLayoutParams();
            if (lp.width != tabWidth) {
                lp.width = tabWidth;
                binding.tabActiveIndicator.setLayoutParams(lp);
            }
            binding.tabActiveIndicator.setTranslationX(visualIndex * tabWidth);
        }

        int blue = ContextCompat.getColor(this, R.color.ios_detail_blue);
        int white = ContextCompat.getColor(this, R.color.white);

        binding.ivTabFavorites.setColorFilter("FAVORITES".equals(activeTab) ? blue : white);
        binding.tvTabFavorites.setTextColor("FAVORITES".equals(activeTab) ? blue : white);

        binding.ivTabCalls.setColorFilter("CALLS".equals(activeTab) ? blue : white);
        binding.tvTabCalls.setTextColor("CALLS".equals(activeTab) ? blue : white);

        binding.ivTabContacts.setColorFilter("CONTACTS".equals(activeTab) ? blue : white);
        binding.tvTabContacts.setTextColor("CONTACTS".equals(activeTab) ? blue : white);

        binding.ivTabKeypad.setColorFilter("KEYPAD".equals(activeTab) ? blue : white);
        binding.tvTabKeypad.setTextColor("KEYPAD".equals(activeTab) ? blue : white);
    }

    private void finishWithTab(String tabName) {
        if (isEditingNotes) {
            commitNotesEdit();
            hideKeyboard();
        }
        Intent result = new Intent();
        result.putExtra(EXTRA_SELECTED_TAB, tabName);
        setResult(RESULT_OK, result);
        finish();
        IosAnimHelper.applyCloseTransition(this);
    }

    private void finishWithSearch() {
        if (isEditingNotes) {
            commitNotesEdit();
            hideKeyboard();
        }
        Intent result = new Intent();
        result.putExtra(EXTRA_OPEN_SEARCH, true);
        setResult(RESULT_OK, result);
        finish();
        IosAnimHelper.applyCloseTransition(this);
    }

    private void setupWhatsappPopover() {
        whatsappPopoverHelper = LiquidMorphPopoverHelper.attach(
                binding.whatsappPopoverScrim,
                binding.whatsappPopoverCard,
                binding.btnActionVideo);
        whatsappPopoverHelper.setBackdropSource(binding.detailScroll);

        binding.whatsappPopoverScrim.setOnClickListener(v -> dismissWhatsappPopover());
        binding.whatsappPopoverCard.setOnClickListener(v -> {
            // Consume clicks inside popover card so scrim does not dismiss it.
        });
        binding.rowWaChat.setOnClickListener(v -> {
            dismissWhatsappPopover();
            launchWhatsAppAction(ExternalAppActionHelper.ActionCategory.MESSAGE);
        });
        binding.rowWaAudioCall.setOnClickListener(v -> {
            dismissWhatsappPopover();
            launchWhatsAppAction(ExternalAppActionHelper.ActionCategory.CALL);
        });
        binding.rowWaVideoCall.setOnClickListener(v -> {
            dismissWhatsappPopover();
            launchWhatsAppAction(ExternalAppActionHelper.ActionCategory.VIDEO);
        });
    }

    private void showWhatsappPopover() {
        if (whatsappPopoverHelper == null) {
            return;
        }
        String num = getActivePhone();
        String formatted = PhoneFormatUtils.formatPhoneDisplay(num);
        binding.tvWhatsappPopoverNumber.setText(
                TextUtils.isEmpty(formatted) ? getString(R.string.app_whatsapp) : formatted);

        float density = getResources().getDisplayMetrics().density;
        int[] rootLoc = new int[2];
        int[] anchorLoc = new int[2];
        binding.getRoot().getLocationInWindow(rootLoc);
        binding.btnActionVideo.getLocationInWindow(anchorLoc);

        int scrimWidth = binding.getRoot().getWidth();
        if (scrimWidth <= 0) {
            scrimWidth = getResources().getDisplayMetrics().widthPixels;
        }
        int scrimHeight = binding.getRoot().getHeight();
        if (scrimHeight <= 0) {
            scrimHeight = getResources().getDisplayMetrics().heightPixels;
        }
        int horizMargin = getResources().getDimensionPixelSize(R.dimen.ios_screen_horizontal_padding);
        int cardWidth = binding.whatsappPopoverCard.getLayoutParams().width;
        if (cardWidth <= 0) {
            cardWidth = Math.round(236 * density);
        }
        binding.whatsappPopoverCard.measure(
                View.MeasureSpec.makeMeasureSpec(cardWidth, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(scrimHeight, View.MeasureSpec.AT_MOST));
        int cardHeight = binding.whatsappPopoverCard.getMeasuredHeight();
        if (cardHeight <= 0) {
            cardHeight = Math.round(168 * density);
        }
        int anchorCenterX = (anchorLoc[0] - rootLoc[0]) + binding.btnActionVideo.getWidth() / 2;
        int anchorTop = anchorLoc[1] - rootLoc[1];
        int anchorBottom = anchorTop + binding.btnActionVideo.getHeight();
        int leftMargin = Math.max(horizMargin, Math.min(scrimWidth - horizMargin - cardWidth, anchorCenterX - cardWidth / 2));
        int gap = Math.round(10 * density);
        int topMargin = anchorBottom + gap;
        if (topMargin + cardHeight > scrimHeight - horizMargin) {
            topMargin = Math.max(horizMargin, anchorTop - gap - cardHeight);
        }

        RelativeLayout.LayoutParams lp = (RelativeLayout.LayoutParams) binding.whatsappPopoverCard.getLayoutParams();
        lp.leftMargin = leftMargin;
        lp.topMargin = Math.max(horizMargin, topMargin);
        binding.whatsappPopoverCard.setLayoutParams(lp);

        whatsappPopoverHelper.show();
    }

    private void dismissWhatsappPopover() {
        if (whatsappPopoverHelper != null && whatsappPopoverHelper.isShowingOrOpening()) {
            whatsappPopoverHelper.dismiss();
        }
    }

    private void launchWhatsAppAction(ExternalAppActionHelper.ActionCategory category) {
        int pickerTitle = category == ExternalAppActionHelper.ActionCategory.MESSAGE
                ? R.string.choose_number_to_message
                : R.string.choose_number_to_call;
        if (loadedContact != null) {
            ContactActionHelper.resolveNumber(
                    this,
                    loadedContact,
                    fallbackPhone,
                    pickerTitle,
                    this::reloadAfterDefaultChange,
                    chosen -> ExternalAppActionHelper.performWhatsAppCallAction(this, category, contactId, chosen));
        } else {
            String num = getActivePhone();
            ExternalAppActionHelper.performWhatsAppCallAction(this, category, contactId, num);
        }
    }

    private void setupUnblockPopover() {
        unblockPopoverHelper = LiquidMorphPopoverHelper.attach(
                binding.unblockPopoverScrim,
                binding.unblockPopoverCard,
                binding.btnDetailBlockedBadge);
        unblockPopoverHelper.setCardCornerRadiusDp(26f);
        unblockPopoverHelper.setSpringParams(2800f, 0.90f, 3200f, 0.95f);
        unblockPopoverHelper.setCustomAnchorColors(
                ContextCompat.getColor(this, R.color.glass_red_top),
                ContextCompat.getColor(this, R.color.glass_red_bottom),
                ContextCompat.getColor(this, R.color.glass_red_rim),
                ContextCompat.getColor(this, R.color.glass_rim_mid),
                ContextCompat.getColor(this, R.color.glass_red_rim));

        binding.unblockPopoverScrim.setOnClickListener(v -> dismissUnblockPopover());
        IosAnimHelper.applySpringTouch(binding.unblockPopoverCard);
        binding.unblockPopoverCard.setOnClickListener(v -> {
            dismissUnblockPopover();
            showUnblockConfirmDialog();
        });
    }

    private void showUnblockPopover() {
        if (unblockPopoverHelper == null || binding.btnDetailBlockedBadge.getVisibility() != View.VISIBLE) {
            return;
        }
        float density = getResources().getDisplayMetrics().density;
        int[] rootLoc = new int[2];
        int[] anchorLoc = new int[2];
        binding.getRoot().getLocationInWindow(rootLoc);
        binding.btnDetailBlockedBadge.getLocationInWindow(anchorLoc);

        int scrimWidth = binding.getRoot().getWidth();
        if (scrimWidth <= 0) {
            scrimWidth = getResources().getDisplayMetrics().widthPixels;
        }
        int scrimHeight = binding.getRoot().getHeight();
        if (scrimHeight <= 0) {
            scrimHeight = getResources().getDisplayMetrics().heightPixels;
        }

        binding.unblockPopoverCard.measure(
                View.MeasureSpec.makeMeasureSpec(scrimWidth, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(scrimHeight, View.MeasureSpec.AT_MOST));
        int cardWidth = Math.max(binding.unblockPopoverCard.getMeasuredWidth(), Math.round(206 * density));
        int cardHeight = Math.max(binding.unblockPopoverCard.getMeasuredHeight(), Math.round(52 * density));

        int horizMargin = getResources().getDimensionPixelSize(R.dimen.ios_screen_horizontal_padding);
        int anchorCenterX = (anchorLoc[0] - rootLoc[0]) + binding.btnDetailBlockedBadge.getWidth() / 2;
        int anchorBottom = (anchorLoc[1] - rootLoc[1]) + binding.btnDetailBlockedBadge.getHeight();
        int leftMargin = Math.max(horizMargin, Math.min(scrimWidth - horizMargin - cardWidth, anchorCenterX - cardWidth / 2));
        int topMargin = Math.max(horizMargin, Math.min(scrimHeight - horizMargin - cardHeight, anchorBottom + Math.round(8 * density)));

        RelativeLayout.LayoutParams lp =
                (RelativeLayout.LayoutParams) binding.unblockPopoverCard.getLayoutParams();
        lp.leftMargin = leftMargin;
        lp.topMargin = topMargin;
        binding.unblockPopoverCard.setLayoutParams(lp);

        unblockPopoverHelper.show();
    }

    private void dismissUnblockPopover() {
        if (unblockPopoverHelper != null && unblockPopoverHelper.isShowingOrOpening()) {
            unblockPopoverHelper.dismiss();
        }
    }

    private void setupBlockConfirmDialog() {
        IosAnimHelper.applySpringTouch(binding.btnBlockConfirmCancel);
        IosAnimHelper.applySpringTouch(binding.btnBlockConfirmOk);
        binding.blockConfirmScrim.setOnClickListener(v -> dismissBlockConfirmDialog());
        binding.blockConfirmCard.setOnClickListener(v -> {
            // Consume clicks inside dialog card so scrim does not dismiss it.
        });
        binding.btnBlockConfirmCancel.setOnClickListener(v -> dismissBlockConfirmDialog());
        binding.btnBlockConfirmOk.setOnClickListener(v -> {
            boolean unblockMode = isUnblockConfirmMode;
            dismissBlockConfirmDialog();
            if (unblockMode) {
                unblockCurrentContact();
            } else {
                blockCurrentContact();
            }
        });
    }

    private void showBlockConfirmDialog() {
        showConfirmDialog(false);
    }

    private void showUnblockConfirmDialog() {
        showConfirmDialog(true);
    }

    private void showConfirmDialog(boolean unblockMode) {
        if (binding == null || isBlockConfirmVisible) {
            return;
        }
        isBlockConfirmVisible = true;
        isUnblockConfirmMode = unblockMode;
        if (unblockMode) {
            binding.tvBlockConfirmMsg.setText(R.string.unblock_contact_confirm_msg);
            binding.btnBlockConfirmOk.setText(R.string.unblock_confirm_action);
            binding.btnBlockConfirmOk.setTextColor(Color.WHITE);
            binding.btnBlockConfirmOk.setBackgroundResource(R.drawable.bg_glass_primary_pill);
        } else {
            binding.tvBlockConfirmMsg.setText(R.string.block_contact_confirm_msg);
            binding.btnBlockConfirmOk.setText(R.string.block_contact);
            binding.btnBlockConfirmOk.setTextColor(0xFFFF6961);
            binding.btnBlockConfirmOk.setBackgroundResource(R.drawable.bg_detail_glass_modal_btn);
        }
        binding.blockConfirmScrim.animate().cancel();
        binding.blockConfirmCard.animate().cancel();
        binding.blockConfirmScrim.setVisibility(View.VISIBLE);
        binding.blockConfirmScrim.setAlpha(0f);
        binding.blockConfirmCard.setAlpha(0f);
        binding.blockConfirmCard.setScaleX(0.90f);
        binding.blockConfirmCard.setScaleY(0.90f);

        binding.blockConfirmScrim.animate()
                .alpha(1f)
                .setDuration(180)
                .setInterpolator(new DecelerateInterpolator(1.4f))
                .start();
        binding.blockConfirmCard.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(240)
                .setInterpolator(new OvershootInterpolator(1.1f))
                .start();
    }

    private void dismissBlockConfirmDialog() {
        if (binding == null || !isBlockConfirmVisible) {
            return;
        }
        isBlockConfirmVisible = false;
        binding.blockConfirmScrim.animate().cancel();
        binding.blockConfirmCard.animate().cancel();
        binding.blockConfirmScrim.animate()
                .alpha(0f)
                .setDuration(150)
                .withEndAction(() -> {
                    if (binding != null && !isBlockConfirmVisible) {
                        binding.blockConfirmScrim.setVisibility(View.GONE);
                    }
                })
                .start();
        binding.blockConfirmCard.animate()
                .alpha(0f)
                .scaleX(0.92f)
                .scaleY(0.92f)
                .setDuration(150)
                .setInterpolator(new DecelerateInterpolator(1.4f))
                .start();
    }

    private void updateBlockedUiState() {
        if (binding == null) {
            return;
        }
        boolean isProfile = loadedContact != null && ContactsContract.isProfileId(loadedContact.id);
        boolean canBlock = !isProfile
                && ((loadedContact != null && loadedContact.id > 0) || !TextUtils.isEmpty(getActivePhone()));
        binding.btnBlockContact.setVisibility(canBlock ? View.VISIBLE : View.GONE);

        isContactBlocked = canBlock && blockedNumbersRepository.isContactBlocked(loadedContact, fallbackPhone);
        binding.btnDetailBlockedBadge.setVisibility(isContactBlocked ? View.VISIBLE : View.GONE);
        binding.btnBlockContact.setText(isContactBlocked ? R.string.unblock_contact : R.string.block_contact);

        ViewGroup.MarginLayoutParams nameLp =
                (ViewGroup.MarginLayoutParams) binding.tvDetailName.getLayoutParams();
        int desiredTop = isContactBlocked
                ? Math.round(8 * getResources().getDisplayMetrics().density)
                : getResources().getDimensionPixelSize(R.dimen.detail_name_top_margin);
        if (nameLp.topMargin != desiredTop) {
            nameLp.topMargin = desiredTop;
            binding.tvDetailName.setLayoutParams(nameLp);
        }
    }

    private void blockCurrentContact() {
        if (blockedNumbersRepository == null) {
            return;
        }
        blockedNumbersRepository.blockContact(loadedContact, fallbackPhone);
        dataChanged = true;
        updateBlockedUiState();
        Toast.makeText(this, R.string.contact_blocked_toast, Toast.LENGTH_SHORT).show();
    }

    private void unblockCurrentContact() {
        if (blockedNumbersRepository == null) {
            return;
        }
        blockedNumbersRepository.unblockContact(loadedContact, fallbackPhone);
        dataChanged = true;
        updateBlockedUiState();
        Toast.makeText(this, R.string.contact_unblocked_toast, Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onDestroy() {
        photoExecutor.shutdownNow();
        if (posterScrollListener != null && binding != null
                && binding.detailScroll.getViewTreeObserver().isAlive()) {
            binding.detailScroll.getViewTreeObserver().removeOnScrollChangedListener(posterScrollListener);
            posterScrollListener = null;
        }
        if (whatsappPopoverHelper != null) {
            whatsappPopoverHelper.release();
            whatsappPopoverHelper = null;
        }
        if (unblockPopoverHelper != null) {
            unblockPopoverHelper.release();
            unblockPopoverHelper = null;
        }
        super.onDestroy();
    }

    private void finishWithResult() {
        if (dataChanged) {
            setResult(RESULT_OK);
        }
        finish();
        IosAnimHelper.applyCloseTransition(this);
    }
}
