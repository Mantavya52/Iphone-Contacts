package com.example.iphonecontacts.util;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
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
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.iphonecontacts.R;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Dual-SIM helper: lists the call-capable SIMs (ordered by slot, SIM 1 first) and, when more than
 * one is present without an app-level default SIM, shows a glass chooser listing each SIM with
 * its number and a "Remember SIM" option. Cancelling the dialog cancels the call.
 */
public final class SimSelector {

    private static final String KEY_DEFAULT_SIM_COMPONENT = "default_sim_component";
    private static final String KEY_DEFAULT_SIM_ID = "default_sim_id";
    private static final String KEY_DEFAULT_SIM_NAME = "default_sim_name";

    public static final int[] SIM_BADGE_COLORS = {0xFF1E8E6E, 0xFFD2693C};

    public interface Callback {
        /** @param handle chosen account, or null to let the system pick its default. */
        void onSimChosen(@Nullable PhoneAccountHandle handle);
    }

    public static final class SimOption {
        public final PhoneAccountHandle handle;
        public final int slotIndex;
        public final String name;
        public final String number;

        public SimOption(PhoneAccountHandle handle, int slotIndex, String name, String number) {
            this.handle = handle;
            this.slotIndex = slotIndex;
            this.name = name;
            this.number = number;
        }
    }

    private SimSelector() {
    }

    private static SharedPreferences prefs(@NonNull Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(ButtonStyleHelper.PREFS_NAME, Context.MODE_PRIVATE);
    }

    /** Returns true when a default SIM preference has been saved in app settings. */
    public static boolean hasDefaultSim(@NonNull Context context) {
        SharedPreferences sp = prefs(context);
        return !TextUtils.isEmpty(sp.getString(KEY_DEFAULT_SIM_COMPONENT, null))
                && !TextUtils.isEmpty(sp.getString(KEY_DEFAULT_SIM_ID, null));
    }

    /** Saves the chosen SIM as the app-level default SIM (or clears if null). */
    public static void setDefaultSim(@NonNull Context context, @Nullable SimOption option) {
        if (option == null || option.handle == null) {
            clearDefaultSim(context);
            return;
        }
        prefs(context).edit()
                .putString(KEY_DEFAULT_SIM_COMPONENT, option.handle.getComponentName().flattenToString())
                .putString(KEY_DEFAULT_SIM_ID, option.handle.getId())
                .putString(KEY_DEFAULT_SIM_NAME, option.name == null ? "" : option.name)
                .apply();
    }

    /** Clears the saved default SIM so dual-SIM calls prompt every time. */
    public static void clearDefaultSim(@NonNull Context context) {
        prefs(context).edit()
                .remove(KEY_DEFAULT_SIM_COMPONENT)
                .remove(KEY_DEFAULT_SIM_ID)
                .remove(KEY_DEFAULT_SIM_NAME)
                .apply();
    }

    /** Returns the active {@link SimOption} matching the saved default SIM, or null if unset/absent. */
    @Nullable
    public static SimOption getDefaultSim(
            @NonNull Context context,
            @NonNull List<SimOption> options) {
        SharedPreferences sp = prefs(context);
        String savedComponent = sp.getString(KEY_DEFAULT_SIM_COMPONENT, null);
        String savedId = sp.getString(KEY_DEFAULT_SIM_ID, null);
        if (savedComponent == null || savedComponent.isEmpty()
                || savedId == null || savedId.isEmpty()) {
            return null;
        }
        for (SimOption option : options) {
            if (option.handle != null
                    && matchesSavedAccount(
                            option.handle.getComponentName().flattenToString(),
                            option.handle.getId(),
                            savedComponent,
                            savedId)) {
                return option;
            }
        }
        return null;
    }

    /** Returns true if {@code option} matches the currently saved default SIM. */
    public static boolean isDefaultSim(@NonNull Context context, @NonNull SimOption option) {
        if (option.handle == null) {
            return false;
        }
        SharedPreferences sp = prefs(context);
        return matchesSavedAccount(
                option.handle.getComponentName().flattenToString(),
                option.handle.getId(),
                sp.getString(KEY_DEFAULT_SIM_COMPONENT, null),
                sp.getString(KEY_DEFAULT_SIM_ID, null));
    }

