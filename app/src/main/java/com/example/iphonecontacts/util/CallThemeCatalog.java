package com.example.iphonecontacts.util;

import android.content.Context;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.example.iphonecontacts.R;

/**
 * Central catalog and persistence helper for customizable full-screen Call Themes
 * (Default iOS Liquid Glass + curated themed call screens applied to both incoming and outgoing calls).
 *
 * <p>Persistence delegates to {@link ButtonStyleHelper#KEY_CALL_THEME} in
 * {@code "iphone_contacts_prefs"}.
 */
public final class CallThemeCatalog {

    public enum CallThemeOption {
        DEFAULT(
                "default",
                R.string.call_theme_default,
                0,
                false),
        CRIMSON_HEXAGON(
                "crimson_hexagon",
                R.string.call_theme_crimson_hexagon,
                R.drawable.call_theme_avatar_01,
                false),
        NOIR_WAVE(
                "noir_wave",
                R.string.call_theme_noir_wave,
                R.drawable.call_theme_avatar_02,
                false),
        SUNNY_ARC(
                "sunny_arc",
                R.string.call_theme_sunny_arc,
                R.drawable.call_theme_avatar_03,
                false),
        PRISM_MOSAIC(
                "prism_mosaic",
                R.string.call_theme_prism_mosaic,
                R.drawable.call_theme_avatar_04,
                true),
        SCARLET_RIPPLE(
                "scarlet_ripple",
                R.string.call_theme_scarlet_ripple,
                R.drawable.call_theme_avatar_05,
                false),
        HONEYCOMB_WHITE(
                "honeycomb_white",
                R.string.call_theme_honeycomb_white,
                R.drawable.call_theme_avatar_06,
                true),
        PASTEL_BLOOM(
                "pastel_bloom",
                R.string.call_theme_pastel_bloom,
                R.drawable.call_theme_avatar_07,
                true),
        ORBITAL_DARK(
                "orbital_dark",
                R.string.call_theme_orbital_dark,
                R.drawable.call_theme_avatar_08,
                false),
        FROSTED_GLASS(
                "frosted_glass",
                R.string.call_theme_frosted_glass,
                R.drawable.call_theme_avatar_09,
                false),
        NEUMORPHIC_WHITE(
                "neumorphic_white",
                R.string.call_theme_neumorphic_white,
                R.drawable.call_theme_avatar_10,
                true),
        MIDNIGHT_GLASS(
                "midnight_glass",
                R.string.call_theme_midnight_glass,
                R.drawable.call_theme_avatar_11,
                false),
        AMBER_HORIZON(
                "amber_horizon",
                R.string.call_theme_amber_horizon,
                R.drawable.call_theme_avatar_11,
                false),
        WHITE_SIDE_DOCK(
                "white_side_dock",
                R.string.call_theme_white_side_dock,
                R.drawable.call_theme_avatar_08,
                true),
        NEON_CYBER(
                "neon_cyber",
                R.string.call_theme_neon_cyber,
                0,
                false),
        RAINBOW_BLOOM(
                "rainbow_bloom",
                R.string.call_theme_rainbow_bloom,
                R.drawable.call_theme_avatar_07,
                false),
        AMOLED_PURE(
                "amoled_pure",
                R.string.call_theme_amoled_pure,
                0,
                false);

        @NonNull
        public final String id;
        @StringRes
        public final int titleRes;
        @DrawableRes
        public final int fallbackAvatarRes;
        public final boolean usesLightStatusBar;

        CallThemeOption(
                @NonNull String id,
                @StringRes int titleRes,
                @DrawableRes int fallbackAvatarRes,
                boolean usesLightStatusBar) {
            this.id = id;
            this.titleRes = titleRes;
            this.fallbackAvatarRes = fallbackAvatarRes;
            this.usesLightStatusBar = usesLightStatusBar;
        }

        public boolean isCustomTheme() {
            return this != DEFAULT;
        }

        @NonNull
        public static CallThemeOption fromId(@Nullable String id) {
            if (id == null || id.isEmpty()) {
                return DEFAULT;
            }
            for (CallThemeOption option : values()) {
                if (option.id.equals(id)) {
                    return option;
                }
            }
            return DEFAULT;
        }
    }

    private CallThemeCatalog() {
    }

    @NonNull
    public static CallThemeOption getSavedCallTheme(@NonNull Context context) {
        return CallThemeOption.fromId(ButtonStyleHelper.getSavedCallThemeId(context));
    }

    public static void saveCallTheme(@NonNull Context context, @NonNull CallThemeOption option) {
        ButtonStyleHelper.saveSelectedCallThemeId(context, option.id);
    }
}
