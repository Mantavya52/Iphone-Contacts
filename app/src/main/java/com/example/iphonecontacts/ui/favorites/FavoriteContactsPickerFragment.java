package com.example.iphonecontacts.ui.favorites;

import android.app.AlertDialog;
import android.content.Context;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.data.model.FavoriteContact;
import com.example.iphonecontacts.data.repository.BlockedNumbersRepository;
import com.example.iphonecontacts.data.repository.FavoritesRepository;
import com.example.iphonecontacts.databinding.FragmentFavoritePickerBinding;
import com.example.iphonecontacts.ui.contacts.AlphabetIndexView;
import com.example.iphonecontacts.ui.main.MainActivity;
import com.example.iphonecontacts.ui.main.MainViewModel;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.LiquidGlassHelper;
import com.example.iphonecontacts.util.PhoneFormatUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Full-screen iOS Contacts picker allowing users to select single or multiple contacts/numbers
 * to add to Favourites (or Block).
 */
public class FavoriteContactsPickerFragment extends Fragment {

    public enum PickerMode {
        FAVORITES,
        BLOCK
    }

    private FragmentFavoritePickerBinding binding;
    private MainViewModel viewModel;
    private FavoriteContactsPickerAdapter adapter;
    private LinearLayoutManager layoutManager;
    private PickerMode pickerMode = PickerMode.FAVORITES;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentFavoritePickerBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(requireActivity()).get(MainViewModel.class);

