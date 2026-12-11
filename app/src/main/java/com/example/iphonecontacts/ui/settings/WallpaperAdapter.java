package com.example.iphonecontacts.ui.settings;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.databinding.ItemWallpaperCardBinding;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.WallpaperCatalog;

import java.util.ArrayList;
import java.util.List;

/**
 * Grid adapter rendering portrait wallpaper thumbnails in consistent 9:15 cards
 * with an applied checkmark badge on the currently active wallpaper for the chosen call section.
 */
public class WallpaperAdapter extends RecyclerView.Adapter<WallpaperAdapter.ViewHolder> {

    public interface OnWallpaperClickListener {
        void onWallpaperClicked(@NonNull WallpaperCatalog.WallpaperOption option);
    }

    private final List<WallpaperCatalog.WallpaperOption> wallpapers = new ArrayList<>();
    private final OnWallpaperClickListener listener;
    private WallpaperCatalog.WallpaperOption activeWallpaper;
    private final int thumbWidthPx;
    private final int thumbHeightPx;

    public WallpaperAdapter(
            @NonNull WallpaperCatalog.WallpaperOption activeWallpaper,
            int thumbWidthPx,
            int thumbHeightPx,
            @NonNull OnWallpaperClickListener listener) {
        this.activeWallpaper = activeWallpaper;
        this.thumbWidthPx = thumbWidthPx;
        this.thumbHeightPx = thumbHeightPx;
        this.listener = listener;
        this.wallpapers.add(WallpaperCatalog.WallpaperOption.DEFAULT);
    }

    public void setWallpapers(@NonNull List<WallpaperCatalog.WallpaperOption> items) {
        wallpapers.clear();
        wallpapers.addAll(items);
        notifyDataSetChanged();
    }

    public void setActiveWallpaper(@NonNull WallpaperCatalog.WallpaperOption activeWallpaper) {
        if (!this.activeWallpaper.id.equals(activeWallpaper.id)) {
            this.activeWallpaper = activeWallpaper;
            notifyDataSetChanged();
        }
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemWallpaperCardBinding binding = ItemWallpaperCardBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new ViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        WallpaperCatalog.WallpaperOption option = wallpapers.get(position);
        boolean isSelected = option.id.equals(activeWallpaper.id);

        holder.binding.cardWallpaper.setBackgroundResource(
                isSelected ? R.drawable.bg_glass_style_card_selected : R.drawable.bg_glass_list_row);
        holder.binding.badgeWallpaperApplied.setVisibility(isSelected ? View.VISIBLE : View.INVISIBLE);

        WallpaperCatalog.loadThumbnail(
                holder.binding.ivWallpaperThumb,
                option,
                thumbWidthPx,
                thumbHeightPx);

        IosAnimHelper.applySpringTouch(holder.binding.cardWallpaper);
        holder.binding.cardWallpaper.setOnClickListener(v -> {
            if (listener != null) {
                listener.onWallpaperClicked(option);
            }
        });
    }

    @Override
    public int getItemCount() {
        return wallpapers.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final ItemWallpaperCardBinding binding;

        ViewHolder(@NonNull ItemWallpaperCardBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