    static boolean matchesSavedAccount(
            @Nullable String component,
            @Nullable String id,
            @Nullable String savedComponent,
            @Nullable String savedId) {
        if (component == null || id == null || savedComponent == null || savedId == null) {
            return false;
        }
        return !savedComponent.isEmpty()
                && !savedId.isEmpty()
                && savedComponent.equals(component)
                && savedId.equals(id);
    }

    /** Returns a short human-readable summary of the saved default SIM for Settings. */
    @NonNull
    public static String getDefaultSimLabel(@NonNull Context context) {
        List<SimOption> options = getSimOptions(context);
        SimOption match = getDefaultSim(context, options);
        if (match != null) {
            return match.name;
        }
        if (hasDefaultSim(context)) {
            String savedName = prefs(context).getString(KEY_DEFAULT_SIM_NAME, "");
            if (!TextUtils.isEmpty(savedName)) {
                return savedName;
            }
        }
        return context.getString(R.string.ask_every_time);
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
     * Reusable lookup mapping CallLog {@code PHONE_ACCOUNT_COMPONENT_NAME} and
     * {@code PHONE_ACCOUNT_ID} values to zero-based SIM slot indexes (0 = SIM 1, 1 = SIM 2).
     */
    public static final class SimSlotLookup {
        private final Map<String, Integer> exactKeys;
        private final Map<String, Integer> idKeys;
        private final Set<String> simComponents;

        SimSlotLookup(
                @NonNull Map<String, Integer> exactKeys,
                @NonNull Map<String, Integer> idKeys,
                @NonNull Set<String> simComponents) {
            this.exactKeys = exactKeys;
            this.idKeys = idKeys;
            this.simComponents = simComponents;
        }

        /** Returns 0-based SIM slot index, or -1 if the call account does not match a SIM. */
        public int resolve(@Nullable String accountComponent, @Nullable String accountId) {
            if (accountId == null || accountId.isEmpty()) {
                return -1;
            }
            String normComp = normalizeComponentName(accountComponent);
            if (!normComp.isEmpty()) {
                Integer exact = exactKeys.get(normComp + "|" + accountId);
                if (exact != null) {
                    return exact;
                }
            }
            if (isTelephonyAccount(normComp)) {
                Integer byId = idKeys.get(accountId);
                if (byId != null) {
                    return byId;
                }
            }
            return -1;
        }

        private boolean isTelephonyAccount(@NonNull String normComp) {
            if (normComp.isEmpty() || simComponents.contains(normComp)) {
                return true;
            }
            String lower = normComp.toLowerCase(Locale.ROOT);
            return lower.contains("telephony")
                    || lower.contains("com.android.phone")
                    || lower.contains("telecom");
        }
    }

    @NonNull
    static String normalizeComponentName(@Nullable String rawComponent) {
        if (rawComponent == null || rawComponent.isEmpty()) {
            return "";
        }
        try {
            ComponentName cn = ComponentName.unflattenFromString(rawComponent);
            if (cn != null) {
                return cn.flattenToString();
            }
        } catch (RuntimeException ignored) {
            // Unit tests on JVM without Android ComponentName implementation fall back to raw string.
        }
        return rawComponent;
    }

    /** Builds a {@link SimSlotLookup} once for a CallLog query batch. */
    @SuppressLint({"MissingPermission", "HardwareIds"})
    @NonNull
    public static SimSlotLookup createSimSlotLookup(@NonNull Context context) {
        Map<String, Integer> exactKeys = new HashMap<>();
        Map<String, Integer> idKeys = new HashMap<>();
        Set<String> simComponents = new HashSet<>();

        if (!PermissionHelper.hasReadPhoneState(context)) {
            return new SimSlotLookup(exactKeys, idKeys, simComponents);
        }

        try {
            TelecomManager telecom = context.getSystemService(TelecomManager.class);
            TelephonyManager telephony = context.getSystemService(TelephonyManager.class);
            SubscriptionManager subs = context.getSystemService(SubscriptionManager.class);

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    && telecom != null && telephony != null) {
                List<PhoneAccountHandle> handles = telecom.getCallCapablePhoneAccounts();
                if (handles != null) {
                    for (PhoneAccountHandle handle : handles) {
                        int subId = telephony.createForPhoneAccountHandle(handle).getSubscriptionId();
                        SubscriptionInfo info = (subs != null
                                && subId != SubscriptionManager.INVALID_SUBSCRIPTION_ID)
                                ? subs.getActiveSubscriptionInfo(subId) : null;
                        if (info == null) {
                            continue;
                        }
                        int slot = info.getSimSlotIndex();
                        if (slot < 0) {
                            continue;
                        }
                        String comp = normalizeComponentName(
                                handle.getComponentName().flattenToString());
                        simComponents.add(comp);
                        String handleId = handle.getId();
                        if (handleId != null && !handleId.isEmpty()) {
                            exactKeys.put(comp + "|" + handleId, slot);
                            idKeys.put(handleId, slot);
                        }
                        if (subId != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
                            idKeys.put(String.valueOf(subId), slot);
                        }
                        String iccId = info.getIccId();
                        if (!TextUtils.isEmpty(iccId)) {
                            idKeys.put(iccId, slot);
                        }
                    }
                }
            }

            if (subs != null) {
                List<SubscriptionInfo> activeSubs = subs.getActiveSubscriptionInfoList();
                if (activeSubs != null) {
                    for (SubscriptionInfo info : activeSubs) {
                        int slot = info.getSimSlotIndex();
                        if (slot < 0) {
                            continue;
                        }
                        int subId = info.getSubscriptionId();
                        if (subId != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
                            idKeys.putIfAbsent(String.valueOf(subId), slot);
                        }
                        String iccId = info.getIccId();
                        if (!TextUtils.isEmpty(iccId)) {
                            idKeys.putIfAbsent(iccId, slot);
                        }
                    }
                }
            }
        } catch (RuntimeException ignored) {
        }

        return new SimSlotLookup(exactKeys, idKeys, simComponents);
    }

