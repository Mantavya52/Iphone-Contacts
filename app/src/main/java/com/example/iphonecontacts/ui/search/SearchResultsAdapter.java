package com.example.iphonecontacts.ui.search;

import android.net.Uri;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.iphonecontacts.R;
import com.example.iphonecontacts.data.model.CallLogItem;
import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.data.repository.BlockedNumbersRepository;
import com.example.iphonecontacts.databinding.ItemCallRecentBinding;
import com.example.iphonecontacts.databinding.ItemSearchFooterBinding;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.PhoneFormatUtils;
import com.example.iphonecontacts.util.SimSelector;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Adapter for Search results displaying matching recent calls, matching contacts, and footer text.
 */
public class SearchResultsAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public interface OnSearchResultListener {
        void onCallItemClicked(CallLogItem item);
        void onContactItemClicked(Contact contact);
        void onCallItemCallClicked(CallLogItem item);
        void onContactCallClicked(Contact contact);
    }

    private static final int VIEW_CALL = 0;
    private static final int VIEW_CONTACT = 1;
    private static final int VIEW_FOOTER = 2;

    private static class SearchRow {
        final int type;
        final CallLogItem callItem;
        final Contact contact;

        SearchRow(CallLogItem callItem) {
            this.type = VIEW_CALL;
            this.callItem = callItem;
            this.contact = null;
        }

        SearchRow(Contact contact) {
            this.type = VIEW_CONTACT;
            this.callItem = null;
            this.contact = contact;
        }

        SearchRow() {
            this.type = VIEW_FOOTER;
            this.callItem = null;
            this.contact = null;
        }
    }

    private final List<SearchRow> rows = new ArrayList<>();
    private final OnSearchResultListener listener;
    private String footerMessage = "";
    private Set<String> blockedMatchKeys = Collections.emptySet();
    private Set<Long> blockedContactIds = Collections.emptySet();

    public SearchResultsAdapter(OnSearchResultListener listener) {
        this.listener = listener;
    }

    public void setBlockedState(Set<String> matchKeys, Set<Long> contactIds) {
        this.blockedMatchKeys = matchKeys != null ? new HashSet<>(matchKeys) : Collections.emptySet();
        this.blockedContactIds = contactIds != null ? new HashSet<>(contactIds) : Collections.emptySet();
        notifyDataSetChanged();
    }

    public void submitResults(List<CallLogItem> calls, List<Contact> contacts, String footerMsg) {
        rows.clear();
        if (calls != null) {
            for (CallLogItem c : calls) {
                rows.add(new SearchRow(c));
            }
        }
        if (contacts != null) {
            for (Contact c : contacts) {
                rows.add(new SearchRow(c));
            }
        }
        this.footerMessage = footerMsg;
        if (!TextUtils.isEmpty(footerMsg)) {
            rows.add(new SearchRow());
        }
        notifyDataSetChanged();
    }

    @Override
    public int getItemViewType(int position) {
        return rows.get(position).type;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == VIEW_FOOTER) {
            return new FooterHolder(ItemSearchFooterBinding.inflate(inflater, parent, false));
        }
        return new ResultHolder(ItemCallRecentBinding.inflate(inflater, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        SearchRow row = rows.get(position);
        if (holder instanceof FooterHolder) {
            ((FooterHolder) holder).binding.tvSearchFooter.setText(footerMessage);
            return;
        }

        ResultHolder rh = (ResultHolder) holder;
        IosAnimHelper.applySpringTouch(rh.binding.btnRecentCall);
        rh.binding.ivRecentAction.setImageResource(R.drawable.ic_phone);
        rh.binding.btnRecentDelete.setVisibility(View.GONE);
        rh.binding.btnRecentCall.setVisibility(View.VISIBLE);

        if (row.type == VIEW_CALL && row.callItem != null) {
            CallLogItem item = row.callItem;
            String title = item.getTitleText();
            if (title.equals(item.number)) {
                title = PhoneFormatUtils.formatPhoneDisplay(item.number);
            }
            if (item.groupCount > 1) {
                title = title + " (" + item.groupCount + ")";
            }
            rh.binding.tvRecentTitle.setText(title);
            rh.binding.tvRecentTitle.setTextColor(ContextCompat.getColor(
                    rh.itemView.getContext(),
                    item.isSpam ? R.color.ios_red : R.color.ios_text_primary));

            rh.binding.ivCallDirection.setVisibility(item.isSpam ? View.GONE : View.VISIBLE);
            rh.binding.ivCallDirection.setImageResource(
                    item.isOutgoing() ? R.drawable.ic_call_outgoing : R.drawable.ic_call_incoming);
            rh.binding.ivSpamStop.setVisibility(item.isSpam ? View.VISIBLE : View.GONE);
            SimSelector.bindSimBadge(rh.binding.tvSimBadge, item.simSlot);
            rh.binding.ivRecentBlocked.setVisibility(item.isBlocked ? View.VISIBLE : View.GONE);
            rh.binding.tvRecentSubtitle.setText(item.label);
            rh.binding.tvRecentTime.setVisibility(View.VISIBLE);
            rh.binding.tvRecentTime.setText(PhoneFormatUtils.formatRecentsTime(item.dateMillis));

            bindAvatar(rh, item.photoUri, item.getInitials());

            rh.binding.getRoot().setOnClickListener(v -> {
                if (listener != null) listener.onCallItemClicked(item);
            });
            rh.binding.btnRecentCall.setOnClickListener(v -> {
                if (listener != null) listener.onCallItemCallClicked(item);
            });
        } else if (row.type == VIEW_CONTACT && row.contact != null) {
            Contact c = row.contact;
            rh.binding.tvRecentTitle.setText(
                    TextUtils.isEmpty(c.displayName) ? c.getPrimaryPhone() : c.displayName);
            rh.binding.tvRecentTitle.setTextColor(
                    ContextCompat.getColor(rh.itemView.getContext(), R.color.ios_text_primary));

            rh.binding.ivCallDirection.setVisibility(View.GONE);
            rh.binding.ivSpamStop.setVisibility(View.GONE);
            rh.binding.tvSimBadge.setVisibility(View.GONE);
            rh.binding.ivRecentBlocked.setVisibility(
                    BlockedNumbersRepository.isContactInBlockedSets(c, blockedMatchKeys, blockedContactIds)
                            ? View.VISIBLE
                            : View.GONE);
            String phone = PhoneFormatUtils.formatPhoneDisplay(c.getPrimaryPhone());
            rh.binding.tvRecentSubtitle.setText(TextUtils.isEmpty(phone) ? c.getSubtitle() : phone);
            rh.binding.tvRecentTime.setVisibility(View.GONE);

            bindAvatar(rh, c.photoUri, c.getInitials());

            rh.binding.btnRecentCall.setVisibility(
                    TextUtils.isEmpty(c.getPrimaryPhone()) ? View.GONE : View.VISIBLE);

            rh.binding.getRoot().setOnClickListener(v -> {
                if (listener != null) listener.onContactItemClicked(c);
            });
            rh.binding.btnRecentCall.setOnClickListener(v -> {
                if (listener != null) listener.onContactCallClicked(c);
            });
        }
    }

    private void bindAvatar(ResultHolder rh, String photoUri, String initials) {
        if (!TextUtils.isEmpty(photoUri)) {
            rh.binding.ivRecentPhoto.setVisibility(View.VISIBLE);
            rh.binding.tvRecentInitials.setVisibility(View.GONE);
            rh.binding.ivRecentUnknown.setVisibility(View.GONE);
            Glide.with(rh.binding.ivRecentPhoto)
                    .load(Uri.parse(photoUri))
                    .circleCrop()
                    .into(rh.binding.ivRecentPhoto);
        } else {
            Glide.with(rh.binding.ivRecentPhoto).clear(rh.binding.ivRecentPhoto);
            rh.binding.ivRecentPhoto.setVisibility(View.GONE);
            if (!TextUtils.isEmpty(initials)) {
                rh.binding.tvRecentInitials.setVisibility(View.VISIBLE);
                rh.binding.ivRecentUnknown.setVisibility(View.GONE);
                rh.binding.tvRecentInitials.setText(initials);
            } else {
                rh.binding.tvRecentInitials.setVisibility(View.GONE);
                rh.binding.ivRecentUnknown.setVisibility(View.VISIBLE);
            }
        }
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    static class ResultHolder extends RecyclerView.ViewHolder {
        final ItemCallRecentBinding binding;

        ResultHolder(ItemCallRecentBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }

    static class FooterHolder extends RecyclerView.ViewHolder {
        final ItemSearchFooterBinding binding;

        FooterHolder(ItemSearchFooterBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
