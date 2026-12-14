package com.example.iphonecontacts.util;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.telecom.PhoneAccount;
import android.telecom.PhoneAccountHandle;
import android.telecom.TelecomManager;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import android.app.AlertDialog;
import androidx.core.content.ContextCompat;

import com.example.iphonecontacts.R;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Dual-SIM helper: lists the call-capable SIMs (ordered by slot, SIM 1 first) and, when more than
 * one is present, shows a glass chooser listing each SIM with its number. The user picks a SIM or
 * cancels (cancelling the dialog cancels the call).
 */
public final class SimSelector {

    public interface Callback {
        /** @param handle chosen account, or null to let the system pick its default. */
        void onSimChosen(@Nullable PhoneAccountHandle handle);
    }

    public static final class SimOption {
        public final PhoneAccountHandle handle;
        public final int slotIndex;
        public final String name;
        public final String number;

        SimOption(PhoneAccountHandle handle, int slotIndex, String name, String number) {
            this.handle = handle;
            this.slotIndex = slotIndex;
            this.name = name;
            this.number = number;
        }
    }

    private SimSelector() {
    }

    /** Returns call-capable SIMs ordered by slot; empty if permission is missing or none found. */
    @SuppressLint({"MissingPermission", "HardwareIds"})
    @NonNull
    public static List<SimOption> getSimOptions(@NonNull Context context) {
        List<SimOption> out = new ArrayList<>();
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O
                || !PermissionHelper.hasReadPhoneState(context)) {
            return out;
        }
        try {
            TelecomManager telecom = context.getSystemService(TelecomManager.class);
            TelephonyManager telephony = context.getSystemService(TelephonyManager.class);
            SubscriptionManager subs = context.getSystemService(SubscriptionManager.class);
            if (telecom == null || telephony == null) {
                return out;
            }
            List<PhoneAccountHandle> handles = telecom.getCallCapablePhoneAccounts();
            if (handles == null) {
                return out;
            }
            int fallbackSlot = 100;
            for (PhoneAccountHandle handle : handles) {
                int subId = telephony.createForPhoneAccountHandle(handle).getSubscriptionId();
                SubscriptionInfo info = (subs != null
                        && subId != SubscriptionManager.INVALID_SUBSCRIPTION_ID)
                        ? subs.getActiveSubscriptionInfo(subId) : null;
                if (info == null) {
                    continue; // not a physical SIM (e.g. SIP / third-party account)
                }
                int slot = info.getSimSlotIndex();
                if (slot < 0) {
                    slot = fallbackSlot++;
                }
                PhoneAccount account = telecom.getPhoneAccount(handle);
                String name = info.getDisplayName() != null ? info.getDisplayName().toString() : "";
                if (TextUtils.isEmpty(name) && account != null && account.getLabel() != null) {
                    name = account.getLabel().toString();
                }
                if (TextUtils.isEmpty(name)) {
                    name = "SIM " + (slot + 1);
                }
                out.add(new SimOption(handle, slot, name, resolveNumber(subs, info, subId, account)));
            }
            Collections.sort(out, (a, b) -> Integer.compare(a.slotIndex, b.slotIndex));
        } catch (RuntimeException ignored) {
            out.clear();
        }
        return out;
    }

    @SuppressWarnings("deprecation")
    @SuppressLint("MissingPermission")
    @NonNull
    private static String resolveNumber(
            @Nullable SubscriptionManager subs,
            @NonNull SubscriptionInfo info,
            int subId,
            @Nullable PhoneAccount account) {
        String number = "";
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && subs != null) {
                number = subs.getPhoneNumber(subId);
            }
        } catch (RuntimeException ignored) {
        }
        if (TextUtils.isEmpty(number)) {
            number = info.getNumber();
        }
        if (TextUtils.isEmpty(number) && account != null && account.getAddress() != null) {
            number = account.getAddress().getSchemeSpecificPart();
        }
        return number == null ? "" : PhoneFormatUtils.formatPhoneDisplay(number);
    }

    /**
     * Resolves which SIM to dial with. Single-SIM / unknown: callback immediately with null.
     * Multiple SIMs and an Activity context: shows the chooser; cancelling does not place a call.
     * Multiple SIMs without an Activity: SIM 1 is used right away.
     */
    public static void chooseSim(@Nullable Context context, @NonNull Callback callback) {
        if (context == null) {
            callback.onSimChosen(null);
            return;
        }
        List<SimOption> options = getSimOptions(context);
        if (options.size() < 2) {
            callback.onSimChosen(options.isEmpty() ? null : options.get(0).handle);
            return;
        }
        Activity activity = findActivity(context);
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            callback.onSimChosen(options.get(0).handle);
            return;
        }

        float d = activity.getResources().getDisplayMetrics().density;
        int textPrimary = ContextCompat.getColor(activity, R.color.ios_text_primary);
        int textSecondary = ContextCompat.getColor(activity, R.color.ios_text_secondary);

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Math.round(24 * d), Math.round(22 * d), Math.round(24 * d), Math.round(4 * d));

        TextView title = new TextView(activity);
        title.setText(R.string.sim_select_title);
        title.setTextColor(textPrimary);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        root.addView(title);

        final AlertDialog[] holder = new AlertDialog[1];
        final boolean[] chosen = {false};
        int[] badgeColors = {0xFF1E8E6E, 0xFFD2693C};

        for (int i = 0; i < options.size(); i++) {
            SimOption option = options.get(i);
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, Math.round(12 * d), 0, Math.round(12 * d));
            row.setClickable(true);
            row.setFocusable(true);
            TypedValue tv = new TypedValue();
            if (activity.getTheme().resolveAttribute(
                    android.R.attr.selectableItemBackground, tv, true)) {
                row.setBackgroundResource(tv.resourceId);
            }

            TextView badge = new TextView(activity);
            badge.setText(String.valueOf(option.slotIndex + 1));
            badge.setTextColor(Color.WHITE);
            badge.setGravity(Gravity.CENTER);
            badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            badge.setTypeface(Typeface.DEFAULT_BOLD);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(6 * d);
            bg.setColor(badgeColors[i % badgeColors.length]);
            badge.setBackground(bg);
            row.addView(badge, new LinearLayout.LayoutParams(Math.round(26 * d), Math.round(26 * d)));

            LinearLayout texts = new LinearLayout(activity);
            texts.setOrientation(LinearLayout.VERTICAL);
            TextView name = new TextView(activity);
            name.setText(option.name);
            name.setTextColor(textPrimary);
            name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
            texts.addView(name);
            if (!option.number.isEmpty()) {
                TextView number = new TextView(activity);
                number.setText(option.number);
                number.setTextColor(textSecondary);
                number.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                texts.addView(number);
            }
            LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            textLp.setMarginStart(Math.round(16 * d));
            row.addView(texts, textLp);

            row.setOnClickListener((View v) -> {
                if (chosen[0]) {
                    return;
                }
                chosen[0] = true;
                if (holder[0] != null) {
                    holder[0].dismiss();
                }
                callback.onSimChosen(option.handle);
            });
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowLp.topMargin = Math.round(i == 0 ? 8 * d : 0);
            root.addView(row, rowLp);
        }

        holder[0] = new AlertDialog.Builder(activity)
                .setView(root)
                .setNegativeButton(R.string.cancel, null)
                .setCancelable(true)
                .create();
        LiquidGlassHelper.showGlassDialog(holder[0]);
    }

    @Nullable
    private static Activity findActivity(@NonNull Context context) {
        Context c = context;
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) {
                return (Activity) c;
            }
            c = ((ContextWrapper) c).getBaseContext();
        }
        return null;
    }
}
