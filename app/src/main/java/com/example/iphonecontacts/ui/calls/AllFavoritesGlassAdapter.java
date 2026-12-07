package com.example.iphonecontacts.ui.calls;

import android.net.Uri;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.databinding.ItemAllFavoriteGlassRowBinding;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.LiquidGlassHelper;
import com.example.iphonecontacts.util.PhoneFormatUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Adapter rendering the "Show All" Unified Favorites list as iOS 26 Liquid Glass capsule rows.
 */
public class AllFavoritesGlassAdapter extends RecyclerView.Adapter<AllFavoritesGlassAdapter.ViewHolder> {

    public interface OnGlassFavoriteActionListener {
        void onFavoriteCall(@NonNull Contact contact);
        void onFavoriteInfo(@NonNull Contact contact);
    }

    private final List<Contact> contacts = new ArrayList<>();
    private final OnGlassFavoriteActionListener listener;

    public AllFavoritesGlassAdapter(@NonNull OnGlassFavoriteActionListener listener) {
        this.listener = listener;
    }

    public void submitList(List<Contact> list) {
        contacts.clear();
        if (list != null) {
            contacts.addAll(list);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemAllFavoriteGlassRowBinding binding = ItemAllFavoriteGlassRowBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new ViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Contact c = contacts.get(position);
        String phone = c.getPrimaryPhone();
        String formattedPhone = PhoneFormatUtils.formatPhoneDisplay(phone);
        String name = !TextUtils.isEmpty(c.displayName) ? c.displayName : formattedPhone;
        holder.binding.tvGlassFavName.setText(name);

        String label = "mobile";
        if (!c.phones.isEmpty() && !TextUtils.isEmpty(c.phones.get(0).label)) {
            label = c.phones.get(0).label;
        }
        String subtitle = TextUtils.isEmpty(formattedPhone) ? label : (label + " • " + formattedPhone);
        holder.binding.tvGlassFavSubtitle.setText(subtitle);

        holder.binding.tvGlassFavInitials.setText(c.getInitials());
        if (!TextUtils.isEmpty(c.photoUri)) {
            holder.binding.ivGlassFavPhoto.setVisibility(View.VISIBLE);
            holder.binding.tvGlassFavInitials.setVisibility(View.GONE);
            Glide.with(holder.binding.ivGlassFavPhoto)
                    .load(Uri.parse(c.photoUri))
                    .circleCrop()
                    .into(holder.binding.ivGlassFavPhoto);
        } else {
            Glide.with(holder.binding.ivGlassFavPhoto).clear(holder.binding.ivGlassFavPhoto);
            holder.binding.ivGlassFavPhoto.setVisibility(View.GONE);
            holder.binding.tvGlassFavInitials.setVisibility(View.VISIBLE);
        }

        holder.binding.getRoot().setOnClickListener(v -> listener.onFavoriteCall(c));
        holder.binding.btnGlassFavCall.setOnClickListener(v -> listener.onFavoriteCall(c));
        holder.binding.btnGlassFavInfo.setOnClickListener(v -> listener.onFavoriteInfo(c));
    }

    @Override
    public int getItemCount() {
        return contacts.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final ItemAllFavoriteGlassRowBinding binding;

        ViewHolder(@NonNull ItemAllFavoriteGlassRowBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
            LiquidGlassHelper.applySpecularAvatarRing(binding.vGlassFavAvatarRing);
            IosAnimHelper.applySpringTouch(binding.getRoot());
            IosAnimHelper.applySpringTouch(binding.btnGlassFavInfo);
            IosAnimHelper.applySpringTouch(binding.btnGlassFavCall);
        }
    }
}
