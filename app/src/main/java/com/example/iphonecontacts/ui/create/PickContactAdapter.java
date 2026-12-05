package com.example.iphonecontacts.ui.create;

import android.net.Uri;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.databinding.ItemContactRowBinding;
import com.example.iphonecontacts.databinding.ItemContactSectionBinding;
import com.example.iphonecontacts.util.PhoneFormatUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Single-select alphabetical Contacts picker adapter for "Add to Existing Contact".
 */
public class PickContactAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public interface OnContactPickListener {
        void onContactPicked(Contact contact);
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
    private final OnContactPickListener listener;

    public PickContactAdapter(OnContactPickListener listener) {
        this.listener = listener;
    }

    public void submitData(List<Contact> contacts) {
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
        return new ContactHolder(ItemContactRowBinding.inflate(inflater, parent, false));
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
        ch.binding.tvContactName.setText(TextUtils.isEmpty(c.displayName) ? phone : c.displayName);

        String subtitle = !TextUtils.isEmpty(c.company) ? c.company : phone;
        if (!TextUtils.isEmpty(subtitle)) {
            ch.binding.tvContactSubtitle.setText(subtitle);
            ch.binding.tvContactSubtitle.setVisibility(View.VISIBLE);
        } else {
            ch.binding.tvContactSubtitle.setVisibility(View.GONE);
        }

        ch.binding.tvContactInitials.setText(c.getInitials());
        if (!TextUtils.isEmpty(c.photoUri)) {
            ch.binding.ivContactPhoto.setVisibility(View.VISIBLE);
            Glide.with(ch.binding.ivContactPhoto)
                    .load(Uri.parse(c.photoUri))
                    .circleCrop()
                    .into(ch.binding.ivContactPhoto);
        } else {
            Glide.with(ch.binding.ivContactPhoto).clear(ch.binding.ivContactPhoto);
            ch.binding.ivContactPhoto.setVisibility(View.GONE);
        }

        ch.binding.dividerInset.setVisibility(item.isLastInSection ? View.INVISIBLE : View.VISIBLE);
        ch.binding.getRoot().setOnClickListener(v -> {
            if (listener != null) {
                listener.onContactPicked(c);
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
        final ItemContactRowBinding binding;

        ContactHolder(ItemContactRowBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
