package com.example.iphonecontacts.ui.detail;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.CallLog;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ArrayAdapter;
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
import androidx.palette.graphics.Palette;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.example.iphonecontacts.R;
import com.example.iphonecontacts.data.model.CallLogItem;
import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.data.repository.CallLogRepository;
import com.example.iphonecontacts.data.repository.ContactsRepository;
import com.example.iphonecontacts.databinding.ActivityContactDetailBinding;
import com.example.iphonecontacts.databinding.ItemDetailPhoneCardBinding;
import com.example.iphonecontacts.ui.create.CreateEditContactActivity;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.LiquidGlassHelper;
import com.example.iphonecontacts.util.PhoneFormatUtils;
import com.example.iphonecontacts.util.VCardHelper;

import java.util.Collections;
import java.util.List;

/**
 * Contact Profile screen with Palette-sampled Liquid Glass Contact Poster backdrop,
 * Call History card, Phone cards, Notes, Favorites toggle, and vCard Share.
 */
public class ContactDetailActivity extends AppCompatActivity {

    public static final String EXTRA_CONTACT_ID = "extra_contact_id";
    public static final String EXTRA_PHONE_NUMBER = "extra_phone_number";

    private ActivityContactDetailBinding binding;
    private ContactsRepository contactsRepository;
    private CallLogRepository callLogRepository;

    private long contactId = -1;
    private String fallbackPhone = "";
    private Contact loadedContact;
    private List<CallLogItem> contactCallHistory = Collections.emptyList();
    private boolean dataChanged = false;
    private boolean hasPlayedEntrance = false;

