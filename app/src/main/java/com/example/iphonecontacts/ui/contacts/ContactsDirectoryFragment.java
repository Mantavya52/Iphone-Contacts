package com.example.iphonecontacts.ui.contacts;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.data.model.MyCard;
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
    private boolean pendingResetHeaderScroll = false;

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

        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            if (binding != null) {
                int listBottomPad = getResources().getDimensionPixelSize(
                        R.dimen.ios_list_bottom_clearance) + sys.bottom;
                if (binding.rvContacts.getPaddingBottom() != listBottomPad) {
                    binding.rvContacts.setPadding(
                            binding.rvContacts.getPaddingLeft(),
                            binding.rvContacts.getPaddingTop(),
                            binding.rvContacts.getPaddingRight(),
                            listBottomPad);
                }
                ViewGroup.MarginLayoutParams idxLp =
                        (ViewGroup.MarginLayoutParams) binding.alphabetIndex.getLayoutParams();
                int idxBottom = getResources().getDimensionPixelSize(
                        R.dimen.alphabet_index_bottom_margin) + sys.bottom;
                if (idxLp.bottomMargin != idxBottom) {
                    idxLp.bottomMargin = idxBottom;
                    binding.alphabetIndex.setLayoutParams(idxLp);
                }
            }
            return insets;
        });
        ViewCompat.requestApplyInsets(binding.getRoot());

        layoutManager = new LinearLayoutManager(requireContext());
        binding.rvContacts.setLayoutManager(layoutManager);

        binding.contactsHeaderBlur.attachToRecyclerView(binding.rvContacts);
        LiquidGlassHelper.attachScrollGlassScrim(binding.rvContacts, binding.contactsHeaderScrim);
        binding.topHeaderContainer.addOnLayoutChangeListener((v, left, top, right, bottom,
                                                            oldLeft, oldTop, oldRight, oldBottom) -> {
            syncHeaderSpacing();
        });

        adapter = new ContactsAdapter(new ContactsAdapter.OnContactClickListener() {
            @Override
            public void onContactClick(Contact contact) {
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).launchContactDetail(contact.id, contact.getPrimaryPhone());
                }
            }

            @Override
            public void onMyCardClick(MyCard myCard) {
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).launchMyCard();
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
            pendingResetHeaderScroll = true;
            binding.inlineSearchContacts.setVisibility(isClassic ? View.VISIBLE : View.GONE);
            binding.topHeaderContainer.post(this::syncHeaderSpacing);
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

    @Override
    public void onResume() {
        super.onResume();
        if (viewModel != null) {
            viewModel.refreshMyCard();
        }
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && binding != null) {
            if (viewModel != null) {
                viewModel.refreshMyCard();
            }
            binding.topHeaderContainer.post(this::syncHeaderSpacing);
        }
    }

    private void syncHeaderSpacing() {
        if (binding == null) {
            return;
        }
        int headerHeight = binding.topHeaderContainer.getHeight();
        if (headerHeight <= 0) {
            return;
        }
        int oldPaddingTop = binding.rvContacts.getPaddingTop();
        int firstPos = layoutManager.findFirstVisibleItemPosition();
        View firstChild = layoutManager.findViewByPosition(0);
        boolean nearTop = pendingResetHeaderScroll
                || oldPaddingTop == 0
                || !binding.rvContacts.canScrollVertically(-1)
                || (firstPos == 0 && firstChild != null && firstChild.getTop() >= oldPaddingTop - 8);

        if (oldPaddingTop != headerHeight) {
            binding.rvContacts.setPadding(
                    binding.rvContacts.getPaddingLeft(),
                    headerHeight,
                    binding.rvContacts.getPaddingRight(),
                    binding.rvContacts.getPaddingBottom());
            int scrimHeight = headerHeight + (int) (18 * getResources().getDisplayMetrics().density);
            ViewGroup.LayoutParams scrimLp = binding.contactsHeaderScrim.getLayoutParams();
            if (scrimLp != null && scrimLp.height != scrimHeight) {
                scrimLp.height = scrimHeight;
                binding.contactsHeaderScrim.setLayoutParams(scrimLp);
            }
            ViewGroup.LayoutParams blurLp = binding.contactsHeaderBlur.getLayoutParams();
            if (blurLp != null && blurLp.height != headerHeight) {
                blurLp.height = headerHeight;
                binding.contactsHeaderBlur.setLayoutParams(blurLp);
            }
            if (nearTop) {
                pendingResetHeaderScroll = false;
                layoutManager.scrollToPositionWithOffset(0, headerHeight);
                binding.rvContacts.post(() -> {
                    if (binding != null) {
                        layoutManager.scrollToPositionWithOffset(0, headerHeight);
                        binding.contactsHeaderBlur.resetScrollState();
                        binding.contactsHeaderScrim.setAlpha(0f);
                    }
                });
            } else if (headerHeight > oldPaddingTop) {
                int delta = headerHeight - oldPaddingTop;
                binding.rvContacts.post(() -> {
                    if (binding != null) {
                        binding.rvContacts.scrollBy(0, -delta);
                    }
                });
            }
        } else if (pendingResetHeaderScroll) {
            pendingResetHeaderScroll = false;
            layoutManager.scrollToPositionWithOffset(0, headerHeight);
            binding.rvContacts.post(() -> {
                if (binding != null) {
                    layoutManager.scrollToPositionWithOffset(0, headerHeight);
                    binding.contactsHeaderBlur.resetScrollState();
                    binding.contactsHeaderScrim.setAlpha(0f);
                }
            });
        }
    }

    private void renderContacts() {
        List<Contact> filtered = viewModel.getContactsForActiveAccount();
        MyCard myCard = viewModel.getMyCard().getValue();
        adapter.submitData(myCard, filtered);
        binding.tvContactsEmpty.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
