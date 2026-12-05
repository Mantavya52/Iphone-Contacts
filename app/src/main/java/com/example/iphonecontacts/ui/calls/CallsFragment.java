package com.example.iphonecontacts.ui.calls;

import android.app.AlertDialog;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.OvershootInterpolator;
import android.widget.ArrayAdapter;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.data.model.CallLogItem;
import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.databinding.FragmentCallsBinding;
import com.example.iphonecontacts.ui.main.MainActivity;
import com.example.iphonecontacts.ui.main.MainViewModel;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.IosListItemAnimator;
import com.example.iphonecontacts.util.LiquidGlassHelper;
import com.example.iphonecontacts.util.LiquidMorphPopoverHelper;
import com.example.iphonecontacts.util.PhoneFormatUtils;

import java.util.List;

/**
 * Calls / Favorites & Recents screen (Images 6 & 7) with floating Filter & Layout Popover.
 */
public class CallsFragment extends Fragment {

    private FragmentCallsBinding binding;
    private MainViewModel viewModel;
    private RecentsAdapter adapter;
    private LinearLayoutManager callsLm;
    private boolean isEditMode = false;
    private boolean isPopoverVisible = false;
    private boolean pendingResetHeaderScroll = false;
    private LiquidGlassHelper.GlassButtonTintController filterButtonTintController;
    private LiquidMorphPopoverHelper popoverMorphHelper;
    private OnBackPressedCallback popoverBackCallback;
    private RecentContextMenuController contextMenuController;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentCallsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(requireActivity()).get(MainViewModel.class);

        IosAnimHelper.applySpringTouch(binding.btnEditCalls);
        filterButtonTintController = new LiquidGlassHelper.GlassButtonTintController(binding.btnCallsFilter);
        IosAnimHelper.applySpringTouch(binding.btnCallsFilter, pressed -> {
            if (filterButtonTintController != null) {
                filterButtonTintController.setPressed(pressed);
            }
        });

