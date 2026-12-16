package com.example.iphonecontacts.ui.create;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.data.repository.ContactsRepository;
import com.example.iphonecontacts.databinding.ActivityPickExistingContactBinding;
import com.example.iphonecontacts.ui.contacts.AlphabetIndexView;
import com.example.iphonecontacts.util.ContactActionHelper;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.LiquidGlassHelper;
import com.example.iphonecontacts.util.PhoneFormatUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Full-screen iOS 26 Contacts picker for "Add to Existing Contact" from the Keypad screen.
 * Selecting a contact opens Edit Contact with the dialed phone number appended for confirmation.
 */
public class PickExistingContactActivity extends AppCompatActivity {

    public static final String EXTRA_PHONE_NUMBER = "extra_phone_number";
    /** When true the picker returns the chosen contact's number instead of opening Edit Contact. */
    public static final String EXTRA_PICK_FOR_RESULT = "extra_pick_for_result";
    public static final String EXTRA_RESULT_NUMBER = "extra_result_number";
    public static final String EXTRA_RESULT_NAME = "extra_result_name";

    private ActivityPickExistingContactBinding binding;
    private ContactsRepository contactsRepository;
    private PickContactAdapter adapter;
    private LinearLayoutManager layoutManager;
    private List<Contact> allContacts = Collections.emptyList();
    private String phoneToAdd = "";

