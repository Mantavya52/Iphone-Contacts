package com.example.iphonecontacts.ui.create;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.ContactsContract;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.example.iphonecontacts.R;
import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.data.repository.ContactsRepository;
import com.example.iphonecontacts.databinding.ActivityCreateEditContactBinding;
import com.example.iphonecontacts.databinding.ItemCreatePhoneRowBinding;
import com.example.iphonecontacts.ui.detail.ContactDetailActivity;
import com.example.iphonecontacts.util.ContactPhotoUtils;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.LiquidGlassHelper;
import com.example.iphonecontacts.util.PermissionHelper;
import com.example.iphonecontacts.util.PhoneFormatUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Create / Edit Contact screen inserting or updating ContactsContract.RawContacts & Data.
 */
public class CreateEditContactActivity extends AppCompatActivity {

    public static final String EXTRA_CONTACT_ID = "extra_contact_id";
    public static final String EXTRA_PREFILLED_PHONE = "extra_prefilled_phone";
    public static final String EXTRA_PREFILLED_PHOTO_URI = "extra_prefilled_photo_uri";

    private static final String[] PHONE_LABELS = {"mobile", "home", "work", "other"};

    private ActivityCreateEditContactBinding binding;
    private ContactsRepository contactsRepository;

    private long existingContactId = -1;
    private String prefilledPhone = null;
    private byte[] selectedPhotoBytes = null;
    private boolean isSaving = false;
    private final List<ItemCreatePhoneRowBinding> phoneRows = new ArrayList<>();
    private ItemCreatePhoneRowBinding selectedDefaultRow = null;
    private final ExecutorService photoExecutor = Executors.newSingleThreadExecutor();

