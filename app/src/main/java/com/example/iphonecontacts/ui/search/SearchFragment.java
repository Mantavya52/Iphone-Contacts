package com.example.iphonecontacts.ui.search;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.data.model.CallLogItem;
import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.databinding.FragmentSearchBinding;
import com.example.iphonecontacts.ui.main.MainActivity;
import com.example.iphonecontacts.ui.main.MainViewModel;
import com.example.iphonecontacts.util.ContactActionHelper;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.LiquidGlassHelper;
import com.example.iphonecontacts.util.PhoneFormatUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Search View (Image 3) with floating search pill anchored above the IME keyboard.
 */
public class SearchFragment extends Fragment {

    private FragmentSearchBinding binding;
    private MainViewModel viewModel;
    private SearchResultsAdapter adapter;
    private boolean showAllResults = false;
    private int initialCallPreviewLimit = 5;

    private final ActivityResultLauncher<Intent> voiceLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                    ArrayList<String> matches =
                            result.getData().getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                    if (matches != null && !matches.isEmpty() && binding != null) {
                        binding.etSearch.setText(matches.get(0));
                        binding.etSearch.setSelection(binding.etSearch.getText().length());
                    }
                }
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentSearchBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(requireActivity()).get(MainViewModel.class);

        IosAnimHelper.applySpringTouch(binding.btnSearchClose);
        IosAnimHelper.applySpringTouch(binding.btnSeeAll);
        LiquidGlassHelper.attachScrollGlassScrim(binding.rvSearchResults, binding.searchHeaderScrim);
        binding.etSearch.setOnFocusChangeListener((v, hasFocus) ->
                IosAnimHelper.animateSearchFocus(binding.searchPill, hasFocus));

        // Anchor search pill cleanly above soft keyboard using WindowInsetsCompat.Type.ime()
        ViewCompat.setOnApplyWindowInsetsListener(binding.searchRoot, (v, insets) -> {
            Insets imeInsets = insets.getInsets(WindowInsetsCompat.Type.ime());
            Insets sysInsets = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            int bottomMargin = Math.max(imeInsets.bottom, sysInsets.bottom);
            binding.searchBarContainer.setPadding(
                    binding.searchBarContainer.getPaddingLeft(),
                    binding.searchBarContainer.getPaddingTop(),
                    binding.searchBarContainer.getPaddingRight(),
                    bottomMargin + (int) (6 * getResources().getDisplayMetrics().density));
            return insets;
        });

        adapter = new SearchResultsAdapter(new SearchResultsAdapter.OnSearchResultListener() {
            @Override
            public void onCallItemClicked(CallLogItem item) {
                hideKeyboard();
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).launchContactDetail(item.contactId, item.number);
                }
            }

            @Override
            public void onContactItemClicked(Contact contact) {
                hideKeyboard();
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).launchContactDetail(
                            contact.id, contact.getPrimaryPhone());
                }
            }

            @Override
            public void onCallItemCallClicked(CallLogItem item) {
                Contact contact = viewModel != null
                        ? viewModel.findContactByIdOrPhone(item.contactId, item.number)
                        : null;
                ContactActionHelper.callContact(
                        requireContext(),
                        contact,
                        item.number,
                        false,
                        () -> {
                            if (viewModel != null) {
                                viewModel.refreshAllData();
                            }
                        });
            }

            @Override
            public void onContactCallClicked(Contact contact) {
                ContactActionHelper.callContact(
                        requireContext(),
                        contact,
                        null,
                        false,
                        () -> {
                            if (viewModel != null) {
                                viewModel.refreshAllData();
                            }
                        });
            }
        });

        binding.rvSearchResults.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvSearchResults.setAdapter(adapter);
        binding.rvSearchResults.addOnLayoutChangeListener((rv, left, top, right, bottom,
                                                         oldLeft, oldTop, oldRight, oldBottom) -> {
            if (binding == null || showAllResults) {
                return;
            }
            int newHeight = bottom - top;
            int oldHeight = oldBottom - oldTop;
            if (newHeight > 0 && newHeight != oldHeight) {
                String q = binding.etSearch.getText() == null
                        ? ""
                        : binding.etSearch.getText().toString().trim();
                if (q.isEmpty()) {
                    int newLimit = computeInitialPreviewLimit();
                    if (newLimit != initialCallPreviewLimit) {
                        initialCallPreviewLimit = newLimit;
                        binding.rvSearchResults.post(() -> {
                            if (binding != null && isAdded()) {
                                updateSearchResults(binding.etSearch.getText().toString());
                            }
                        });
                    }
                }
            }
        });

        binding.etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                updateSearchResults(s == null ? "" : s.toString());
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        binding.btnSeeAll.setOnClickListener(v -> {
            showAllResults = !showAllResults;
            binding.btnSeeAll.setText(showAllResults ? R.string.show_less : R.string.see_all);
            updateSearchResults(binding.etSearch.getText().toString());
        });

        binding.btnSearchClose.setOnClickListener(v -> {
            String current = binding.etSearch.getText().toString();
            if (!TextUtils.isEmpty(current)) {
                binding.etSearch.setText("");
            } else {
                hideKeyboard();
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).closeSearch();
                }
            }
        });

        binding.btnVoiceSearch.setOnClickListener(v -> launchVoiceInput());

        viewModel.getFilteredCalls().observe(getViewLifecycleOwner(), items ->
                updateSearchResults(binding.etSearch.getText().toString()));
        viewModel.getAllContacts().observe(getViewLifecycleOwner(), contacts ->
                updateSearchResults(binding.etSearch.getText().toString()));
        viewModel.getBlockedMatchKeys().observe(getViewLifecycleOwner(), keys -> syncBlockedState());
        viewModel.getBlockedContactIds().observe(getViewLifecycleOwner(), ids -> syncBlockedState());
    }

    private void syncBlockedState() {
        if (adapter == null || viewModel == null) {
            return;
        }
        adapter.setBlockedState(
                viewModel.getBlockedMatchKeys().getValue(),
                viewModel.getBlockedContactIds().getValue());
    }

    public void onSearchActivated() {
        onSearchActivated(false);
    }

    public void onSearchActivated(boolean startVoice) {
        if (binding == null) {
            return;
        }
        showAllResults = false;
        binding.btnSeeAll.setText(R.string.see_all);
        IosAnimHelper.animateFadeSlideIn(binding.searchBarContainer);
        updateSearchResults(binding.etSearch.getText().toString());
        if (startVoice) {
            launchVoiceInput();
            return;
        }
        binding.etSearch.postDelayed(() -> {
            if (binding == null || getActivity() == null) {
                return;
            }
            binding.etSearch.requestFocus();
            WindowInsetsControllerCompat controller =
                    WindowCompat.getInsetsController(requireActivity().getWindow(), binding.etSearch);
            if (controller != null) {
                controller.show(WindowInsetsCompat.Type.ime());
            }
            InputMethodManager imm = (InputMethodManager) requireContext()
                    .getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showSoftInput(binding.etSearch, InputMethodManager.SHOW_IMPLICIT);
            }
        }, 120);
    }

    private void hideKeyboard() {
        if (binding == null || getActivity() == null) {
            return;
        }
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(requireActivity().getWindow(), binding.etSearch);
        if (controller != null) {
            controller.hide(WindowInsetsCompat.Type.ime());
        }
        InputMethodManager imm = (InputMethodManager) requireContext()
                .getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(binding.etSearch.getWindowToken(), 0);
        }
    }

    private void launchVoiceInput() {
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault());
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Search Contacts or Calls");
        try {
            voiceLauncher.launch(intent);
        } catch (Exception e) {
            Toast.makeText(requireContext(), R.string.toast_voice_search_unavailable, Toast.LENGTH_SHORT).show();
        }
    }

    private int computeInitialPreviewLimit() {
        if (binding == null) {
            return 5;
        }
        int rvHeight = binding.rvSearchResults.getHeight();
        if (rvHeight <= 0) {
            return 5;
        }
        float density = getResources().getDisplayMetrics().density;
        float fontScale = Math.max(1f, getResources().getConfiguration().fontScale);
        int vertPad = binding.rvSearchResults.getPaddingTop()
                + binding.rvSearchResults.getPaddingBottom();
        int footerHeight = Math.round(58f * density * fontScale);
        int rowHeight = Math.round(64f * density * fontScale);
        int availableForRows = rvHeight - vertPad - footerHeight;
        if (availableForRows <= 0) {
            return 1;
        }
        return Math.max(1, Math.min(5, availableForRows / rowHeight));
    }

    private void updateSearchResults(String query) {
        if (binding == null) {
            return;
        }
        String trimmed = query == null ? "" : query.trim();
        if (trimmed.isEmpty()) {
            binding.tvSearchSectionTitle.setText(R.string.calls_title);
            List<CallLogItem> calls = viewModel.searchCalls("");
            int maxPreview = showAllResults ? calls.size() : computeInitialPreviewLimit();
            if (!showAllResults) {
                initialCallPreviewLimit = maxPreview;
            }
            int limit = Math.min(maxPreview, calls.size());
            List<CallLogItem> preview = calls.subList(0, limit);
            adapter.submitResults(preview, Collections.emptyList(),
                    getString(R.string.search_footer_hint));
        } else {
            binding.tvSearchSectionTitle.setText(R.string.results);
            List<CallLogItem> matchingCalls = viewModel.searchCalls(trimmed);
            List<Contact> matchingContacts = viewModel.searchContacts(trimmed);

            int callLimit = showAllResults ? matchingCalls.size() : Math.min(5, matchingCalls.size());
            int contactLimit = showAllResults ? matchingContacts.size() : Math.min(10, matchingContacts.size());

            List<CallLogItem> shownCalls = matchingCalls.subList(0, callLimit);
            List<Contact> shownContacts = matchingContacts.subList(0, contactLimit);

            String footer = (shownCalls.isEmpty() && shownContacts.isEmpty())
                    ? "No matches for \"" + trimmed + "\""
                    : "";
            adapter.submitResults(shownCalls, shownContacts, footer);
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
