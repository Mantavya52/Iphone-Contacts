package com.example.iphonecontacts.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Persists speed dial assignments (keypad key -> phone number + display name) in the app's
 * shared preferences store.
 */
public final class SpeedDialStore {

    /** Keys that can hold a speed dial (2–9). 0, 1, *, and # are restricted. */
    public static final String[] ASSIGNABLE_KEYS = {"2", "3", "4", "5", "6", "7", "8", "9"};

    private static final String KEY_NUMBER_PREFIX = "speed_dial_number_";
    private static final String KEY_NAME_PREFIX = "speed_dial_name_";

    public static final class Entry {
        @NonNull
        public final String number;
        @Nullable
        public final String name;

        Entry(@NonNull String number, @Nullable String name) {
            this.number = number;
            this.name = name;
        }
    }

    private SpeedDialStore() {
    }

    public static boolean isAssignable(@Nullable String key) {
        if (key == null) {
            return false;
        }
        for (String k : ASSIGNABLE_KEYS) {
            if (k.equals(key)) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    public static Entry get(@NonNull Context context, @NonNull String key) {
        if (!isAssignable(key)) {
            return null;
        }
        SharedPreferences prefs = prefs(context);
        String number = prefs.getString(KEY_NUMBER_PREFIX + key, null);
        if (TextUtils.isEmpty(number)) {
            return null;
        }
        return new Entry(number, prefs.getString(KEY_NAME_PREFIX + key, null));
    }

    public static void set(@NonNull Context context, @NonNull String key,
                           @NonNull String number, @Nullable String name) {
        if (!isAssignable(key)) {
            return;
        }
        prefs(context).edit()
                .putString(KEY_NUMBER_PREFIX + key, number)
                .putString(KEY_NAME_PREFIX + key, name)
                .commit();
    }

    public static void clear(@NonNull Context context, @NonNull String key) {
        prefs(context).edit()
                .remove(KEY_NUMBER_PREFIX + key)
                .remove(KEY_NAME_PREFIX + key)
                .commit();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(ButtonStyleHelper.PREFS_NAME, Context.MODE_PRIVATE);
    }
}
