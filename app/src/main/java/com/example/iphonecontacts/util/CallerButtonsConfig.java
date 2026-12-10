package com.example.iphonecontacts.util;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.example.iphonecontacts.R;

/**
 * Immutable configuration for the customizable Caller Buttons section inside Customize Call.
 * Covers the 5 button layout styles (Default Liquid Glass + Enlarge, Classic, Sleek, Compact)
 * and the independent toggle for animated rainbow LED borders around ongoing call buttons.
 */
public final class CallerButtonsConfig {

    public enum ButtonLayoutStyle {
        DEFAULT("default", R.string.caller_buttons_default, "D"),
        ENLARGE("enlarge", R.string.caller_buttons_enlarge, "E"),
        CLASSIC("classic", R.string.caller_buttons_classic, "C"),
        SLEEK("sleek", R.string.caller_buttons_sleek, "S"),
        COMPACT("compact", R.string.caller_buttons_compact, "C");

        @NonNull
        public final String id;
        @StringRes
        public final int titleRes;
        @NonNull
        public final String badgeLetter;

        ButtonLayoutStyle(
                @NonNull String id,
                @StringRes int titleRes,
                @NonNull String badgeLetter) {
            this.id = id;
            this.titleRes = titleRes;
            this.badgeLetter = badgeLetter;
        }

        @NonNull
        public static ButtonLayoutStyle fromId(@Nullable String id) {
            if (id == null || id.isEmpty()) {
                return DEFAULT;
            }
            for (ButtonLayoutStyle style : values()) {
                if (style.id.equals(id)) {
                    return style;
                }
            }
            return DEFAULT;
        }

        public boolean usesWhiteCircleAppearance() {
            return this != DEFAULT;
        }
    }

    @NonNull
    public final ButtonLayoutStyle style;
    public final boolean ledBorderEnabled;

    public CallerButtonsConfig(
            @NonNull ButtonLayoutStyle style,
            boolean ledBorderEnabled) {
        this.style = style;
        this.ledBorderEnabled = ledBorderEnabled;
    }

    @NonNull
    public static CallerButtonsConfig defaults() {
        return new CallerButtonsConfig(ButtonLayoutStyle.DEFAULT, false);
    }

    @NonNull
    public CallerButtonsConfig withStyle(@NonNull ButtonLayoutStyle nextStyle) {
        return new CallerButtonsConfig(nextStyle, ledBorderEnabled);
    }

    @NonNull
    public CallerButtonsConfig withLedBorderEnabled(boolean enabled) {
        return new CallerButtonsConfig(style, enabled);
    }

    public boolean configEquals(@Nullable CallerButtonsConfig other) {
        if (other == null) {
            return false;
        }
        return style == other.style && ledBorderEnabled == other.ledBorderEnabled;
    }

    @NonNull
    public String getTitle(@NonNull Context context) {
        return context.getString(style.titleRes);
    }
}