    private final ActivityResultLauncher<Intent> editLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK) {
                    dataChanged = true;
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

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        binding = ActivityContactDetailBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        contactsRepository = new ContactsRepository(this);
        callLogRepository = new CallLogRepository(this);

        contactId = getIntent().getLongExtra(EXTRA_CONTACT_ID, -1);
        fallbackPhone = getIntent().getStringExtra(EXTRA_PHONE_NUMBER);

        setupInsets();
        setupListeners();
        applyDefaultGradient();
        loadContactAndHistory();

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                finishWithResult();
            }
        });
    }

    private void setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            int horizPad = (int) getResources().getDimension(R.dimen.ios_screen_horizontal_padding);
            int topBarPad = (int) (10 * getResources().getDisplayMetrics().density);
            binding.detailTopBar.setPadding(
                    sys.left + horizPad,
                    sys.top + topBarPad,
                    sys.right + horizPad,
                    topBarPad);
            int scrollTopPad = sys.top + (int) (72 * getResources().getDisplayMetrics().density);
            int scrollBottomPad = sys.bottom + (int) (36 * getResources().getDisplayMetrics().density);
            binding.detailScroll.setPadding(sys.left, scrollTopPad, sys.right, scrollBottomPad);
            return insets;
        });
    }

    private void setupListeners() {
        IosAnimHelper.applySpringTouch(binding.btnDetailBack);
        IosAnimHelper.applySpringTouch(binding.btnDetailEdit);
        IosAnimHelper.applySpringTouch(binding.btnActionMessage);
        IosAnimHelper.applySpringTouch(binding.btnActionCall);
        IosAnimHelper.applySpringTouch(binding.btnActionVideo);
        IosAnimHelper.applySpringTouch(binding.btnActionMail);
        IosAnimHelper.applySpringTouch(binding.cardCallHistory);
        IosAnimHelper.applySpringTouch(binding.btnToggleFavorite);
        IosAnimHelper.applySpringTouch(binding.btnShareContact);

        binding.btnDetailBack.setOnClickListener(v -> finishWithResult());

        binding.btnDetailEdit.setOnClickListener(v -> {
            Intent intent = new Intent(this, CreateEditContactActivity.class);
            if (contactId > 0) {
                intent.putExtra(CreateEditContactActivity.EXTRA_CONTACT_ID, contactId);
            } else if (!TextUtils.isEmpty(fallbackPhone)) {
                intent.putExtra(CreateEditContactActivity.EXTRA_PREFILLED_PHONE, fallbackPhone);
            }
            editLauncher.launch(intent);
            IosAnimHelper.applyOpenTransition(this);
        });

        binding.btnActionCall.setOnClickListener(v -> {
            String num = getActivePhone();
            if (!TextUtils.isEmpty(num)) {
                PhoneFormatUtils.placeCall(this, num);
            }
        });

        binding.btnActionMessage.setOnClickListener(v -> {
            String num = getActivePhone();
            if (!TextUtils.isEmpty(num)) {
                Intent sms = new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(num)));
                try {
                    startActivity(sms);
                } catch (Exception e) {
                    Toast.makeText(this, "No messaging app found.", Toast.LENGTH_SHORT).show();
                }
            }
        });

        binding.btnActionVideo.setOnClickListener(v -> {
            String num = getActivePhone();
            if (!TextUtils.isEmpty(num)) {
                Intent video = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(num)));
                try {
                    startActivity(video);
                } catch (Exception e) {
                    Toast.makeText(this, "Video calling unavailable.", Toast.LENGTH_SHORT).show();
                }
            }
        });

        binding.btnActionMail.setOnClickListener(v -> {
            if (loadedContact != null && !TextUtils.isEmpty(loadedContact.getPrimaryEmail())) {
                Intent mail = new Intent(Intent.ACTION_SENDTO,
                        Uri.parse("mailto:" + Uri.encode(loadedContact.getPrimaryEmail())));
                try {
                    startActivity(mail);
                } catch (Exception e) {
                    Toast.makeText(this, "No email app found.", Toast.LENGTH_SHORT).show();
                }
            }
        });

        binding.cardCallHistory.setOnClickListener(v -> showFullCallHistoryDialog());

        binding.btnToggleFavorite.setOnClickListener(v -> {
            if (loadedContact != null && loadedContact.id > 0) {
                boolean nextStarred = !loadedContact.starred;
                loadedContact.starred = nextStarred;
                dataChanged = true;
                updateFavoriteButton();
                contactsRepository.setContactStarred(loadedContact.id, nextStarred, null);
            }
        });

        binding.btnShareContact.setOnClickListener(v -> {
            if (loadedContact != null) {
                VCardHelper.shareContact(this, loadedContact);
            }
        });
    }

    private void loadContactAndHistory() {
        if (contactId > 0) {
            contactsRepository.loadContactDetail(contactId, contact -> runOnUiThread(() -> {
                if (contact == null) {
                    bindFallbackContact();
                } else {
                    loadedContact = contact;
                    bindContact(contact);
                    loadCallHistory(contact);
                }
            }));
        } else {
            bindFallbackContact();
        }
    }

    private void bindFallbackContact() {
        Contact c = new Contact(-1, "", PhoneFormatUtils.formatPhoneDisplay(fallbackPhone));
        if (!TextUtils.isEmpty(fallbackPhone)) {
            c.phones.add(new Contact.PhoneEntry(fallbackPhone, "mobile", true));
        }
        loadedContact = c;
        binding.btnDetailEdit.setText("Save");
        bindContact(c);
        loadCallHistory(c);
    }

    private void bindContact(Contact c) {
        String name = !TextUtils.isEmpty(c.displayName)
                ? c.displayName
                : PhoneFormatUtils.formatPhoneDisplay(c.getPrimaryPhone());
        binding.tvDetailName.setText(TextUtils.isEmpty(name) ? "Unknown" : name);

        if (!TextUtils.isEmpty(c.company)) {
            binding.tvDetailCompany.setText(c.company);
            binding.tvDetailCompany.setVisibility(View.VISIBLE);
        } else {
            binding.tvDetailCompany.setVisibility(View.GONE);
        }

        binding.tvDetailInitials.setText(c.getInitials());
        if (!TextUtils.isEmpty(c.photoUri)) {
            binding.ivDetailAvatar.setVisibility(View.VISIBLE);
            binding.tvDetailInitials.setVisibility(View.GONE);
            Glide.with(this)
                    .load(Uri.parse(c.photoUri))
                    .circleCrop()
                    .into(binding.ivDetailAvatar);
            sampleGradientFromPhoto(c.photoUri);
        } else {
            binding.ivDetailAvatar.setVisibility(View.GONE);
            binding.tvDetailInitials.setVisibility(View.VISIBLE);
            binding.ivDetailPosterBackdrop.setVisibility(View.GONE);
            LiquidGlassHelper.applyBackdropBlur(binding.ivDetailPosterBackdrop, false, 0f);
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

        if (!TextUtils.isEmpty(c.notes)) {
            binding.tvDetailNotes.setText(c.notes);
            binding.tvDetailNotes.setAlpha(1f);
        } else {
            binding.tvDetailNotes.setText("No notes");
            binding.tvDetailNotes.setAlpha(0.65f);
        }

        binding.btnToggleFavorite.setVisibility(c.id > 0 ? View.VISIBLE : View.GONE);
        updateFavoriteButton();

        if (!hasPlayedEntrance) {
            hasPlayedEntrance = true;
            IosAnimHelper.animateEntranceStagger(
                    binding.detailAvatarFrame,
                    binding.tvDetailName,
                    binding.detailActionsRow,
                    binding.cardCallHistory,
                    binding.phoneCardsContainer,
                    binding.cardNotes);
        }
    }

    private void renderPhoneCards(Contact c) {
        binding.phoneCardsContainer.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(this);
        for (int i = 0; i < c.phones.size(); i++) {
            Contact.PhoneEntry entry = c.phones.get(i);
            ItemDetailPhoneCardBinding card = ItemDetailPhoneCardBinding.inflate(
                    inflater, binding.phoneCardsContainer, false);
            card.tvPhoneLabel.setText(entry.label);
            card.tvPhoneNumber.setText(PhoneFormatUtils.formatPhoneDisplay(entry.number));
            boolean showBadge = i == 0;
            card.ivRecentStar.setVisibility(showBadge ? View.VISIBLE : View.GONE);
            card.tvRecentBadge.setVisibility(showBadge ? View.VISIBLE : View.GONE);
            IosAnimHelper.applySpringTouch(card.getRoot());
            card.getRoot().setOnClickListener(v -> PhoneFormatUtils.placeCall(this, entry.number));
            binding.phoneCardsContainer.addView(card.getRoot());
        }
    }

    private void renderEmailCards(Contact c) {
        binding.emailCardsContainer.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(this);
        for (Contact.EmailEntry entry : c.emails) {
            ItemDetailPhoneCardBinding card = ItemDetailPhoneCardBinding.inflate(
                    inflater, binding.emailCardsContainer, false);
            card.tvPhoneLabel.setText(entry.label);
            card.tvPhoneNumber.setText(entry.address);
            card.ivRecentStar.setVisibility(View.GONE);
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
                binding.tvHistoryCallType.setText("No Recent Calls");
                binding.tvHistoryTimestamp.setText("");
                binding.tvHistoryDuration.setVisibility(View.GONE);
            } else {
                CallLogItem latest = items.get(0);
                binding.tvHistoryCallType.setText(describeCallType(latest.callType));
                binding.tvHistoryTimestamp.setText(
                        PhoneFormatUtils.formatDetailTimestamp(latest.dateMillis));
                binding.tvHistoryDuration.setVisibility(View.VISIBLE);
                binding.tvHistoryDuration.setText(
                        PhoneFormatUtils.formatDuration(latest.durationSeconds, latest.callType));
            }
        }));
    }

    private String describeCallType(int type) {
        if (type == CallLog.Calls.OUTGOING_TYPE) {
            return "Outgoing Call";
        } else if (type == CallLog.Calls.MISSED_TYPE) {
            return "Missed Call";
        } else if (type == CallLog.Calls.REJECTED_TYPE) {
            return "Declined Call";
        }
        return "Incoming Call";
    }

    private void showFullCallHistoryDialog() {
        if (contactCallHistory == null || contactCallHistory.isEmpty()) {
            return;
        }
        String[] rows = new String[contactCallHistory.size()];
        for (int i = 0; i < contactCallHistory.size(); i++) {
            CallLogItem item = contactCallHistory.get(i);
            rows[i] = describeCallType(item.callType)
                    + "  \u2022  "
                    + PhoneFormatUtils.formatDetailTimestamp(item.dateMillis)
                    + "\n"
                    + PhoneFormatUtils.formatDuration(item.durationSeconds, item.callType);
        }
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.call_history)
                .setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, rows), null)
                .setPositiveButton(R.string.done, null)
                .create();
        LiquidGlassHelper.showGlassDialog(dialog);
    }

    private void updateFavoriteButton() {
        if (loadedContact != null && loadedContact.starred) {
            binding.btnToggleFavorite.setText("Remove from Favorites");
        } else {
            binding.btnToggleFavorite.setText("Add to Favorites");
        }
    }

    private String getActivePhone() {
        if (loadedContact != null && !TextUtils.isEmpty(loadedContact.getPrimaryPhone())) {
            return loadedContact.getPrimaryPhone();
        }
        return fallbackPhone == null ? "" : fallbackPhone;
    }

    private void sampleGradientFromPhoto(String photoUri) {
        Glide.with(this)
                .asBitmap()
                .load(Uri.parse(photoUri))
                .into(new CustomTarget<Bitmap>(160, 160) {
                    @Override
                    public void onResourceReady(@NonNull Bitmap resource,
                                                @Nullable Transition<? super Bitmap> transition) {
                        if (isDestroyed() || isFinishing() || binding == null) {
                            return;
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            binding.ivDetailPosterBackdrop.setImageBitmap(resource);
                            binding.ivDetailPosterBackdrop.setVisibility(View.VISIBLE);
                            LiquidGlassHelper.applyBackdropBlur(binding.ivDetailPosterBackdrop, true, 90f);
                        } else {
                            Bitmap softPoster = LiquidGlassHelper.createSoftPosterFallback(resource);
                            if (softPoster != null) {
                                binding.ivDetailPosterBackdrop.setImageBitmap(softPoster);
                                binding.ivDetailPosterBackdrop.setVisibility(View.VISIBLE);
                            }
                        }

                        Palette.from(resource).generate(palette -> {
                            if (palette == null || isDestroyed() || isFinishing()) {
                                return;
                            }
                            int fallback = ContextCompat.getColor(
                                    ContactDetailActivity.this, R.color.ios_detail_fallback_top);
                            int sampled = palette.getDominantColor(
                                    palette.getMutedColor(palette.getVibrantColor(fallback)));
                            // Ensure rich warm depth so white text stays highly readable
                            int topColor = ColorUtils.blendARGB(sampled, Color.BLACK, 0.25f);
                            int bottomColor = ColorUtils.blendARGB(sampled, Color.BLACK, 0.45f);
                            applyGradientColors(topColor, bottomColor);
                        });
                    }

                    @Override
                    public void onLoadCleared(@Nullable Drawable placeholder) {
                    }
                });
    }

    private void applyDefaultGradient() {
        int top = ContextCompat.getColor(this, R.color.ios_detail_fallback_top);
        int bottom = ContextCompat.getColor(this, R.color.ios_detail_fallback_bottom);
        applyGradientColors(top, bottom);
    }

    private void applyGradientColors(int top, int bottom) {
        GradientDrawable gd = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top, bottom});
        binding.detailRoot.setBackground(gd);
    }

    private void finishWithResult() {
        if (dataChanged) {
            setResult(RESULT_OK);
        }
        finish();
        IosAnimHelper.applyCloseTransition(this);
    }
}