    /** Binds a compact colored "SIM 1" / "SIM 2" badge onto {@code badgeView}, or hides it when unset. */
    public static void bindSimBadge(@Nullable TextView badgeView, int simSlot) {
        if (badgeView == null) {
            return;
        }
        if (simSlot < 0) {
            badgeView.setVisibility(View.GONE);
            return;
        }
        float d = badgeView.getResources().getDisplayMetrics().density;
        badgeView.setText(badgeView.getContext().getString(
                R.string.default_sim_slot_label, simSlot + 1));
        badgeView.setTextColor(Color.WHITE);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(5f * d);
        bg.setColor(SIM_BADGE_COLORS[simSlot % SIM_BADGE_COLORS.length]);
        badgeView.setBackground(bg);
        badgeView.setVisibility(View.VISIBLE);
    }

    /**
     * Resolves which SIM to dial with. Single-SIM / unknown: callback immediately with null.
     * Multiple SIMs with a saved default SIM: dials with the default SIM directly.
     * Multiple SIMs and an Activity context: shows the chooser with a "Remember SIM" option;
     * cancelling does not place a call.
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
        SimOption defaultSim = getDefaultSim(context, options);
        if (defaultSim != null) {
            callback.onSimChosen(defaultSim.handle);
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

        CheckBox cbRememberSim = new CheckBox(activity);
        cbRememberSim.setText(R.string.remember_sim);
        cbRememberSim.setTextColor(textPrimary);
        cbRememberSim.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        cbRememberSim.setButtonTintList(ColorStateList.valueOf(
                ContextCompat.getColor(activity, R.color.ios_blue)));

        final AlertDialog[] holder = new AlertDialog[1];
        final boolean[] chosen = {false};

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
            bg.setColor(SIM_BADGE_COLORS[i % SIM_BADGE_COLORS.length]);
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
                if (cbRememberSim.isChecked()) {
                    setDefaultSim(activity, option);
                }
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

        LinearLayout.LayoutParams cbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cbLp.topMargin = Math.round(10 * d);
        root.addView(cbRememberSim, cbLp);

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
