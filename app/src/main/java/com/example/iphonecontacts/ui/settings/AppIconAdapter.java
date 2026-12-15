package com.example.iphonecontacts.ui.settings;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.databinding.ItemAppIconCardBinding;
import com.example.iphonecontacts.util.AppIconHelper.AppIcon;
import com.example.iphonecontacts.util.IosAnimHelper;

/** Liquid Glass grid cards, one per selectable launcher icon. */
public class AppIconAdapter extends RecyclerView.Adapter<AppIconAdapter.ViewHolder> {

    public interface OnIconClickListener {
        void onIconClicked(@NonNull AppIcon icon);
    }

    private final AppIcon[] icons = AppIcon.values();
    private final OnIconClickListener listener;
    private AppIcon activeIcon;

    public AppIconAdapter(@NonNull AppIcon activeIcon, @NonNull OnIconClickListener listener) {
        this.activeIcon = activeIcon;
        this.listener = listener;
    }

    public void setActiveIcon(@NonNull AppIcon activeIcon) {
        if (this.activeIcon != activeIcon) {
            this.activeIcon = activeIcon;
            notifyDataSetChanged();
        }
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new ViewHolder(ItemAppIconCardBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        AppIcon icon = icons[position];
        boolean selected = icon == activeIcon;
        holder.binding.cardAppIcon.setBackgroundResource(
                selected ? R.drawable.bg_glass_style_card_selected : R.drawable.bg_glass_list_row);
        holder.binding.badgeIconApplied.setVisibility(selected ? View.VISIBLE : View.INVISIBLE);
        holder.binding.ivAppIconCard.setImageResource(icon.drawableRes);
        holder.binding.tvAppIconCardName.setText(icon.titleRes);
        IosAnimHelper.applySpringTouch(holder.binding.cardAppIcon);
        holder.binding.cardAppIcon.setOnClickListener(v -> listener.onIconClicked(icon));
    }

    @Override
    public int getItemCount() {
        return icons.length;
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final ItemAppIconCardBinding binding;

        ViewHolder(@NonNull ItemAppIconCardBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
