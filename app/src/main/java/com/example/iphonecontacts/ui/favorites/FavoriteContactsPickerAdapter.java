package com.example.iphonecontacts.ui.favorites;

import android.net.Uri;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.iphonecontacts.R;
import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.databinding.ItemContactSectionBinding;
import com.example.iphonecontacts.databinding.ItemFavoritePickerRowBinding;
import com.example.iphonecontacts.util.PhoneFormatUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Multi-select alphabetical Contacts picker adapter for adding contacts to Favourites.
 */
public class FavoriteContactsPickerAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public interface OnSelectionChangedListener {
        void onSelectionChanged(int selectedCount);
    }

    private static final int VIEW_SECTION = 0;
    private static final int VIEW_CONTACT = 1;

    private static class RowItem {
        final int type;
        final String sectionLetter;
        final Contact contact;
        final boolean isLastInSection;

        RowItem(int type, String sectionLetter, Contact contact, boolean isLastInSection) {
            this.type = type;
            this.sectionLetter = sectionLetter;
            this.contact = contact;
            this.isLastInSection = isLastInSection;
        }
    }

    private final List<RowItem> rows = new ArrayList<>();
    private final Map<String, Integer> sectionPositions = new HashMap<>();
    private final Set<Long> disabledContactIds = new HashSet<>();
    private final Set<Long> selectedIds = new HashSet<>();
    private final OnSelectionChangedListener listener;
    private int disabledSubtitleResId = R.string.already_in_favourites;

    public FavoriteContactsPickerAdapter(OnSelectionChangedListener listener) {
        this.listener = listener;
    }

    public void submitData(List<Contact> contacts, Set<Long> existingFavIds) {
        submitData(contacts, existingFavIds, R.string.already_in_favourites);
    }

    public void submitData(List<Contact> contacts, Set<Long> disabledIds, int disabledSubtitleResId) {
        disabledContactIds.clear();
        if (disabledIds != null) {
            disabledContactIds.addAll(disabledIds);
        }
        this.disabledSubtitleResId = disabledSubtitleResId != 0
                ? disabledSubtitleResId
                : R.string.already_in_favourites;
        rows.clear();
        sectionPositions.clear();

        if (contacts != null && !contacts.isEmpty()) {
            String currentLetter = null;
            for (int i = 0; i < contacts.size(); i++) {
                Contact c = contacts.get(i);
                String letter = c.getSectionLetter();
                if (!letter.equals(currentLetter)) {
                    currentLetter = letter;
                    sectionPositions.put(letter, rows.size());
                    rows.add(new RowItem(VIEW_SECTION, letter, null, false));
                }
                boolean isLastInSection = (i == contacts.size() - 1)
                        || !contacts.get(i + 1).getSectionLetter().equals(currentLetter);
                rows.add(new RowItem(VIEW_CONTACT, null, c, isLastInSection));
            }
        }
        notifyDataSetChanged();
    }

    public void clearSelection() {
        selectedIds.clear();
        notifyDataSetChanged();
        if (listener != null) {
            listener.onSelectionChanged(0);
        }
    }

    public List<Long> getSelectedIds() {
        return new ArrayList<>(selectedIds);
    }

    public int getPositionForSection(String letter) {
        Integer pos = sectionPositions.get(letter);
        return pos != null ? pos : -1;
    }

    @Override
    public int getItemViewType(int position) {
        return rows.get(position).type;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == VIEW_SECTION) {
            return new SectionHolder(ItemContactSectionBinding.inflate(inflater, parent, false));
        }
        return new ContactHolder(ItemFavoritePickerRowBinding.inflate(inflater, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        RowItem item = rows.get(position);
        if (holder instanceof SectionHolder) {
            ((SectionHolder) holder).binding.tvSectionLetter.setText(item.sectionLetter);
            return;
        }

        ContactHolder ch = (ContactHolder) holder;
        Contact c = item.contact;
        String phone = PhoneFormatUtils.formatPhoneDisplay(c.getPrimaryPhone());
        ch.binding.tvPickerName.setText(TextUtils.isEmpty(c.displayName) ? phone : c.displayName);

        boolean alreadyAdded = disabledContactIds.contains(c.id);
        boolean isSelected = selectedIds.contains(c.id);

        if (alreadyAdded) {
            ch.binding.tvPickerSubtitle.setText(disabledSubtitleResId);
        } else {
            ch.binding.tvPickerSubtitle.setText(phone);
        }

        ch.binding.tvPickerInitials.setText(c.getInitials());
        if (!TextUtils.isEmpty(c.photoUri)) {
            ch.binding.ivPickerPhoto.setVisibility(View.VISIBLE);
            Glide.with(ch.binding.ivPickerPhoto)
                    .load(Uri.parse(c.photoUri))
                    .circleCrop()
                    .into(ch.binding.ivPickerPhoto);
        } else {
            Glide.with(ch.binding.ivPickerPhoto).clear(ch.binding.ivPickerPhoto);
            ch.binding.ivPickerPhoto.setVisibility(View.GONE);
        }

        if (alreadyAdded) {
            ch.binding.pickerRowContent.setAlpha(0.5f);
            ch.binding.pickerRadio.setBackgroundResource(R.drawable.bg_radio_selected);
            ch.binding.ivPickerCheck.setVisibility(View.VISIBLE);
        } else {
            ch.binding.pickerRowContent.setAlpha(1f);
            ch.binding.pickerRadio.setBackgroundResource(
                    isSelected ? R.drawable.bg_radio_selected : R.drawable.bg_radio_unselected);
            ch.binding.ivPickerCheck.setVisibility(isSelected ? View.VISIBLE : View.GONE);
        }

        ch.binding.pickerDividerInset.setVisibility(item.isLastInSection ? View.INVISIBLE : View.VISIBLE);

        ch.binding.getRoot().setOnClickListener(v -> {
            if (alreadyAdded) {
                return;
            }
            if (selectedIds.contains(c.id)) {
                selectedIds.remove(c.id);
            } else {
                selectedIds.add(c.id);
            }
            notifyItemChanged(holder.getBindingAdapterPosition());
            if (listener != null) {
                listener.onSelectionChanged(selectedIds.size());
            }
        });
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    static class SectionHolder extends RecyclerView.ViewHolder {
        final ItemContactSectionBinding binding;

        SectionHolder(ItemContactSectionBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }

    static class ContactHolder extends RecyclerView.ViewHolder {
        final ItemFavoritePickerRowBinding binding;

        ContactHolder(ItemFavoritePickerRowBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
