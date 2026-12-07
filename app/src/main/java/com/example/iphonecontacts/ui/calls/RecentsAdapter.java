package com.example.iphonecontacts.ui.calls;

import android.net.Uri;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.iphonecontacts.R;
import com.example.iphonecontacts.data.model.CallLogItem;
import com.example.iphonecontacts.data.model.FavoriteContact;
import com.example.iphonecontacts.databinding.ItemCallRecentBinding;
import com.example.iphonecontacts.databinding.ItemCallsHeaderBinding;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.PhoneFormatUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Adapter for the Calls screen: optional Favorites 2x4 header + Recents call log list.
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

    private static final int VIEW_HEADER = 0;
    private static final int VIEW_RECENT = 1;

    private final List<CallLogItem> calls = new ArrayList<>();
    private final List<FavoriteContact> favorites = new ArrayList<>();
    private final FavoritesGridAdapter.OnFavoriteClickListener favoriteListener;
    private final OnCallRowListener callRowListener;
    private final OnHeaderSearchListener headerSearchListener;
    private boolean showHeader = true;
    private boolean showFavoritesGrid = true;
    private boolean editMode = false;
    private boolean hasLoadedInitialCalls = false;

    public RecentsAdapter(
            boolean showHeader,
            FavoritesGridAdapter.OnFavoriteClickListener favoriteListener,
            OnCallRowListener callRowListener,
            OnHeaderSearchListener headerSearchListener) {
        this.showHeader = showHeader;
        this.favoriteListener = favoriteListener;
        this.callRowListener = callRowListener;
        this.headerSearchListener = headerSearchListener;
    }

    public void setCalls(List<CallLogItem> list) {
        List<CallLogItem> newCalls = list != null ? new ArrayList<>(list) : new ArrayList<>();
        if (!hasLoadedInitialCalls && calls.isEmpty()) {
            if (!newCalls.isEmpty()) {
                hasLoadedInitialCalls = true;
                calls.addAll(newCalls);
                notifyDataSetChanged();
            }
            return;
        }
        hasLoadedInitialCalls = true;

        final List<CallLogItem> oldCalls = new ArrayList<>(calls);
        final int headerOffset = showHeader ? 1 : 0;

        DiffUtil.DiffResult diff = DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override
            public int getOldListSize() {
                return oldCalls.size() + headerOffset;
            }

            @Override
            public int getNewListSize() {
                return newCalls.size() + headerOffset;
            }

            @Override
            public boolean areItemsTheSame(int oldItemPosition, int newItemPosition) {
                if (headerOffset == 1) {
                    if (oldItemPosition == 0 && newItemPosition == 0) {
                        return true;
                    }
                    if (oldItemPosition == 0 || newItemPosition == 0) {
                        return false;
                    }
                }
                CallLogItem oldItem = oldCalls.get(oldItemPosition - headerOffset);
                CallLogItem newItem = newCalls.get(newItemPosition - headerOffset);
                return oldItem.id == newItem.id;
            }

            @Override
            public boolean areContentsTheSame(int oldItemPosition, int newItemPosition) {
                if (headerOffset == 1 && oldItemPosition == 0 && newItemPosition == 0) {
                    return true;
                }
                CallLogItem oldItem = oldCalls.get(oldItemPosition - headerOffset);
                CallLogItem newItem = newCalls.get(newItemPosition - headerOffset);
                return oldItem.callType == newItem.callType
                        && oldItem.dateMillis == newItem.dateMillis
                        && oldItem.groupCount == newItem.groupCount
                        && oldItem.isSpam == newItem.isSpam
                        && TextUtils.equals(oldItem.getTitleText(), newItem.getTitleText())
                        && TextUtils.equals(oldItem.label, newItem.label)
                        && TextUtils.equals(oldItem.photoUri, newItem.photoUri);
            }
        }, true);

        calls.clear();
        calls.addAll(newCalls);
        diff.dispatchUpdatesTo(this);
    }

    public void setFavorites(List<FavoriteContact> list) {
        favorites.clear();
        if (list != null) {
            favorites.addAll(list);
        }
        if (showHeader) {
            notifyItemChanged(0);
        }
    }

    public void setShowFavoritesGrid(boolean showFavoritesGrid) {
        boolean changed = this.showFavoritesGrid != showFavoritesGrid;
        this.showFavoritesGrid = showFavoritesGrid;
        if (changed) {
            notifyDataSetChanged();
        } else if (showHeader) {
            notifyItemChanged(0);
        }
    }

    public void setEditMode(boolean editMode) {
        this.editMode = editMode;
        notifyDataSetChanged();
    }

    @Nullable
    public CallLogItem getCallItemAt(int adapterPosition) {
        int dataPos = showHeader ? adapterPosition - 1 : adapterPosition;
        if (dataPos < 0 || dataPos >= calls.size()) {
            return null;
        }
        return calls.get(dataPos);
    }

    @Override
    public int getItemViewType(int position) {
        if (showHeader && position == 0) {
            return VIEW_HEADER;
        }
        return VIEW_RECENT;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == VIEW_HEADER) {
            return new HeaderHolder(ItemCallsHeaderBinding.inflate(inflater, parent, false), headerSearchListener);
        }
        return new RecentHolder(ItemCallRecentBinding.inflate(inflater, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        if (holder instanceof HeaderHolder) {
            HeaderHolder hh = (HeaderHolder) holder;
            hh.binding.tvRecentsClassicTitle.setVisibility(showFavoritesGrid ? View.GONE : View.VISIBLE);
            hh.binding.inlineSearchCalls.setVisibility(showFavoritesGrid ? View.GONE : View.VISIBLE);
            if (showFavoritesGrid && !favorites.isEmpty()) {
                hh.binding.rvFavoritesGrid.setVisibility(View.VISIBLE);
                if (hh.favoritesAdapter == null) {
                    hh.favoritesAdapter = new FavoritesGridAdapter(favoriteListener);
                    hh.binding.rvFavoritesGrid.setLayoutManager(
                            new GridLayoutManager(hh.itemView.getContext(), 4));
                    hh.binding.rvFavoritesGrid.setAdapter(hh.favoritesAdapter);
                }
                hh.favoritesAdapter.submitList(favorites);
            } else {
                hh.binding.rvFavoritesGrid.setVisibility(View.GONE);
            }
            hh.binding.tvRecentsHeading.setVisibility(showFavoritesGrid ? View.VISIBLE : View.GONE);
            return;
        }

        RecentHolder rh = (RecentHolder) holder;
        int dataPos = showHeader ? position - 1 : position;
        CallLogItem item = calls.get(dataPos);
        boolean classicMode = !showFavoritesGrid;

        RecentsSwipeController.resetHolderSwipeState(rh);
        bindRecentRowContent(rh.binding, item, editMode, classicMode);

        IosAnimHelper.applySpringTouch(rh.binding.btnRecentCall);
        IosAnimHelper.applySpringTouch(rh.binding.btnSwipeRemind);
        IosAnimHelper.applySpringTouch(rh.binding.btnSwipeDelete);

        rh.binding.getRoot().setOnClickListener(v -> {
            if (!editMode && callRowListener != null) {
                if (classicMode) {
                    callRowListener.onCallButtonClicked(item);
                } else {
                    callRowListener.onRowClicked(item);
                }
            }
        });
        rh.binding.getRoot().setOnLongClickListener(v -> {
            if (!editMode && callRowListener != null) {
                callRowListener.onRowLongClicked(item, v);
                return true;
            }
            return false;
        });
        rh.binding.btnRecentCall.setOnClickListener(v -> {
            if (!editMode && callRowListener != null) {
                if (classicMode) {
                    callRowListener.onRowClicked(item);
                } else {
                    callRowListener.onCallButtonClicked(item);
                }
            }
        });
        rh.binding.btnRecentDelete.setOnClickListener(v -> {
            if (callRowListener != null) {
                callRowListener.onDeleteClicked(item);
            }
        });
        rh.binding.btnSwipeRemind.setOnClickListener(v -> {
            if (!editMode && callRowListener != null) {
                callRowListener.onSwipeRemindClicked(item, v);
            }
        });
        rh.binding.btnSwipeDelete.setOnClickListener(v -> {
            if (!editMode && callRowListener != null) {
                callRowListener.onSwipeDeleteClicked(item);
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

        int titleColor = (item.isMissed() || item.isSpam)
                ? ContextCompat.getColor(rowBinding.getRoot().getContext(), R.color.ios_red)
                : ContextCompat.getColor(rowBinding.getRoot().getContext(), R.color.ios_text_primary);
        rowBinding.tvRecentTitle.setTextColor(titleColor);

        rowBinding.ivCallDirection.setImageResource(
                item.isOutgoing() ? R.drawable.ic_call_outgoing : R.drawable.ic_call_incoming);
        rowBinding.ivSpamStop.setVisibility(item.isSpam ? View.VISIBLE : View.GONE);
        rowBinding.tvRecentSubtitle.setText(item.label);
        rowBinding.tvRecentTime.setText(PhoneFormatUtils.formatRecentsTime(item.dateMillis));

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
        rowBinding.btnRecentCall.setVisibility(editMode ? View.GONE : View.VISIBLE);
        rowBinding.btnRecentDelete.setVisibility(editMode ? View.VISIBLE : View.GONE);
    }

    @Override
    public int getItemCount() {
        return calls.size() + (showHeader ? 1 : 0);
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

    static class RecentHolder extends RecyclerView.ViewHolder {
        final ItemCallRecentBinding binding;

        RecentHolder(ItemCallRecentBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
