package com.example.iphonecontacts.ui.keypad;

import android.graphics.Typeface;
import android.net.Uri;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.iphonecontacts.R;
import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.databinding.ItemKeypadResultRowBinding;
import com.example.iphonecontacts.ui.main.MainViewModel;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.PhoneFormatUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Adapter for the "More Results" sheet shown from Keypad contact search.
 */
public class KeypadSearchResultsAdapter extends RecyclerView.Adapter<KeypadSearchResultsAdapter.ViewHolder> {

    public interface OnKeypadResultListener {
        void onResultSelected(MainViewModel.KeypadMatch match);
        void onResultInfoClicked(MainViewModel.KeypadMatch match);
        void onResultCallClicked(MainViewModel.KeypadMatch match);
    }

    private final List<MainViewModel.KeypadMatch> items = new ArrayList<>();
    private final OnKeypadResultListener listener;
    private String queryDigits = "";

    public KeypadSearchResultsAdapter(OnKeypadResultListener listener) {
        this.listener = listener;
    }

    public void submitResults(List<MainViewModel.KeypadMatch> matches, String query) {
        items.clear();
        if (matches != null) {
            items.addAll(matches);
        }
        this.queryDigits = PhoneFormatUtils.normalizeDigits(query);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemKeypadResultRowBinding binding = ItemKeypadResultRowBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new ViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        MainViewModel.KeypadMatch match = items.get(position);
        Contact c = match.contact;
        String formattedPhone = PhoneFormatUtils.formatPhoneDisplay(match.matchedPhone);

        holder.binding.tvResultName.setText(
                TextUtils.isEmpty(c.displayName) ? formattedPhone : c.displayName);

        holder.binding.tvResultPhone.setText(buildHighlightedPhone(
                formattedPhone,
                queryDigits,
                ContextCompat.getColor(holder.itemView.getContext(), R.color.ios_text_primary)));

        holder.binding.tvResultInitials.setText(c.getInitials());
        if (!TextUtils.isEmpty(c.photoUri)) {
            holder.binding.ivResultPhoto.setVisibility(View.VISIBLE);
            holder.binding.tvResultInitials.setVisibility(View.GONE);
            Glide.with(holder.binding.ivResultPhoto)
                    .load(Uri.parse(c.photoUri))
                    .circleCrop()
                    .into(holder.binding.ivResultPhoto);
        } else {
            Glide.with(holder.binding.ivResultPhoto).clear(holder.binding.ivResultPhoto);
            holder.binding.ivResultPhoto.setVisibility(View.GONE);
            holder.binding.tvResultInitials.setVisibility(View.VISIBLE);
        }

        holder.binding.resultDivider.setVisibility(
                position == items.size() - 1 ? View.INVISIBLE : View.VISIBLE);

        IosAnimHelper.applySpringTouch(holder.binding.btnResultCall);
        holder.binding.getRoot().setOnClickListener(v -> {
            if (listener != null) listener.onResultSelected(match);
        });
        holder.binding.btnResultInfo.setOnClickListener(v -> {
            if (listener != null) listener.onResultInfoClicked(match);
        });
        holder.binding.btnResultCall.setOnClickListener(v -> {
            if (listener != null) listener.onResultCallClicked(match);
        });
    }

    private CharSequence buildHighlightedPhone(String formattedPhone, String qDigits, int highlightColor) {
        if (TextUtils.isEmpty(formattedPhone) || TextUtils.isEmpty(qDigits)) {
            return formattedPhone == null ? "" : formattedPhone;
        }
        // Map each digit in formattedPhone back to its character index
        StringBuilder onlyDigits = new StringBuilder();
        List<Integer> charIndices = new ArrayList<>();
        for (int i = 0; i < formattedPhone.length(); i++) {
            char ch = formattedPhone.charAt(i);
            if (Character.isDigit(ch)) {
                onlyDigits.append(ch);
                charIndices.add(i);
            }
        }
        int matchStart = onlyDigits.toString().indexOf(qDigits);
        if (matchStart < 0) {
            return formattedPhone;
        }
        int spanStart = charIndices.get(matchStart);
        int spanEnd = charIndices.get(matchStart + qDigits.length() - 1) + 1;
        SpannableString ss = new SpannableString(formattedPhone);
        ss.setSpan(new ForegroundColorSpan(highlightColor), spanStart, spanEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        ss.setSpan(new StyleSpan(Typeface.BOLD), spanStart, spanEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return ss;
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final ItemKeypadResultRowBinding binding;

        ViewHolder(ItemKeypadResultRowBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
