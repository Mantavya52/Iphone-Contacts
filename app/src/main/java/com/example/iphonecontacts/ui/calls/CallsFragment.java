package com.example.iphonecontacts.ui.calls;

import android.Manifest;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.transition.ChangeBounds;
import android.transition.Fade;
import android.transition.TransitionManager;
import android.transition.TransitionSet;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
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
import com.example.iphonecontacts.data.model.CallLogItem;
import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.data.model.FavoriteContact;
import com.example.iphonecontacts.databinding.FragmentCallsBinding;
import com.example.iphonecontacts.ui.main.MainActivity;
import com.example.iphonecontacts.ui.main.MainViewModel;
import com.example.iphonecontacts.util.CallReminderHelper;
import com.example.iphonecontacts.util.ContactActionHelper;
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

    private enum UnifiedEditMode {
        NONE,
        EDIT_FAVORITES,
        SELECT
    }

    private FragmentCallsBinding binding;
    private MainViewModel viewModel;
    private RecentsAdapter adapter;
    private LinearLayoutManager callsLm;
    private boolean isEditMode = false;
    private UnifiedEditMode unifiedEditMode = UnifiedEditMode.NONE;
    private boolean isPopoverVisible = false;
    private boolean isRemindPopoverVisible = false;
    private boolean isEditPopoverVisible = false;
    private boolean isClearAllPopoverVisible = false;
    private boolean isAddBlockPopoverVisible = false;
    private boolean pendingResetHeaderScroll = false;
    private int lastSysBottom = 0;
    private LiquidGlassHelper.GlassButtonTintController filterButtonTintController;
    private LiquidGlassHelper.GlassButtonTintController settingsButtonTintController;
    private LiquidMorphPopoverHelper popoverMorphHelper;
    private OnBackPressedCallback popoverBackCallback;
    private LiquidMorphPopoverHelper remindMorphHelper;
    private OnBackPressedCallback remindBackCallback;
    private LiquidMorphPopoverHelper editPopoverMorphHelper;
    private LiquidMorphPopoverHelper clearAllPopoverMorphHelper;
    private LiquidMorphPopoverHelper addBlockMorphHelper;
    private OnBackPressedCallback addBlockBackCallback;
    private OnBackPressedCallback unifiedEditBackCallback;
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
        IosAnimHelper.applySpringTouch(binding.btnCallsEditDone);
        IosAnimHelper.applySpringTouch(binding.btnCallsAddFavorite);
        IosAnimHelper.applySpringTouch(binding.btnCallsClearAll);
        IosAnimHelper.applySpringTouch(binding.btnSelectDelete);
        IosAnimHelper.applySpringTouch(binding.btnConfirmClearAllRecents);
        IosAnimHelper.applySpringTouch(binding.btnAddBlockedNumber);

        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            lastSysBottom = sys.bottom;
            if (binding != null) {
                int listBottomPad = getResources().getDimensionPixelSize(
                        R.dimen.ios_list_bottom_clearance) + sys.bottom;
                if (binding.rvCalls.getPaddingBottom() != listBottomPad) {
                    binding.rvCalls.setPadding(
                            binding.rvCalls.getPaddingLeft(),
                            binding.rvCalls.getPaddingTop(),
                            binding.rvCalls.getPaddingRight(),
                            listBottomPad);
                }

                ViewGroup.MarginLayoutParams lp =
                        (ViewGroup.MarginLayoutParams) binding.btnSelectDelete.getLayoutParams();
                int bottomMargin = getResources().getDimensionPixelSize(
                        R.dimen.ios_bottom_dock_bottom_padding) + sys.bottom;
                if (lp.bottomMargin != bottomMargin) {
                    lp.bottomMargin = bottomMargin;
                    binding.btnSelectDelete.setLayoutParams(lp);
                }

                float density = getResources().getDisplayMetrics().density;
                int fabBottomMargin = getResources().getDimensionPixelSize(R.dimen.ios_bottom_dock_height)
                        + getResources().getDimensionPixelSize(R.dimen.ios_bottom_dock_bottom_padding)
                        + Math.round(14f * density)
                        + sys.bottom;
                ViewGroup.MarginLayoutParams fabLp =
                        (ViewGroup.MarginLayoutParams) binding.btnAddBlockedNumber.getLayoutParams();
                if (fabLp.bottomMargin != fabBottomMargin) {
                    fabLp.bottomMargin = fabBottomMargin;
                    binding.btnAddBlockedNumber.setLayoutParams(fabLp);
                }

                int popoverBottomMargin = fabBottomMargin + Math.round(66f * density);
                ViewGroup.MarginLayoutParams popLp =
                        (ViewGroup.MarginLayoutParams) binding.addBlockPopoverCard.getLayoutParams();
                if (popLp.bottomMargin != popoverBottomMargin) {
                    popLp.bottomMargin = popoverBottomMargin;
                    binding.addBlockPopoverCard.setLayoutParams(popLp);
                }
            }
            return insets;
        });
        ViewCompat.requestApplyInsets(binding.getRoot());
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
                this::handleReminderSelected,
                item -> viewModel != null ? viewModel.findContactByIdOrPhone(item.contactId, item.number) : null,
                () -> {
                    if (viewModel != null) {
                        viewModel.refreshAllData();
                    }
                },
                new RecentContextMenuController.OnUnknownContactActionListener() {
                    @Override
                    public void onAddToExistingContact(@NonNull CallLogItem item) {
                        if (TextUtils.isEmpty(item.number)) {
                            Toast.makeText(requireContext(), R.string.toast_no_phone_number, Toast.LENGTH_SHORT).show();
                            return;
                        }
                        if (getActivity() instanceof MainActivity) {
                            ((MainActivity) getActivity()).launchPickExistingContact(item.number);
                        }
                    }

                    @Override
                    public void onCreateNewContact(@NonNull CallLogItem item) {
                        if (getActivity() instanceof MainActivity) {
                            ((MainActivity) getActivity()).launchCreateContact(item.number);
                        }
                    }
                });

        setupUnifiedEditPopovers();

        adapter = new RecentsAdapter(
                true,
                new FavoritesGridAdapter.OnFavoriteClickListener() {
                    @Override
                    public void onFavoriteCall(FavoriteContact favorite) {
                        if (favorite != null && !TextUtils.isEmpty(favorite.phoneNumber)) {
                            PhoneFormatUtils.placeCall(requireContext(), favorite.phoneNumber);
                        }
                    }

                    @Override
                    public void onFavoriteOpenDetail(FavoriteContact favorite) {
                        if (favorite != null && favorite.contact != null
                                && getActivity() instanceof MainActivity) {
                            ((MainActivity) getActivity()).launchContactDetail(
                                    favorite.contact.id, favorite.phoneNumber);
                        }
                    }

                    @Override
                    public void onShowAllClicked(View anchorView) {
                        if (isPopoverVisible) {
                            hidePopover();
                        }
                        if (isRemindPopoverVisible) {
                            hideRemindPopover();
                        }
                        if (contextMenuController != null && contextMenuController.isShowing()) {
                            contextMenuController.dismiss();
                        }
                        if (swipeController != null) {
                            swipeController.closeOpenRow(false);
                        }
                        if (getActivity() instanceof MainActivity) {
                            ((MainActivity) getActivity()).openFavoritesFromShowAll();
                        }
                    }

                    @Override
                    public void onFavoriteRemove(FavoriteContact favorite) {
                        if (viewModel != null) {
                            viewModel.removeFavorite(favorite);
                        }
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
                    public void onDeleteClicked(CallLogItem item) {
                        handleDeleteCallItem(item);
                    }

                    @Override
                    public void onSwipeRemindClicked(CallLogItem item, View anchorButton) {
                        showRemindPopover(item, anchorButton);
                    }

                    @Override
                    public void onSwipeDeleteClicked(CallLogItem item) {
                        if (!item.isSyntheticBlockedEntry && !PermissionHelper.hasWriteCallLog(requireContext())) {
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
        adapter.setOnSelectionChangedListener(this::updateSelectActionState);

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

        setupUnifiedEditPopovers();
        setupAddBlockPopover();

        binding.btnEditCalls.setOnClickListener(v -> {
            boolean unified = viewModel.getCallLayoutMode().getValue() == MainViewModel.CallLayoutMode.UNIFIED;
            if (unified) {
                toggleEditPopover();
                return;
            }
            isEditMode = !isEditMode;
            if (swipeController != null) {
                swipeController.setEnabled(!isEditMode);
            }
            if (isEditMode && contextMenuController != null) {
                contextMenuController.dismissImmediate();
            }
            binding.btnEditCalls.setText(isEditMode ? R.string.done : R.string.edit);
            adapter.setEditMode(isEditMode);
            updateAddBlockedButtonVisibility();
        });

        binding.btnCallsEditDone.setOnClickListener(v -> exitUnifiedEditModes(true));
        binding.btnCallsAddFavorite.setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).openFavoriteContactPicker();
            }
        });
        binding.btnCallsClearAll.setOnClickListener(v -> showClearAllPopover());
        binding.btnSelectDelete.setOnClickListener(v -> deleteSelectedCalls());

        binding.editPopoverScrim.setOnClickListener(v -> hideEditPopover());
        binding.optEditFavorites.setOnClickListener(v -> {
            hideEditPopover();
            enterUnifiedEditMode(UnifiedEditMode.EDIT_FAVORITES);
        });
        binding.optSelectCalls.setOnClickListener(v -> {
            hideEditPopover();
            enterUnifiedEditMode(UnifiedEditMode.SELECT);
        });

        binding.clearAllPopoverScrim.setOnClickListener(v -> hideClearAllPopover());
        binding.btnConfirmClearAllRecents.setOnClickListener(v -> confirmClearAllRecents());

        binding.btnCallsSettings.setOnClickListener(v -> {
            if (isPopoverVisible) {
                hidePopover();
            }
            if (isRemindPopoverVisible) {
                hideRemindPopover();
            }
            if (contextMenuController != null && contextMenuController.isShowing()) {
                contextMenuController.dismiss();
            }
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).launchSettings();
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
        binding.optFilterBlocked.setOnClickListener(v -> {
            viewModel.setCallFilterType(MainViewModel.CallFilterType.BLOCKED);
            hidePopover();
        });

       /* binding.optManageFiltering.setOnClickListener(v -> {
            hidePopover();
            showManageFilteringDialog();
        });*/

        binding.btnSegAll.setOnClickListener(v ->
                viewModel.setCallFilterType(MainViewModel.CallFilterType.ALL));
        binding.btnSegMissed.setOnClickListener(v ->
                viewModel.setCallFilterType(MainViewModel.CallFilterType.MISSED));

        binding.segTabsRow.addOnLayoutChangeListener((v, left, top, right, bottom,
                                                      oldLeft, oldTop, oldRight, oldBottom) -> {
            if ((right - left) != (oldRight - oldLeft) && viewModel != null) {
                MainViewModel.CallFilterType current = viewModel.getCallFilterType().getValue();
                if (current != null) {
                    updateSegmentIndicator(current, false);
                }
            }
        });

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

        viewModel.getBlockedMatchKeys().observe(getViewLifecycleOwner(), keys -> syncBlockedState());
        viewModel.getBlockedContactIds().observe(getViewLifecycleOwner(), ids -> syncBlockedState());

        viewModel.getCallLayoutMode().observe(getViewLifecycleOwner(), mode -> {
            if (swipeController != null) {
                swipeController.closeOpenRow(false);
            }
            boolean unified = mode == MainViewModel.CallLayoutMode.UNIFIED;
            if (!unified) {
                hideEditPopoverImmediate();
                hideClearAllPopoverImmediate();
                exitUnifiedEditModesImmediate();
            } else if (isEditMode) {
                isEditMode = false;
                binding.btnEditCalls.setText(R.string.edit);
                adapter.setEditMode(false);
            }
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
            binding.ivChkBlocked.setVisibility(
                    filter == MainViewModel.CallFilterType.BLOCKED ? View.VISIBLE : View.INVISIBLE);

            if (filter == MainViewModel.CallFilterType.MISSED) {
                binding.tvCallsTitle.setText(R.string.filter_missed);
            } else if (filter == MainViewModel.CallFilterType.VOICEMAIL) {
                binding.tvCallsTitle.setText(R.string.filter_voicemail);
            } else if (filter == MainViewModel.CallFilterType.SPAM) {
                binding.tvCallsTitle.setText(R.string.filter_spam);
            } else if (filter == MainViewModel.CallFilterType.BLOCKED) {
                binding.tvCallsTitle.setText(R.string.filter_blocked);
            } else {
                binding.tvCallsTitle.setText(R.string.calls_title);
            }

            updateSegmentIndicator(filter, true);
            updateEmptyState();
            updateAddBlockedButtonVisibility();
        });
    }

    private void syncBlockedState() {
        if (adapter == null || viewModel == null) {
            return;
        }
        adapter.setBlockedState(
                viewModel.getBlockedMatchKeys().getValue(),
                viewModel.getBlockedContactIds().getValue());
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
        MainViewModel.CallFilterType filter = viewModel.getCallFilterType().getValue();
        boolean isBlockedFilter = filter == MainViewModel.CallFilterType.BLOCKED;
        boolean isClassic = viewModel.getCallLayoutMode().getValue() == MainViewModel.CallLayoutMode.CLASSIC;
        binding.tvCallsEmpty.setText(isBlockedFilter ? R.string.no_blocked_numbers : R.string.no_calls);
        binding.tvCallsEmpty.setVisibility(noCalls && (isClassic || isBlockedFilter) ? View.VISIBLE : View.GONE);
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

    private void setupUnifiedEditPopovers() {
        unifiedEditBackCallback = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                if (!isVisible() || isHidden()) {
                    setEnabled(false);
                    return;
                }
                if (isClearAllPopoverVisible) {
                    hideClearAllPopover();
                } else if (isEditPopoverVisible) {
                    hideEditPopover();
                } else if (unifiedEditMode != UnifiedEditMode.NONE) {
                    exitUnifiedEditModes(true);
                } else {
                    setEnabled(false);
                }
            }
        };

        editPopoverMorphHelper = LiquidMorphPopoverHelper.attach(
                binding.editPopoverScrim,
                binding.editPopoverCard,
                binding.btnEditCalls);
        editPopoverMorphHelper.setBackdropSource(binding.callsContentContainer);
        editPopoverMorphHelper.setCardCornerRadiusDp(26f);
        editPopoverMorphHelper.setMorphListener(new LiquidMorphPopoverHelper.MorphListener() {
            @Override
            public void onCloseEnd() {
                isEditPopoverVisible = false;
                syncUnifiedBackCallbackState();
                if (swipeController != null) {
                    swipeController.setEnabled(
                            !isEditMode && unifiedEditMode == UnifiedEditMode.NONE);
                }
            }
        });

        clearAllPopoverMorphHelper = LiquidMorphPopoverHelper.attach(
                binding.clearAllPopoverScrim,
                binding.clearAllPopoverCard,
                binding.btnCallsClearAll);
        clearAllPopoverMorphHelper.setBackdropSource(binding.callsContentContainer);
        clearAllPopoverMorphHelper.setCardCornerRadiusDp(26f);
        clearAllPopoverMorphHelper.setMorphListener(new LiquidMorphPopoverHelper.MorphListener() {
            @Override
            public void onCloseEnd() {
                isClearAllPopoverVisible = false;
                syncUnifiedBackCallbackState();
            }
        });
    }

    private void syncUnifiedBackCallbackState() {
        if (unifiedEditBackCallback == null) {
            return;
        }
        boolean active = isEditPopoverVisible
                || isClearAllPopoverVisible
                || unifiedEditMode != UnifiedEditMode.NONE;
        if (active) {
            unifiedEditBackCallback.remove();
            requireActivity().getOnBackPressedDispatcher().addCallback(
                    getViewLifecycleOwner(), unifiedEditBackCallback);
        }
        unifiedEditBackCallback.setEnabled(active);
    }

    private void toggleEditPopover() {
        if (isEditPopoverVisible) {
            hideEditPopover();
        } else {
            showEditPopover();
        }
    }

    private void showEditPopover() {
        if (binding == null || editPopoverMorphHelper == null) {
            return;
        }
        if (isPopoverVisible) {
            hidePopover();
        }
        if (isRemindPopoverVisible) {
            hideRemindPopover();
        }
        if (contextMenuController != null && contextMenuController.isShowing()) {
            contextMenuController.dismiss();
        }
        if (swipeController != null) {
            swipeController.closeOpenRow(true);
            swipeController.setEnabled(false);
        }
        isEditPopoverVisible = true;
        syncUnifiedBackCallbackState();
        editPopoverMorphHelper.show();
    }

    private void hideEditPopover() {
        if (!isEditPopoverVisible
                && (editPopoverMorphHelper == null || !editPopoverMorphHelper.isShowingOrOpening())) {
            return;
        }
        isEditPopoverVisible = false;
        syncUnifiedBackCallbackState();
        if (editPopoverMorphHelper != null) {
            editPopoverMorphHelper.dismiss();
        }
    }

    private void hideEditPopoverImmediate() {
        isEditPopoverVisible = false;
        if (editPopoverMorphHelper != null) {
            editPopoverMorphHelper.dismissImmediate();
        }
        syncUnifiedBackCallbackState();
    }

    private void enterUnifiedEditMode(@NonNull UnifiedEditMode mode) {
        if (binding == null) {
            return;
        }
        unifiedEditMode = mode;
        if (swipeController != null) {
            swipeController.closeOpenRow(false);
            swipeController.setEnabled(false);
        }
        if (contextMenuController != null) {
            contextMenuController.dismissImmediate();
        }

        boolean isFavEdit = mode == UnifiedEditMode.EDIT_FAVORITES;
        boolean isSelect = mode == UnifiedEditMode.SELECT;

        binding.btnEditCalls.setVisibility(View.GONE);
        binding.btnCallsSettings.setVisibility(View.GONE);
        binding.btnCallsFilter.setVisibility(View.GONE);
        binding.btnCallsEditDone.setVisibility(View.VISIBLE);
        binding.btnCallsAddFavorite.setVisibility(isFavEdit ? View.VISIBLE : View.GONE);
        binding.btnCallsClearAll.setVisibility(isSelect ? View.VISIBLE : View.GONE);
        binding.btnSelectDelete.setVisibility(isSelect ? View.VISIBLE : View.GONE);

        adapter.setEditFavoritesMode(isFavEdit);
        adapter.setSelectionMode(isSelect);
        updateSelectActionState(0);

        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).setBottomDockHidden(isSelect);
        }
        updateAddBlockedButtonVisibility();
        syncUnifiedBackCallbackState();
    }

    private void exitUnifiedEditModes(boolean animateBottomDock) {
        if (unifiedEditMode == UnifiedEditMode.NONE) {
            return;
        }
        boolean wasSelect = unifiedEditMode == UnifiedEditMode.SELECT;
        unifiedEditMode = UnifiedEditMode.NONE;
        hideClearAllPopoverImmediate();

        if (binding != null) {
            binding.btnEditCalls.setVisibility(View.VISIBLE);
            binding.btnCallsSettings.setVisibility(View.VISIBLE);
            binding.btnCallsFilter.setVisibility(View.VISIBLE);
            binding.btnCallsEditDone.setVisibility(View.GONE);
            binding.btnCallsAddFavorite.setVisibility(View.GONE);
            binding.btnCallsClearAll.setVisibility(View.GONE);
            binding.btnSelectDelete.setVisibility(View.GONE);
        }

        adapter.setEditFavoritesMode(false);
        adapter.setSelectionMode(false);

        if (swipeController != null) {
            swipeController.setEnabled(!isEditMode);
        }
        if (wasSelect && animateBottomDock && getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).setBottomDockHidden(false);
        }
        updateAddBlockedButtonVisibility();
        syncUnifiedBackCallbackState();
    }

    private void exitUnifiedEditModesImmediate() {
        exitUnifiedEditModes(true);
    }

    private void updateSelectActionState(int selectedCount) {
        if (binding == null) {
            return;
        }
        boolean hasSelection = selectedCount > 0;
        binding.btnCallsClearAll.setEnabled(!hasSelection);
        binding.btnCallsClearAll.setAlpha(hasSelection ? 0.42f : 1.0f);

        binding.btnSelectDelete.setEnabled(hasSelection);
        binding.btnSelectDelete.setAlpha(hasSelection ? 1.0f : 0.42f);
        binding.btnSelectDelete.setTextColor(ContextCompat.getColor(
                requireContext(),
                hasSelection ? R.color.ios_red : R.color.ios_text_secondary));
    }

    private void showClearAllPopover() {
        if (binding == null || clearAllPopoverMorphHelper == null
                || !binding.btnCallsClearAll.isEnabled()) {
            return;
        }
        isClearAllPopoverVisible = true;
        syncUnifiedBackCallbackState();
        clearAllPopoverMorphHelper.show();
    }

    private void hideClearAllPopover() {
        if (!isClearAllPopoverVisible
                && (clearAllPopoverMorphHelper == null || !clearAllPopoverMorphHelper.isShowingOrOpening())) {
            return;
        }
        isClearAllPopoverVisible = false;
        syncUnifiedBackCallbackState();
        if (clearAllPopoverMorphHelper != null) {
            clearAllPopoverMorphHelper.dismiss();
        }
    }

    private void hideClearAllPopoverImmediate() {
        isClearAllPopoverVisible = false;
        if (clearAllPopoverMorphHelper != null) {
            clearAllPopoverMorphHelper.dismissImmediate();
        }
        syncUnifiedBackCallbackState();
    }

    private void confirmClearAllRecents() {
        hideClearAllPopover();
        if (!isAdded()) {
            return;
        }
        if (!PermissionHelper.hasWriteCallLog(requireContext())) {
            Toast.makeText(
                    requireContext(),
                    R.string.call_log_delete_permission_required,
                    Toast.LENGTH_SHORT).show();
            return;
        }
        viewModel.clearNonMissedRecentCalls();
        exitUnifiedEditModes(true);
    }

    private void deleteSelectedCalls() {
        if (!isAdded() || adapter == null) {
            return;
        }
        List<CallLogItem> selected = adapter.getSelectedCallItems();
        if (selected.isEmpty()) {
            return;
        }
        boolean hasRealLog = false;
        for (CallLogItem item : selected) {
            if (!item.isSyntheticBlockedEntry) {
                hasRealLog = true;
                break;
            }
        }
        if (hasRealLog && !PermissionHelper.hasWriteCallLog(requireContext())) {
            Toast.makeText(
                    requireContext(),
                    R.string.call_log_delete_permission_required,
                    Toast.LENGTH_SHORT).show();
            return;
        }
        viewModel.deleteCallItems(selected);
        exitUnifiedEditModes(true);
    }

    private void showRemindPopover(@NonNull CallLogItem item, @NonNull View anchorButton) {
        if (binding == null || remindMorphHelper == null) {
            return;
        }
        if (isPopoverVisible) {
            hidePopover();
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
            cardWidth = getResources().getDimensionPixelSize(R.dimen.ios_popover_width);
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
        int bottomClearance = getResources().getDimensionPixelSize(R.dimen.ios_list_bottom_clearance)
                + lastSysBottom;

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
        if (item.isSyntheticBlockedEntry) {
            viewModel.deleteCallItem(item);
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

    private void setupAddBlockPopover() {
        addBlockBackCallback = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                if (isVisible() && !isHidden() && isAddBlockPopoverVisible) {
                    hideAddBlockPopover();
                } else {
                    setEnabled(false);
                }
            }
        };

        addBlockMorphHelper = LiquidMorphPopoverHelper.attach(
                binding.addBlockPopoverScrim,
                binding.addBlockPopoverCard,
                binding.btnAddBlockedNumber);
        addBlockMorphHelper.setBackdropSource(binding.callsContentContainer);
        addBlockMorphHelper.setCardCornerRadiusDp(26f);
        addBlockMorphHelper.setCustomAnchorColors(
                ContextCompat.getColor(requireContext(), R.color.glass_blue_top),
                ContextCompat.getColor(requireContext(), R.color.glass_blue_bottom),
                ContextCompat.getColor(requireContext(), R.color.glass_blue_rim),
                ContextCompat.getColor(requireContext(), R.color.glass_rim_mid),
                ContextCompat.getColor(requireContext(), R.color.glass_blue_rim));
        addBlockMorphHelper.setMorphListener(new LiquidMorphPopoverHelper.MorphListener() {
            @Override
            public void onCloseEnd() {
                isAddBlockPopoverVisible = false;
                if (addBlockBackCallback != null) {
                    addBlockBackCallback.setEnabled(false);
                }
                if (swipeController != null) {
                    swipeController.setEnabled(
                            !isEditMode && unifiedEditMode == UnifiedEditMode.NONE);
                }
            }
        });

        binding.btnAddBlockedNumber.setOnClickListener(v -> toggleAddBlockPopover());
        binding.addBlockPopoverScrim.setOnClickListener(v -> hideAddBlockPopover());
        binding.optBlockSelectContact.setOnClickListener(v -> {
            hideAddBlockPopover();
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).openBlockedContactPicker();
            }
        });
        binding.optBlockEnterNumber.setOnClickListener(v -> {
            hideAddBlockPopover();
            showBlockUnknownNumberDialog();
        });
    }

    private void toggleAddBlockPopover() {
        if (isAddBlockPopoverVisible) {
            hideAddBlockPopover();
        } else {
            showAddBlockPopover();
        }
    }

    private void showAddBlockPopover() {
        if (binding == null || addBlockMorphHelper == null
                || binding.btnAddBlockedNumber.getVisibility() != View.VISIBLE) {
            return;
        }
        if (isPopoverVisible) {
            hidePopover();
        }
        if (isRemindPopoverVisible) {
            hideRemindPopover();
        }
        if (isEditPopoverVisible) {
            hideEditPopover();
        }
        if (contextMenuController != null && contextMenuController.isShowing()) {
            contextMenuController.dismiss();
        }
        if (swipeController != null) {
            swipeController.closeOpenRow(true);
            swipeController.setEnabled(false);
        }
        isAddBlockPopoverVisible = true;
        if (addBlockBackCallback != null) {
            addBlockBackCallback.remove();
            requireActivity().getOnBackPressedDispatcher().addCallback(
                    getViewLifecycleOwner(), addBlockBackCallback);
            addBlockBackCallback.setEnabled(true);
        }
        addBlockMorphHelper.show();
    }

    private void hideAddBlockPopover() {
        if (!isAddBlockPopoverVisible
                && (addBlockMorphHelper == null || !addBlockMorphHelper.isShowingOrOpening())) {
            return;
        }
        isAddBlockPopoverVisible = false;
        if (addBlockBackCallback != null) {
            addBlockBackCallback.setEnabled(false);
        }
        if (addBlockMorphHelper != null) {
            addBlockMorphHelper.dismiss();
        }
    }

    private void hideAddBlockPopoverImmediate() {
        isAddBlockPopoverVisible = false;
        if (addBlockBackCallback != null) {
            addBlockBackCallback.setEnabled(false);
        }
        if (addBlockMorphHelper != null) {
            addBlockMorphHelper.dismissImmediate();
        }
    }

    private void updateAddBlockedButtonVisibility() {
        if (binding == null || viewModel == null) {
            return;
        }
        boolean shouldShow = viewModel.getCallFilterType().getValue() == MainViewModel.CallFilterType.BLOCKED
                && unifiedEditMode != UnifiedEditMode.SELECT
                && !isEditMode;
        if (!shouldShow) {
            hideAddBlockPopoverImmediate();
            binding.btnAddBlockedNumber.animate().cancel();
            binding.btnAddBlockedNumber.setVisibility(View.GONE);
            return;
        }
        if (binding.btnAddBlockedNumber.getVisibility() != View.VISIBLE) {
            binding.btnAddBlockedNumber.animate().cancel();
            binding.btnAddBlockedNumber.setAlpha(0f);
            binding.btnAddBlockedNumber.setScaleX(0.84f);
            binding.btnAddBlockedNumber.setScaleY(0.84f);
            binding.btnAddBlockedNumber.setVisibility(View.VISIBLE);
            binding.btnAddBlockedNumber.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(200)
                    .setInterpolator(new OvershootInterpolator(1.05f))
                    .start();
        }
    }

    private void showBlockUnknownNumberDialog() {
        if (!isAdded()) {
            return;
        }
        float density = getResources().getDisplayMetrics().density;
        int horizPad = Math.round(20f * density);
        int topPad = Math.round(8f * density);

        LinearLayout container = new LinearLayout(requireContext());
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(horizPad, topPad, horizPad, 0);

        TextView subtitle = new TextView(requireContext());
        subtitle.setText(R.string.block_unknown_number_desc);
        subtitle.setTextColor(ContextCompat.getColor(requireContext(), R.color.ios_text_secondary));
        subtitle.setTextSize(14f);
        container.addView(subtitle);

        EditText input = new EditText(requireContext());
        input.setHint(R.string.enter_phone_number_hint);
        input.setInputType(InputType.TYPE_CLASS_PHONE);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        input.setSingleLine(true);
        input.setBackgroundResource(R.drawable.bg_glass_search_pill);
        input.setTextColor(ContextCompat.getColor(requireContext(), R.color.ios_text_primary));
        input.setHintTextColor(ContextCompat.getColor(requireContext(), R.color.ios_text_secondary));
        int inputPadH = Math.round(16f * density);
        input.setPadding(inputPadH, 0, inputPadH, 0);

        LinearLayout.LayoutParams inputLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(46f * density));
        inputLp.topMargin = Math.round(14f * density);
        container.addView(input, inputLp);

        AlertDialog dialog = new AlertDialog.Builder(requireContext())
                .setTitle(R.string.enter_phone_number)
                .setView(container)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.block_action, null)
                .create();

        LiquidGlassHelper.showGlassDialog(dialog);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }

        Runnable submitAction = () -> {
            String rawNumber = input.getText() == null ? "" : input.getText().toString().trim();
            String digits = PhoneFormatUtils.normalizeDigits(rawNumber);
            if (TextUtils.isEmpty(digits)) {
                Toast.makeText(
                        requireContext(),
                        R.string.invalid_phone_number_toast,
                        Toast.LENGTH_SHORT).show();
                return;
            }
            if (viewModel != null && viewModel.isNumberAlreadyBlocked(rawNumber)) {
                dialog.dismiss();
                Toast.makeText(
                        requireContext(),
                        R.string.already_blocked_toast,
                        Toast.LENGTH_SHORT).show();
                return;
            }
            if (viewModel != null) {
                viewModel.blockPhoneNumber(rawNumber);
            }
            dialog.dismiss();
            Toast.makeText(
                    requireContext(),
                    R.string.contact_blocked_toast,
                    Toast.LENGTH_SHORT).show();
        };

        Button blockBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        if (blockBtn != null) {
            blockBtn.setTextColor(ContextCompat.getColor(requireContext(), R.color.ios_red));
            blockBtn.setOnClickListener(v -> submitAction.run());
        }
        input.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submitAction.run();
                return true;
            }
            return false;
        });
        input.requestFocus();
    }

  /*  private void showManageFilteringDialog() {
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
    }*/

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (hidden) {
            isPopoverVisible = false;
            isRemindPopoverVisible = false;
            hideEditPopoverImmediate();
            hideClearAllPopoverImmediate();
            hideAddBlockPopoverImmediate();
            if (unifiedEditMode == UnifiedEditMode.SELECT) {
                exitUnifiedEditModes(false);
            }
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
            if (remindMorphHelper != null) {
                remindMorphHelper.dismissImmediate();
            }
            if (remindBackCallback != null) {
                remindBackCallback.setEnabled(false);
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
        if (unifiedEditBackCallback != null) {
            unifiedEditBackCallback.setEnabled(false);
            unifiedEditBackCallback.remove();
            unifiedEditBackCallback = null;
        }
        if (editPopoverMorphHelper != null) {
            editPopoverMorphHelper.release();
            editPopoverMorphHelper = null;
        }
        if (clearAllPopoverMorphHelper != null) {
            clearAllPopoverMorphHelper.release();
            clearAllPopoverMorphHelper = null;
        }
        if (addBlockBackCallback != null) {
            addBlockBackCallback.setEnabled(false);
            addBlockBackCallback.remove();
            addBlockBackCallback = null;
        }
        if (addBlockMorphHelper != null) {
            addBlockMorphHelper.release();
            addBlockMorphHelper = null;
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
        if (settingsButtonTintController != null) {
            settingsButtonTintController.release();
            settingsButtonTintController = null;
        }
        super.onDestroyView();
        binding = null;
    }

}