    private final ActivityResultLauncher<Intent> editContactLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK) {
                    setResult(RESULT_OK, result.getData());
                    finishWithSlide();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        binding = ActivityPickExistingContactBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        phoneToAdd = getIntent().getStringExtra(EXTRA_PHONE_NUMBER);
        if (phoneToAdd == null) {
            phoneToAdd = "";
        }
        contactsRepository = new ContactsRepository(this);

        setupInsets();
        setupViews();
        loadContacts();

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
            float density = getResources().getDisplayMetrics().density;
            binding.pickTopContainer.setPadding(
                    sys.left,
                    sys.top + (int) (4 * density),
                    sys.right,
                    binding.pickTopContainer.getPaddingBottom());
            binding.rvPickContacts.setPadding(
                    sys.left,
                    binding.rvPickContacts.getPaddingTop(),
                    sys.right,
                    sys.bottom + (int) (28 * density));
            ViewGroup.LayoutParams idxLp = binding.pickAlphabetIndex.getLayoutParams();
            if (idxLp instanceof ViewGroup.MarginLayoutParams) {
                ((ViewGroup.MarginLayoutParams) idxLp).bottomMargin =
                        Math.round(24f * density) + sys.bottom;
                binding.pickAlphabetIndex.setLayoutParams(idxLp);
            }
            return insets;
        });
    }

    private void setupViews() {
        IosAnimHelper.applySpringTouch(binding.btnPickCancel);
        binding.btnPickCancel.setOnClickListener(v -> finishWithSlide());

        layoutManager = new LinearLayoutManager(this);
        binding.rvPickContacts.setLayoutManager(layoutManager);
        binding.pickHeaderBlur.attachToRecyclerView(binding.rvPickContacts);
        LiquidGlassHelper.attachScrollGlassScrim(binding.rvPickContacts, binding.pickHeaderScrim);

        binding.pickTopContainer.addOnLayoutChangeListener((v, left, top, right, bottom,
                                                            oldLeft, oldTop, oldRight, oldBottom) -> {
            int headerHeight = bottom - top;
            if (headerHeight > 0 && binding.rvPickContacts.getPaddingTop() != headerHeight) {
                boolean atTop = !binding.rvPickContacts.canScrollVertically(-1);
                binding.rvPickContacts.setPadding(
                        binding.rvPickContacts.getPaddingLeft(),
                        headerHeight,
                        binding.rvPickContacts.getPaddingRight(),
                        binding.rvPickContacts.getPaddingBottom());
                ViewGroup.LayoutParams scrimLp = binding.pickHeaderScrim.getLayoutParams();
                int scrimH = headerHeight + (int) (18 * getResources().getDisplayMetrics().density);
                if (scrimLp != null && scrimLp.height != scrimH) {
                    scrimLp.height = scrimH;
                    binding.pickHeaderScrim.setLayoutParams(scrimLp);
                }
                ViewGroup.LayoutParams blurLp = binding.pickHeaderBlur.getLayoutParams();
                if (blurLp != null && blurLp.height != headerHeight) {
                    blurLp.height = headerHeight;
                    binding.pickHeaderBlur.setLayoutParams(blurLp);
                }
                if (atTop) {
                    layoutManager.scrollToPositionWithOffset(0, headerHeight);
                }
            }
        });

        binding.etPickSearch.setOnFocusChangeListener((v, hasFocus) ->
                IosAnimHelper.animateSearchFocus(binding.pickSearchPill, hasFocus));

        adapter = new PickContactAdapter(contact -> {
            if (getIntent().getBooleanExtra(EXTRA_PICK_FOR_RESULT, false)) {
                pickNumberForResult(contact);
                return;
            }
            Intent intent = new Intent(this, CreateEditContactActivity.class);
            intent.putExtra(CreateEditContactActivity.EXTRA_CONTACT_ID, contact.id);
            if (!TextUtils.isEmpty(phoneToAdd)) {
                intent.putExtra(CreateEditContactActivity.EXTRA_PREFILLED_PHONE, phoneToAdd);
            }
            editContactLauncher.launch(intent);
            IosAnimHelper.applyOpenTransition(this);
        });
        binding.rvPickContacts.setAdapter(adapter);

        binding.etPickSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                String q = s == null ? "" : s.toString();
                binding.btnPickClearSearch.setVisibility(TextUtils.isEmpty(q) ? View.GONE : View.VISIBLE);
                renderContacts();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        binding.btnPickClearSearch.setOnClickListener(v -> binding.etPickSearch.setText(""));

        binding.pickAlphabetIndex.setOnLetterSelectedListener(new AlphabetIndexView.OnLetterSelectedListener() {
            @Override
            public void onLetterSelected(String letter) {
                binding.tvPickIndexBubble.setText(letter);
                IosAnimHelper.animateBubbleShow(binding.tvPickIndexBubble);
                int pos = adapter.getPositionForSection(letter);
                if (pos >= 0) {
                    layoutManager.scrollToPositionWithOffset(pos, binding.rvPickContacts.getPaddingTop());
                }
            }

            @Override
            public void onTouchEnd() {
                IosAnimHelper.animateBubbleHide(binding.tvPickIndexBubble);
            }
        });
    }

    private void loadContacts() {
        contactsRepository.loadAllContacts(snapshot -> runOnUiThread(() -> {
            allContacts = snapshot != null && snapshot.contacts != null
                    ? snapshot.contacts
                    : Collections.emptyList();
            renderContacts();
        }));
    }

    private void renderContacts() {
        String rawQuery = binding.etPickSearch.getText().toString().trim().toLowerCase();
        String qDigits = PhoneFormatUtils.normalizeDigits(rawQuery);
        List<Contact> filtered = new ArrayList<>();
        for (Contact c : allContacts) {
            if (TextUtils.isEmpty(rawQuery)) {
                filtered.add(c);
            } else {
                boolean nameMatch = c.displayName != null && c.displayName.toLowerCase().contains(rawQuery);
                boolean companyMatch = c.company != null && c.company.toLowerCase().contains(rawQuery);
                boolean phoneMatch = false;
                if (!TextUtils.isEmpty(qDigits)) {
                    for (Contact.PhoneEntry p : c.phones) {
                        if (PhoneFormatUtils.normalizeDigits(p.number).contains(qDigits)) {
                            phoneMatch = true;
                            break;
                        }
                    }
                }
                if (nameMatch || companyMatch || phoneMatch) {
                    filtered.add(c);
                }
            }
        }
        adapter.submitData(filtered);
        binding.tvPickEmpty.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void pickNumberForResult(Contact contact) {
        if (contact.getValidPhones().isEmpty()) {
            Toast.makeText(this, R.string.speed_dial_contact_no_number, Toast.LENGTH_SHORT).show();
            return;
        }
        ContactActionHelper.resolveNumber(
                this,
                contact,
                null,
                R.string.choose_number_to_call,
                null,
                number -> {
                    Intent data = new Intent();
                    data.putExtra(EXTRA_RESULT_NUMBER, number);
                    data.putExtra(EXTRA_RESULT_NAME, contact.displayName);
                    setResult(RESULT_OK, data);
                    finishWithSlide();
                });
    }

    private void finishWithSlide() {
        finish();
        IosAnimHelper.applyCloseTransition(this);
    }
}