        IosAnimHelper.applySpringTouch(binding.btnPickerCancel);
        IosAnimHelper.applySpringTouch(binding.btnPickerAdd);

        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            if (binding != null) {
                float density = getResources().getDisplayMetrics().density;
                int bottomPad = Math.round(28f * density) + sys.bottom;
                if (binding.rvPickerContacts.getPaddingBottom() != bottomPad) {
                    binding.rvPickerContacts.setPadding(
                            binding.rvPickerContacts.getPaddingLeft(),
                            binding.rvPickerContacts.getPaddingTop(),
                            binding.rvPickerContacts.getPaddingRight(),
                            bottomPad);
                }
                ViewGroup.MarginLayoutParams idxLp =
                        (ViewGroup.MarginLayoutParams) binding.pickerAlphabetIndex.getLayoutParams();
                int idxBottom = Math.round(24f * density) + sys.bottom;
                if (idxLp.bottomMargin != idxBottom) {
                    idxLp.bottomMargin = idxBottom;
                    binding.pickerAlphabetIndex.setLayoutParams(idxLp);
                }
            }
            return insets;
        });
        ViewCompat.requestApplyInsets(binding.getRoot());

        layoutManager = new LinearLayoutManager(requireContext());
        binding.rvPickerContacts.setLayoutManager(layoutManager);

        binding.pickerHeaderBlur.attachToRecyclerView(binding.rvPickerContacts);
        LiquidGlassHelper.attachScrollGlassScrim(binding.rvPickerContacts, binding.pickerHeaderScrim);
        binding.pickerTopContainer.addOnLayoutChangeListener((v, left, top, right, bottom,
                                                              oldLeft, oldTop, oldRight, oldBottom) -> {
            int headerHeight = bottom - top;
            if (binding != null && headerHeight > 0 && binding.rvPickerContacts.getPaddingTop() != headerHeight) {
                boolean atTop = !binding.rvPickerContacts.canScrollVertically(-1);
                binding.rvPickerContacts.setPadding(
                        binding.rvPickerContacts.getPaddingLeft(),
                        headerHeight,
                        binding.rvPickerContacts.getPaddingRight(),
                        binding.rvPickerContacts.getPaddingBottom());
                ViewGroup.LayoutParams scrimLp = binding.pickerHeaderScrim.getLayoutParams();
                if (scrimLp != null && scrimLp.height != headerHeight + 24) {
                    scrimLp.height = headerHeight + (int) (18 * getResources().getDisplayMetrics().density);
                    binding.pickerHeaderScrim.setLayoutParams(scrimLp);
                }
                ViewGroup.LayoutParams blurLp = binding.pickerHeaderBlur.getLayoutParams();
                if (blurLp != null && blurLp.height != headerHeight) {
                    blurLp.height = headerHeight;
                    binding.pickerHeaderBlur.setLayoutParams(blurLp);
                }
                if (atTop) {
                    layoutManager.scrollToPositionWithOffset(0, headerHeight);
                }
            }
        });

        binding.etPickerSearch.setOnFocusChangeListener((v, hasFocus) ->
                IosAnimHelper.animateSearchFocus(binding.pickerSearchPill, hasFocus));

        adapter = new FavoriteContactsPickerAdapter(this::updateAddButtonState);
        adapter.setMultiPhonePickListener(this::showMultiPhoneSelectionDialog);
        binding.rvPickerContacts.setAdapter(adapter);

        binding.btnPickerCancel.setOnClickListener(v -> closePicker());

        binding.btnPickerAdd.setOnClickListener(v -> {
            if (pickerMode == PickerMode.BLOCK) {
                List<Long> selected = adapter.getSelectedIds();
                if (!selected.isEmpty()) {
                    viewModel.blockContacts(selected);
                    if (getContext() != null) {
                        String msg = selected.size() == 1
                                ? getString(R.string.contact_blocked_toast)
                                : getString(R.string.contacts_blocked_toast, selected.size());
                        Toast.makeText(getContext(), msg, Toast.LENGTH_SHORT).show();
                    }
                }
            } else {
                Map<Long, List<Contact.PhoneEntry>> selections = adapter.getSelectedPhonesByContact();
                if (!selections.isEmpty()) {
                    viewModel.addFavoriteNumbers(selections);
                }
            }
            closePicker();
        });

        binding.etPickerSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                String q = s == null ? "" : s.toString();
                binding.btnPickerClearSearch.setVisibility(TextUtils.isEmpty(q) ? View.GONE : View.VISIBLE);
                renderContacts();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        binding.btnPickerClearSearch.setOnClickListener(v -> binding.etPickerSearch.setText(""));

        binding.pickerAlphabetIndex.setOnLetterSelectedListener(new AlphabetIndexView.OnLetterSelectedListener() {
            @Override
            public void onLetterSelected(String letter) {
                binding.tvPickerIndexBubble.setText(letter);
                IosAnimHelper.animateBubbleShow(binding.tvPickerIndexBubble);
                int pos = adapter.getPositionForSection(letter);
                if (pos >= 0) {
                    layoutManager.scrollToPositionWithOffset(pos, binding.rvPickerContacts.getPaddingTop());
                }
            }

            @Override
            public void onTouchEnd() {
                IosAnimHelper.animateBubbleHide(binding.tvPickerIndexBubble);
            }
        });

        viewModel.getAllContacts().observe(getViewLifecycleOwner(), contacts -> renderContacts());
        viewModel.getAllFavorites().observe(getViewLifecycleOwner(), favs -> {
            if (pickerMode == PickerMode.FAVORITES) {
                renderContacts();
            }
        });
        viewModel.getBlockedMatchKeys().observe(getViewLifecycleOwner(), keys -> {
            if (pickerMode == PickerMode.BLOCK) {
                renderContacts();
            }
        });
        viewModel.getBlockedContactIds().observe(getViewLifecycleOwner(), ids -> {
            if (pickerMode == PickerMode.BLOCK) {
                renderContacts();
            }
        });
        syncPickerModeUi();
    }

    public void setPickerMode(@NonNull PickerMode mode) {
        this.pickerMode = mode;
        syncPickerModeUi();
    }

    public void onPickerActivated() {
        if (binding == null) {
            return;
        }
        syncPickerModeUi();
        binding.etPickerSearch.setText("");
        adapter.clearSelection();
        renderContacts();
        binding.rvPickerContacts.scrollToPosition(0);
    }

    private void syncPickerModeUi() {
        if (binding == null) {
            return;
        }
        boolean isBlockMode = pickerMode == PickerMode.BLOCK;
        binding.tvPickerTitle.setText(isBlockMode ? R.string.block_contacts_title : R.string.contacts_title);
        binding.btnPickerAdd.setTextColor(ContextCompat.getColor(
                requireContext(), isBlockMode ? R.color.ios_red : R.color.ios_blue));
        int count = adapter != null ? adapter.getTotalSelectedCount() : 0;
        updateAddButtonState(count);
    }

    private void updateAddButtonState(int selectedCount) {
        if (binding == null) {
            return;
        }
        boolean enabled = selectedCount > 0;
        binding.btnPickerAdd.setEnabled(enabled);
        binding.btnPickerAdd.setAlpha(enabled ? 1f : 0.45f);
        String actionLabel = getString(pickerMode == PickerMode.BLOCK
                ? R.string.block_action
                : R.string.add);
        binding.btnPickerAdd.setText(enabled ? actionLabel + " (" + selectedCount + ")" : actionLabel);
    }

    private void showMultiPhoneSelectionDialog(@NonNull Contact contact, int adapterPosition) {
        List<Contact.PhoneEntry> validPhones = contact.getValidPhones();
        if (validPhones.isEmpty()) {
            return;
        }

        List<Contact.PhoneEntry> selectablePhones = new ArrayList<>();
        for (Contact.PhoneEntry p : validPhones) {
            if (!viewModel.isFavoriteNumber(contact.id, p.number)) {
                selectablePhones.add(p);
            }
        }
        if (selectablePhones.isEmpty()) {
            return;
        }

        List<Contact.PhoneEntry> currentlyChosen = adapter.getSelectedPhonesForContact(contact.id);
        Set<String> chosenKeys = new HashSet<>();
        for (Contact.PhoneEntry p : currentlyChosen) {
            chosenKeys.add(FavoritesRepository.normalizeKey(p.number));
        }

        String[] items = new String[selectablePhones.size()];
        boolean[] checked = new boolean[selectablePhones.size()];
        for (int i = 0; i < selectablePhones.size(); i++) {
            Contact.PhoneEntry p = selectablePhones.get(i);
            items[i] = p.label + " • " + PhoneFormatUtils.formatPhoneDisplay(p.number);
            checked[i] = chosenKeys.contains(FavoritesRepository.normalizeKey(p.number));
        }

        String title = TextUtils.isEmpty(contact.displayName)
                ? getString(R.string.choose_numbers_for_favorites)
                : contact.displayName;

        AlertDialog dialog = new AlertDialog.Builder(requireContext())
                .setTitle(title)
                .setMultiChoiceItems(items, checked, (d, which, isChecked) -> checked[which] = isChecked)
                .setPositiveButton(R.string.done, (d, w) -> {
                    List<Contact.PhoneEntry> updated = new ArrayList<>();
                    for (int i = 0; i < selectablePhones.size(); i++) {
                        if (checked[i]) {
                            updated.add(selectablePhones.get(i));
                        }
                    }
                    adapter.setSelectedPhonesForContact(contact.id, updated, adapterPosition);
                })
                .setNegativeButton(R.string.cancel, null)
                .create();
        LiquidGlassHelper.showGlassDialog(dialog);
    }

    private void renderContacts() {
        if (binding == null) {
            return;
        }
        List<Contact> allContacts = viewModel.getAllContacts().getValue();
        boolean isBlockMode = pickerMode == PickerMode.BLOCK;

        String rawQuery = binding.etPickerSearch.getText().toString().trim().toLowerCase();
        String qDigits = PhoneFormatUtils.normalizeDigits(rawQuery);

        List<Contact> filtered = new ArrayList<>();
        if (allContacts != null) {
            for (Contact c : allContacts) {
                if (TextUtils.isEmpty(c.getPrimaryPhone())) {
                    continue;
                }
                if (TextUtils.isEmpty(rawQuery)) {
                    filtered.add(c);
                } else {
                    boolean nameMatch = c.displayName != null
                            && c.displayName.toLowerCase().contains(rawQuery);
                    boolean phoneMatch = false;
                    if (!TextUtils.isEmpty(qDigits)) {
                        for (Contact.PhoneEntry p : c.phones) {
                            if (PhoneFormatUtils.normalizeDigits(p.number).contains(qDigits)) {
                                phoneMatch = true;
                                break;
                            }
                        }
                    }
                    if (nameMatch || phoneMatch) {
                        filtered.add(c);
                    }
                }
            }
        }

        if (isBlockMode) {
            Set<Long> disabledIds = new HashSet<>();
            Set<String> blockedKeys = viewModel.getBlockedMatchKeys().getValue();
            Set<Long> blockedIds = viewModel.getBlockedContactIds().getValue();
            if (allContacts != null) {
                for (Contact c : allContacts) {
                    if (BlockedNumbersRepository.isContactInBlockedSets(c, blockedKeys, blockedIds)) {
                        disabledIds.add(c.id);
                    }
                }
            }
            adapter.submitData(filtered, disabledIds, R.string.already_blocked);
        } else {
            Map<Long, Set<String>> existingFavKeys = new HashMap<>();
            List<FavoriteContact> currentFavs = viewModel.getAllFavorites().getValue();
            if (currentFavs != null) {
                for (FavoriteContact fav : currentFavs) {
                    if (fav.contact == null) {
                        continue;
                    }
                    String key = FavoritesRepository.normalizeKey(fav.phoneNumber);
                    if (!TextUtils.isEmpty(key)) {
                        Set<String> set = existingFavKeys.get(fav.contact.id);
                        if (set == null) {
                            set = new HashSet<>();
                            existingFavKeys.put(fav.contact.id, set);
                        }
                        set.add(key);
                    }
                }
            }
            adapter.submitFavoritesData(filtered, existingFavKeys);
        }

        binding.tvPickerEmpty.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void closePicker() {
        hideKeyboard();
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).closeFavoriteContactPicker();
        }
    }

    private void hideKeyboard() {
        if (binding == null || getContext() == null) {
            return;
        }
        InputMethodManager imm = (InputMethodManager) getContext()
                .getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(binding.etPickerSearch.getWindowToken(), 0);
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
