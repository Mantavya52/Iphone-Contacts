package com.example.iphonecontacts.ui.detail;

import android.content.ClipData;
import android.content.ClipboardManager;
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
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.inputmethod.InputMethodManager;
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
import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.data.model.MyCard;
import com.example.iphonecontacts.data.repository.MyCardRepository;
import com.example.iphonecontacts.databinding.ActivityMyCardBinding;
import com.example.iphonecontacts.databinding.ItemMyCardInfoCardBinding;
import com.example.iphonecontacts.util.ContactPhotoUtils;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.LiquidGlassHelper;
import com.example.iphonecontacts.util.PhoneFormatUtils;
import com.example.iphonecontacts.util.VCardHelper;

import java.io.File;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Dedicated "My Card" screen displaying only the user's own personal details
 * (name, pronouns, company, phone numbers, emails, address, birthday, notes, and share option),
 * matching iOS Contacts without mixing with any other device contact.
 */
public class MyCardActivity extends AppCompatActivity {

    public static final String EXTRA_ACTIVE_TAB = "extra_active_tab";
    public static final String EXTRA_SELECTED_TAB = "extra_selected_tab";
    public static final String EXTRA_OPEN_SEARCH = "extra_open_search";

    private static final String PREFS_NAME = "iphone_contacts_prefs";
    private static final String KEY_CALL_LAYOUT_MODE = "call_layout_mode";

    private ActivityMyCardBinding binding;
    private MyCardRepository myCardRepository;
    private MyCard loadedCard = new MyCard();

    private String activeTab = "CONTACTS";
    private boolean isClassicMode = true;
    private boolean dataChanged = false;
    private boolean hasPlayedEntrance = false;
    private boolean isEditingNotes = false;
    private int lastScrollTopPad = 0;
    private int lastImeBottom = 0;
    private boolean hasCardPhoto = false;
    private int posterScrimColor = Color.BLACK;
    private float posterFadeStart = 0.54f;
    private float posterFadeEnd = 0.65f;
    private PosterScrimDrawable posterScrimDrawable;
    private ViewTreeObserver.OnScrollChangedListener posterScrollListener;
    private final ExecutorService photoExecutor = Executors.newSingleThreadExecutor();

