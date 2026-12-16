package com.example.iphonecontacts.ui.favorites;

import android.annotation.SuppressLint;
import android.net.Uri;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.data.model.FavoriteContact;
import com.example.iphonecontacts.databinding.ItemFavoriteRowBinding;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.PhoneFormatUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Classic iOS Favourites list adapter showing avatar, name, specific favourite phone label,
 * info button (normal mode), or red minus remove badge + reorder handle (edit mode).
 */
public class FavoritesListAdapter extends RecyclerView.Adapter<FavoritesListAdapter.ViewHolder> {

    public interface OnFavoriteRowListener {
        void onFavoriteCall(@NonNull FavoriteContact favorite);
        void onFavoriteInfo(@NonNull FavoriteContact favorite);
        void onFavoriteRemove(@NonNull FavoriteContact favorite);
        void onStartDrag(@NonNull RecyclerView.ViewHolder viewHolder);
    }

    private final List<FavoriteContact> favorites = new ArrayList<>();
    private final OnFavoriteRowListener listener;
    private boolean editMode = false;

    public FavoritesListAdapter(OnFavoriteRowListener listener) {
        this.listener = listener;
    }

    public void submitList(List<FavoriteContact> list) {
        favorites.clear();
        if (list != null) {
            favorites.addAll(list);
        }
        notifyDataSetChanged();
    }

    public void setEditMode(boolean editMode) {
        this.editMode = editMode;
        notifyDataSetChanged();
    }

    public void moveItem(int fromPosition, int toPosition) {
        if (fromPosition < 0 || toPosition < 0
                || fromPosition >= favorites.size() || toPosition >= favorites.size()) {
            return;
        }
        Collections.swap(favorites, fromPosition, toPosition);
        notifyItemMoved(fromPosition, toPosition);
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemFavoriteRowBinding binding = ItemFavoriteRowBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new ViewHolder(binding);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        FavoriteContact fav = favorites.get(position);
        Contact contact = fav.contact;
        if (contact == null) {
            return;
        }

        String name = !TextUtils.isEmpty(contact.displayName)
                ? contact.displayName
                : PhoneFormatUtils.formatPhoneDisplay(fav.phoneNumber);
        holder.binding.tvFavRowName.setText(name);
        holder.binding.tvFavRowLabel.setText(fav.phoneLabel);

        holder.binding.tvFavRowInitials.setText(contact.getInitials());
        if (!TextUtils.isEmpty(contact.photoUri)) {
            holder.binding.ivFavRowPhoto.setVisibility(View.VISIBLE);
            holder.binding.tvFavRowInitials.setVisibility(View.GONE);
            Glide.with(holder.binding.ivFavRowPhoto)
                    .load(Uri.parse(contact.photoUri))
                    .circleCrop()
                    .into(holder.binding.ivFavRowPhoto);
        } else {
            Glide.with(holder.binding.ivFavRowPhoto).clear(holder.binding.ivFavRowPhoto);
            holder.binding.ivFavRowPhoto.setVisibility(View.GONE);
            holder.binding.tvFavRowInitials.setVisibility(View.VISIBLE);
        }

        holder.binding.btnFavRemoveBadge.setVisibility(editMode ? View.VISIBLE : View.GONE);
        holder.binding.btnFavInfo.setVisibility(editMode ? View.GONE : View.VISIBLE);
        holder.binding.ivFavDragHandle.setVisibility(editMode ? View.VISIBLE : View.GONE);

        float density = holder.itemView.getResources().getDisplayMetrics().density;
        ViewGroup.MarginLayoutParams divLp =
                (ViewGroup.MarginLayoutParams) holder.binding.favDivider.getLayoutParams();
        int dividerStart = (int) ((editMode ? 106 : 70) * density);
        if (divLp.getMarginStart() != dividerStart) {
            divLp.setMarginStart(dividerStart);
            holder.binding.favDivider.setLayoutParams(divLp);
        }

        IosAnimHelper.applySpringTouch(holder.binding.btnFavInfo);

        holder.binding.getRoot().setOnClickListener(v -> {
            if (!editMode && listener != null) {
                listener.onFavoriteCall(fav);
            }
        });
        holder.binding.btnFavInfo.setOnClickListener(v -> {
            if (listener != null) {
                listener.onFavoriteInfo(fav);
            }
        });
        holder.binding.btnFavRemoveBadge.setOnClickListener(v -> {
            if (listener != null) {
                listener.onFavoriteRemove(fav);
            }
        });
        holder.binding.ivFavDragHandle.setOnTouchListener((v, event) -> {
            if (editMode && event.getActionMasked() == MotionEvent.ACTION_DOWN && listener != null) {
                listener.onStartDrag(holder);
            }
            return false;
        });
    }

    @Override
    public int getItemCount() {
        return favorites.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final ItemFavoriteRowBinding binding;

        ViewHolder(ItemFavoriteRowBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
