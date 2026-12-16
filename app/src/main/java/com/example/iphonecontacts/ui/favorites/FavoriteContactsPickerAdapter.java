package com.example.iphonecontacts.ui.favorites;

import android.net.Uri;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.iphonecontacts.R;
import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.data.repository.FavoritesRepository;
import com.example.iphonecontacts.databinding.ItemContactSectionBinding;
import com.example.iphonecontacts.databinding.ItemFavoritePickerRowBinding;
import com.example.iphonecontacts.util.PhoneFormatUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Multi-select alphabetical Contacts picker adapter supporting both contact-level selection
 * (Block mode) and per-phone-number selection (Favourites mode).
 */
public class FavoriteContactsPickerAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public interface OnSelectionChangedListener {
        void onSelectionChanged(int selectedCount);
    }

    public interface OnMultiPhonePickListener {
        void onPickPhonesForContact(@NonNull Contact contact, int adapterPosition);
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
    private final Map<Long, List<Contact.PhoneEntry>> selectedPhonesByContact = new LinkedHashMap<>();
    private final Map<Long, Set<String>> existingFavKeysByContact = new HashMap<>();
    private final OnSelectionChangedListener listener;
    @Nullable
    private OnMultiPhonePickListener multiPhonePickListener;
    private int disabledSubtitleResId = R.string.already_in_favourites;
    private boolean perNumberFavoritesMode = false;

    public FavoriteContactsPickerAdapter(OnSelectionChangedListener listener) {
        this.listener = listener;
    }

    public void setMultiPhonePickListener(@Nullable OnMultiPhonePickListener multiPhonePickListener) {
        this.multiPhonePickListener = multiPhonePickListener;
    }

    public void submitData(List<Contact> contacts, Set<Long> disabledIds, int disabledSubtitleResId) {
        this.perNumberFavoritesMode = false;
        this.existingFavKeysByContact.clear();
        disabledContactIds.clear();
        if (disabledIds != null) {
            disabledContactIds.addAll(disabledIds);
        }
        this.disabledSubtitleResId = disabledSubtitleResId != 0
                ? disabledSubtitleResId
                : R.string.already_in_favourites;
        buildRows(contacts);
    }

    public void submitFavoritesData(
            List<Contact> contacts,
            @NonNull Map<Long, Set<String>> existingFavKeys) {
        this.perNumberFavoritesMode = true;
        this.disabledContactIds.clear();
        this.existingFavKeysByContact.clear();
        for (Map.Entry<Long, Set<String>> entry : existingFavKeys.entrySet()) {
            this.existingFavKeysByContact.put(entry.getKey(), new HashSet<>(entry.getValue()));
        }
        this.disabledSubtitleResId = R.string.already_in_favourites;
        buildRows(contacts);
    }

    private void buildRows(List<Contact> contacts) {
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
        selectedPhonesByContact.clear();
        notifyDataSetChanged();
        if (listener != null) {
            listener.onSelectionChanged(0);
        }
    }

    public List<Long> getSelectedIds() {
        return new ArrayList<>(selectedIds);
    }

    public Map<Long, List<Contact.PhoneEntry>> getSelectedPhonesByContact() {
        Map<Long, List<Contact.PhoneEntry>> copy = new LinkedHashMap<>();
        for (Map.Entry<Long, List<Contact.PhoneEntry>> entry : selectedPhonesByContact.entrySet()) {
            if (entry.getValue() != null && !entry.getValue().isEmpty()) {
                copy.put(entry.getKey(), new ArrayList<>(entry.getValue()));
            }
        }
        return copy;
    }

    public List<Contact.PhoneEntry> getSelectedPhonesForContact(long contactId) {
        List<Contact.PhoneEntry> list = selectedPhonesByContact.get(contactId);
        return list == null ? new ArrayList<>() : new ArrayList<>(list);
    }

    public void setSelectedPhonesForContact(
            long contactId,
            @Nullable List<Contact.PhoneEntry> phones,
            int adapterPosition) {
        if (phones == null || phones.isEmpty()) {
            selectedPhonesByContact.remove(contactId);
        } else {
            selectedPhonesByContact.put(contactId, new ArrayList<>(phones));
        }
        if (adapterPosition >= 0 && adapterPosition < rows.size()) {
            notifyItemChanged(adapterPosition);
        } else {
            notifyDataSetChanged();
        }
        if (listener != null) {
            listener.onSelectionChanged(getTotalSelectedCount());
        }
    }

    public int getTotalSelectedCount() {
        if (!perNumberFavoritesMode) {
            return selectedIds.size();
        }
        int total = 0;
        for (List<Contact.PhoneEntry> list : selectedPhonesByContact.values()) {
            if (list != null) {
                total += list.size();
            }
        }
        return total;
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
        String primaryPhone = PhoneFormatUtils.formatPhoneDisplay(c.getPrimaryPhone());
        ch.binding.tvPickerName.setText(TextUtils.isEmpty(c.displayName) ? primaryPhone : c.displayName);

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

        if (!perNumberFavoritesMode) {
            boolean alreadyAdded = disabledContactIds.contains(c.id);
            boolean isSelected = selectedIds.contains(c.id);
            ch.binding.tvPickerSubtitle.setText(alreadyAdded ? ch.itemView.getContext().getString(disabledSubtitleResId) : primaryPhone);
            bindSelectionVisuals(ch, alreadyAdded, isSelected);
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
            return;
        }

        // Per-number Favourites selection mode
        List<Contact.PhoneEntry> validPhones = c.getValidPhones();
        Set<String> favKeys = existingFavKeysByContact.get(c.id);
        int favCount = 0;
        for (Contact.PhoneEntry p : validPhones) {
            String k = FavoritesRepository.normalizeKey(p.number);
            if (favKeys != null && !TextUtils.isEmpty(k) && favKeys.contains(k)) {
                favCount++;
            }
        }
        boolean allAlreadyFav = !validPhones.isEmpty() && favCount >= validPhones.size();
        List<Contact.PhoneEntry> chosenPhones = selectedPhonesByContact.get(c.id);
        int chosenCount = chosenPhones == null ? 0 : chosenPhones.size();
        boolean isSelected = chosenCount > 0;

        if (allAlreadyFav) {
            ch.binding.tvPickerSubtitle.setText(R.string.already_in_favourites);
        } else if (validPhones.size() == 1) {
            ch.binding.tvPickerSubtitle.setText(PhoneFormatUtils.formatPhoneDisplay(validPhones.get(0).number));
        } else if (chosenCount > 0) {
            ch.binding.tvPickerSubtitle.setText(ch.itemView.getContext().getString(
                    R.string.n_numbers_selected, chosenCount));
        } else if (favCount > 0) {
            ch.binding.tvPickerSubtitle.setText(ch.itemView.getContext().getString(
                    R.string.n_of_m_in_favourites, favCount, validPhones.size()));
        } else {
            ch.binding.tvPickerSubtitle.setText(ch.itemView.getContext().getString(
                    R.string.n_numbers_available, validPhones.size()));
        }

        bindSelectionVisuals(ch, allAlreadyFav, isSelected);
        ch.binding.pickerDividerInset.setVisibility(item.isLastInSection ? View.INVISIBLE : View.VISIBLE);

        ch.binding.getRoot().setOnClickListener(v -> {
            if (allAlreadyFav || validPhones.isEmpty()) {
                return;
            }
            if (validPhones.size() == 1) {
                Contact.PhoneEntry only = validPhones.get(0);
                if (chosenCount > 0) {
                    selectedPhonesByContact.remove(c.id);
                } else {
                    List<Contact.PhoneEntry> list = new ArrayList<>();
                    list.add(only);
                    selectedPhonesByContact.put(c.id, list);
                }
                notifyItemChanged(holder.getBindingAdapterPosition());
                if (listener != null) {
                    listener.onSelectionChanged(getTotalSelectedCount());
                }
            } else if (multiPhonePickListener != null) {
                multiPhonePickListener.onPickPhonesForContact(c, holder.getBindingAdapterPosition());
            }
        });
    }

    private void bindSelectionVisuals(ContactHolder ch, boolean alreadyAdded, boolean isSelected) {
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
