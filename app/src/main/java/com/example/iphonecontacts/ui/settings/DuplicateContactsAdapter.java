package com.example.iphonecontacts.ui.settings;

import android.content.Context;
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
import com.example.iphonecontacts.databinding.ItemDuplicateContactMemberBinding;
import com.example.iphonecontacts.databinding.ItemDuplicateGroupBinding;
import com.example.iphonecontacts.util.DuplicateContactsHelper;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.PhoneFormatUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * RecyclerView adapter displaying detected duplicate contact groups with per-group Merge actions.
 */
public class DuplicateContactsAdapter
        extends RecyclerView.Adapter<DuplicateContactsAdapter.GroupViewHolder> {

    public interface OnDuplicateActionListener {
        void onMergeGroupClick(DuplicateContactsHelper.DuplicateGroup group);
        void onContactMemberClick(Contact contact);
    }

    private final List<DuplicateContactsHelper.DuplicateGroup> groups = new ArrayList<>();
    private final OnDuplicateActionListener listener;
    private boolean actionsEnabled = true;

    public DuplicateContactsAdapter(OnDuplicateActionListener listener) {
        this.listener = listener;
    }

    public void submitGroups(List<DuplicateContactsHelper.DuplicateGroup> newGroups) {
        groups.clear();
        if (newGroups != null) {
            groups.addAll(newGroups);
        }
        notifyDataSetChanged();
    }

    public void setActionsEnabled(boolean enabled) {
        if (this.actionsEnabled != enabled) {
            this.actionsEnabled = enabled;
            notifyDataSetChanged();
        }
    }

    @NonNull
    @Override
    public GroupViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        return new GroupViewHolder(ItemDuplicateGroupBinding.inflate(inflater, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull GroupViewHolder holder, int position) {
        DuplicateContactsHelper.DuplicateGroup group = groups.get(position);
        Context ctx = holder.binding.getRoot().getContext();

        int reasonRes;
        if (group.matchedByName && group.matchedByPhone) {
            reasonRes = R.string.duplicate_reason_both;
        } else if (group.matchedByName) {
            reasonRes = R.string.duplicate_reason_name;
        } else {
            reasonRes = R.string.duplicate_reason_phone;
        }
        holder.binding.tvGroupReason.setText(reasonRes);
        holder.binding.tvGroupCount.setText(
                ctx.getString(R.string.duplicate_group_count, group.contacts.size()));

        holder.binding.btnMergeGroup.setEnabled(actionsEnabled);
        holder.binding.btnMergeGroup.setAlpha(actionsEnabled ? 1f : 0.45f);
        IosAnimHelper.applySpringTouch(holder.binding.btnMergeGroup);
        holder.binding.btnMergeGroup.setOnClickListener(v -> {
            if (actionsEnabled && listener != null) {
                listener.onMergeGroupClick(group);
            }
        });

        holder.binding.containerGroupMembers.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(ctx);
        int count = group.contacts.size();
        for (int i = 0; i < count; i++) {
            Contact contact = group.contacts.get(i);
            ItemDuplicateContactMemberBinding memberBinding =
                    ItemDuplicateContactMemberBinding.inflate(
                            inflater, holder.binding.containerGroupMembers, false);

            String displayName = TextUtils.isEmpty(contact.displayName)
                    ? ctx.getString(R.string.duplicate_no_name)
                    : contact.displayName;
            memberBinding.tvMemberName.setText(displayName);
            memberBinding.tvMemberPrimaryBadge.setVisibility(i == 0 ? View.VISIBLE : View.GONE);

            memberBinding.tvMemberInitials.setText(contact.getInitials());
            if (!TextUtils.isEmpty(contact.photoUri)) {
                memberBinding.ivMemberPhoto.setVisibility(View.VISIBLE);
                Glide.with(memberBinding.ivMemberPhoto)
                        .load(Uri.parse(contact.photoUri))
                        .circleCrop()
                        .into(memberBinding.ivMemberPhoto);
            } else {
                Glide.with(memberBinding.ivMemberPhoto).clear(memberBinding.ivMemberPhoto);
                memberBinding.ivMemberPhoto.setVisibility(View.GONE);
            }

            List<Contact.PhoneEntry> validPhones = contact.getValidPhones();
            if (validPhones.isEmpty()) {
                memberBinding.tvMemberPhones.setText(R.string.duplicate_no_phone);
            } else {
                StringBuilder phoneText = new StringBuilder();
                for (int p = 0; p < validPhones.size(); p++) {
                    if (p > 0) {
                        phoneText.append(" \u00B7 ");
                    }
                    phoneText.append(PhoneFormatUtils.formatPhoneDisplay(validPhones.get(p).number));
                }
                memberBinding.tvMemberPhones.setText(phoneText.toString());
            }

            String meta = buildMetaLine(contact);
            if (!TextUtils.isEmpty(meta)) {
                memberBinding.tvMemberMeta.setText(meta);
                memberBinding.tvMemberMeta.setVisibility(View.VISIBLE);
            } else {
                memberBinding.tvMemberMeta.setVisibility(View.GONE);
            }

            memberBinding.memberDivider.setVisibility(i == count - 1 ? View.GONE : View.VISIBLE);
            memberBinding.rowMemberContent.setOnClickListener(v -> {
                if (actionsEnabled && listener != null) {
                    listener.onContactMemberClick(contact);
                }
            });

            holder.binding.containerGroupMembers.addView(memberBinding.getRoot());
        }
    }

    private String buildMetaLine(Contact contact) {
        List<String> parts = new ArrayList<>();
        String email = contact.getPrimaryEmail();
        if (!TextUtils.isEmpty(email)) {
            parts.add(email);
        }
        if (!TextUtils.isEmpty(contact.company)) {
            parts.add(contact.company);
        }
        if (!TextUtils.isEmpty(contact.accountName)) {
            parts.add(contact.accountName);
        }
        return TextUtils.join(" \u00B7 ", parts);
    }

    @Override
    public int getItemCount() {
        return groups.size();
    }

    static class GroupViewHolder extends RecyclerView.ViewHolder {
        final ItemDuplicateGroupBinding binding;

        GroupViewHolder(ItemDuplicateGroupBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
