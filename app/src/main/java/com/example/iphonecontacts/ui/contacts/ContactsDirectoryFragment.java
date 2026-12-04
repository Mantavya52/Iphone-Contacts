package com.example.iphonecontacts.ui.contacts;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.databinding.FragmentContactsDirectoryBinding;
import com.example.iphonecontacts.ui.main.MainActivity;
import com.example.iphonecontacts.ui.main.MainViewModel;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.LiquidGlassHelper;

import java.util.List;

/**
 * Contacts Directory screen with Liquid Glass floating header, My Card, grouped A-Z list, and quick-scroll strip.
 */
public class ContactsDirectoryFragment extends Fragment {

    private FragmentContactsDirectoryBinding binding;
    private MainViewModel viewModel;
    private ContactsAdapter adapter;
    private LinearLayoutManager layoutManager;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentContactsDirectoryBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(requireActivity()).get(MainViewModel.class);

        IosAnimHelper.applySpringTouch(binding.btnAddContact);

        layoutManager = new LinearLayoutManager(requireContext());
        binding.rvContacts.setLayoutManager(layoutManager);

        LiquidGlassHelper.attachScrollGlassScrim(binding.rvContacts, binding.contactsHeaderScrim);
        binding.topHeaderContainer.addOnLayoutChangeListener((v, left, top, right, bottom,
                                                            oldLeft, oldTop, oldRight, oldBottom) -> {
            int headerHeight = bottom - top;
            if (binding != null && headerHeight > 0 && binding.rvContacts.getPaddingTop() != headerHeight) {
                boolean atTop = !binding.rvContacts.canScrollVertically(-1);
                binding.rvContacts.setPadding(
                        binding.rvContacts.getPaddingLeft(),
                        headerHeight,
                        binding.rvContacts.getPaddingRight(),
                        binding.rvContacts.getPaddingBottom());
                ViewGroup.LayoutParams scrimLp = binding.contactsHeaderScrim.getLayoutParams();
                if (scrimLp != null && scrimLp.height != headerHeight + 24) {
                    scrimLp.height = headerHeight + (int) (18 * getResources().getDisplayMetrics().density);
                    binding.contactsHeaderScrim.setLayoutParams(scrimLp);
                }
                if (atTop) {
                    layoutManager.scrollToPositionWithOffset(0, headerHeight);
                }
            }
        });

        adapter = new ContactsAdapter(new ContactsAdapter.OnContactClickListener() {
            @Override
            public void onContactClick(Contact contact) {
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).launchContactDetail(contact.id, contact.getPrimaryPhone());
                }
            }

            @Override
            public void onMyCardClick(Contact myCard) {
                if (myCard != null && myCard.id > 0 && getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).launchContactDetail(myCard.id, myCard.getPrimaryPhone());
                } else if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).launchCreateContact(null);
                }
            }
        });
        binding.rvContacts.setAdapter(adapter);

        binding.btnAddContact.setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).launchCreateContact(null);
            }
        });

        IosAnimHelper.applySpringTouch(binding.inlineSearchContacts);
        binding.inlineSearchContacts.setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).openSearch();
            }
        });

        viewModel.getCallLayoutMode().observe(getViewLifecycleOwner(), mode -> {
            boolean isClassic = mode == MainViewModel.CallLayoutMode.CLASSIC;
            binding.inlineSearchContacts.setVisibility(isClassic ? View.VISIBLE : View.GONE);
        });

        binding.alphabetIndex.setOnLetterSelectedListener(new AlphabetIndexView.OnLetterSelectedListener() {
            @Override
            public void onLetterSelected(String letter) {
                binding.tvIndexBubble.setText(letter);
                IosAnimHelper.animateBubbleShow(binding.tvIndexBubble);
                int pos = adapter.getPositionForSection(letter);
                if (pos >= 0) {
                    layoutManager.scrollToPositionWithOffset(pos, binding.rvContacts.getPaddingTop());
                }
            }

            @Override
            public void onTouchEnd() {
                IosAnimHelper.animateBubbleHide(binding.tvIndexBubble);
            }
        });

        viewModel.getSelectedAccountTitle().observe(getViewLifecycleOwner(), title ->
                binding.tvDirectoryTitle.setText(title));

        viewModel.getSelectedAccountFilter().observe(getViewLifecycleOwner(), filter -> renderContacts());
        viewModel.getAllContacts().observe(getViewLifecycleOwner(), contacts -> renderContacts());
        viewModel.getMyCard().observe(getViewLifecycleOwner(), myCard -> renderContacts());
    }

    private void renderContacts() {
        List<Contact> filtered = viewModel.getContactsForActiveAccount();
        Contact myCard = viewModel.getMyCard().getValue();
        adapter.submitData(myCard, filtered);
        binding.tvContactsEmpty.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
