package com.example.iphonecontacts.util;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.data.repository.ContactsRepository;

import java.util.List;

/**
 * Shared action router for calling or messaging contacts with multiple numbers.
 * Dials/messages the explicit default number directly when set, or asks the user
 * to pick a number (with an optional "Set as default number" toggle) when unset.
 */
public final class ContactActionHelper {

    public interface NumberChosenCallback {
        void onNumberChosen(@NonNull String number);
    }

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    private ContactActionHelper() {
    }

    public static void callContact(
            @NonNull Context context,
            @Nullable Contact contact,
            @Nullable String fallbackNumber,
            boolean isVideo,
            @Nullable Runnable onDefaultUpdated) {
        resolveNumber(
                context,
                contact,
                fallbackNumber,
                R.string.choose_number_to_call,
                onDefaultUpdated,
                chosen -> PhoneFormatUtils.placeCall(context, chosen, isVideo));
    }

    public static void messageContact(
            @NonNull Context context,
            @Nullable Contact contact,
            @Nullable String fallbackNumber,
            @Nullable Runnable onDefaultUpdated) {
        resolveNumber(
                context,
                contact,
                fallbackNumber,
                R.string.choose_number_to_message,
                onDefaultUpdated,
                chosen -> launchSms(context, chosen));
    }

    public static void resolveNumber(
            @NonNull Context context,
            @Nullable Contact contact,
            @Nullable String fallbackNumber,
            @StringRes int promptMessageRes,
            @Nullable Runnable onDefaultUpdated,
            @NonNull NumberChosenCallback callback) {
        if (contact == null) {
            if (!TextUtils.isEmpty(fallbackNumber)) {
                callback.onNumberChosen(fallbackNumber.trim());
            }
            return;
        }

        List<Contact.PhoneEntry> validPhones = contact.getValidPhones();
        if (validPhones.isEmpty()) {
            if (!TextUtils.isEmpty(fallbackNumber)) {
                callback.onNumberChosen(fallbackNumber.trim());
            }
            return;
        }

        if (validPhones.size() == 1) {
            callback.onNumberChosen(validPhones.get(0).number);
            return;
        }

        String defaultPhone = contact.getDefaultPhone();
        if (!TextUtils.isEmpty(defaultPhone)) {
            callback.onNumberChosen(defaultPhone);
            return;
        }

        showNumberChooserDialog(
                context,
                contact,
                validPhones,
                promptMessageRes,
                onDefaultUpdated,
                callback);
    }

    public static void launchSms(@NonNull Context context, @Nullable String phoneNumber) {
        if (TextUtils.isEmpty(phoneNumber)) {
            return;
        }
        Intent sms = new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(phoneNumber.trim())));
        if (!(context instanceof Activity)) {
            sms.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        try {
            context.startActivity(sms);
        } catch (Exception e) {
            Toast.makeText(context, R.string.toast_no_messaging_app, Toast.LENGTH_SHORT).show();
        }
    }

    private static void showNumberChooserDialog(
            @NonNull Context context,
            @NonNull Contact contact,
            @NonNull List<Contact.PhoneEntry> phones,
            @StringRes int promptMessageRes,
            @Nullable Runnable onDefaultUpdated,
            @NonNull NumberChosenCallback callback) {
        if (!(context instanceof Activity)) {
            callback.onNumberChosen(phones.get(0).number);
            return;
        }
        Activity activity = (Activity) context;
        if (activity.isFinishing() || activity.isDestroyed()) {
            return;
        }

        float density = context.getResources().getDisplayMetrics().density;
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(
                Math.round(20f * density),
                Math.round(6f * density),
                Math.round(20f * density),
                Math.round(4f * density));

        TextView subtitle = new TextView(context);
        subtitle.setText(promptMessageRes);
        subtitle.setTextColor(ContextCompat.getColor(context, R.color.ios_text_secondary));
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        subtitle.setPadding(0, 0, 0, Math.round(10f * density));
        root.addView(subtitle);

        ScrollView scrollView = new ScrollView(context);
        LinearLayout listContainer = new LinearLayout(context);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        scrollView.addView(listContainer, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        int maxListH = Math.round(240f * density);
        root.addView(scrollView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                phones.size() > 4 ? maxListH : ViewGroup.LayoutParams.WRAP_CONTENT));

        CheckBox cbSetDefault = null;
        if (contact.id > 0 && PermissionHelper.hasWriteContacts(context)) {
            cbSetDefault = new CheckBox(context);
            cbSetDefault.setText(R.string.remember_default_number);
            cbSetDefault.setTextColor(ContextCompat.getColor(context, R.color.ios_text_primary));
            cbSetDefault.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            cbSetDefault.setButtonTintList(ColorStateList.valueOf(
                    ContextCompat.getColor(context, R.color.ios_blue)));
            LinearLayout.LayoutParams cbLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            cbLp.topMargin = Math.round(10f * density);
            root.addView(cbSetDefault, cbLp);
        }

        String title = !TextUtils.isEmpty(contact.displayName)
                ? contact.displayName
                : context.getString(R.string.choose_number_to_call);

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(title)
                .setView(root)
                .setNegativeButton(R.string.cancel, null)
                .create();

        TypedValue selectableBg = new TypedValue();
        context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, selectableBg, true);
        final CheckBox defaultToggle = cbSetDefault;

        for (int i = 0; i < phones.size(); i++) {
            Contact.PhoneEntry entry = phones.get(i);
            if (i > 0) {
                View divider = new View(context);
                divider.setBackgroundColor(ContextCompat.getColor(context, R.color.ios_divider));
                listContainer.addView(divider, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        Math.max(1, Math.round(0.6f * density))));
            }

            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setBackgroundResource(selectableBg.resourceId);
            row.setClickable(true);
            row.setFocusable(true);
            row.setPadding(
                    Math.round(4f * density),
                    Math.round(11f * density),
                    Math.round(4f * density),
                    Math.round(11f * density));

            TextView tvLabel = new TextView(context);
            tvLabel.setText(entry.label);
            tvLabel.setTextColor(ContextCompat.getColor(context, R.color.ios_blue));
            tvLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            row.addView(tvLabel);

            TextView tvNumber = new TextView(context);
            String formatted = PhoneFormatUtils.formatPhoneDisplay(entry.number);
            tvNumber.setText(TextUtils.isEmpty(formatted) ? entry.number : formatted);
            tvNumber.setTextColor(ContextCompat.getColor(context, R.color.ios_text_primary));
            tvNumber.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
            row.addView(tvNumber);

            row.setOnClickListener(v -> {
                dialog.dismiss();
                if (defaultToggle != null && defaultToggle.isChecked() && contact.id > 0) {
                    new ContactsRepository(context).setDefaultPhone(
                            contact.id,
                            entry.number,
                            (success, cid, err) -> {
                                if (success && onDefaultUpdated != null) {
                                    MAIN_HANDLER.post(onDefaultUpdated);
                                }
                            });
                }
                callback.onNumberChosen(entry.number);
            });

            listContainer.addView(row);
        }

        LiquidGlassHelper.showGlassDialog(dialog);
    }
}
