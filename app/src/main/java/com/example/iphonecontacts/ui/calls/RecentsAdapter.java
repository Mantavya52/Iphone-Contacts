package com.example.iphonecontacts.ui.calls;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.net.Uri;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.iphonecontacts.R;
import com.example.iphonecontacts.data.model.CallLogItem;
import com.example.iphonecontacts.data.model.CallReminder;
import com.example.iphonecontacts.data.model.FavoriteContact;
import com.example.iphonecontacts.data.repository.BlockedNumbersRepository;
import com.example.iphonecontacts.databinding.ItemCallRecentBinding;
import com.example.iphonecontacts.databinding.ItemCallsHeaderBinding;
import com.example.iphonecontacts.databinding.ItemCallsSectionHeaderBinding;
import com.example.iphonecontacts.util.CallReminderHelper;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.PhoneFormatUtils;
import com.example.iphonecontacts.util.SimSelector;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Adapter for the Calls screen: optional Favorites 2x4 header, Unified Reminders section,
 * and Recents call log list.
 */
public class RecentsAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public interface OnCallRowListener {
        void onRowClicked(CallLogItem item);
        void onRowLongClicked(CallLogItem item, View rowView);
        void onCallButtonClicked(CallLogItem item);
        void onDeleteClicked(CallLogItem item);
        void onSwipeRemindClicked(CallLogItem item, View rowView);
        void onSwipeDeleteClicked(CallLogItem item);
    }

    public interface OnHeaderSearchListener {
        void onSearchClicked();
        void onVoiceSearchClicked();
    }

    public interface OnSelectionChangedListener {
        void onSelectionChanged(int selectedCount);
    }

    private static final int VIEW_HEADER = 0;
    private static final int VIEW_RECENT = 1;
    private static final int VIEW_SECTION = 2;

    private static final Object PAYLOAD_REMINDER_STATE = new Object();

    private static final class AdapterRow {
        static final int KIND_HEADER = 0;
        static final int KIND_SECTION = 1;
        static final int KIND_REMINDER = 2;
        static final int KIND_RECENT = 3;

        final int kind;
        @Nullable
        final String sectionTitle;
        @Nullable
        final CallLogItem callItem;
        final boolean hasReminder;
        final long reminderTriggerAtMillis;

        private AdapterRow(
                int kind,
                @Nullable String sectionTitle,
                @Nullable CallLogItem callItem,
                boolean hasReminder,
                long reminderTriggerAtMillis) {
            this.kind = kind;
            this.sectionTitle = sectionTitle;
            this.callItem = callItem;
            this.hasReminder = hasReminder;
            this.reminderTriggerAtMillis = reminderTriggerAtMillis;
        }

        static AdapterRow header() {
            return new AdapterRow(KIND_HEADER, null, null, false, 0L);
        }

        static AdapterRow section(@NonNull String title) {
            return new AdapterRow(KIND_SECTION, title, null, false, 0L);
        }

        static AdapterRow reminder(@NonNull CallLogItem item, long triggerAtMillis) {
            return new AdapterRow(KIND_REMINDER, null, item, true, triggerAtMillis);
        }

        static AdapterRow recent(@NonNull CallLogItem item, boolean hasReminder, long triggerAtMillis) {
            return new AdapterRow(KIND_RECENT, null, item, hasReminder, triggerAtMillis);
        }
    }

    private final List<CallLogItem> calls = new ArrayList<>();
    private final List<CallReminder> activeReminders = new ArrayList<>();
    private final Map<Long, CallReminder> activeReminderByCallId = new HashMap<>();
    private final List<AdapterRow> rows = new ArrayList<>();
    private final List<FavoriteContact> favorites = new ArrayList<>();
    private final FavoritesGridAdapter.OnFavoriteClickListener favoriteListener;
    private final OnCallRowListener callRowListener;
    private final OnHeaderSearchListener headerSearchListener;
    private final boolean showHeader;
    private boolean showFavoritesGrid = true;
    private boolean editMode = false;
    private boolean editFavoritesMode = false;
    private boolean selectionMode = false;
    private final Set<Long> selectedCallIds = new HashSet<>();
    @Nullable
    private OnSelectionChangedListener selectionChangedListener;
    private boolean hasLoadedInitialCalls = false;
    private String remindersSectionTitle = "Reminders";
    private String recentsSectionTitle = "Recents";
    private String blockedSectionTitle = "Blocked";
    private boolean blockedFilterActive = false;
    private Set<String> blockedMatchKeys = Collections.emptySet();
    private Set<Long> blockedContactIds = Collections.emptySet();
    private boolean hasBlockedState = false;

    public RecentsAdapter(
            boolean showHeader,
            FavoritesGridAdapter.OnFavoriteClickListener favoriteListener,
            OnCallRowListener callRowListener,
            OnHeaderSearchListener headerSearchListener) {
        this.showHeader = showHeader;
        this.favoriteListener = favoriteListener;
        this.callRowListener = callRowListener;
        this.headerSearchListener = headerSearchListener;
        rebuildRows(false);
    }

    public void setCalls(List<CallLogItem> list) {
        List<CallLogItem> newCalls = list != null ? new ArrayList<>(list) : new ArrayList<>();
        if (!hasLoadedInitialCalls && calls.isEmpty()) {
            if (!newCalls.isEmpty()) {
                hasLoadedInitialCalls = true;
                calls.addAll(newCalls);
                rebuildRows(false);
                notifyDataSetChanged();
            }
            return;
        }
        hasLoadedInitialCalls = true;
        calls.clear();
        calls.addAll(newCalls);
        rebuildRows(true);
    }

    public void setActiveReminders(List<CallReminder> list) {
        activeReminders.clear();
        activeReminderByCallId.clear();
        if (list != null) {
            activeReminders.addAll(list);
            for (CallReminder reminder : list) {
                activeReminderByCallId.put(reminder.callLogId, reminder);
            }
        }
        rebuildRows(true);
    }

    public void setFavorites(List<FavoriteContact> list) {
        favorites.clear();
        if (list != null) {
            favorites.addAll(list);
        }
        if (showHeader && !rows.isEmpty()) {
            notifyItemChanged(0);
        }
    }

    public void setShowFavoritesGrid(boolean showFavoritesGrid) {
        boolean changed = this.showFavoritesGrid != showFavoritesGrid;
        this.showFavoritesGrid = showFavoritesGrid;
        if (changed) {
            rebuildRows(false);
            notifyDataSetChanged();
        } else if (showHeader && !rows.isEmpty()) {
            notifyItemChanged(0);
        }
    }

    public void setEditMode(boolean editMode) {
        this.editMode = editMode;
        notifyDataSetChanged();
    }

    public void setEditFavoritesMode(boolean editFavoritesMode) {
        if (this.editFavoritesMode != editFavoritesMode) {
            this.editFavoritesMode = editFavoritesMode;
            if (showHeader && !rows.isEmpty()) {
                notifyItemChanged(0);
            }
        }
    }

    public void setOnSelectionChangedListener(@Nullable OnSelectionChangedListener listener) {
        this.selectionChangedListener = listener;
    }

    public void setSelectionMode(boolean selectionMode) {
        if (this.selectionMode != selectionMode) {
            this.selectionMode = selectionMode;
            this.selectedCallIds.clear();
            if (selectionChangedListener != null) {
                selectionChangedListener.onSelectionChanged(0);
            }
            notifyDataSetChanged();
        }
    }

    public void clearSelection() {
        selectedCallIds.clear();
        if (selectionChangedListener != null) {
            selectionChangedListener.onSelectionChanged(0);
        }
        notifyDataSetChanged();
    }

    public List<CallLogItem> getSelectedCallItems() {
        List<CallLogItem> result = new ArrayList<>();
        if (selectedCallIds.isEmpty()) {
            return result;
        }
        for (CallLogItem item : calls) {
            if (selectedCallIds.contains(item.id)) {
                result.add(item);
            }
        }
        return result;
    }

    public void setSectionTitles(
            @NonNull String remindersTitle,
            @NonNull String recentsTitle,
            @NonNull String blockedTitle) {
        this.remindersSectionTitle = remindersTitle;
        this.recentsSectionTitle = recentsTitle;
        this.blockedSectionTitle = blockedTitle;
        rebuildRows(false);
        notifyDataSetChanged();
    }

    public void setBlockedFilterActive(boolean blockedFilterActive) {
        if (this.blockedFilterActive == blockedFilterActive) {
            return;
        }
        this.blockedFilterActive = blockedFilterActive;
        if (showHeader && !rows.isEmpty()) {
            notifyItemChanged(0);
        }
        rebuildRows(true);
    }

    public void setBlockedState(Set<String> matchKeys, Set<Long> contactIds) {
        this.blockedMatchKeys = matchKeys != null ? new HashSet<>(matchKeys) : Collections.emptySet();
        this.blockedContactIds = contactIds != null ? new HashSet<>(contactIds) : Collections.emptySet();
        this.hasBlockedState = true;
        notifyDataSetChanged();
    }

    private boolean isItemEffectivelyBlocked(@NonNull CallLogItem item) {
        if (item.isSyntheticBlockedEntry) {
            return true;
        }
        if (hasBlockedState) {
            return BlockedNumbersRepository.isNumberOrContactInBlockedSets(
                    item.contactId, item.number, blockedMatchKeys, blockedContactIds);
        }
        return item.isBlocked;
    }

    @Nullable
    public CallLogItem getCallItemAt(int adapterPosition) {
        if (adapterPosition < 0 || adapterPosition >= rows.size()) {
            return null;
        }
        return rows.get(adapterPosition).callItem;
    }

    @Override
    public int getItemViewType(int position) {
        AdapterRow row = rows.get(position);
        if (row.kind == AdapterRow.KIND_HEADER) {
            return VIEW_HEADER;
        }
        if (row.kind == AdapterRow.KIND_SECTION) {
            return VIEW_SECTION;
        }
        return VIEW_RECENT;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == VIEW_HEADER) {
            remindersSectionTitle = parent.getContext().getString(R.string.reminders_title);
            recentsSectionTitle = parent.getContext().getString(R.string.recents_title);
            blockedSectionTitle = parent.getContext().getString(R.string.filter_blocked);
            return new HeaderHolder(ItemCallsHeaderBinding.inflate(inflater, parent, false), headerSearchListener);
        }
        if (viewType == VIEW_SECTION) {
            remindersSectionTitle = parent.getContext().getString(R.string.reminders_title);
            recentsSectionTitle = parent.getContext().getString(R.string.recents_title);
            blockedSectionTitle = parent.getContext().getString(R.string.filter_blocked);
            return new SectionHeaderHolder(ItemCallsSectionHeaderBinding.inflate(inflater, parent, false));
        }
        return new RecentHolder(ItemCallRecentBinding.inflate(inflater, parent, false));
    }

    @Override
    public void onBindViewHolder(
            @NonNull RecyclerView.ViewHolder holder,
            int position,
            @NonNull List<Object> payloads) {
        if (!payloads.isEmpty() && holder instanceof RecentHolder && payloads.contains(PAYLOAD_REMINDER_STATE)) {
            AdapterRow row = rows.get(position);
            RecentHolder rh = (RecentHolder) holder;
            rh.binding.ivSwipeRemindIcon.setImageResource(
                    row.hasReminder ? R.drawable.ic_clock_reminder_checked : R.drawable.ic_clock_reminder);
            if (row.kind == AdapterRow.KIND_REMINDER) {
                rh.binding.tvRecentTime.setText(
                        CallReminderHelper.formatReminderTime(row.reminderTriggerAtMillis));
            }
            return;
        }
        onBindViewHolder(holder, position);
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        AdapterRow row = rows.get(position);
        if (holder instanceof HeaderHolder) {
            HeaderHolder hh = (HeaderHolder) holder;
            hh.binding.tvRecentsClassicTitle.setVisibility(showFavoritesGrid ? View.GONE : View.VISIBLE);
            hh.binding.tvRecentsClassicTitle.setText(
                    blockedFilterActive ? R.string.filter_blocked : R.string.recents_title);
            hh.binding.inlineSearchCalls.setVisibility(showFavoritesGrid ? View.GONE : View.VISIBLE);
            if (showFavoritesGrid && !favorites.isEmpty()) {
                hh.binding.rvFavoritesGrid.setVisibility(View.VISIBLE);
                if (hh.favoritesAdapter == null) {
                    hh.favoritesAdapter = new FavoritesGridAdapter(favoriteListener);
                    hh.binding.rvFavoritesGrid.setLayoutManager(
                            new GridLayoutManager(hh.itemView.getContext(), 4));
                    hh.binding.rvFavoritesGrid.setAdapter(hh.favoritesAdapter);
                }
                hh.favoritesAdapter.setEditFavoritesMode(editFavoritesMode);
                hh.favoritesAdapter.submitList(favorites);
            } else {
                hh.binding.rvFavoritesGrid.setVisibility(View.GONE);
            }
            // Unified mode section titles ("Reminders", "Recents") are rendered as dedicated section items.
            hh.binding.tvRecentsHeading.setVisibility(View.GONE);
            return;
        }

        if (holder instanceof SectionHeaderHolder) {
            SectionHeaderHolder sh = (SectionHeaderHolder) holder;
            sh.binding.tvSectionHeader.setText(row.sectionTitle);
            return;
        }

        RecentHolder rh = (RecentHolder) holder;
        CallLogItem item = row.callItem;
        if (item == null) {
            return;
        }
        boolean classicMode = !showFavoritesGrid;

        RecentsSwipeController.resetHolderSwipeState(rh);
        boolean effectivelyBlocked = isItemEffectivelyBlocked(item);
        if (item.isBlocked != effectivelyBlocked) {
            item = new CallLogItem(item);
            item.isBlocked = effectivelyBlocked;
        }
        final CallLogItem boundItem = item;
        bindRecentRowContent(rh.binding, boundItem, editMode, classicMode);
        rh.binding.ivSwipeRemindIcon.setImageResource(
                row.hasReminder ? R.drawable.ic_clock_reminder_checked : R.drawable.ic_clock_reminder);
        if (row.kind == AdapterRow.KIND_REMINDER) {
            rh.binding.tvRecentTime.setText(
                    CallReminderHelper.formatReminderTime(row.reminderTriggerAtMillis));
        }

        if (selectionMode) {
            boolean isSelected = selectedCallIds.contains(boundItem.id);
            rh.binding.selectRadioContainer.setVisibility(View.VISIBLE);
            rh.binding.selectRadioContainer.setBackgroundResource(
                    isSelected ? R.drawable.bg_radio_selected : R.drawable.bg_radio_unselected);
            rh.binding.ivRecentSelectCheck.setVisibility(isSelected ? View.VISIBLE : View.GONE);
            rh.binding.recentRowBody.setBackgroundColor(isSelected
                    ? ContextCompat.getColor(rh.itemView.getContext(), R.color.ios_wireframe_selected_fill)
                    : Color.TRANSPARENT);
            rh.binding.btnRecentCall.setVisibility(View.GONE);
            rh.binding.btnRecentDelete.setVisibility(View.GONE);
        } else {
            rh.binding.selectRadioContainer.setVisibility(View.GONE);
            rh.binding.recentRowBody.setBackgroundColor(Color.TRANSPARENT);
        }

        float density = rh.itemView.getResources().getDisplayMetrics().density;
        ViewGroup.MarginLayoutParams divLp =
                (ViewGroup.MarginLayoutParams) rh.binding.recentRowDivider.getLayoutParams();
        int dividerStart = (int) ((selectionMode ? 104 : 70) * density);
        if (divLp.getMarginStart() != dividerStart) {
            divLp.setMarginStart(dividerStart);
            rh.binding.recentRowDivider.setLayoutParams(divLp);
        }

        IosAnimHelper.applySpringTouch(rh.binding.btnRecentCall);
        IosAnimHelper.applySpringTouch(rh.binding.btnSwipeRemind);
        IosAnimHelper.applySpringTouch(rh.binding.btnSwipeDelete);

        View.OnClickListener selectionToggleListener = v -> {
            if (selectedCallIds.contains(boundItem.id)) {
                selectedCallIds.remove(boundItem.id);
            } else {
                selectedCallIds.add(boundItem.id);
            }
            int adapterPos = rh.getBindingAdapterPosition();
            if (adapterPos != RecyclerView.NO_POSITION) {
                notifyItemChanged(adapterPos);
            } else {
                notifyDataSetChanged();
            }
            if (selectionChangedListener != null) {
                selectionChangedListener.onSelectionChanged(selectedCallIds.size());
            }
        };

        rh.binding.selectRadioContainer.setOnClickListener(selectionMode ? selectionToggleListener : null);

        rh.binding.getRoot().setOnClickListener(v -> {
            if (selectionMode) {
                selectionToggleListener.onClick(v);
                return;
            }
            if (!editMode && callRowListener != null) {
                if (classicMode) {
                    callRowListener.onCallButtonClicked(boundItem);
                } else {
                    callRowListener.onRowClicked(boundItem);
                }
            }
        });
        rh.binding.getRoot().setOnLongClickListener(v -> {
            if (!selectionMode && !editMode && callRowListener != null) {
                callRowListener.onRowLongClicked(boundItem, v);
                return true;
            }
            return false;
        });
        rh.binding.btnRecentCall.setOnClickListener(v -> {
            if (!editMode && callRowListener != null) {
                if (classicMode) {
                    callRowListener.onRowClicked(boundItem);
                } else {
                    callRowListener.onCallButtonClicked(boundItem);
                }
            }
        });
        rh.binding.btnRecentDelete.setOnClickListener(v -> {
            if (callRowListener != null) {
                callRowListener.onDeleteClicked(boundItem);
            }
        });
        rh.binding.btnSwipeRemind.setOnClickListener(v -> {
            if (!editMode && callRowListener != null) {
                callRowListener.onSwipeRemindClicked(boundItem, v);
            }
        });
        rh.binding.btnSwipeDelete.setOnClickListener(v -> {
            if (!editMode && callRowListener != null) {
                callRowListener.onSwipeDeleteClicked(boundItem);
            }
        });
    }

    @Override
    public void onViewRecycled(@NonNull RecyclerView.ViewHolder holder) {
        super.onViewRecycled(holder);
        if (holder instanceof RecentHolder) {
            RecentsSwipeController.resetHolderSwipeState((RecentHolder) holder);
        }
    }

    /**
     * Populates a recent call row binding with caller info, avatar, timestamp, and action state.
     */
    public static void bindRecentRowContent(
            @NonNull ItemCallRecentBinding rowBinding,
            @NonNull CallLogItem item,
            boolean editMode) {
        bindRecentRowContent(rowBinding, item, editMode, false);
    }

    /**
     * Populates a recent call row binding with caller info, avatar, timestamp, and action state.
     */
    public static void bindRecentRowContent(
            @NonNull ItemCallRecentBinding rowBinding,
            @NonNull CallLogItem item,
            boolean editMode,
            boolean classicMode) {
        String title = item.getTitleText();
        if (item.getTitleText().equals(item.number)) {
            title = PhoneFormatUtils.formatPhoneDisplay(item.number);
        }
        if (item.groupCount > 1) {
            title = title + " (" + item.groupCount + ")";
        }
        rowBinding.tvRecentTitle.setText(title);

        int titleColor = (item.isMissed() || item.isSpam || item.isBlocked)
                ? ContextCompat.getColor(rowBinding.getRoot().getContext(), R.color.ios_red)
                : ContextCompat.getColor(rowBinding.getRoot().getContext(), R.color.ios_text_primary);
        rowBinding.tvRecentTitle.setTextColor(titleColor);

        rowBinding.ivRecentBlocked.setVisibility(item.isBlocked ? View.VISIBLE : View.GONE);
        if (item.isSyntheticBlockedEntry) {
            rowBinding.ivCallDirection.setVisibility(View.GONE);
            rowBinding.ivSpamStop.setVisibility(View.GONE);
            rowBinding.tvSimBadge.setVisibility(View.GONE);
            String formattedNum = PhoneFormatUtils.formatPhoneDisplay(item.number);
            rowBinding.tvRecentSubtitle.setText(
                    !TextUtils.isEmpty(formattedNum) && !TextUtils.equals(title, formattedNum)
                            ? formattedNum
                            : rowBinding.getRoot().getContext().getString(R.string.blocked_subtitle));
            rowBinding.tvRecentTime.setVisibility(item.dateMillis > 0 ? View.VISIBLE : View.GONE);
            rowBinding.tvRecentTime.setText(
                    item.dateMillis > 0 ? PhoneFormatUtils.formatRecentsTime(item.dateMillis) : "");
        } else {
            rowBinding.ivCallDirection.setVisibility(View.VISIBLE);
            rowBinding.ivCallDirection.setImageResource(
                    item.isOutgoing() ? R.drawable.ic_call_outgoing : R.drawable.ic_call_incoming);
            rowBinding.ivSpamStop.setVisibility(item.isSpam ? View.VISIBLE : View.GONE);
            SimSelector.bindSimBadge(rowBinding.tvSimBadge, item.simSlot);
            rowBinding.tvRecentSubtitle.setText(item.label);
            rowBinding.tvRecentTime.setVisibility(View.VISIBLE);
            rowBinding.tvRecentTime.setText(PhoneFormatUtils.formatRecentsTime(item.dateMillis));
        }

        if (!TextUtils.isEmpty(item.photoUri)) {
            rowBinding.ivRecentPhoto.setVisibility(View.VISIBLE);
            rowBinding.ivRecentUnknown.setVisibility(View.GONE);
            rowBinding.tvRecentInitials.setVisibility(View.GONE);
            Glide.with(rowBinding.ivRecentPhoto)
                    .load(Uri.parse(item.photoUri))
                    .circleCrop()
                    .into(rowBinding.ivRecentPhoto);
        } else {
            Glide.with(rowBinding.ivRecentPhoto).clear(rowBinding.ivRecentPhoto);
            rowBinding.ivRecentPhoto.setVisibility(View.GONE);
            String initials = item.getInitials();
            if (!TextUtils.isEmpty(initials)) {
                rowBinding.tvRecentInitials.setVisibility(View.VISIBLE);
                rowBinding.ivRecentUnknown.setVisibility(View.GONE);
                rowBinding.tvRecentInitials.setText(initials);
            } else {
                rowBinding.tvRecentInitials.setVisibility(View.GONE);
                rowBinding.ivRecentUnknown.setVisibility(View.VISIBLE);
            }
        }

        rowBinding.ivRecentAction.setImageResource(
                classicMode ? R.drawable.ic_info_letter : R.drawable.ic_phone);
        ImageViewCompat.setImageTintList(
                rowBinding.ivRecentAction,
                ColorStateList.valueOf(ContextCompat.getColor(
                        rowBinding.ivRecentAction.getContext(),
                        classicMode ? R.color.ios_blue : R.color.ios_green)));
        rowBinding.btnRecentCall.setVisibility(editMode ? View.GONE : View.VISIBLE);
        rowBinding.btnRecentDelete.setVisibility(editMode ? View.VISIBLE : View.GONE);
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    private void rebuildRows(boolean dispatchDiff) {
        List<AdapterRow> newRows = new ArrayList<>();
        if (showHeader) {
            newRows.add(AdapterRow.header());
        }

        if (showFavoritesGrid) {
            if (!activeReminders.isEmpty()) {
                newRows.add(AdapterRow.section(remindersSectionTitle));
                Map<Long, CallLogItem> callsById = new HashMap<>(calls.size());
                for (CallLogItem item : calls) {
                    callsById.put(item.id, item);
                }
                for (CallReminder reminder : activeReminders) {
                    CallLogItem matched = callsById.get(reminder.callLogId);
                    CallLogItem displayItem = matched != null ? matched : reminder.toCallLogItem();
                    newRows.add(AdapterRow.reminder(displayItem, reminder.triggerAtMillis));
                }
            }
            newRows.add(AdapterRow.section(
                    blockedFilterActive ? blockedSectionTitle : recentsSectionTitle));
        }

        for (CallLogItem item : calls) {
            CallReminder reminder = activeReminderByCallId.get(item.id);
            newRows.add(AdapterRow.recent(
                    item,
                    reminder != null,
                    reminder != null ? reminder.triggerAtMillis : 0L));
        }

        if (!dispatchDiff) {
            rows.clear();
            rows.addAll(newRows);
            return;
        }

        final List<AdapterRow> oldRows = new ArrayList<>(rows);
        DiffUtil.DiffResult diff = DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override
            public int getOldListSize() {
                return oldRows.size();
            }

            @Override
            public int getNewListSize() {
                return newRows.size();
            }

            @Override
            public boolean areItemsTheSame(int oldItemPosition, int newItemPosition) {
                AdapterRow oldRow = oldRows.get(oldItemPosition);
                AdapterRow newRow = newRows.get(newItemPosition);
                if (oldRow.kind != newRow.kind) {
                    return false;
                }
                if (oldRow.kind == AdapterRow.KIND_HEADER) {
                    return true;
                }
                if (oldRow.kind == AdapterRow.KIND_SECTION) {
                    return TextUtils.equals(oldRow.sectionTitle, newRow.sectionTitle);
                }
                return oldRow.callItem != null && newRow.callItem != null
                        && oldRow.callItem.id == newRow.callItem.id;
            }

            @Override
            public boolean areContentsTheSame(int oldItemPosition, int newItemPosition) {
                AdapterRow oldRow = oldRows.get(oldItemPosition);
                AdapterRow newRow = newRows.get(newItemPosition);
                if (oldRow.kind == AdapterRow.KIND_HEADER) {
                    return true;
                }
                if (oldRow.kind == AdapterRow.KIND_SECTION) {
                    return TextUtils.equals(oldRow.sectionTitle, newRow.sectionTitle);
                }
                CallLogItem oldItem = oldRow.callItem;
                CallLogItem newItem = newRow.callItem;
                if (oldItem == null || newItem == null) {
                    return false;
                }
                return oldRow.hasReminder == newRow.hasReminder
                        && oldRow.reminderTriggerAtMillis == newRow.reminderTriggerAtMillis
                        && oldItem.callType == newItem.callType
                        && oldItem.dateMillis == newItem.dateMillis
                        && oldItem.simSlot == newItem.simSlot
                        && oldItem.groupCount == newItem.groupCount
                        && oldItem.isSpam == newItem.isSpam
                        && oldItem.isBlocked == newItem.isBlocked
                        && oldItem.isSyntheticBlockedEntry == newItem.isSyntheticBlockedEntry
                        && TextUtils.equals(oldItem.getTitleText(), newItem.getTitleText())
                        && TextUtils.equals(oldItem.label, newItem.label)
                        && TextUtils.equals(oldItem.photoUri, newItem.photoUri);
            }

            @Nullable
            @Override
            public Object getChangePayload(int oldItemPosition, int newItemPosition) {
                AdapterRow oldRow = oldRows.get(oldItemPosition);
                AdapterRow newRow = newRows.get(newItemPosition);
                if (oldRow.kind != AdapterRow.KIND_REMINDER && oldRow.kind != AdapterRow.KIND_RECENT) {
                    return null;
                }
                CallLogItem oldItem = oldRow.callItem;
                CallLogItem newItem = newRow.callItem;
                if (oldItem == null || newItem == null) {
                    return null;
                }
                boolean onlyReminderChanged =
                        (oldRow.hasReminder != newRow.hasReminder
                                || oldRow.reminderTriggerAtMillis != newRow.reminderTriggerAtMillis)
                                && oldItem.callType == newItem.callType
                                && oldItem.dateMillis == newItem.dateMillis
                                && oldItem.simSlot == newItem.simSlot
                                && oldItem.groupCount == newItem.groupCount
                                && oldItem.isSpam == newItem.isSpam
                                && oldItem.isBlocked == newItem.isBlocked
                                && oldItem.isSyntheticBlockedEntry == newItem.isSyntheticBlockedEntry
                                && TextUtils.equals(oldItem.getTitleText(), newItem.getTitleText())
                                && TextUtils.equals(oldItem.label, newItem.label)
                                && TextUtils.equals(oldItem.photoUri, newItem.photoUri);
                return onlyReminderChanged ? PAYLOAD_REMINDER_STATE : null;
            }
        }, true);

        rows.clear();
        rows.addAll(newRows);
        diff.dispatchUpdatesTo(this);
    }

    static class HeaderHolder extends RecyclerView.ViewHolder {
        final ItemCallsHeaderBinding binding;
        FavoritesGridAdapter favoritesAdapter;

        HeaderHolder(ItemCallsHeaderBinding binding, OnHeaderSearchListener searchListener) {
            super(binding.getRoot());
            this.binding = binding;
            IosAnimHelper.applySpringTouch(binding.inlineSearchCalls);
            binding.inlineSearchCalls.setOnClickListener(v -> {
                if (searchListener != null) {
                    searchListener.onSearchClicked();
                }
            });
            binding.btnVoiceSearchCalls.setOnClickListener(v -> {
                if (searchListener != null) {
                    searchListener.onVoiceSearchClicked();
                }
            });
        }
    }

    static class SectionHeaderHolder extends RecyclerView.ViewHolder {
        final ItemCallsSectionHeaderBinding binding;

        SectionHeaderHolder(ItemCallsSectionHeaderBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }

    static class RecentHolder extends RecyclerView.ViewHolder {
        final ItemCallRecentBinding binding;

        RecentHolder(ItemCallRecentBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
