package com.example.iphonecontacts.ui.detail;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.View;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.bumptech.glide.Glide;
import com.bumptech.glide.signature.ObjectKey;
import com.example.iphonecontacts.R;
import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.data.model.MyCard;
import com.example.iphonecontacts.data.repository.MyCardRepository;
import com.example.iphonecontacts.databinding.ActivityEditMyCardBinding;
import com.example.iphonecontacts.databinding.ItemCreateEmailRowBinding;
import com.example.iphonecontacts.databinding.ItemCreatePhoneRowBinding;
import com.example.iphonecontacts.util.ContactPhotoUtils;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.LiquidGlassHelper;

import java.io.File;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Edit screen for the user's own "My Card" personal details:
 * name, pronouns, company, multiple phones & emails, address, birthday, notes, and photo.
 */
public class EditMyCardActivity extends AppCompatActivity {

    private static final String[] PHONE_LABELS = {"mobile", "home", "work", "other"};
    private static final String[] EMAIL_LABELS = {"home", "work", "other"};

    private ActivityEditMyCardBinding binding;
    private MyCardRepository myCardRepository;
    private MyCard currentCard = new MyCard();

    private final List<ItemCreatePhoneRowBinding> phoneRows = new ArrayList<>();
    private final List<ItemCreateEmailRowBinding> emailRows = new ArrayList<>();
    private ItemCreatePhoneRowBinding selectedDefaultPhoneRow = null;

    private byte[] selectedPhotoBytes = null;
    private boolean removePhotoRequested = false;
    private String selectedBirthdayIso = "";
    private final ExecutorService photoExecutor = Executors.newSingleThreadExecutor();

