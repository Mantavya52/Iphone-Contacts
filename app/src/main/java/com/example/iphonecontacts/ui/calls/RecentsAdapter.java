package com.example.iphonecontacts.ui.calls;

import android.net.Uri;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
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
        calls.clear();
        if (list != null) {
            calls.addAll(list);
        }
        notifyDataSetChanged();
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
        this.showFavoritesGrid = showFavoritesGrid;
        if (showHeader) {
            notifyItemChanged(0);
        }
    }

    public void setEditMode(boolean editMode) {
        this.editMode = editMode;
        notifyDataSetChanged();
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

        bindRecentRowContent(rh.binding, item, editMode);

        IosAnimHelper.applySpringTouch(rh.binding.btnRecentCall);

        rh.binding.getRoot().setOnClickListener(v -> {
            if (!editMode && callRowListener != null) {
                callRowListener.onRowClicked(item);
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
            if (callRowListener != null) {
                callRowListener.onCallButtonClicked(item);
            }
        });
        rh.binding.btnRecentDelete.setOnClickListener(v -> {
            if (callRowListener != null) {
                callRowListener.onDeleteClicked(item);
            }
        });
    }

    /**
     * Populates a recent call row binding with caller info, avatar, timestamp, and action state.
     */
    public static void bindRecentRowContent(
            @NonNull ItemCallRecentBinding rowBinding,
            @NonNull CallLogItem item,
            boolean editMode) {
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
