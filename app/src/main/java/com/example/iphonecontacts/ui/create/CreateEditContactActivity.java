package com.example.iphonecontacts.ui.create;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.ContactsContract;
import android.text.TextUtils;
import android.view.View;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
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
                    Toast.makeText(this, "Contacts write permission is required to save contacts.", Toast.LENGTH_SHORT).show();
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
            addPhoneRow(prefilledPhone, "mobile", !TextUtils.isEmpty(prefilledPhone));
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

        binding.btnAddPhoneRow.setOnClickListener(v -> addPhoneRow("", "mobile", true));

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

    private void addPhoneRow(String number, String label, boolean requestFocus) {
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

        row.btnRemovePhone.setOnClickListener(v -> {
            phoneRows.remove(row);
            binding.phoneRowsContainer.removeView(row.getRoot());
            if (phoneRows.isEmpty()) {
                addPhoneRow("", "mobile", false);
            } else {
                refreshPhoneRowUi();
            }
        });

        row.etPhoneNumber.setOnFocusChangeListener((v, hasFocus) -> refreshPhoneCardFocus());

        phoneRows.add(row);
        binding.phoneRowsContainer.addView(row.getRoot());
        refreshPhoneRowUi();

        if (requestFocus) {
            row.etPhoneNumber.post(() -> row.etPhoneNumber.requestFocus());
        }
    }

    private void refreshPhoneRowUi() {
        boolean showRemove = phoneRows.size() > 1;
        for (int i = 0; i < phoneRows.size(); i++) {
            ItemCreatePhoneRowBinding row = phoneRows.get(i);
            row.phoneRowDivider.setVisibility(i == 0 ? View.GONE : View.VISIBLE);
            row.btnRemovePhone.setVisibility(showRemove ? View.VISIBLE : View.GONE);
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
        List<Contact.PhoneEntry> entries = new ArrayList<>();
        for (int i = 0; i < phoneRows.size(); i++) {
            ItemCreatePhoneRowBinding row = phoneRows.get(i);
            String num = row.etPhoneNumber.getText().toString().trim();
            if (!TextUtils.isEmpty(num)) {
                String lbl = row.tvPhoneLabel.getText().toString().trim();
                entries.add(new Contact.PhoneEntry(num, lbl, entries.isEmpty()));
            }
        }
        return entries;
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
            String prefilledMatchKey = PhoneFormatUtils.matchKey(prefilledPhone);
            boolean prefilledAlreadyPresent = false;
            if (contact.phones != null && !contact.phones.isEmpty()) {
                for (Contact.PhoneEntry entry : contact.phones) {
                    addPhoneRow(entry.number, entry.label, false);
                    if (!TextUtils.isEmpty(prefilledMatchKey)
                            && PhoneFormatUtils.matchKey(entry.number).equals(prefilledMatchKey)) {
                        prefilledAlreadyPresent = true;
                    }
                }
            }
            if (!TextUtils.isEmpty(prefilledPhone) && !prefilledAlreadyPresent) {
                addPhoneRow(prefilledPhone, "mobile", true);
            } else if (phoneRows.isEmpty()) {
                addPhoneRow("", "mobile", false);
            }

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
                    Toast.makeText(this, "Could not load selected image.", Toast.LENGTH_SHORT).show();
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
        List<Contact.PhoneEntry> phones = collectPhoneEntries();
        String email = binding.etEmail.getText().toString().trim();
        String notes = binding.etNotes.getText().toString().trim();

        if (TextUtils.isEmpty(first) && TextUtils.isEmpty(last)
                && TextUtils.isEmpty(company) && phones.isEmpty()) {
            Toast.makeText(this, "Enter at least a name or phone number.", Toast.LENGTH_SHORT).show();
            return;
        }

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
                .setMessage("Are you sure you want to delete this contact?")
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
