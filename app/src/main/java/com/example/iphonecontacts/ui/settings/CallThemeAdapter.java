package com.example.iphonecontacts.ui.settings;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.databinding.ItemCallThemeCardBinding;
import com.example.iphonecontacts.util.CallThemeCatalog.CallThemeOption;
import com.example.iphonecontacts.util.IosAnimHelper;

import java.util.Arrays;
import java.util.List;

/**
 * 2-column RecyclerView adapter rendering live miniature previews of every {@link CallThemeOption}
 * using {@link com.example.iphonecontacts.ui.call.CallThemeStageView} in thumbnail mode.
 */
public class CallThemeAdapter extends RecyclerView.Adapter<CallThemeAdapter.ViewHolder> {

    public interface OnCallThemeSelectedListener {
        void onCallThemeClicked(@NonNull CallThemeOption theme);
    }

    private final List<CallThemeOption> themes = Arrays.asList(CallThemeOption.values());
    private final OnCallThemeSelectedListener listener;
    private CallThemeOption activeTheme;

    public CallThemeAdapter(
            @NonNull CallThemeOption activeTheme,
            @NonNull OnCallThemeSelectedListener listener) {
        this.activeTheme = activeTheme;
        this.listener = listener;
    }

    public void setActiveTheme(@NonNull CallThemeOption activeTheme) {
        if (this.activeTheme != activeTheme) {
            this.activeTheme = activeTheme;
            notifyDataSetChanged();
        }
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemCallThemeCardBinding binding = ItemCallThemeCardBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        binding.themeCardStage.setThumbnailMode(true);
        IosAnimHelper.applySpringTouch(binding.cardCallTheme);
        return new ViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        CallThemeOption theme = themes.get(position);
        boolean isSelected = theme == activeTheme;
        Context ctx = holder.itemView.getContext();

        holder.binding.cardCallTheme.setBackgroundResource(
                isSelected ? R.drawable.bg_glass_style_card_selected : R.drawable.bg_glass_list_row);
        holder.binding.badgeCallThemeApplied.setVisibility(isSelected ? View.VISIBLE : View.INVISIBLE);
        holder.binding.tvCallThemeName.setText(theme.titleRes);

        holder.binding.themeCardStage.bind(
                theme,
                true,
                ctx.getString(R.string.call_theme_sample_name),
                ctx.getString(R.string.button_style_incoming_call),
                null,
                ctx.getString(R.string.call_theme_sample_number),
                false,
                false,
                false);

        holder.binding.cardCallTheme.setOnClickListener(v -> {
            if (listener != null) {
                listener.onCallThemeClicked(theme);
            }
        });
    }

    @Override
    public int getItemCount() {
        return themes.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final ItemCallThemeCardBinding binding;

        ViewHolder(@NonNull ItemCallThemeCardBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
