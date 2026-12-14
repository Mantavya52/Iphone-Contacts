package com.example.iphonecontacts.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Persists the dialer keypad touch-sound choice: the phone's default keypad (DTMF) tone, a
 * user-picked audio file, or no sound at all.
 */
public final class KeypadSoundStore {

    public static final int MODE_DEFAULT = 0;
    public static final int MODE_CUSTOM = 1;
    public static final int MODE_OFF = 2;
    public static final int MODE_BUILTIN = 3;

    private static final String KEY_BUILTIN = "keypad_sound_builtin";
    private static final String KEY_MODE = "keypad_sound_mode";
    private static final String KEY_URI = "keypad_sound_uri";
    private static final String KEY_NAME = "keypad_sound_name";

    private KeypadSoundStore() {
    }

    /** Returns the saved mode; a custom mode without a usable file falls back to default. */
    public static int getMode(@NonNull Context context) {
        SharedPreferences p = prefs(context);
        int mode = p.getInt(KEY_MODE, MODE_DEFAULT);
        if (mode == MODE_CUSTOM && TextUtils.isEmpty(p.getString(KEY_URI, null))) {
            return MODE_DEFAULT;
        }
        if (mode == MODE_BUILTIN && KeypadSoundCatalog.find(p.getString(KEY_BUILTIN, null)) == null) {
            return MODE_DEFAULT;
        }
        return mode;
    }

    @Nullable
    public static KeypadSoundCatalog.Sound getBuiltin(@NonNull Context context) {
        return KeypadSoundCatalog.find(prefs(context).getString(KEY_BUILTIN, null));
    }

    public static void setBuiltin(@NonNull Context context, @NonNull String soundId) {
        prefs(context).edit().putInt(KEY_MODE, MODE_BUILTIN).putString(KEY_BUILTIN, soundId).apply();
    }

    @Nullable
    public static Uri getCustomUri(@NonNull Context context) {
        String s = prefs(context).getString(KEY_URI, null);
        return TextUtils.isEmpty(s) ? null : Uri.parse(s);
    }

    @Nullable
    public static String getCustomName(@NonNull Context context) {
        return prefs(context).getString(KEY_NAME, null);
    }

    public static void setDefault(@NonNull Context context) {
        prefs(context).edit().putInt(KEY_MODE, MODE_DEFAULT).apply();
    }

    public static void setOff(@NonNull Context context) {
        prefs(context).edit().putInt(KEY_MODE, MODE_OFF).apply();
    }

    public static void setCustom(@NonNull Context context, @NonNull Uri uri, @Nullable String name) {
        prefs(context).edit()
                .putInt(KEY_MODE, MODE_CUSTOM)
                .putString(KEY_URI, uri.toString())
                .putString(KEY_NAME, name)
                .apply();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(ButtonStyleHelper.PREFS_NAME, Context.MODE_PRIVATE);
    }
}
