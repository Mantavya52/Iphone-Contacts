package com.example.iphonecontacts.ui.calls;

import android.Manifest;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.transition.ChangeBounds;
import android.transition.Fade;
import android.transition.TransitionManager;
import android.transition.TransitionSet;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.RelativeLayout;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.call.FlashCallController;
import com.example.iphonecontacts.data.model.CallLogItem;
import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.databinding.FragmentCallsBinding;
import com.example.iphonecontacts.ui.main.MainActivity;
import com.example.iphonecontacts.ui.main.MainViewModel;
import com.example.iphonecontacts.util.ButtonStyleHelper;
import com.example.iphonecontacts.util.CallReminderHelper;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.IosListItemAnimator;
import com.example.iphonecontacts.util.LiquidGlassHelper;
import com.example.iphonecontacts.util.LiquidMorphPopoverHelper;
import com.example.iphonecontacts.util.PermissionHelper;
import com.example.iphonecontacts.util.PhoneFormatUtils;

import java.util.Calendar;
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
    private boolean isSettingsPopoverVisible = false;
    private boolean isRemindPopoverVisible = false;
    private boolean isAllFavoritesVisible = false;
    private boolean isSyncingFlashToggle = false;
    private boolean pendingResetHeaderScroll = false;
    private LiquidGlassHelper.GlassButtonTintController filterButtonTintController;
    private LiquidGlassHelper.GlassButtonTintController settingsButtonTintController;
    private LiquidMorphPopoverHelper popoverMorphHelper;
    private OnBackPressedCallback popoverBackCallback;
    private LiquidMorphPopoverHelper settingsMorphHelper;
    private OnBackPressedCallback settingsBackCallback;
    private LiquidMorphPopoverHelper remindMorphHelper;
    private OnBackPressedCallback remindBackCallback;
    private LiquidMorphPopoverHelper allFavsMorphHelper;
    private OnBackPressedCallback allFavsBackCallback;
    private AllFavoritesGlassAdapter allFavoritesGlassAdapter;
    @Nullable
    private CallLogItem activeRemindItem;
    @Nullable
    private CallReminderHelper.ReminderOption[] activeRemindOptions;
    private RecentContextMenuController contextMenuController;
    private RecentsSwipeController swipeController;
    @Nullable
    private CallLogItem pendingReminderItem;
    private long pendingReminderTriggerMillis = 0L;
    private long pendingCompleteReminderCallId = -1L;
    @Nullable
    private View activeRemindAnchorButton;

    private final ActivityResultLauncher<String> notificationPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                CallLogItem item = pendingReminderItem;
                long triggerMillis = pendingReminderTriggerMillis;
                pendingReminderItem = null;
                pendingReminderTriggerMillis = 0L;
                if (!isAdded()) {
                    return;
                }
                if (granted && item != null && triggerMillis > 0L) {
                    scheduleReminderWithToast(item, triggerMillis);
                } else if (!granted) {
                    Toast.makeText(
                            requireContext(),
                            R.string.reminder_permission_denied,
                            Toast.LENGTH_SHORT).show();
                }
            });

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

        settingsButtonTintController = new LiquidGlassHelper.GlassButtonTintController(binding.btnCallsSettings);
        IosAnimHelper.applySpringTouch(binding.btnCallsSettings, pressed -> {
            if (settingsButtonTintController != null) {
                settingsButtonTintController.setPressed(pressed);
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
                if (swipeController != null) {
                    swipeController.setEnabled(!isEditMode);
                }
            }
        });

        settingsBackCallback = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                if (isVisible() && !isHidden() && isSettingsPopoverVisible) {
                    hideSettingsPopover();
                } else {
                    setEnabled(false);
                }
            }
        };

        settingsMorphHelper = LiquidMorphPopoverHelper.attach(
                binding.settingsPopoverScrim,
                binding.settingsPopoverCard,
                binding.btnCallsSettings);
        settingsMorphHelper.setBackdropSource(binding.callsContentContainer);
        settingsMorphHelper.setAnchorTintController(settingsButtonTintController);
        settingsMorphHelper.setMorphListener(new LiquidMorphPopoverHelper.MorphListener() {
            @Override
            public void onCloseEnd() {
                if (!isSettingsPopoverVisible) {
                    if (settingsBackCallback != null) {
                        settingsBackCallback.setEnabled(false);
                    }
                    if (swipeController != null) {
                        swipeController.setEnabled(!isEditMode);
                    }
                }
            }
        });

        remindBackCallback = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                if (isVisible() && !isHidden() && isRemindPopoverVisible) {
                    hideRemindPopover();
                } else {
                    setEnabled(false);
                }
            }
        };

        remindMorphHelper = LiquidMorphPopoverHelper.attach(
                binding.remindPopoverScrim,
                binding.remindPopoverCard,
                binding.btnCallsFilter);
        remindMorphHelper.setBackdropSource(binding.callsContentContainer);
        remindMorphHelper.setCustomAnchorColors(
                ContextCompat.getColor(requireContext(), R.color.glass_blue_top),
                ContextCompat.getColor(requireContext(), R.color.glass_blue_bottom),
                ContextCompat.getColor(requireContext(), R.color.glass_blue_rim),
                ContextCompat.getColor(requireContext(), R.color.glass_rim_mid),
                ContextCompat.getColor(requireContext(), R.color.glass_blue_rim));
        remindMorphHelper.setMorphListener(new LiquidMorphPopoverHelper.MorphListener() {
            @Override
            public void onCloseEnd() {
                isRemindPopoverVisible = false;
                activeRemindItem = null;
                activeRemindOptions = null;
                activeRemindAnchorButton = null;
                long completeCallId = pendingCompleteReminderCallId;
                pendingCompleteReminderCallId = -1L;
                if (remindBackCallback != null) {
                    remindBackCallback.setEnabled(false);
                }
                if (swipeController != null) {
                    swipeController.setInputPaused(false);
                    swipeController.closeOpenRow(true);
                }
                if (completeCallId >= 0L && viewModel != null && isAdded()) {
                    viewModel.completeReminder(completeCallId);
                    Toast.makeText(
                            requireContext(),
                            R.string.reminder_completed_toast,
                            Toast.LENGTH_SHORT).show();
                }
            }
        });

        contextMenuController = new RecentContextMenuController(
                binding,
                this::handleDeleteCallItem,
                this::handleReminderSelected);

        setupAllFavoritesOverlay();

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
                    public void onShowAllClicked(View anchorView) {
                        showAllFavoritesDialog(anchorView);
                    }
                },
                new RecentsAdapter.OnCallRowListener() {
                    @Override
                    public void onRowClicked(CallLogItem item) {
                        if (swipeController != null && swipeController.closeIfOpen()) {
                            return;
                        }
                        if (getActivity() instanceof MainActivity) {
                            ((MainActivity) getActivity()).launchContactDetail(item.contactId, item.number);
                        }
                    }

                    @Override
                    public void onRowLongClicked(CallLogItem item, View rowView) {
                        if (swipeController != null && swipeController.closeIfOpen()) {
                            return;
                        }
                        if (isPopoverVisible) {
                            hidePopover();
                        }
                        if (isSettingsPopoverVisible) {
                            hideSettingsPopover();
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
                        if (swipeController != null && swipeController.closeIfOpen()) {
                            return;
                        }
                        PhoneFormatUtils.placeCall(requireContext(), item.number);
                    }

                    @Override
                    public void onDeleteClicked(CallLogItem item) {
                        handleDeleteCallItem(item);
                    }

                    @Override
                    public void onSwipeRemindClicked(CallLogItem item, View anchorButton) {
                        showRemindPopover(item, anchorButton);
                    }

                    @Override
                    public void onSwipeDeleteClicked(CallLogItem item) {
                        if (!PermissionHelper.hasWriteCallLog(requireContext())) {
                            if (swipeController != null) {
                                swipeController.closeOpenRow(true);
                            }
                            Toast.makeText(
                                    requireContext(),
                                    R.string.call_log_delete_permission_required,
                                    Toast.LENGTH_SHORT).show();
                            return;
                        }
                        if (swipeController != null) {
                            swipeController.animateDeleteItem(item);
                        } else {
                            handleDeleteCallItem(item);
                        }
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

        swipeController = new RecentsSwipeController(
                binding.rvCalls,
                adapter,
                this::handleDeleteCallItem);
        swipeController.attach();

        binding.callsHeaderBlur.attachToRecyclerView(binding.rvCalls);
        LiquidGlassHelper.attachScrollGlassScrim(binding.rvCalls, binding.callsHeaderScrim);
        binding.topHeaderContainer.addOnLayoutChangeListener((v, left, top, right, bottom,
                                                            oldLeft, oldTop, oldRight, oldBottom) -> {
            syncHeaderSpacing();
        });

        binding.btnEditCalls.setOnClickListener(v -> {
            isEditMode = !isEditMode;
            if (swipeController != null) {
                swipeController.setEnabled(!isEditMode);
            }
            if (isEditMode && contextMenuController != null) {
                contextMenuController.dismissImmediate();
            }
            binding.btnEditCalls.setText(isEditMode ? R.string.done : R.string.edit);
            adapter.setEditMode(isEditMode);
        });

        binding.btnCallsSettings.setOnClickListener(v -> toggleSettingsPopover());
        binding.settingsPopoverScrim.setOnClickListener(v -> hideSettingsPopover());
        binding.optSettingsButtonStyle.setOnClickListener(v -> {
            hideSettingsPopover();
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).launchButtonStyleSettings();
            }
        });
        binding.optSettingsChangeWallpaper.setOnClickListener(v -> {
            hideSettingsPopover();
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).launchWallpaperSettings();
            }
        });
        // Sync the Theme icon on initial view creation and toggle Light/Dark mode on click.
        updateThemeIcon(ButtonStyleHelper.isDarkThemeActive(requireContext()));
        binding.optSettingsTheme.setOnClickListener(v -> toggleThemeSelection());
        // Restore saved Flash on Call toggle state and persist user changes immediately.
        syncFlashToggleState();
        binding.switchFlashOnCall.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isSyncingFlashToggle || !isAdded()) {
                return;
            }
            ButtonStyleHelper.setFlashOnCallEnabled(requireContext(), isChecked);
            if (!isChecked) {
                FlashCallController.getInstance().stopFlashing();
            }
        });
        binding.optSettingsFlashOnCall.setOnClickListener(v -> {
            if (binding != null) {
                binding.switchFlashOnCall.toggle();
            }
        });
        binding.optSettingsLedLightDisplay.setOnClickListener(v -> {
            hideSettingsPopover();
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).launchLedLightSettings();
            }
        });
        binding.btnCallsFilter.setOnClickListener(v -> togglePopover());
        binding.popoverScrim.setOnClickListener(v -> hidePopover());
        binding.remindPopoverScrim.setOnClickListener(v -> hideRemindPopover());
        binding.optRemind1h.setOnClickListener(v -> onRemindOptionChosen(0));
        binding.optRemindTonight.setOnClickListener(v -> onRemindOptionChosen(1));
        binding.optRemindTomorrow.setOnClickListener(v -> onRemindOptionChosen(2));
        binding.optRemindCustom.setOnClickListener(v -> onCustomRemindChosen());
        binding.optEditInReminders.setOnClickListener(v -> onEditInRemindersClicked());
        binding.optMarkCompleted.setOnClickListener(v -> onMarkReminderCompletedClicked());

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

        viewModel.getActiveReminders().observe(getViewLifecycleOwner(), reminders ->
                adapter.setActiveReminders(reminders));

        viewModel.getFilteredCalls().observe(getViewLifecycleOwner(), calls -> {
            adapter.setCalls(calls);
            updateEmptyState();
        });

        viewModel.getCallLayoutMode().observe(getViewLifecycleOwner(), mode -> {
            if (swipeController != null) {
                swipeController.closeOpenRow(false);
            }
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
            if (swipeController != null) {
                swipeController.closeOpenRow(false);
            }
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
        if (isSettingsPopoverVisible) {
            hideSettingsPopover();
        }
        isPopoverVisible = true;
        if (swipeController != null) {
            swipeController.closeOpenRow(true);
            swipeController.setEnabled(false);
        }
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

    private void toggleSettingsPopover() {
        if (isSettingsPopoverVisible) {
            hideSettingsPopover();
        } else {
            showSettingsPopover();
        }
    }

    private void showSettingsPopover() {
        if (binding == null || settingsMorphHelper == null) {
            return;
        }
        if (isSettingsPopoverVisible || settingsMorphHelper.isShowingOrOpening()) {
            return;
        }
        if (isPopoverVisible) {
            hidePopover();
        }
        if (isRemindPopoverVisible) {
            hideRemindPopover();
        }
        if (isAllFavoritesVisible) {
            hideAllFavoritesOverlay();
        }
        if (contextMenuController != null && contextMenuController.isShowing()) {
            contextMenuController.dismiss();
        }
        isSettingsPopoverVisible = true;
        if (swipeController != null) {
            swipeController.closeOpenRow(true);
            swipeController.setEnabled(false);
        }
        if (settingsBackCallback != null) {
            settingsBackCallback.remove();
            requireActivity().getOnBackPressedDispatcher().addCallback(
                    getViewLifecycleOwner(), settingsBackCallback);
            settingsBackCallback.setEnabled(true);
        }
        // Ensure the Theme icon and Flash on Call toggle always reflect saved state before display.
        updateThemeIcon(ButtonStyleHelper.isDarkThemeActive(requireContext()));
        syncFlashToggleState();
        settingsMorphHelper.show();
    }

    /**
     * Switches the application between Light Mode and Dark Mode when the Settings Theme row is
     * clicked, persists the selected mode, updates the Sun/Moon icon immediately, and applies
     * the theme across all screens.
     */
    private void toggleThemeSelection() {
        if (!isAdded() || binding == null) {
            return;
        }
        Context context = requireContext();
        // Determine currently active theme (saved SharedPreferences value or system fallback).
        boolean currentlyDark = ButtonStyleHelper.isDarkThemeActive(context);
        boolean nextIsDark = !currentlyDark;
        String nextThemeMode = nextIsDark
                ? ButtonStyleHelper.THEME_MODE_DARK
                : ButtonStyleHelper.THEME_MODE_LIGHT;

        // Save the selected theme synchronously to existing SharedPreferences.
        ButtonStyleHelper.saveThemeMode(context, nextThemeMode);

        // Update the theme icon immediately (Light -> Sun, Dark -> Moon).
        updateThemeIcon(nextIsDark);

        // Close the popover cleanly and apply the selected theme across the entire app.
        hideSettingsPopover();
        ButtonStyleHelper.applySavedTheme(context);
    }

    /**
     * Updates the Theme option icon beside the Theme label in the Settings popup:
     * Light Mode displays the Sun icon; Dark Mode displays the Moon icon.
     */
    private void updateThemeIcon(boolean isDarkMode) {
        if (binding == null) {
            return;
        }
        binding.ivSettingsThemeIcon.setImageResource(
                isDarkMode ? R.drawable.ic_theme_moon : R.drawable.ic_theme_sun);
    }

    private void syncFlashToggleState() {
        if (binding == null || !isAdded()) {
            return;
        }
        boolean enabled = ButtonStyleHelper.isFlashOnCallEnabled(requireContext());
        if (binding.switchFlashOnCall.isChecked() != enabled) {
            isSyncingFlashToggle = true;
            binding.switchFlashOnCall.setChecked(enabled);
            isSyncingFlashToggle = false;
        }
    }

    private void hideSettingsPopover() {
        if (!isSettingsPopoverVisible
                && (settingsMorphHelper == null || !settingsMorphHelper.isShowingOrOpening())) {
            return;
        }
        isSettingsPopoverVisible = false;
        if (settingsMorphHelper != null) {
            settingsMorphHelper.dismiss();
        }
    }

    private void setupAllFavoritesOverlay() {
        allFavsBackCallback = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                if (isVisible() && !isHidden() && isAllFavoritesVisible) {
                    hideAllFavoritesOverlay();
                } else {
                    setEnabled(false);
                }
            }
        };

        allFavsMorphHelper = LiquidMorphPopoverHelper.attach(
                binding.allFavoritesGlassOverlay.allFavoritesScrim,
                binding.allFavoritesGlassOverlay.allFavoritesCard,
                binding.btnCallsFilter);
        allFavsMorphHelper.setBackdropSource(binding.callsContentContainer);
        allFavsMorphHelper.setCardCornerRadiusDp(28f);
        allFavsMorphHelper.setMorphListener(new LiquidMorphPopoverHelper.MorphListener() {
            @Override
            public void onCloseEnd() {
                isAllFavoritesVisible = false;
                if (allFavsBackCallback != null) {
                    allFavsBackCallback.setEnabled(false);
                }
                if (swipeController != null) {
                    swipeController.setEnabled(!isEditMode);
                }
            }
        });

        allFavoritesGlassAdapter = new AllFavoritesGlassAdapter(
                new AllFavoritesGlassAdapter.OnGlassFavoriteActionListener() {
                    @Override
                    public void onFavoriteCall(@NonNull Contact contact) {
                        hideAllFavoritesOverlay();
                        PhoneFormatUtils.placeCall(requireContext(), contact.getPrimaryPhone());
                    }

                    @Override
                    public void onFavoriteInfo(@NonNull Contact contact) {
                        hideAllFavoritesOverlay();
                        if (getActivity() instanceof MainActivity) {
                            ((MainActivity) getActivity()).launchContactDetail(
                                    contact.id, contact.getPrimaryPhone());
                        }
                    }
                });

        binding.allFavoritesGlassOverlay.rvAllFavoritesGlass.setLayoutManager(
                new LinearLayoutManager(requireContext()));
        binding.allFavoritesGlassOverlay.rvAllFavoritesGlass.setAdapter(allFavoritesGlassAdapter);

        IosAnimHelper.applySpringTouch(binding.allFavoritesGlassOverlay.btnCloseAllFavorites);
        binding.allFavoritesGlassOverlay.allFavoritesScrim.setOnClickListener(
                v -> hideAllFavoritesOverlay());
        binding.allFavoritesGlassOverlay.allFavoritesCard.setOnClickListener(v -> {
            // Consume clicks inside the floating glass sheet.
        });
        binding.allFavoritesGlassOverlay.btnCloseAllFavorites.setOnClickListener(
                v -> hideAllFavoritesOverlay());
    }

    private void showAllFavoritesDialog(@Nullable View anchorView) {
        if (binding == null || allFavsMorphHelper == null) {
            return;
        }
        List<Contact> allFavs = viewModel.getAllFavorites().getValue();
        if (allFavs == null || allFavs.isEmpty()) {
            return;
        }
        if (isPopoverVisible) {
            hidePopover();
        }
        if (isSettingsPopoverVisible) {
            hideSettingsPopover();
        }
        if (contextMenuController != null && contextMenuController.isShowing()) {
            contextMenuController.dismiss();
        }
        if (swipeController != null) {
            swipeController.closeOpenRow(true);
            swipeController.setEnabled(false);
        }

        allFavoritesGlassAdapter.submitList(allFavs);
        int count = allFavs.size();
        binding.allFavoritesGlassOverlay.tvAllFavoritesCount.setText(
                count == 1 ? "1 contact" : count + " contacts");

        ViewGroup.LayoutParams rawLp =
                binding.allFavoritesGlassOverlay.rvAllFavoritesGlass.getLayoutParams();
        if (rawLp instanceof ConstraintLayout.LayoutParams) {
            ConstraintLayout.LayoutParams clp = (ConstraintLayout.LayoutParams) rawLp;
            clp.matchConstraintMaxHeight =
                    (int) (getResources().getDisplayMetrics().heightPixels * 0.58f);
            binding.allFavoritesGlassOverlay.rvAllFavoritesGlass.setLayoutParams(clp);
        }

        if (anchorView != null) {
            allFavsMorphHelper.setAnchorView(anchorView);
        }
        isAllFavoritesVisible = true;
        if (allFavsBackCallback != null) {
            allFavsBackCallback.remove();
            requireActivity().getOnBackPressedDispatcher().addCallback(
                    getViewLifecycleOwner(), allFavsBackCallback);
            allFavsBackCallback.setEnabled(true);
        }
        allFavsMorphHelper.show();
    }

    private void hideAllFavoritesOverlay() {
        if (!isAllFavoritesVisible
                && (allFavsMorphHelper == null || !allFavsMorphHelper.isShowingOrOpening())) {
            return;
        }
        isAllFavoritesVisible = false;
        if (allFavsMorphHelper != null) {
            allFavsMorphHelper.dismiss();
        }
    }

    private void showRemindPopover(@NonNull CallLogItem item, @NonNull View anchorButton) {
        if (binding == null || remindMorphHelper == null) {
            return;
        }
        if (isPopoverVisible) {
            hidePopover();
        }
        if (isSettingsPopoverVisible) {
            hideSettingsPopover();
        }
        isRemindPopoverVisible = true;
        pendingCompleteReminderCallId = -1L;
        activeRemindItem = item;
        activeRemindAnchorButton = anchorButton;
        activeRemindOptions = CallReminderHelper.buildPresetOptions(requireContext());

        if (swipeController != null) {
            swipeController.setInputPaused(true);
        }

        boolean hasActiveReminder = viewModel != null && viewModel.hasActiveReminder(item.id);
        bindScheduleOptions(item);
        binding.layoutRemindManage.setVisibility(hasActiveReminder ? View.VISIBLE : View.GONE);
        binding.layoutRemindSchedule.setVisibility(hasActiveReminder ? View.GONE : View.VISIBLE);

        updateRemindCardTopMargin(anchorButton);

        if (remindBackCallback != null) {
            remindBackCallback.remove();
            requireActivity().getOnBackPressedDispatcher().addCallback(
                    getViewLifecycleOwner(), remindBackCallback);
            remindBackCallback.setEnabled(true);
        }

        remindMorphHelper.setAnchorView(anchorButton);
        remindMorphHelper.show();
    }

    private void bindScheduleOptions(@NonNull CallLogItem item) {
        String contactTitle = item.getTitleText();
        if (TextUtils.equals(contactTitle, item.number)) {
            contactTitle = PhoneFormatUtils.formatPhoneDisplay(item.number);
        }
        binding.tvRemindContact.setText(
                TextUtils.isEmpty(contactTitle) ? getString(R.string.app_name) : contactTitle);
        if (activeRemindOptions != null && activeRemindOptions.length >= 3) {
            binding.tvRemind1h.setText(activeRemindOptions[0].label);
            binding.tvRemindTonight.setText(activeRemindOptions[1].label);
            binding.tvRemindTomorrow.setText(activeRemindOptions[2].label);
        }
    }

    private void updateRemindCardTopMargin(@NonNull View anchorButton) {
        float density = getResources().getDisplayMetrics().density;
        int cardWidth = binding.remindPopoverCard.getLayoutParams().width;
        if (cardWidth <= 0) {
            cardWidth = (int) (236f * density);
        }
        binding.remindPopoverCard.measure(
                View.MeasureSpec.makeMeasureSpec(cardWidth, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int cardHeight = binding.remindPopoverCard.getMeasuredHeight();

        int[] containerLoc = new int[2];
        int[] anchorLoc = new int[2];
        binding.callsContentContainer.getLocationInWindow(containerLoc);
        anchorButton.getLocationInWindow(anchorLoc);

        int containerHeight = binding.callsContentContainer.getHeight();
        if (containerHeight <= 0) {
            containerHeight = getResources().getDisplayMetrics().heightPixels;
        }
        int anchorTop = anchorLoc[1] - containerLoc[1];
        int anchorBottom = anchorTop + anchorButton.getHeight();
        int topSafe = (int) (12f * density);
        int gap = (int) (8f * density);
        int bottomClearance = getResources().getDimensionPixelSize(R.dimen.ios_list_bottom_clearance);

        int preferredBelowTop = anchorBottom + gap;
        int topMargin;
        if (preferredBelowTop + cardHeight <= containerHeight - bottomClearance) {
            topMargin = Math.max(topSafe, preferredBelowTop);
        } else {
            topMargin = Math.max(topSafe, anchorTop - cardHeight - gap);
        }

        RelativeLayout.LayoutParams lp =
                (RelativeLayout.LayoutParams) binding.remindPopoverCard.getLayoutParams();
        if (lp.topMargin != topMargin) {
            lp.topMargin = topMargin;
            binding.remindPopoverCard.setLayoutParams(lp);
        }
    }

    private void onEditInRemindersClicked() {
        if (binding == null || activeRemindItem == null) {
            return;
        }
        activeRemindOptions = CallReminderHelper.buildPresetOptions(requireContext());
        bindScheduleOptions(activeRemindItem);

        TransitionSet set = new TransitionSet()
                .addTransition(new ChangeBounds())
                .addTransition(new Fade())
                .setDuration(190)
                .setInterpolator(new DecelerateInterpolator(1.4f));
        TransitionManager.beginDelayedTransition(binding.remindPopoverCard, set);

        binding.layoutRemindManage.setVisibility(View.GONE);
        binding.layoutRemindSchedule.setVisibility(View.VISIBLE);
        if (activeRemindAnchorButton != null) {
            updateRemindCardTopMargin(activeRemindAnchorButton);
        }
        binding.remindPopoverCard.post(() -> {
            if (remindMorphHelper != null) {
                remindMorphHelper.refreshTargetBounds();
            }
        });
    }

    private void onMarkReminderCompletedClicked() {
        CallLogItem item = activeRemindItem;
        if (item == null) {
            hideRemindPopover();
            return;
        }
        pendingCompleteReminderCallId = item.id;
        hideRemindPopover();
    }

    private void onCustomRemindChosen() {
        CallLogItem item = activeRemindItem;
        hideRemindPopover();
        if (item == null || !isAdded()) {
            return;
        }
        Calendar initial = Calendar.getInstance();
        initial.add(Calendar.HOUR_OF_DAY, 1);
        initial.set(Calendar.SECOND, 0);
        initial.set(Calendar.MILLISECOND, 0);

        DatePickerDialog dateDialog = new DatePickerDialog(
                requireContext(),
                (dp, year, month, dayOfMonth) -> {
                    if (!isAdded()) {
                        return;
                    }
                    TimePickerDialog timeDialog = new TimePickerDialog(
                            requireContext(),
                            (tp, hourOfDay, minute) -> {
                                if (!isAdded()) {
                                    return;
                                }
                                Calendar chosen = Calendar.getInstance();
                                chosen.set(year, month, dayOfMonth, hourOfDay, minute, 0);
                                chosen.set(Calendar.MILLISECOND, 0);
                                if (chosen.getTimeInMillis() <= System.currentTimeMillis()) {
                                    chosen.add(Calendar.DAY_OF_YEAR, 1);
                                }
                                handleReminderSelected(item, chosen.getTimeInMillis());
                            },
                            initial.get(Calendar.HOUR_OF_DAY),
                            initial.get(Calendar.MINUTE),
                            DateFormat.is24HourFormat(requireContext()));
                    timeDialog.show();
                },
                initial.get(Calendar.YEAR),
                initial.get(Calendar.MONTH),
                initial.get(Calendar.DAY_OF_MONTH));
        dateDialog.getDatePicker().setMinDate(System.currentTimeMillis() - 1000L);
        dateDialog.show();
    }

    private void hideRemindPopover() {
        if (!isRemindPopoverVisible
                && (remindMorphHelper == null || !remindMorphHelper.isShowingOrOpening())) {
            return;
        }
        isRemindPopoverVisible = false;
        if (remindMorphHelper != null) {
            remindMorphHelper.dismiss();
        }
    }

    private void onRemindOptionChosen(int index) {
        CallLogItem item = activeRemindItem;
        CallReminderHelper.ReminderOption[] options = activeRemindOptions;
        hideRemindPopover();
        if (item != null && options != null && index >= 0 && index < options.length) {
            handleReminderSelected(item, options[index].triggerAtMillis);
        }
    }

    private void handleDeleteCallItem(@NonNull CallLogItem item) {
        if (!isAdded()) {
            return;
        }
        if (!PermissionHelper.hasWriteCallLog(requireContext())) {
            Toast.makeText(
                    requireContext(),
                    R.string.call_log_delete_permission_required,
                    Toast.LENGTH_SHORT).show();
            adapter.notifyDataSetChanged();
            return;
        }
        viewModel.deleteCallItem(item);
    }

    private void handleReminderSelected(@NonNull CallLogItem item, long triggerAtMillis) {
        if (!isAdded()) {
            return;
        }
        if (CallReminderHelper.hasNotificationPermission(requireContext())) {
            scheduleReminderWithToast(item, triggerAtMillis);
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pendingReminderItem = item;
            pendingReminderTriggerMillis = triggerAtMillis;
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
        }
    }

    private void scheduleReminderWithToast(@NonNull CallLogItem item, long triggerAtMillis) {
        String formattedTime = viewModel.saveReminder(item, triggerAtMillis);
        Toast.makeText(
                requireContext(),
                getString(R.string.reminder_scheduled_toast, formattedTime),
                Toast.LENGTH_SHORT).show();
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
            isSettingsPopoverVisible = false;
            isRemindPopoverVisible = false;
            isAllFavoritesVisible = false;
            if (swipeController != null) {
                swipeController.setInputPaused(false);
                swipeController.closeOpenRow(false);
            }
            if (popoverMorphHelper != null) {
                popoverMorphHelper.dismissImmediate();
            }
            if (popoverBackCallback != null) {
                popoverBackCallback.setEnabled(false);
            }
            if (settingsMorphHelper != null) {
                settingsMorphHelper.dismissImmediate();
            }
            if (settingsBackCallback != null) {
                settingsBackCallback.setEnabled(false);
            }
            if (remindMorphHelper != null) {
                remindMorphHelper.dismissImmediate();
            }
            if (remindBackCallback != null) {
                remindBackCallback.setEnabled(false);
            }
            if (allFavsMorphHelper != null) {
                allFavsMorphHelper.dismissImmediate();
            }
            if (allFavsBackCallback != null) {
                allFavsBackCallback.setEnabled(false);
            }
            if (contextMenuController != null) {
                contextMenuController.dismissImmediate();
            }
        }
    }

    @Override
    public void onDestroyView() {
        if (swipeController != null) {
            swipeController.detach();
            swipeController = null;
        }
        if (contextMenuController != null) {
            contextMenuController.release();
            contextMenuController = null;
        }
        if (remindBackCallback != null) {
            remindBackCallback.setEnabled(false);
            remindBackCallback.remove();
            remindBackCallback = null;
        }
        if (remindMorphHelper != null) {
            remindMorphHelper.release();
            remindMorphHelper = null;
        }
        if (allFavsBackCallback != null) {
            allFavsBackCallback.setEnabled(false);
            allFavsBackCallback.remove();
            allFavsBackCallback = null;
        }
        if (allFavsMorphHelper != null) {
            allFavsMorphHelper.release();
            allFavsMorphHelper = null;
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
        if (settingsBackCallback != null) {
            settingsBackCallback.setEnabled(false);
            settingsBackCallback.remove();
            settingsBackCallback = null;
        }
        if (settingsMorphHelper != null) {
            settingsMorphHelper.release();
            settingsMorphHelper = null;
        }
        if (filterButtonTintController != null) {
            filterButtonTintController.release();
            filterButtonTintController = null;
        }
        if (settingsButtonTintController != null) {
            settingsButtonTintController.release();
            settingsButtonTintController = null;
        }
        super.onDestroyView();
        binding = null;
    }
}