    private final ActivityResultLauncher<Intent> editLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK) {
                    dataChanged = true;
                    loadMyCard();
                }
            });

    private final ActivityResultLauncher<String> photoPickerLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) {
                    handlePickedPhoto(uri);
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
        binding = ActivityMyCardBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        myCardRepository = MyCardRepository.getInstance(this);

        String passedTab = getIntent().getStringExtra(EXTRA_ACTIVE_TAB);
        if (!TextUtils.isEmpty(passedTab)) {
            activeTab = passedTab;
        }
        String savedMode = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .getString(KEY_CALL_LAYOUT_MODE, "CLASSIC");
        isClassicMode = !"UNIFIED".equals(savedMode);

        LiquidGlassHelper.applySpecularAvatarRing(binding.myCardAvatarRing);
        setupInsets();
        setupBottomBar();
        setupPosterScrollObserver();
        setupListeners();
        applyDefaultGradient();
        loadMyCard();

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (isEditingNotes) {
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
            binding.myCardTopBar.setPadding(
                    sys.left + horizPad,
                    sys.top + topBarPad + extraTop,
                    sys.right + horizPad,
                    topBarPad);
            int scrollTopPad = sys.top + extraTop
                    + getResources().getDimensionPixelSize(R.dimen.detail_scroll_top_padding);
            lastScrollTopPad = scrollTopPad;
            int baseBottom = sys.bottom + getResources().getDimensionPixelSize(R.dimen.ios_list_bottom_clearance);
            int imeBottom = ime.bottom + getResources().getDimensionPixelSize(R.dimen.ios_screen_horizontal_padding);
            int scrollBottomPad = Math.max(baseBottom, imeBottom);
            binding.myCardScroll.setPadding(sys.left, scrollTopPad, sys.right, scrollBottomPad);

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
        IosAnimHelper.applySpringTouch(binding.btnMyCardBack);
        IosAnimHelper.applySpringTouch(binding.btnMyCardEdit);
        IosAnimHelper.applySpringTouch(binding.myCardAvatarFrame);
        IosAnimHelper.applySpringTouch(binding.tvAddPhoto);
        IosAnimHelper.applySpringTouch(binding.btnSetupMyCard);
        IosAnimHelper.applySpringTouch(binding.cardAddress);
        IosAnimHelper.applySpringTouch(binding.cardBirthday);
        IosAnimHelper.applySpringTouch(binding.btnShareMyCard);

        binding.btnMyCardBack.setOnClickListener(v -> {
            if (isEditingNotes) {
                commitNotesEdit();
                hideKeyboard();
            }
            finishWithResult();
        });

        binding.btnMyCardEdit.setOnClickListener(v -> {
            if (isEditingNotes) {
                finishNotesEditing();
                return;
            }
            openEditScreen();
        });

        binding.btnSetupMyCard.setOnClickListener(v -> openEditScreen());
        binding.myCardAvatarFrame.setOnClickListener(v -> photoPickerLauncher.launch("image/*"));
        binding.tvAddPhoto.setOnClickListener(v -> photoPickerLauncher.launch("image/*"));

        binding.cardAddress.setOnClickListener(v -> {
            String formatted = loadedCard.getFormattedAddress();
            if (!TextUtils.isEmpty(formatted)) {
                copyToClipboard(getString(R.string.copy_address), formatted);
            }
        });

        binding.cardBirthday.setOnClickListener(v -> {
            String formatted = loadedCard.getFormattedBirthday();
            if (!TextUtils.isEmpty(formatted)) {
                copyToClipboard(getString(R.string.label_birthday), formatted);
            }
        });

        binding.cardNotes.setOnClickListener(v -> startNotesEditing());
        binding.tvMyCardNotes.setOnClickListener(v -> startNotesEditing());
        binding.tvMyCardNotes.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                enterNotesEditMode();
            } else {
                commitNotesEdit();
            }
        });

        binding.btnShareMyCard.setOnClickListener(v -> {
            if (isEditingNotes) {
                finishNotesEditing();
            }
            if (loadedCard == null || !loadedCard.hasAnyDetails()) {
                Toast.makeText(this, R.string.toast_my_card_empty_share, Toast.LENGTH_SHORT).show();
                return;
            }
            VCardHelper.shareMyCard(this, loadedCard);
        });
    }

    private void openEditScreen() {
        Intent intent = new Intent(this, EditMyCardActivity.class);
        editLauncher.launch(intent);
        IosAnimHelper.applyOpenTransition(this);
    }

    private void loadMyCard() {
        loadedCard = myCardRepository.loadMyCard();
        bindMyCard(loadedCard);
    }

    private void bindMyCard(@NonNull MyCard card) {
        String displayName = card.getDisplayName();
        String primaryPhone = card.getPrimaryPhone();
        String headerName;
        if (!TextUtils.isEmpty(displayName)) {
            headerName = displayName;
        } else if (!TextUtils.isEmpty(primaryPhone)) {
            headerName = PhoneFormatUtils.formatPhoneDisplay(primaryPhone);
        } else {
            headerName = getString(R.string.my_card);
        }
        binding.tvMyCardName.setText(headerName);

        String pronouns = card.pronouns == null ? "" : card.pronouns.trim();
        if (!TextUtils.isEmpty(pronouns)) {
            binding.tvMyCardPronouns.setText(pronouns);
            binding.tvMyCardPronouns.setVisibility(View.VISIBLE);
        } else {
            binding.tvMyCardPronouns.setVisibility(View.GONE);
        }

        String company = card.company == null ? "" : card.company.trim();
        if (!TextUtils.isEmpty(company)) {
            binding.tvMyCardCompany.setText(company);
            binding.tvMyCardCompany.setVisibility(View.VISIBLE);
        } else {
            binding.tvMyCardCompany.setVisibility(View.GONE);
        }

        String initials = card.getInitials();
        binding.tvMyCardInitials.setText(
                TextUtils.isEmpty(initials) ? getString(R.string.my_card_initials) : initials);

        File photoFile = TextUtils.isEmpty(card.photoPath) ? null : new File(card.photoPath);
        boolean hasPhoto = photoFile != null && photoFile.exists();
        hasCardPhoto = hasPhoto;
        applyCardBackgrounds(hasPhoto);

        if (hasPhoto) {
            binding.myCardAvatarFrame.setVisibility(View.GONE);
            binding.tvAddPhoto.setVisibility(View.GONE);
            binding.posterSpacer.setVisibility(View.VISIBLE);
            updatePosterSpacerHeight();
            binding.ivPosterBackdrop.setVisibility(View.VISIBLE);
            binding.ivPosterBlur.setVisibility(View.VISIBLE);
            binding.posterScrim.setVisibility(View.VISIBLE);
            posterScrimColor = Color.BLACK;
            applyPosterScrim(posterScrimColor);

            Glide.with(this)
                    .load(photoFile)
                    .signature(new ObjectKey(card.photoUpdatedAt))
                    .format(DecodeFormat.PREFER_ARGB_8888)
                    .centerCrop()
                    .into(binding.ivPosterBackdrop);

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Glide.with(this)
                        .load(photoFile)
                        .signature(new ObjectKey(card.photoUpdatedAt))
                        .format(DecodeFormat.PREFER_ARGB_8888)
                        .centerCrop()
                        .into(binding.ivPosterBlur);
                LiquidGlassHelper.applyBackdropBlur(binding.ivPosterBlur, true, 40f);
            }
            samplePosterColors(photoFile, card.photoUpdatedAt);
            binding.myCardScroll.post(this::updatePosterCardBlurAndScrim);
        } else {
            binding.posterSpacer.setVisibility(View.GONE);
            binding.myCardAvatarFrame.setVisibility(View.VISIBLE);
            binding.tvAddPhoto.setVisibility(View.VISIBLE);
            binding.ivPosterBackdrop.setVisibility(View.GONE);
            binding.ivPosterBlur.setVisibility(View.GONE);
            LiquidGlassHelper.applyBackdropBlur(binding.ivPosterBlur, false, 0f);
            binding.posterScrim.setVisibility(View.GONE);
            applyDefaultGradient();
        }

        boolean hasAny = card.hasAnyDetails();
        binding.cardEmptySetup.setVisibility(hasAny ? View.GONE : View.VISIBLE);
        binding.spacerBeforeCards.setVisibility(hasAny ? View.VISIBLE : View.GONE);

        renderPhoneCards(card);
        renderEmailCards(card);

        if (card.hasAddress()) {
            binding.tvMyCardAddress.setText(card.getFormattedAddress());
            binding.cardAddress.setVisibility(View.VISIBLE);
        } else {
            binding.cardAddress.setVisibility(View.GONE);
        }

        if (card.hasBirthday()) {
            binding.tvMyCardBirthday.setText(card.getFormattedBirthday());
            binding.cardBirthday.setVisibility(View.VISIBLE);
        } else {
            binding.cardBirthday.setVisibility(View.GONE);
        }

        binding.tvMyCardNotes.setText(card.notes == null ? "" : card.notes);
        binding.btnShareMyCard.setAlpha(hasAny ? 1f : 0.55f);
        updateEditButtonLabel();

        if (!hasPlayedEntrance) {
            hasPlayedEntrance = true;
            IosAnimHelper.animateEntranceStagger(
                    hasPhoto ? binding.tvMyCardName : binding.myCardAvatarFrame,
                    hasPhoto ? binding.phoneCardsContainer : binding.tvAddPhoto,
                    hasPhoto ? binding.cardNotes : binding.tvMyCardName,
                    hasPhoto ? binding.btnShareMyCard : binding.cardNotes);
        }
    }

    private void renderPhoneCards(@NonNull MyCard card) {
        binding.phoneCardsContainer.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(this);
        int cardBgRes = hasCardPhoto ? R.drawable.bg_detail_card_photo : R.drawable.bg_detail_card;
        List<Contact.PhoneEntry> phones = card.getValidPhones();
        for (Contact.PhoneEntry entry : phones) {
            ItemMyCardInfoCardBinding item = ItemMyCardInfoCardBinding.inflate(
                    inflater, binding.phoneCardsContainer, false);
            setCardBackgroundPreservingPadding(item.getRoot(), cardBgRes);
            item.tvInfoLabel.setText(entry.label);
            item.tvInfoBadge.setVisibility(entry.isDefault ? View.VISIBLE : View.GONE);
            item.tvInfoValue.setText(PhoneFormatUtils.formatPhoneDisplay(entry.number));
            IosAnimHelper.applySpringTouch(item.getRoot());
            item.getRoot().setOnClickListener(v ->
                    copyToClipboard(getString(R.string.copy_number), entry.number));
            binding.phoneCardsContainer.addView(item.getRoot());
        }
    }

    private void renderEmailCards(@NonNull MyCard card) {
        binding.emailCardsContainer.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(this);
        int cardBgRes = hasCardPhoto ? R.drawable.bg_detail_card_photo : R.drawable.bg_detail_card;
        List<Contact.EmailEntry> emails = card.getValidEmails();
        for (Contact.EmailEntry entry : emails) {
            ItemMyCardInfoCardBinding item = ItemMyCardInfoCardBinding.inflate(
                    inflater, binding.emailCardsContainer, false);
            setCardBackgroundPreservingPadding(item.getRoot(), cardBgRes);
            item.tvInfoLabel.setText(entry.label);
            item.tvInfoBadge.setVisibility(View.GONE);
            item.tvInfoValue.setText(entry.address);
            IosAnimHelper.applySpringTouch(item.getRoot());
            item.getRoot().setOnClickListener(v ->
                    copyToClipboard(getString(R.string.copy_email), entry.address));
            binding.emailCardsContainer.addView(item.getRoot());
        }
    }

    private void copyToClipboard(String label, String text) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null || TextUtils.isEmpty(text)) {
            return;
        }
        cm.setPrimaryClip(ClipData.newPlainText(label, text));
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show();
        }
    }

    private void handlePickedPhoto(@NonNull Uri uri) {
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
            boolean saved = myCardRepository.updatePhoto(photoBytes);
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing()) {
                    return;
                }
                if (saved) {
                    dataChanged = true;
                    loadMyCard();
                } else {
                    Toast.makeText(this, R.string.toast_image_load_failed, Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void startNotesEditing() {
        binding.tvMyCardNotes.setFocusable(true);
        binding.tvMyCardNotes.setFocusableInTouchMode(true);
        binding.tvMyCardNotes.requestFocus();
        if (binding.tvMyCardNotes.getText() != null) {
            binding.tvMyCardNotes.setSelection(binding.tvMyCardNotes.getText().length());
        }
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.showSoftInput(binding.tvMyCardNotes, InputMethodManager.SHOW_IMPLICIT);
        }
    }

    private void enterNotesEditMode() {
        isEditingNotes = true;
        updateEditButtonLabel();
        binding.myCardScroll.post(() -> {
            if (binding != null) {
                binding.myCardScroll.smoothScrollTo(0, binding.cardNotes.getTop());
            }
        });
    }

    private void finishNotesEditing() {
        binding.tvMyCardNotes.clearFocus();
        binding.tvMyCardNotes.setFocusable(false);
        binding.tvMyCardNotes.setFocusableInTouchMode(false);
        binding.myCardRoot.requestFocus();
        hideKeyboard();
        commitNotesEdit();
    }

    private void commitNotesEdit() {
        if (isEditingNotes) {
            isEditingNotes = false;
            updateEditButtonLabel();
        }
        if (binding != null) {
            binding.tvMyCardNotes.setFocusable(false);
            binding.tvMyCardNotes.setFocusableInTouchMode(false);
        }
        if (binding == null) {
            return;
        }
        String updated = binding.tvMyCardNotes.getText() == null
                ? ""
                : binding.tvMyCardNotes.getText().toString().trim();
        String previous = loadedCard.notes == null ? "" : loadedCard.notes.trim();
        if (!TextUtils.equals(updated, previous)) {
            loadedCard.notes = updated;
            myCardRepository.updateNotes(updated);
            dataChanged = true;
            loadedCard = myCardRepository.loadMyCard();
            binding.cardEmptySetup.setVisibility(loadedCard.hasAnyDetails() ? View.GONE : View.VISIBLE);
            binding.spacerBeforeCards.setVisibility(loadedCard.hasAnyDetails() ? View.VISIBLE : View.GONE);
            binding.btnShareMyCard.setAlpha(loadedCard.hasAnyDetails() ? 1f : 0.55f);
        }
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null && binding != null) {
            imm.hideSoftInputFromWindow(binding.tvMyCardNotes.getWindowToken(), 0);
        }
    }

    private void updateEditButtonLabel() {
        if (binding != null) {
            binding.btnMyCardEdit.setText(isEditingNotes ? R.string.done : R.string.edit);
        }
    }

    private void updatePosterSpacerHeight() {
        if (binding == null || binding.posterSpacer.getVisibility() != View.VISIBLE) {
            return;
        }
        float density = getResources().getDisplayMetrics().density;
        int screenHeight = getResources().getDisplayMetrics().heightPixels;
        int targetTopOfName = (int) (screenHeight * 0.45f);
        int topPad = lastScrollTopPad > 0 ? lastScrollTopPad : (int) (110 * density);
        int spacerHeight = Math.max((int) (150 * density), targetTopOfName - topPad);
        ViewGroup.LayoutParams lp = binding.posterSpacer.getLayoutParams();
        if (lp.height != spacerHeight) {
            lp.height = spacerHeight;
            binding.posterSpacer.setLayoutParams(lp);
            binding.myCardScroll.post(this::updatePosterCardBlurAndScrim);
        }
    }

    private void samplePosterColors(@NonNull File photoFile, long updatedAt) {
        Glide.with(this)
                .asBitmap()
                .load(photoFile)
                .signature(new ObjectKey(updatedAt))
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
                                binding.ivPosterBlur.setImageBitmap(softPoster);
                            }
                        }
                        Palette.from(resource).generate(palette -> {
                            if (palette == null || isDestroyed() || isFinishing() || binding == null) {
                                return;
                            }
                            int fallback = ContextCompat.getColor(
                                    MyCardActivity.this, R.color.ios_detail_fallback_bottom);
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
            if (hasCardPhoto && binding != null) {
                updatePosterCardBlurAndScrim();
            }
        };
        binding.myCardScroll.getViewTreeObserver().addOnScrollChangedListener(posterScrollListener);
    }

    private void updatePosterCardBlurAndScrim() {
        if (binding == null || !hasCardPhoto) {
            return;
        }
        int rootHeight = binding.myCardRoot.getHeight();
        if (rootHeight <= 0) {
            return;
        }
        float density = getResources().getDisplayMetrics().density;
        int anchorTop = binding.myCardContentColumn.getTop()
                + binding.tvMyCardName.getBottom()
                - binding.myCardScroll.getScrollY();
        float fadeStartPx = anchorTop - 16f * density;
        float fadeEndPx = anchorTop + 42f * density;
        float nextStart = Math.max(0.05f, Math.min(0.88f, fadeStartPx / rootHeight));
        float nextEnd = Math.max(nextStart + 0.05f, Math.min(0.96f, fadeEndPx / rootHeight));
        if (Math.abs(nextStart - posterFadeStart) > 0.002f || Math.abs(nextEnd - posterFadeEnd) > 0.002f) {
            posterFadeStart = nextStart;
            posterFadeEnd = nextEnd;
            binding.ivPosterBlur.setFadeRange(posterFadeStart, posterFadeEnd);
            if (posterScrimDrawable != null) {
                posterScrimDrawable.updateRange(posterScrimColor, posterFadeStart, posterFadeEnd);
            }
        }
    }

    private void applyCardBackgrounds(boolean photoMode) {
        int cardBgRes = photoMode ? R.drawable.bg_detail_card_photo : R.drawable.bg_detail_card;
        setCardBackgroundPreservingPadding(binding.cardEmptySetup, cardBgRes);
        setCardBackgroundPreservingPadding(binding.cardAddress, cardBgRes);
        setCardBackgroundPreservingPadding(binding.cardBirthday, cardBgRes);
        setCardBackgroundPreservingPadding(binding.cardNotes, cardBgRes);
        setCardBackgroundPreservingPadding(binding.btnShareMyCard, cardBgRes);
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
            binding.posterScrim.setBackground(posterScrimDrawable);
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
        LiquidGlassHelper.applyDetailGradient(binding.myCardRoot, top, mid, bottom, glow);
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

    private void finishWithResult() {
        if (dataChanged) {
            setResult(RESULT_OK);
        }
        finish();
        IosAnimHelper.applyCloseTransition(this);
    }

    @Override
    protected void onDestroy() {
        photoExecutor.shutdownNow();
        if (posterScrollListener != null && binding != null
                && binding.myCardScroll.getViewTreeObserver().isAlive()) {
            binding.myCardScroll.getViewTreeObserver().removeOnScrollChangedListener(posterScrollListener);
            posterScrollListener = null;
        }
        super.onDestroy();
    }
}
