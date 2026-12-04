package com.example.iphonecontacts.ui.lists;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.iphonecontacts.data.model.ContactAccountGroup;
import com.example.iphonecontacts.databinding.ItemListAccountBinding;
import com.example.iphonecontacts.util.PhoneFormatUtils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Adapter rendering All Contacts and collapsible account/custom list cards on the Lists screen.
 */
public class ListsAdapter extends RecyclerView.Adapter<ListsAdapter.ViewHolder> {

    public interface OnListClickListener {
        void onAccountClicked(ContactAccountGroup group);
        void onRemoveCustomList(ContactAccountGroup group);
    }

    private final List<ContactAccountGroup> items = new ArrayList<>();
    private final Set<String> collapsedIds = new HashSet<>();
    private final OnListClickListener listener;
    private boolean editMode = false;

    public ListsAdapter(OnListClickListener listener) {
        this.listener = listener;
    }

    public void submitList(List<ContactAccountGroup> groups) {
        items.clear();
        if (groups != null) {
            items.addAll(groups);
        }
        notifyDataSetChanged();
    }

    public void setEditMode(boolean editMode) {
        this.editMode = editMode;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemListAccountBinding binding = ItemListAccountBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new ViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        ContactAccountGroup group = items.get(position);
        boolean collapsed = collapsedIds.contains(group.id);

        if (group.isAllContacts) {
            holder.binding.sectionHeaderRow.setVisibility(View.GONE);
            holder.binding.ivRowIcon.setVisibility(View.VISIBLE);
            holder.binding.cardAccountRow.setVisibility(View.VISIBLE);
        } else {
            holder.binding.sectionHeaderRow.setVisibility(View.VISIBLE);
            holder.binding.tvSectionTitle.setText(group.headerTitle);
            holder.binding.ivRowIcon.setVisibility(View.GONE);
            holder.binding.ivCollapseChevron.setRotation(collapsed ? -90f : 0f);
            holder.binding.cardAccountRow.setVisibility(collapsed ? View.GONE : View.VISIBLE);
        }

        holder.binding.tvRowTitle.setText(group.rowTitle);
        holder.binding.tvRowCount.setText(PhoneFormatUtils.formatCount(group.count));

        boolean showDelete = editMode && group.isCustomList;
        holder.binding.btnDeleteList.setVisibility(showDelete ? View.VISIBLE : View.GONE);
        holder.binding.ivRowChevron.setVisibility(showDelete ? View.GONE : View.VISIBLE);

        holder.binding.sectionHeaderRow.setOnClickListener(v -> {
            if (collapsedIds.contains(group.id)) {
                collapsedIds.remove(group.id);
            } else {
                collapsedIds.add(group.id);
            }
            int pos = holder.getBindingAdapterPosition();
            if (pos != RecyclerView.NO_POSITION) {
                notifyItemChanged(pos);
            }
        });

        holder.binding.cardAccountRow.setOnClickListener(v -> {
            if (listener != null && !showDelete) {
                listener.onAccountClicked(group);
            }
        });

        holder.binding.btnDeleteList.setOnClickListener(v -> {
            if (listener != null) {
                listener.onRemoveCustomList(group);
            }
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final ItemListAccountBinding binding;

        ViewHolder(ItemListAccountBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
