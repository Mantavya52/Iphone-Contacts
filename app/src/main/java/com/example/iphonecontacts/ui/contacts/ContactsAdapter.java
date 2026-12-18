package com.example.iphonecontacts.ui.contacts;

import android.net.Uri;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.signature.ObjectKey;
import com.example.iphonecontacts.R;
import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.data.model.MyCard;
import com.example.iphonecontacts.data.repository.BlockedNumbersRepository;
import com.example.iphonecontacts.databinding.ItemContactMyCardBinding;
import com.example.iphonecontacts.databinding.ItemContactRowBinding;
import com.example.iphonecontacts.databinding.ItemContactSectionBinding;
import com.example.iphonecontacts.util.PhoneFormatUtils;

import java.io.File;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Multi-viewType RecyclerView adapter for My Card, alphabetical section headers, and contact rows.
 */
public class ContactsAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public interface OnContactClickListener {
        void onContactClick(Contact contact);
        void onMyCardClick(MyCard myCard);
    }

    private static final int VIEW_MY_CARD = 0;
    private static final int VIEW_SECTION = 1;
    private static final int VIEW_CONTACT = 2;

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
    private final OnContactClickListener listener;
    private MyCard myCard;
    private Set<String> blockedMatchKeys = Collections.emptySet();
    private Set<Long> blockedContactIds = Collections.emptySet();

    public ContactsAdapter(OnContactClickListener listener) {
        this.listener = listener;
    }

    public void setBlockedState(Set<String> matchKeys, Set<Long> contactIds) {
        this.blockedMatchKeys = matchKeys != null ? new HashSet<>(matchKeys) : Collections.emptySet();
        this.blockedContactIds = contactIds != null ? new HashSet<>(contactIds) : Collections.emptySet();
        notifyDataSetChanged();
    }

    private boolean isContactBlocked(Contact c) {
        return BlockedNumbersRepository.isContactInBlockedSets(c, blockedMatchKeys, blockedContactIds);
    }

    public void submitData(MyCard myCard, List<Contact> contacts) {
        this.myCard = myCard;
        rows.clear();
        sectionPositions.clear();

        rows.add(new RowItem(VIEW_MY_CARD, null, null, false));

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
        if (viewType == VIEW_MY_CARD) {
            return new MyCardHolder(ItemContactMyCardBinding.inflate(inflater, parent, false));
        } else if (viewType == VIEW_SECTION) {
            return new SectionHolder(ItemContactSectionBinding.inflate(inflater, parent, false));
        } else {
            return new ContactHolder(ItemContactRowBinding.inflate(inflater, parent, false));
        }
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        RowItem item = rows.get(position);
        if (holder instanceof MyCardHolder) {
            MyCardHolder mh = (MyCardHolder) holder;
            String displayName = myCard != null ? myCard.getDisplayName() : "";
            String initials = myCard != null ? myCard.getInitials() : "";
            String primaryPhone = myCard != null ? myCard.getPrimaryPhone() : "";

            if (!TextUtils.isEmpty(displayName)) {
                mh.binding.tvMyCardName.setText(displayName);
                mh.binding.tvMyCardInitials.setText(
                        TextUtils.isEmpty(initials)
                                ? mh.itemView.getContext().getString(R.string.my_card_initials)
                                : initials);
            } else if (!TextUtils.isEmpty(primaryPhone)) {
                mh.binding.tvMyCardName.setText(PhoneFormatUtils.formatPhoneDisplay(primaryPhone));
                mh.binding.tvMyCardInitials.setText(R.string.my_card_initials);
            } else {
                mh.binding.tvMyCardName.setText(R.string.my_card);
                mh.binding.tvMyCardInitials.setText(R.string.my_card_initials);
            }

            if (myCard != null && !TextUtils.isEmpty(myCard.photoPath) && new File(myCard.photoPath).exists()) {
                mh.binding.ivMyCardPhoto.setVisibility(View.VISIBLE);
                Glide.with(mh.binding.ivMyCardPhoto)
                        .load(new File(myCard.photoPath))
                        .signature(new ObjectKey(myCard.photoUpdatedAt))
                        .circleCrop()
                        .into(mh.binding.ivMyCardPhoto);
            } else {
                Glide.with(mh.binding.ivMyCardPhoto).clear(mh.binding.ivMyCardPhoto);
                mh.binding.ivMyCardPhoto.setVisibility(View.GONE);
            }
            mh.binding.getRoot().setOnClickListener(v -> {
                if (listener != null) {
                    listener.onMyCardClick(myCard);
                }
            });
        } else if (holder instanceof SectionHolder) {
            SectionHolder sh = (SectionHolder) holder;
            sh.binding.tvSectionLetter.setText(item.sectionLetter);
        } else if (holder instanceof ContactHolder) {
            ContactHolder ch = (ContactHolder) holder;
            Contact c = item.contact;
            ch.binding.tvContactName.setText(
                    TextUtils.isEmpty(c.displayName) ? c.getPrimaryPhone() : c.displayName);

            String sub = c.getSubtitle();
            if (!TextUtils.isEmpty(sub)) {
                ch.binding.tvContactSubtitle.setText(sub);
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

            ch.binding.ivContactBlocked.setVisibility(isContactBlocked(c) ? View.VISIBLE : View.GONE);
            ch.binding.dividerInset.setVisibility(item.isLastInSection ? View.INVISIBLE : View.VISIBLE);
            ch.binding.getRoot().setOnClickListener(v -> {
                if (listener != null) {
                    listener.onContactClick(c);
                }
            });
        }
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    static class MyCardHolder extends RecyclerView.ViewHolder {
        final ItemContactMyCardBinding binding;

        MyCardHolder(ItemContactMyCardBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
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