        popoverBackCallback = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                if (isVisible() && !isHidden() && isPopoverVisible) {
                    hidePopover();
                } else {
                    setEnabled(false);
                }
            }
        };

        popoverMorphHelper = LiquidMorphPopoverHelper.attach(
                binding.popoverScrim,
                binding.filterPopoverCard,
                binding.btnCallsFilter);
        popoverMorphHelper.setBackdropSource(binding.callsContentContainer);
        popoverMorphHelper.setAnchorTintController(filterButtonTintController);
        popoverMorphHelper.setMorphListener(new LiquidMorphPopoverHelper.MorphListener() {
            @Override
            public void onCloseEnd() {
                if (popoverBackCallback != null) {
                    popoverBackCallback.setEnabled(false);
                }
            }
        });

        contextMenuController = new RecentContextMenuController(
                binding,
                item -> viewModel.deleteCallItem(item));

        adapter = new RecentsAdapter(
                true,
                new FavoritesGridAdapter.OnFavoriteClickListener() {
                    @Override
                    public void onFavoriteCall(Contact contact) {
                        PhoneFormatUtils.placeCall(requireContext(), contact.getPrimaryPhone());
                    }

                    @Override
                    public void onFavoriteOpenDetail(Contact contact) {
                        if (getActivity() instanceof MainActivity) {
                            ((MainActivity) getActivity()).launchContactDetail(
                                    contact.id, contact.getPrimaryPhone());
                        }
                    }

                    @Override
                    public void onShowAllClicked() {
                        showAllFavoritesDialog();
                    }
                },
                new RecentsAdapter.OnCallRowListener() {
                    @Override
                    public void onRowClicked(CallLogItem item) {
                        if (getActivity() instanceof MainActivity) {
                            ((MainActivity) getActivity()).launchContactDetail(item.contactId, item.number);
                        }
                    }

                    @Override
                    public void onRowLongClicked(CallLogItem item, View rowView) {
                        if (isPopoverVisible) {
                            hidePopover();
                        }
                        if (contextMenuController != null) {
                            contextMenuController.show(
                                    item,
                                    rowView,
                                    getViewLifecycleOwner(),
                                    requireActivity().getOnBackPressedDispatcher());
                        }
                    }

                    @Override
                    public void onCallButtonClicked(CallLogItem item) {
                        PhoneFormatUtils.placeCall(requireContext(), item.number);
                    }

                    @Override
                    public void onDeleteClicked(CallLogItem item) {
                        viewModel.deleteCallItem(item);
                    }
                },
                new RecentsAdapter.OnHeaderSearchListener() {
                    @Override
                    public void onSearchClicked() {
                        if (getActivity() instanceof MainActivity) {
                            ((MainActivity) getActivity()).openSearch();
                        }
                    }

                    @Override
                    public void onVoiceSearchClicked() {
                        if (getActivity() instanceof MainActivity) {
                            ((MainActivity) getActivity()).openSearch(true);
                        }
                    }
                });

        callsLm = new LinearLayoutManager(requireContext());
        binding.rvCalls.setLayoutManager(callsLm);
        binding.rvCalls.setItemAnimator(new IosListItemAnimator());
        binding.rvCalls.setAdapter(adapter);

        binding.callsHeaderBlur.attachToRecyclerView(binding.rvCalls);
        LiquidGlassHelper.attachScrollGlassScrim(binding.rvCalls, binding.callsHeaderScrim);
        binding.topHeaderContainer.addOnLayoutChangeListener((v, left, top, right, bottom,
                                                            oldLeft, oldTop, oldRight, oldBottom) -> {
            syncHeaderSpacing();
        });

        binding.btnEditCalls.setOnClickListener(v -> {
            isEditMode = !isEditMode;
            if (isEditMode && contextMenuController != null) {
                contextMenuController.dismissImmediate();
            }
            binding.btnEditCalls.setText(isEditMode ? R.string.done : R.string.edit);
            adapter.setEditMode(isEditMode);
        });

        binding.btnCallsFilter.setOnClickListener(v -> togglePopover());
        binding.popoverScrim.setOnClickListener(v -> hidePopover());

        binding.optLayoutClassic.setOnClickListener(v -> {
            viewModel.setCallLayoutMode(MainViewModel.CallLayoutMode.CLASSIC);
            hidePopover();
        });
        binding.optLayoutUnified.setOnClickListener(v -> {
            viewModel.setCallLayoutMode(MainViewModel.CallLayoutMode.UNIFIED);
            hidePopover();
        });

        binding.optFilterCalls.setOnClickListener(v -> {
            viewModel.setCallFilterType(MainViewModel.CallFilterType.ALL);
            hidePopover();
        });
        binding.optFilterMissed.setOnClickListener(v -> {
            viewModel.setCallFilterType(MainViewModel.CallFilterType.MISSED);
            hidePopover();
        });
        binding.optFilterVoicemail.setOnClickListener(v -> {
            viewModel.setCallFilterType(MainViewModel.CallFilterType.VOICEMAIL);
            hidePopover();
        });
        binding.optFilterSpam.setOnClickListener(v -> {
            viewModel.setCallFilterType(MainViewModel.CallFilterType.SPAM);
            hidePopover();
        });

        binding.optManageFiltering.setOnClickListener(v -> {
            hidePopover();
            showManageFilteringDialog();
        });

        binding.btnSegAll.setOnClickListener(v ->
                viewModel.setCallFilterType(MainViewModel.CallFilterType.ALL));
        binding.btnSegMissed.setOnClickListener(v ->
                viewModel.setCallFilterType(MainViewModel.CallFilterType.MISSED));

        observeViewModel();
    }

    private void observeViewModel() {
        viewModel.getFavoritesGrid().observe(getViewLifecycleOwner(), favs -> adapter.setFavorites(favs));

        viewModel.getFilteredCalls().observe(getViewLifecycleOwner(), calls -> {
            adapter.setCalls(calls);
            updateEmptyState();
        });

        viewModel.getCallLayoutMode().observe(getViewLifecycleOwner(), mode -> {
            boolean unified = mode == MainViewModel.CallLayoutMode.UNIFIED;
            adapter.setShowFavoritesGrid(unified);
            if (contextMenuController != null) {
                contextMenuController.setClassicMode(!unified);
            }
            binding.ivWireframeClassic.setImageResource(
                    unified ? R.drawable.ic_wireframe_classic : R.drawable.ic_wireframe_classic_selected);
            binding.radioClassic.setBackgroundResource(
                    unified ? R.drawable.bg_radio_unselected : R.drawable.bg_radio_selected);
            binding.ivCheckClassic.setVisibility(unified ? View.GONE : View.VISIBLE);
            binding.ivWireframeUnified.setImageResource(
                    unified ? R.drawable.ic_wireframe_unified : R.drawable.ic_wireframe_unified_unselected);
            binding.radioUnified.setBackgroundResource(
                    unified ? R.drawable.bg_radio_selected : R.drawable.bg_radio_unselected);
            binding.ivCheckUnified.setVisibility(unified ? View.VISIBLE : View.GONE);

            pendingResetHeaderScroll = true;
            binding.tvCallsTitle.setVisibility(unified ? View.VISIBLE : View.GONE);
            binding.segmentedCallsFilter.setVisibility(unified ? View.GONE : View.VISIBLE);
            binding.topHeaderContainer.post(this::syncHeaderSpacing);
            if (!unified) {
                binding.segTabsRow.post(() -> updateSegmentIndicator(
                        viewModel.getCallFilterType().getValue(), false));
            }
            updateEmptyState();
        });

        viewModel.getCallFilterType().observe(getViewLifecycleOwner(), filter -> {
            binding.ivChkCalls.setVisibility(
                    filter == MainViewModel.CallFilterType.ALL ? View.VISIBLE : View.INVISIBLE);
            binding.ivChkMissed.setVisibility(
                    filter == MainViewModel.CallFilterType.MISSED ? View.VISIBLE : View.INVISIBLE);
            binding.ivChkVoicemail.setVisibility(
                    filter == MainViewModel.CallFilterType.VOICEMAIL ? View.VISIBLE : View.INVISIBLE);
            binding.ivChkSpam.setVisibility(
                    filter == MainViewModel.CallFilterType.SPAM ? View.VISIBLE : View.INVISIBLE);

            if (filter == MainViewModel.CallFilterType.MISSED) {
                binding.tvCallsTitle.setText(R.string.filter_missed);
            } else if (filter == MainViewModel.CallFilterType.VOICEMAIL) {
                binding.tvCallsTitle.setText(R.string.filter_voicemail);
            } else if (filter == MainViewModel.CallFilterType.SPAM) {
                binding.tvCallsTitle.setText(R.string.filter_spam);
            } else {
                binding.tvCallsTitle.setText(R.string.calls_title);
            }

            updateSegmentIndicator(filter, true);
        });
    }

    private void syncHeaderSpacing() {
        if (binding == null || callsLm == null) {
            return;
        }
        int headerHeight = binding.topHeaderContainer.getHeight();
        if (headerHeight <= 0) {
            return;
        }
        int oldPaddingTop = binding.rvCalls.getPaddingTop();
        int firstPos = callsLm.findFirstVisibleItemPosition();
        View firstChild = callsLm.findViewByPosition(0);
        boolean nearTop = pendingResetHeaderScroll
                || oldPaddingTop == 0
                || !binding.rvCalls.canScrollVertically(-1)
                || (firstPos == 0 && firstChild != null && firstChild.getTop() >= oldPaddingTop - 8);

        if (oldPaddingTop != headerHeight) {
            binding.rvCalls.setPadding(
                    binding.rvCalls.getPaddingLeft(),
                    headerHeight,
                    binding.rvCalls.getPaddingRight(),
                    binding.rvCalls.getPaddingBottom());
            int scrimHeight = headerHeight + (int) (18 * getResources().getDisplayMetrics().density);
            ViewGroup.LayoutParams scrimLp = binding.callsHeaderScrim.getLayoutParams();
            if (scrimLp != null && scrimLp.height != scrimHeight) {
                scrimLp.height = scrimHeight;
                binding.callsHeaderScrim.setLayoutParams(scrimLp);
            }
            ViewGroup.LayoutParams blurLp = binding.callsHeaderBlur.getLayoutParams();
            if (blurLp != null && blurLp.height != headerHeight) {
                blurLp.height = headerHeight;
                binding.callsHeaderBlur.setLayoutParams(blurLp);
            }
            if (nearTop) {
                pendingResetHeaderScroll = false;
                callsLm.scrollToPositionWithOffset(0, headerHeight);
                binding.rvCalls.post(() -> {
                    if (binding != null) {
                        callsLm.scrollToPositionWithOffset(0, headerHeight);
                        binding.callsHeaderBlur.resetScrollState();
                        binding.callsHeaderScrim.setAlpha(0f);
                    }
                });
            } else if (headerHeight > oldPaddingTop) {
                int delta = headerHeight - oldPaddingTop;
                binding.rvCalls.post(() -> {
                    if (binding != null) {
                        binding.rvCalls.scrollBy(0, -delta);
                    }
                });
            }
        } else if (pendingResetHeaderScroll) {
            pendingResetHeaderScroll = false;
            callsLm.scrollToPositionWithOffset(0, headerHeight);
            binding.rvCalls.post(() -> {
                if (binding != null) {
                    callsLm.scrollToPositionWithOffset(0, headerHeight);
                    binding.callsHeaderBlur.resetScrollState();
                    binding.callsHeaderScrim.setAlpha(0f);
                }
            });
        }
    }

    private void updateEmptyState() {
        List<CallLogItem> calls = viewModel.getFilteredCalls().getValue();
        boolean noCalls = calls == null || calls.isEmpty();
        boolean isClassic = viewModel.getCallLayoutMode().getValue() == MainViewModel.CallLayoutMode.CLASSIC;
        binding.tvCallsEmpty.setVisibility(noCalls && isClassic ? View.VISIBLE : View.GONE);
    }

    private void updateSegmentIndicator(MainViewModel.CallFilterType filter, boolean animate) {
        if (binding == null) {
            return;
        }
        boolean isMissed = filter == MainViewModel.CallFilterType.MISSED;
        boolean showIndicator = filter == MainViewModel.CallFilterType.ALL || isMissed;
        binding.segActiveIndicator.setVisibility(showIndicator ? View.VISIBLE : View.INVISIBLE);

        int totalWidth = binding.segTabsRow.getWidth();
        if (totalWidth > 0 && showIndicator) {
            int segWidth = totalWidth / 2;
            ViewGroup.LayoutParams lp = binding.segActiveIndicator.getLayoutParams();
            if (lp.width != segWidth) {
                lp.width = segWidth;
                binding.segActiveIndicator.setLayoutParams(lp);
            }
            float targetX = isMissed ? segWidth : 0f;
            if (animate) {
                binding.segActiveIndicator.animate()
                        .translationX(targetX)
                        .setDuration(220)
                        .setInterpolator(new OvershootInterpolator(1.0f))
                        .start();
            } else {
                binding.segActiveIndicator.setTranslationX(targetX);
            }
        }

        int primary = ContextCompat.getColor(requireContext(), R.color.ios_text_primary);
        int secondary = ContextCompat.getColor(requireContext(), R.color.ios_text_secondary);
        binding.btnSegAll.setTextColor(filter == MainViewModel.CallFilterType.ALL ? primary : secondary);
        binding.btnSegMissed.setTextColor(isMissed ? primary : secondary);
    }

    private void togglePopover() {
        if (isPopoverVisible) {
            hidePopover();
        } else {
            showPopover();
        }
    }

    private void showPopover() {
        if (binding == null || popoverMorphHelper == null) {
            return;
        }
        isPopoverVisible = true;
        if (popoverBackCallback != null) {
            popoverBackCallback.remove();
            requireActivity().getOnBackPressedDispatcher().addCallback(
                    getViewLifecycleOwner(), popoverBackCallback);
            popoverBackCallback.setEnabled(true);
        }
        popoverMorphHelper.show();
    }

    private void hidePopover() {
        if (!isPopoverVisible && (popoverMorphHelper == null || !popoverMorphHelper.isShowingOrOpening())) {
            return;
        }
        isPopoverVisible = false;
        if (popoverMorphHelper != null) {
            popoverMorphHelper.dismiss();
        }
    }

    private void showAllFavoritesDialog() {
        List<Contact> allFavs = viewModel.getAllFavorites().getValue();
        if (allFavs == null || allFavs.isEmpty()) {
            return;
        }
        String[] labels = new String[allFavs.size()];
        for (int i = 0; i < allFavs.size(); i++) {
            Contact c = allFavs.get(i);
            labels[i] = c.displayName + "  (" + PhoneFormatUtils.formatPhoneDisplay(c.getPrimaryPhone()) + ")";
        }
        AlertDialog dialog = new AlertDialog.Builder(requireContext())
                .setTitle("Favorites")
                .setAdapter(new ArrayAdapter<>(requireContext(), android.R.layout.simple_list_item_1, labels),
                        (d, which) -> {
                            Contact chosen = allFavs.get(which);
                            PhoneFormatUtils.placeCall(requireContext(), chosen.getPrimaryPhone());
                        })
                .setNegativeButton(R.string.cancel, null)
                .create();
        LiquidGlassHelper.showGlassDialog(dialog);
    }

    private void showManageFilteringDialog() {
        String[] options = {
                "Silence Unknown Callers",
                "Highlight Carrier Spam Alerts",
                "Group Consecutive Calls"
        };
        boolean[] checked = {false, true, true};
        AlertDialog dialog = new AlertDialog.Builder(requireContext())
                .setTitle(R.string.manage_filtering)
                .setMultiChoiceItems(options, checked, (d, which, isChecked) -> checked[which] = isChecked)
                .setPositiveButton(R.string.done, null)
                .create();
        LiquidGlassHelper.showGlassDialog(dialog);
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (hidden) {
            isPopoverVisible = false;
            if (popoverMorphHelper != null) {
                popoverMorphHelper.dismissImmediate();
            }
            if (popoverBackCallback != null) {
                popoverBackCallback.setEnabled(false);
            }
            if (contextMenuController != null) {
                contextMenuController.dismissImmediate();
            }
        }
    }

    @Override
    public void onDestroyView() {
        if (contextMenuController != null) {
            contextMenuController.release();
            contextMenuController = null;
        }
        if (popoverBackCallback != null) {
            popoverBackCallback.setEnabled(false);
            popoverBackCallback.remove();
            popoverBackCallback = null;
        }
        if (popoverMorphHelper != null) {
            popoverMorphHelper.release();
            popoverMorphHelper = null;
        }
        if (filterButtonTintController != null) {
            filterButtonTintController.release();
            filterButtonTintController = null;
        }
        super.onDestroyView();
        binding = null;
    }
}
