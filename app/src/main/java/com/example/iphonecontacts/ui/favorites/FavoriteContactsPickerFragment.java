package com.example.iphonecontacts.ui.favorites;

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
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.data.repository.BlockedNumbersRepository;
import com.example.iphonecontacts.databinding.FragmentFavoritePickerBinding;
import com.example.iphonecontacts.ui.contacts.AlphabetIndexView;
import com.example.iphonecontacts.ui.main.MainActivity;
import com.example.iphonecontacts.ui.main.MainViewModel;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.LiquidGlassHelper;
import com.example.iphonecontacts.util.PhoneFormatUtils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Full-screen iOS Contacts picker allowing users to select one or more contacts to add to Favourites.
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
        binding.rvPickerContacts.setAdapter(adapter);

        binding.btnPickerCancel.setOnClickListener(v -> closePicker());

        binding.btnPickerAdd.setOnClickListener(v -> {
            List<Long> selected = adapter.getSelectedIds();
            if (!selected.isEmpty()) {
                if (pickerMode == PickerMode.BLOCK) {
                    viewModel.blockContacts(selected);
                    if (getContext() != null) {
                        String msg = selected.size() == 1
                                ? getString(R.string.contact_blocked_toast)
                                : getString(R.string.contacts_blocked_toast, selected.size());
                        Toast.makeText(getContext(), msg, Toast.LENGTH_SHORT).show();
                    }
                } else {
                    viewModel.addFavorites(selected);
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
        int count = adapter != null ? adapter.getSelectedIds().size() : 0;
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

    private void renderContacts() {
        if (binding == null) {
            return;
        }
        List<Contact> allContacts = viewModel.getAllContacts().getValue();
        boolean isBlockMode = pickerMode == PickerMode.BLOCK;

        Set<Long> disabledIds = new HashSet<>();
        int disabledSubtitleResId;
        if (isBlockMode) {
            disabledSubtitleResId = R.string.already_blocked;
            Set<String> blockedKeys = viewModel.getBlockedMatchKeys().getValue();
            Set<Long> blockedIds = viewModel.getBlockedContactIds().getValue();
            if (allContacts != null) {
                for (Contact c : allContacts) {
                    if (BlockedNumbersRepository.isContactInBlockedSets(c, blockedKeys, blockedIds)) {
                        disabledIds.add(c.id);
                    }
                }
            }
        } else {
            disabledSubtitleResId = R.string.already_in_favourites;
            List<Contact> currentFavs = viewModel.getAllFavorites().getValue();
            if (currentFavs != null) {
                for (Contact f : currentFavs) {
                    disabledIds.add(f.id);
                }
            }
        }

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

        adapter.submitData(filtered, disabledIds, disabledSubtitleResId);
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
