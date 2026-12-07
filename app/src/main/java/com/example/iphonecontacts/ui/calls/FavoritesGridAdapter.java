package com.example.iphonecontacts.ui.calls;

import android.net.Uri;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.iphonecontacts.R;
import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.data.model.FavoriteContact;
import com.example.iphonecontacts.databinding.ItemFavoriteTileBinding;
import com.example.iphonecontacts.util.IosAnimHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * Adapter for the 2x4 Unified Calls Favorites grid + 8th Show All collage card.
 */
public class FavoritesGridAdapter extends RecyclerView.Adapter<FavoritesGridAdapter.ViewHolder> {

    public interface OnFavoriteClickListener {
        void onFavoriteCall(Contact contact);
        void onFavoriteOpenDetail(Contact contact);
        void onShowAllClicked(View anchorView);
    }

    private final List<FavoriteContact> items = new ArrayList<>();
    private final OnFavoriteClickListener listener;

    public FavoritesGridAdapter(OnFavoriteClickListener listener) {
        this.listener = listener;
    }

    public void submitList(List<FavoriteContact> list) {
        items.clear();
        if (list != null) {
            items.addAll(list);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemFavoriteTileBinding binding = ItemFavoriteTileBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new ViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        FavoriteContact fav = items.get(position);
        IosAnimHelper.applySpringTouch(holder.binding.getRoot());

        if (fav.isShowAllTile) {
            holder.binding.containerSingleFav.setVisibility(View.GONE);
            holder.binding.containerShowAllCollage.setVisibility(View.VISIBLE);
            holder.binding.ivFavCallIcon.setVisibility(View.GONE);
            holder.binding.tvFavName.setText(R.string.show_all);

            ImageView[] miniImgs = {
                    holder.binding.ivMini1, holder.binding.ivMini2,
                    holder.binding.ivMini3, holder.binding.ivMini4
            };
            TextView[] miniTvs = {
                    holder.binding.tvMini1, holder.binding.tvMini2,
                    holder.binding.tvMini3, holder.binding.tvMini4
            };

            for (int i = 0; i < 4; i++) {
                if (i < fav.collageContacts.size()) {
                    Contact c = fav.collageContacts.get(i);
                    miniTvs[i].setText(c.getInitials());
                    if (!TextUtils.isEmpty(c.photoUri)) {
                        miniImgs[i].setVisibility(View.VISIBLE);
                        Glide.with(miniImgs[i]).load(Uri.parse(c.photoUri)).centerCrop().into(miniImgs[i]);
                    } else {
                        Glide.with(miniImgs[i]).clear(miniImgs[i]);
                        miniImgs[i].setVisibility(View.GONE);
                    }
                } else {
                    miniTvs[i].setText("");
                    miniImgs[i].setVisibility(View.GONE);
                }
            }

            holder.binding.getRoot().setOnClickListener(v -> {
                if (listener != null) {
                    listener.onShowAllClicked(holder.binding.cardFavorite);
                }
            });
            holder.binding.getRoot().setOnLongClickListener(null);
        } else {
            Contact c = fav.contact;
            holder.binding.containerSingleFav.setVisibility(View.VISIBLE);
            holder.binding.containerShowAllCollage.setVisibility(View.GONE);
            holder.binding.ivFavCallIcon.setVisibility(View.VISIBLE);
            holder.binding.tvFavName.setText(c.displayName);
            holder.binding.tvFavInitials.setText(c.getInitials());

            if (!TextUtils.isEmpty(c.photoUri)) {
                holder.binding.ivFavPhoto.setVisibility(View.VISIBLE);
                holder.binding.tvFavInitials.setVisibility(View.GONE);
                Glide.with(holder.binding.ivFavPhoto)
                        .load(Uri.parse(c.photoUri))
                        .centerCrop()
                        .into(holder.binding.ivFavPhoto);
            } else {
                Glide.with(holder.binding.ivFavPhoto).clear(holder.binding.ivFavPhoto);
                holder.binding.ivFavPhoto.setVisibility(View.GONE);
                holder.binding.tvFavInitials.setVisibility(View.VISIBLE);
            }

            holder.binding.getRoot().setOnClickListener(v -> {
                if (listener != null) {
                    listener.onFavoriteCall(c);
                }
            });
            holder.binding.getRoot().setOnLongClickListener(v -> {
                if (listener != null) {
                    listener.onFavoriteOpenDetail(c);
                }
                return true;
            });
        }
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final ItemFavoriteTileBinding binding;

        ViewHolder(ItemFavoriteTileBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