    private final ActivityResultLauncher<String> photoPickerLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) {
                    loadAndResizePickedPhoto(uri);
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        binding = ActivityEditMyCardBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        myCardRepository = MyCardRepository.getInstance(this);

        setupInsets();
        setupListeners();
        populateFromSavedCard();

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                finishWithSlide();
            }
        });
    }

    private void setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            binding.getRoot().setPadding(sys.left, sys.top, sys.right, Math.max(sys.bottom, ime.bottom));
            return insets;
        });
    }

    private void setupListeners() {
        IosAnimHelper.applySpringTouch(binding.btnCancel);
        IosAnimHelper.applySpringTouch(binding.btnDone);
        IosAnimHelper.applySpringTouch(binding.btnPickPhoto);
        IosAnimHelper.applySpringTouch(binding.tvAddPhotoBtn);
        IosAnimHelper.applySpringTouch(binding.tvRemovePhotoBtn);
        IosAnimHelper.applySpringTouch(binding.cardBirthdayGroup);
        IosAnimHelper.applySpringTouch(binding.btnClearMyCard);

        bindInputFocusHighlight(binding.cardNameGroup,
                binding.etFirstName, binding.etLastName, binding.etPronouns, binding.etCompany);
        bindInputFocusHighlight(binding.cardAddressGroup,
                binding.etStreet, binding.etCity, binding.etState, binding.etPostalCode, binding.etCountry);
        bindInputFocusHighlight(binding.cardNotesGroup, binding.etNotes);

        binding.btnAddPhoneRow.setOnClickListener(v -> addPhoneRow("", "mobile", true, false, true));
        binding.btnAddEmailRow.setOnClickListener(v -> addEmailRow("", "home", true, true));

        binding.btnCancel.setOnClickListener(v -> finishWithSlide());
        binding.btnPickPhoto.setOnClickListener(v -> photoPickerLauncher.launch("image/*"));
        binding.tvAddPhotoBtn.setOnClickListener(v -> photoPickerLauncher.launch("image/*"));
        binding.tvRemovePhotoBtn.setOnClickListener(v -> {
            selectedPhotoBytes = null;
            removePhotoRequested = true;
            Glide.with(this).clear(binding.ivPhoto);
            binding.ivPhoto.setVisibility(View.GONE);
            binding.tvAddPhotoBtn.setText(R.string.add_photo);
            binding.tvRemovePhotoBtn.setVisibility(View.GONE);
        });

        binding.cardBirthdayGroup.setOnClickListener(v -> showBirthdayPicker());
        binding.btnClearBirthday.setOnClickListener(v -> {
            selectedBirthdayIso = "";
            refreshBirthdayUi();
        });

        binding.btnDone.setOnClickListener(v -> saveMyCard());
        binding.btnClearMyCard.setOnClickListener(v -> confirmClearMyCard());
    }

    private void bindInputFocusHighlight(View cardView, View... inputs) {
        View.OnFocusChangeListener listener = (v, hasFocus) -> {
            boolean anyFocused = hasFocus;
            if (!anyFocused) {
                for (View input : inputs) {
                    if (input != null && input.hasFocus()) {
                        anyFocused = true;
                        break;
                    }
                }
            }
            cardView.setBackgroundResource(anyFocused
                    ? R.drawable.bg_glass_input_group_focused
                    : R.drawable.bg_grouped_card);
        };
        for (View input : inputs) {
            if (input != null) {
                input.setOnFocusChangeListener(listener);
            }
        }
    }

    private void populateFromSavedCard() {
        currentCard = myCardRepository.loadMyCard();

        binding.etFirstName.setText(currentCard.firstName);
        binding.etLastName.setText(currentCard.lastName);
        binding.etPronouns.setText(currentCard.pronouns);
        binding.etCompany.setText(currentCard.company);

        binding.phoneRowsContainer.removeAllViews();
        phoneRows.clear();
        selectedDefaultPhoneRow = null;
        List<Contact.PhoneEntry> savedPhones = currentCard.getValidPhones();
        if (savedPhones.isEmpty()) {
            addPhoneRow("", "mobile", false, false, false);
        } else {
            for (Contact.PhoneEntry p : savedPhones) {
                addPhoneRow(p.number, p.label, false, p.isDefault, false);
            }
        }
        refreshPhoneRowUi();

        binding.emailRowsContainer.removeAllViews();
        emailRows.clear();
        List<Contact.EmailEntry> savedEmails = currentCard.getValidEmails();
        if (savedEmails.isEmpty()) {
            addEmailRow("", "home", false, false);
        } else {
            for (Contact.EmailEntry e : savedEmails) {
                addEmailRow(e.address, e.label, false, false);
            }
        }
        refreshEmailRowUi();

        binding.etStreet.setText(currentCard.street);
        binding.etCity.setText(currentCard.city);
        binding.etState.setText(currentCard.state);
        binding.etPostalCode.setText(currentCard.postalCode);
        binding.etCountry.setText(currentCard.country);

        selectedBirthdayIso = currentCard.birthdayIso == null ? "" : currentCard.birthdayIso;
        refreshBirthdayUi();

        binding.etNotes.setText(currentCard.notes);

        File photoFile = TextUtils.isEmpty(currentCard.photoPath) ? null : new File(currentCard.photoPath);
        if (photoFile != null && photoFile.exists()) {
            binding.ivPhoto.setVisibility(View.VISIBLE);
            binding.tvAddPhotoBtn.setText(R.string.change_photo);
            binding.tvRemovePhotoBtn.setVisibility(View.VISIBLE);
            Glide.with(this)
                    .load(photoFile)
                    .signature(new ObjectKey(currentCard.photoUpdatedAt))
                    .circleCrop()
                    .into(binding.ivPhoto);
        } else {
            binding.ivPhoto.setVisibility(View.GONE);
            binding.tvAddPhotoBtn.setText(R.string.add_photo);
            binding.tvRemovePhotoBtn.setVisibility(View.GONE);
        }

        binding.btnClearMyCard.setVisibility(currentCard.hasAnyDetails() ? View.VISIBLE : View.GONE);
    }

    private void addPhoneRow(
            String number,
            String label,
            boolean requestFocus,
            boolean isDefault,
            boolean refreshUi) {
        ItemCreatePhoneRowBinding row = ItemCreatePhoneRowBinding.inflate(
                getLayoutInflater(), binding.phoneRowsContainer, false);
        row.tvPhoneLabel.setText(TextUtils.isEmpty(label) ? "mobile" : label);
        if (!TextUtils.isEmpty(number)) {
            row.etPhoneNumber.setText(number);
            row.etPhoneNumber.setSelection(number.length());
        }

        row.tvPhoneLabel.setOnClickListener(v -> {
            String current = row.tvPhoneLabel.getText().toString();
            int nextIdx = 0;
            for (int i = 0; i < PHONE_LABELS.length; i++) {
                if (PHONE_LABELS[i].equalsIgnoreCase(current)) {
                    nextIdx = (i + 1) % PHONE_LABELS.length;
                    break;
                }
            }
            row.tvPhoneLabel.setText(PHONE_LABELS[nextIdx]);
        });

        View.OnClickListener toggleDefaultListener = v -> {
            selectedDefaultPhoneRow = (selectedDefaultPhoneRow == row) ? null : row;
            refreshPhoneRowUi();
        };
        row.rbDefaultPhone.setOnClickListener(toggleDefaultListener);
        row.tvDefaultBadge.setOnClickListener(toggleDefaultListener);

        row.btnRemovePhone.setOnClickListener(v -> {
            if (selectedDefaultPhoneRow == row) {
                selectedDefaultPhoneRow = null;
            }
            phoneRows.remove(row);
            binding.phoneRowsContainer.removeView(row.getRoot());
            if (phoneRows.isEmpty()) {
                addPhoneRow("", "mobile", false, false, true);
            } else {
                refreshPhoneRowUi();
            }
        });

        row.etPhoneNumber.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (selectedDefaultPhoneRow == row && (s == null || TextUtils.isEmpty(s.toString().trim()))) {
                    selectedDefaultPhoneRow = null;
                }
                refreshPhoneRowUi();
            }
        });

        row.etPhoneNumber.setOnFocusChangeListener((v, hasFocus) -> refreshPhoneCardFocus());

        if (isDefault && !TextUtils.isEmpty(number) && selectedDefaultPhoneRow == null) {
            selectedDefaultPhoneRow = row;
        }
        phoneRows.add(row);
        binding.phoneRowsContainer.addView(row.getRoot());
        if (refreshUi) {
            refreshPhoneRowUi();
        }
        if (requestFocus) {
            row.etPhoneNumber.post(() -> row.etPhoneNumber.requestFocus());
        }
    }

    private void refreshPhoneRowUi() {
        int nonEmptyCount = 0;
        for (ItemCreatePhoneRowBinding row : phoneRows) {
            if (!TextUtils.isEmpty(row.etPhoneNumber.getText().toString().trim())) {
                nonEmptyCount++;
            }
        }
        boolean showRemove = phoneRows.size() > 1;
        boolean showRadioForValid = nonEmptyCount >= 2;
        for (int i = 0; i < phoneRows.size(); i++) {
            ItemCreatePhoneRowBinding row = phoneRows.get(i);
            row.phoneRowDivider.setVisibility(i == 0 ? View.GONE : View.VISIBLE);
            row.btnRemovePhone.setVisibility(showRemove ? View.VISIBLE : View.GONE);
            boolean hasText = !TextUtils.isEmpty(row.etPhoneNumber.getText().toString().trim());
            boolean showRadio = showRadioForValid && hasText;
            boolean isDefaultRow = showRadio && row == selectedDefaultPhoneRow;
            row.rbDefaultPhone.setVisibility(showRadio ? View.VISIBLE : View.GONE);
            row.rbDefaultPhone.setChecked(isDefaultRow);
            row.tvDefaultBadge.setVisibility(isDefaultRow ? View.VISIBLE : View.GONE);
        }
        refreshPhoneCardFocus();
    }

    private void refreshPhoneCardFocus() {
        boolean anyFocused = false;
        for (ItemCreatePhoneRowBinding row : phoneRows) {
            if (row.etPhoneNumber.hasFocus()) {
                anyFocused = true;
                break;
            }
        }
        binding.cardPhoneGroup.setBackgroundResource(anyFocused
                ? R.drawable.bg_glass_input_group_focused
                : R.drawable.bg_grouped_card);
    }

    private void addEmailRow(String address, String label, boolean requestFocus, boolean refreshUi) {
        ItemCreateEmailRowBinding row = ItemCreateEmailRowBinding.inflate(
                getLayoutInflater(), binding.emailRowsContainer, false);
        row.tvEmailLabel.setText(TextUtils.isEmpty(label) ? "home" : label);
        if (!TextUtils.isEmpty(address)) {
            row.etEmailAddress.setText(address);
            row.etEmailAddress.setSelection(address.length());
        }

        row.tvEmailLabel.setOnClickListener(v -> {
            String current = row.tvEmailLabel.getText().toString();
            int nextIdx = 0;
            for (int i = 0; i < EMAIL_LABELS.length; i++) {
                if (EMAIL_LABELS[i].equalsIgnoreCase(current)) {
                    nextIdx = (i + 1) % EMAIL_LABELS.length;
                    break;
                }
            }
            row.tvEmailLabel.setText(EMAIL_LABELS[nextIdx]);
        });

        row.btnRemoveEmail.setOnClickListener(v -> {
            emailRows.remove(row);
            binding.emailRowsContainer.removeView(row.getRoot());
            if (emailRows.isEmpty()) {
                addEmailRow("", "home", false, true);
            } else {
                refreshEmailRowUi();
            }
        });

        row.etEmailAddress.setOnFocusChangeListener((v, hasFocus) -> refreshEmailCardFocus());

        emailRows.add(row);
        binding.emailRowsContainer.addView(row.getRoot());
        if (refreshUi) {
            refreshEmailRowUi();
        }
        if (requestFocus) {
            row.etEmailAddress.post(() -> row.etEmailAddress.requestFocus());
        }
    }

    private void refreshEmailRowUi() {
        boolean showRemove = emailRows.size() > 1;
        for (int i = 0; i < emailRows.size(); i++) {
            ItemCreateEmailRowBinding row = emailRows.get(i);
            row.emailRowDivider.setVisibility(i == 0 ? View.GONE : View.VISIBLE);
            row.btnRemoveEmail.setVisibility(showRemove ? View.VISIBLE : View.GONE);
        }
        refreshEmailCardFocus();
    }

    private void refreshEmailCardFocus() {
        boolean anyFocused = false;
        for (ItemCreateEmailRowBinding row : emailRows) {
            if (row.etEmailAddress.hasFocus()) {
                anyFocused = true;
                break;
            }
        }
        binding.cardEmailGroup.setBackgroundResource(anyFocused
                ? R.drawable.bg_glass_input_group_focused
                : R.drawable.bg_grouped_card);
    }

    private void showBirthdayPicker() {
        Calendar cal = Calendar.getInstance();
        int initYear = 1995;
        int initMonth = cal.get(Calendar.MONTH);
        int initDay = cal.get(Calendar.DAY_OF_MONTH);
        if (!TextUtils.isEmpty(selectedBirthdayIso)) {
            try {
                String[] parts = selectedBirthdayIso.split("-");
                if (parts.length == 3) {
                    initYear = Integer.parseInt(parts[0]);
                    initMonth = Integer.parseInt(parts[1]) - 1;
                    initDay = Integer.parseInt(parts[2]);
                }
            } catch (Exception ignored) {
            }
        }

        DatePickerDialog dialog = new DatePickerDialog(
                this,
                (view, year, month, dayOfMonth) -> {
                    selectedBirthdayIso = String.format(
                            Locale.US, "%04d-%02d-%02d", year, month + 1, dayOfMonth);
                    refreshBirthdayUi();
                },
                initYear,
                initMonth,
                initDay);
        dialog.getDatePicker().setMaxDate(System.currentTimeMillis());
        dialog.show();
    }

    private void refreshBirthdayUi() {
        if (TextUtils.isEmpty(selectedBirthdayIso)) {
            binding.tvBirthdayValue.setText(R.string.add_birthday);
            binding.tvBirthdayValue.setTextColor(ContextCompat.getColor(this, R.color.ios_text_secondary));
            binding.btnClearBirthday.setVisibility(View.GONE);
        } else {
            MyCard temp = new MyCard();
            temp.birthdayIso = selectedBirthdayIso;
            binding.tvBirthdayValue.setText(temp.getFormattedBirthday());
            binding.tvBirthdayValue.setTextColor(ContextCompat.getColor(this, R.color.ios_text_primary));
            binding.btnClearBirthday.setVisibility(View.VISIBLE);
        }
    }

    private void loadAndResizePickedPhoto(@NonNull Uri uri) {
        photoExecutor.execute(() -> {
            byte[] bytes = ContactPhotoUtils.decodeAndCompressContactPhoto(this, uri);
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing() || binding == null) {
                    return;
                }
                if (bytes == null || bytes.length == 0) {
                    Toast.makeText(this, R.string.toast_image_load_failed, Toast.LENGTH_SHORT).show();
                    return;
                }
                selectedPhotoBytes = bytes;
                removePhotoRequested = false;
                binding.ivPhoto.setVisibility(View.VISIBLE);
                binding.tvAddPhotoBtn.setText(R.string.change_photo);
                binding.tvRemovePhotoBtn.setVisibility(View.VISIBLE);
                Glide.with(this)
                        .load(selectedPhotoBytes)
                        .circleCrop()
                        .into(binding.ivPhoto);
            });
        });
    }

    private void saveMyCard() {
        MyCard updated = new MyCard();
        updated.firstName = safeText(binding.etFirstName.getText());
        updated.lastName = safeText(binding.etLastName.getText());
        updated.pronouns = safeText(binding.etPronouns.getText());
        updated.company = safeText(binding.etCompany.getText());
        updated.street = safeText(binding.etStreet.getText());
        updated.city = safeText(binding.etCity.getText());
        updated.state = safeText(binding.etState.getText());
        updated.postalCode = safeText(binding.etPostalCode.getText());
        updated.country = safeText(binding.etCountry.getText());
        updated.birthdayIso = selectedBirthdayIso == null ? "" : selectedBirthdayIso.trim();
        updated.notes = safeText(binding.etNotes.getText());
        updated.photoPath = currentCard.photoPath;
        updated.photoUpdatedAt = currentCard.photoUpdatedAt;

        int validPhoneCount = 0;
        for (ItemCreatePhoneRowBinding row : phoneRows) {
            if (!TextUtils.isEmpty(safeText(row.etPhoneNumber.getText()))) {
                validPhoneCount++;
            }
        }
        boolean allowDefault = validPhoneCount >= 2;
        for (ItemCreatePhoneRowBinding row : phoneRows) {
            String num = safeText(row.etPhoneNumber.getText());
            if (TextUtils.isEmpty(num)) {
                continue;
            }
            String lbl = row.tvPhoneLabel.getText().toString().trim();
            boolean isDefault = allowDefault && row == selectedDefaultPhoneRow;
            updated.phones.add(new Contact.PhoneEntry(num, lbl, isDefault, isDefault));
        }

        for (ItemCreateEmailRowBinding row : emailRows) {
            String addr = safeText(row.etEmailAddress.getText());
            if (TextUtils.isEmpty(addr)) {
                continue;
            }
            String lbl = row.tvEmailLabel.getText().toString().trim();
            updated.emails.add(new Contact.EmailEntry(addr, lbl));
        }

        boolean willHavePhoto = (selectedPhotoBytes != null && selectedPhotoBytes.length > 0)
                || (!removePhotoRequested && !TextUtils.isEmpty(updated.photoPath) && new File(updated.photoPath).exists());

        if (!updated.hasAnyDetails() && !willHavePhoto) {
            Toast.makeText(this, R.string.toast_enter_my_card_detail, Toast.LENGTH_SHORT).show();
            return;
        }

        myCardRepository.saveMyCard(updated, selectedPhotoBytes, removePhotoRequested);
        setResult(RESULT_OK);
        finishWithSlide();
    }

    private void confirmClearMyCard() {
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.clear_my_card)
                .setMessage(R.string.confirm_clear_my_card)
                .setPositiveButton(R.string.clear_my_card, (d, which) -> {
                    myCardRepository.clearMyCard();
                    Toast.makeText(this, R.string.toast_my_card_cleared, Toast.LENGTH_SHORT).show();
                    setResult(RESULT_OK);
                    finishWithSlide();
                })
                .setNegativeButton(R.string.cancel, null)
                .create();
        LiquidGlassHelper.showGlassDialog(dialog);
    }

    private static String safeText(Editable editable) {
        return editable == null ? "" : editable.toString().trim();
    }

    @Override
    protected void onDestroy() {
        photoExecutor.shutdownNow();
        super.onDestroy();
    }

    private void finishWithSlide() {
        finish();
        IosAnimHelper.applyCloseTransition(this);
    }
}