    private final ActivityResultLauncher<String> photoPickerLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) {
                    loadAndResizePickedPhoto(uri);
                }
            });

    private final ActivityResultLauncher<String> writeContactsPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    saveContact();
                } else {
                    Toast.makeText(this, R.string.toast_write_contacts_save, Toast.LENGTH_SHORT).show();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        binding = ActivityCreateEditContactBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        contactsRepository = new ContactsRepository(this);
        existingContactId = getIntent().getLongExtra(EXTRA_CONTACT_ID, -1);
        prefilledPhone = getIntent().getStringExtra(EXTRA_PREFILLED_PHONE);
        String prefilledPhotoUri = getIntent().getStringExtra(EXTRA_PREFILLED_PHOTO_URI);

        setupInsets();
        setupListeners();

        if (existingContactId > 0) {
            binding.tvCreateTitle.setText(R.string.edit_contact);
            binding.btnDeleteContact.setVisibility(
                    ContactsContract.isProfileId(existingContactId) ? View.GONE : View.VISIBLE);
            loadExistingContact(existingContactId);
        } else {
            binding.tvCreateTitle.setText(R.string.new_contact);
            addPhoneRow(prefilledPhone, "mobile", !TextUtils.isEmpty(prefilledPhone), false);
        }

        if (!TextUtils.isEmpty(prefilledPhotoUri)) {
            loadAndResizePickedPhoto(Uri.parse(prefilledPhotoUri));
        }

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
        IosAnimHelper.applySpringTouch(binding.btnCreateCancel);
        IosAnimHelper.applySpringTouch(binding.btnCreateDone);
        IosAnimHelper.applySpringTouch(binding.btnPickPhoto);
        IosAnimHelper.applySpringTouch(binding.tvAddPhotoBtn);
        IosAnimHelper.applySpringTouch(binding.btnDeleteContact);

        bindInputFocusHighlight(binding.cardNameGroup,
                binding.etFirstName, binding.etLastName, binding.etCompany);
        bindInputFocusHighlight(binding.cardEmailGroup, binding.etEmail);
        bindInputFocusHighlight(binding.cardNotesGroup, binding.etNotes);

        binding.btnAddPhoneRow.setOnClickListener(v -> addPhoneRow("", "mobile", true, false));

        binding.btnCreateCancel.setOnClickListener(v -> finishWithSlide());
        binding.btnPickPhoto.setOnClickListener(v -> photoPickerLauncher.launch("image/*"));
        binding.tvAddPhotoBtn.setOnClickListener(v -> photoPickerLauncher.launch("image/*"));

        binding.btnCreateDone.setOnClickListener(v -> saveContact());
        binding.btnDeleteContact.setOnClickListener(v -> confirmDeleteContact());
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

    private void addPhoneRow(String number, String label, boolean requestFocus, boolean isDefault) {
        addPhoneRow(number, label, requestFocus, isDefault, true);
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
            if (selectedDefaultRow == row) {
                selectedDefaultRow = null;
            } else {
                selectedDefaultRow = row;
            }
            refreshPhoneRowUi();
        };
        row.rbDefaultPhone.setOnClickListener(toggleDefaultListener);
        row.tvDefaultBadge.setOnClickListener(toggleDefaultListener);

        row.btnRemovePhone.setOnClickListener(v -> {
            if (selectedDefaultRow == row) {
                selectedDefaultRow = null;
            }
            phoneRows.remove(row);
            binding.phoneRowsContainer.removeView(row.getRoot());
            if (phoneRows.isEmpty()) {
                addPhoneRow("", "mobile", false, false);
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
                if (selectedDefaultRow == row && (s == null || TextUtils.isEmpty(s.toString().trim()))) {
                    selectedDefaultRow = null;
                }
                refreshPhoneRowUi();
            }
        });

        row.etPhoneNumber.setOnFocusChangeListener((v, hasFocus) -> refreshPhoneCardFocus());

        if (isDefault && !TextUtils.isEmpty(number) && selectedDefaultRow == null) {
            selectedDefaultRow = row;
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
            boolean isDefaultRow = showRadio && row == selectedDefaultRow;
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

    private List<Contact.PhoneEntry> collectPhoneEntries() {
        List<ItemCreatePhoneRowBinding> validRows = collectValidPhoneRows();
        boolean allowDefault = validRows.size() >= 2;
        List<Contact.PhoneEntry> entries = new ArrayList<>();
        for (int i = 0; i < validRows.size(); i++) {
            ItemCreatePhoneRowBinding row = validRows.get(i);
            String num = row.etPhoneNumber.getText().toString().trim();
            String lbl = row.tvPhoneLabel.getText().toString().trim();
            boolean isDefault = allowDefault && row == selectedDefaultRow;
            entries.add(new Contact.PhoneEntry(num, lbl, isDefault, isDefault));
        }
        return entries;
    }

    private List<ItemCreatePhoneRowBinding> collectValidPhoneRows() {
        List<ItemCreatePhoneRowBinding> valid = new ArrayList<>();
        for (ItemCreatePhoneRowBinding row : phoneRows) {
            if (!TextUtils.isEmpty(row.etPhoneNumber.getText().toString().trim())) {
                valid.add(row);
            }
        }
        return valid;
    }

    private void loadExistingContact(long contactId) {
        contactsRepository.loadContactDetail(contactId, contact -> runOnUiThread(() -> {
            if (contact == null) {
                return;
            }
            if (!TextUtils.isEmpty(contact.firstName)) {
                binding.etFirstName.setText(contact.firstName);
            } else if (!TextUtils.isEmpty(contact.displayName) && TextUtils.isEmpty(contact.lastName)) {
                binding.etFirstName.setText(contact.displayName);
            }
            binding.etLastName.setText(contact.lastName);
            binding.etCompany.setText(contact.company);

            binding.phoneRowsContainer.removeAllViews();
            phoneRows.clear();
            selectedDefaultRow = null;
            String prefilledMatchKey = PhoneFormatUtils.matchKey(prefilledPhone);
            boolean prefilledAlreadyPresent = false;
            if (contact.phones != null && !contact.phones.isEmpty()) {
                for (Contact.PhoneEntry entry : contact.phones) {
                    addPhoneRow(entry.number, entry.label, false, entry.isDefault, false);
                    if (!TextUtils.isEmpty(prefilledMatchKey)
                            && PhoneFormatUtils.matchKey(entry.number).equals(prefilledMatchKey)) {
                        prefilledAlreadyPresent = true;
                    }
                }
            }
            if (!TextUtils.isEmpty(prefilledPhone) && !prefilledAlreadyPresent) {
                addPhoneRow(prefilledPhone, "mobile", true, false, false);
            } else if (phoneRows.isEmpty()) {
                addPhoneRow("", "mobile", false, false, false);
            }
            if (collectValidPhoneRows().size() < 2) {
                selectedDefaultRow = null;
            }
            refreshPhoneRowUi();

            binding.etEmail.setText(contact.getPrimaryEmail());
            binding.etNotes.setText(contact.notes);

            if (!TextUtils.isEmpty(contact.photoUri)) {
                binding.ivCreatePhoto.setVisibility(View.VISIBLE);
                binding.tvAddPhotoBtn.setText(R.string.change_photo);
                Glide.with(this)
                        .load(Uri.parse(contact.photoUri))
                        .diskCacheStrategy(DiskCacheStrategy.NONE)
                        .skipMemoryCache(true)
                        .circleCrop()
                        .into(binding.ivCreatePhoto);
            }
        }));
    }

    private void loadAndResizePickedPhoto(Uri uri) {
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
                binding.ivCreatePhoto.setVisibility(View.VISIBLE);
                binding.tvAddPhotoBtn.setText(R.string.change_photo);
                Glide.with(this)
                        .load(selectedPhotoBytes)
                        .circleCrop()
                        .into(binding.ivCreatePhoto);
            });
        });
    }

    private void saveContact() {
        if (isSaving) {
            return;
        }
        if (!PermissionHelper.hasWriteContacts(this)) {
            writeContactsPermissionLauncher.launch(Manifest.permission.WRITE_CONTACTS);
            return;
        }
        String first = binding.etFirstName.getText().toString().trim();
        String last = binding.etLastName.getText().toString().trim();
        String company = binding.etCompany.getText().toString().trim();
        List<ItemCreatePhoneRowBinding> validRows = collectValidPhoneRows();
        String email = binding.etEmail.getText().toString().trim();
        String notes = binding.etNotes.getText().toString().trim();

        if (TextUtils.isEmpty(first) && TextUtils.isEmpty(last)
                && TextUtils.isEmpty(company) && validRows.isEmpty()) {
            Toast.makeText(this, R.string.toast_enter_name_or_phone, Toast.LENGTH_SHORT).show();
            return;
        }

        if (validRows.size() >= 2 && selectedDefaultRow == null) {
            showSetDefaultOnSaveDialog(validRows);
            return;
        }

        performSaveContact(first, last, company, collectPhoneEntries(), email, notes);
    }

    private void showSetDefaultOnSaveDialog(List<ItemCreatePhoneRowBinding> validRows) {
        float density = getResources().getDisplayMetrics().density;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(
                Math.round(20f * density),
                Math.round(8f * density),
                Math.round(20f * density),
                Math.round(4f * density));

        TextView subtitle = new TextView(this);
        subtitle.setText(R.string.set_default_number_message);
        subtitle.setTextColor(ContextCompat.getColor(this, R.color.ios_text_secondary));
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        subtitle.setPadding(0, 0, 0, Math.round(10f * density));
        root.addView(subtitle);

        ScrollView listScroll = new ScrollView(this);
        listScroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        LinearLayout listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        listScroll.addView(listContainer);
        root.addView(listScroll);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.set_default_number_title)
                .setView(root)
                .setNeutralButton(R.string.ask_every_time, (d, which) -> {
                    selectedDefaultRow = null;
                    refreshPhoneRowUi();
                    performSaveFromFields();
                })
                .setNegativeButton(R.string.cancel, null)
                .create();

        TypedValue selectableBg = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, selectableBg, true);

        for (int i = 0; i < validRows.size(); i++) {
            ItemCreatePhoneRowBinding phoneRow = validRows.get(i);
            String label = phoneRow.tvPhoneLabel.getText().toString().trim();
            String rawNum = phoneRow.etPhoneNumber.getText().toString().trim();
            String formatted = PhoneFormatUtils.formatPhoneDisplay(rawNum);

            if (i > 0) {
                View divider = new View(this);
                divider.setBackgroundColor(ContextCompat.getColor(this, R.color.ios_divider));
                listContainer.addView(divider, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        Math.max(1, Math.round(0.6f * density))));
            }

            LinearLayout optionRow = new LinearLayout(this);
            optionRow.setOrientation(LinearLayout.VERTICAL);
            optionRow.setBackgroundResource(selectableBg.resourceId);
            optionRow.setClickable(true);
            optionRow.setFocusable(true);
            optionRow.setPadding(
                    Math.round(4f * density),
                    Math.round(11f * density),
                    Math.round(4f * density),
                    Math.round(11f * density));

            TextView tvLabel = new TextView(this);
            tvLabel.setText(TextUtils.isEmpty(label) ? "mobile" : label);
            tvLabel.setTextColor(ContextCompat.getColor(this, R.color.ios_blue));
            tvLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            optionRow.addView(tvLabel);

            TextView tvNumber = new TextView(this);
            tvNumber.setText(TextUtils.isEmpty(formatted) ? rawNum : formatted);
            tvNumber.setTextColor(ContextCompat.getColor(this, R.color.ios_text_primary));
            tvNumber.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
            optionRow.addView(tvNumber);

            optionRow.setOnClickListener(v -> {
                selectedDefaultRow = phoneRow;
                refreshPhoneRowUi();
                dialog.dismiss();
                performSaveFromFields();
            });

            listContainer.addView(optionRow);
        }

        int maxScrollHeight = Math.round(getResources().getDisplayMetrics().heightPixels * 0.45f);
        listScroll.measure(
                View.MeasureSpec.makeMeasureSpec(
                        Math.round(getResources().getDisplayMetrics().widthPixels * 0.8f),
                        View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        if (listScroll.getMeasuredHeight() > maxScrollHeight) {
            listScroll.getLayoutParams().height = maxScrollHeight;
        }

        LiquidGlassHelper.showGlassDialog(dialog);
    }

    private void performSaveFromFields() {
        String first = binding.etFirstName.getText().toString().trim();
        String last = binding.etLastName.getText().toString().trim();
        String company = binding.etCompany.getText().toString().trim();
        List<Contact.PhoneEntry> phones = collectPhoneEntries();
        String email = binding.etEmail.getText().toString().trim();
        String notes = binding.etNotes.getText().toString().trim();
        performSaveContact(first, last, company, phones, email, notes);
    }

    private void performSaveContact(
            String first,
            String last,
            String company,
            List<Contact.PhoneEntry> phones,
            String email,
            String notes) {
        isSaving = true;
        binding.btnCreateDone.setEnabled(false);
        contactsRepository.saveContact(
                existingContactId, first, last, company, phones, email, notes, selectedPhotoBytes,
                (success, contactId, errorMessage) -> runOnUiThread(() -> {
                    isSaving = false;
                    binding.btnCreateDone.setEnabled(true);
                    if (success) {
                        Intent data = new Intent();
                        data.putExtra(ContactDetailActivity.EXTRA_CONTACT_ID, contactId);
                        setResult(RESULT_OK, data);
                        finishWithSlide();
                    } else {
                        Toast.makeText(this,
                                errorMessage != null ? errorMessage : "Failed to save contact.",
                                Toast.LENGTH_LONG).show();
                    }
                }));
    }

    private void confirmDeleteContact() {
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.delete_contact)
                .setMessage(R.string.confirm_delete_contact)
                .setPositiveButton(R.string.delete_contact, (d, which) -> {
                    contactsRepository.deleteContact(existingContactId, (success, id, err) -> runOnUiThread(() -> {
                        if (success) {
                            Intent data = new Intent();
                            data.putExtra("deleted", true);
                            setResult(RESULT_OK, data);
                            finishWithSlide();
                        } else {
                            Toast.makeText(this,
                                    err != null ? err : "Could not delete contact.",
                                    Toast.LENGTH_SHORT).show();
                        }
                    }));
                })
                .setNegativeButton(R.string.cancel, null)
                .create();
        LiquidGlassHelper.showGlassDialog(dialog);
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
