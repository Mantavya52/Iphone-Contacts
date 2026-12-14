package com.example.iphonecontacts.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RawRes;

import com.example.iphonecontacts.R;

/** The short sound effects bundled in {@code res/raw} that can be used as the keypad sound. */
public final class KeypadSoundCatalog {

    public static final class Sound {
        @NonNull
        public final String id;
        @NonNull
        public final String label;
        @RawRes
        public final int rawRes;

        Sound(@NonNull String id, @NonNull String label, @RawRes int rawRes) {
            this.id = id;
            this.label = label;
            this.rawRes = rawRes;
        }
    }

    private static final Sound[] SOUNDS = {
            new Sound("click", "Click", R.raw.ks_click),
            new Sound("click_soft", "Soft Click", R.raw.ks_click_soft),
            new Sound("app_click", "App Tap", R.raw.ks_app_click),
            new Sound("pop", "Pop", R.raw.ks_pop),
            new Sound("bubble_pop", "Bubble Pop", R.raw.ks_bubble_pop),
            new Sound("water_drop", "Water Drop", R.raw.ks_water_drop),
            new Sound("beep_soft", "Soft Beep", R.raw.ks_beep_soft),
            new Sound("beep_snap", "Snap Beep", R.raw.ks_beep_snap),
            new Sound("retro_coin", "Retro Coin", R.raw.ks_retro_coin),
    };

    private KeypadSoundCatalog() {
    }

    @NonNull
    public static Sound[] all() {
        return SOUNDS;
    }

    @Nullable
    public static Sound find(@Nullable String id) {
        if (id == null) {
            return null;
        }
        for (Sound s : SOUNDS) {
            if (s.id.equals(id)) {
                return s;
            }
        }
        return null;
    }
}
