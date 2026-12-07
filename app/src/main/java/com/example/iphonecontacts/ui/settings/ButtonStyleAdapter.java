package com.example.iphonecontacts.ui.settings;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.databinding.ItemButtonStyleCardBinding;
import com.example.iphonecontacts.util.ButtonStyleHelper;
import com.example.iphonecontacts.util.IosAnimHelper;

import java.util.Arrays;
import java.util.List;

/**
 * Adapter rendering a selectable Liquid Glass preview card for every available ButtonStyle
 * (the existing Default style plus all 7 reference button style pairs).
 */
public class ButtonStyleAdapter extends RecyclerView.Adapter<ButtonStyleAdapter.ViewHolder> {

    public interface OnStyleSelectedListener {
        void onStyleCardClicked(@NonNull ButtonStyleHelper.ButtonStyle style);
    }

    private final List<ButtonStyleHelper.ButtonStyle> styles =
            Arrays.asList(ButtonStyleHelper.ButtonStyle.values());
    private final OnStyleSelectedListener listener;
    private ButtonStyleHelper.ButtonStyle activeStyle;

    public ButtonStyleAdapter(
            @NonNull ButtonStyleHelper.ButtonStyle activeStyle,
            @NonNull OnStyleSelectedListener listener) {
        this.activeStyle = activeStyle;
        this.listener = listener;
    }

    public void setActiveStyle(@NonNull ButtonStyleHelper.ButtonStyle activeStyle) {
        if (this.activeStyle != activeStyle) {
            this.activeStyle = activeStyle;
            notifyDataSetChanged();
        }
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemButtonStyleCardBinding binding = ItemButtonStyleCardBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new ViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        ButtonStyleHelper.ButtonStyle style = styles.get(position);
        boolean isSelected = style == activeStyle;

        holder.binding.cardButtonStyle.setBackgroundResource(
                isSelected ? R.drawable.bg_glass_style_card_selected : R.drawable.bg_glass_list_row);
        holder.binding.badgeStyleApplied.setVisibility(isSelected ? View.VISIBLE : View.INVISIBLE);
        holder.binding.tvStyleCardName.setText(style.titleRes);

        if (style == ButtonStyleHelper.ButtonStyle.SLIDE_TO_ANSWER) {
            holder.binding.previewCardPairContainer.setVisibility(View.GONE);
            holder.binding.previewCardSlideContainer.setVisibility(View.VISIBLE);
        } else {
            holder.binding.previewCardPairContainer.setVisibility(View.VISIBLE);
            holder.binding.previewCardSlideContainer.setVisibility(View.GONE);
            ButtonStyleHelper.applyPreviewButtonPair(
                    holder.binding.previewCardAcceptContainer,
                    holder.binding.ivPreviewCardAccept,
                    holder.binding.previewCardDeclineContainer,
                    holder.binding.ivPreviewCardDecline,
                    style,
                    22,
                    4f);
        }

        IosAnimHelper.applySpringTouch(holder.binding.cardButtonStyle);
        holder.binding.cardButtonStyle.setOnClickListener(v -> {
            if (listener != null) {
                listener.onStyleCardClicked(style);
            }
        });
    }

    @Override
    public int getItemCount() {
        return styles.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final ItemButtonStyleCardBinding binding;

        ViewHolder(@NonNull ItemButtonStyleCardBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
