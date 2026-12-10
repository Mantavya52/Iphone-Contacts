package com.example.iphonecontacts.util;

import android.content.Context;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.example.iphonecontacts.R;

/**
 * Immutable configuration for the customizable Caller Display Info section inside Customize Call.
 * Covers the 6 display styles (Apple default + Minimal, Horizon, Simple, Compact, Blueberry)
 * along with optional visibility toggles for caller photo, phone number, and SIM card label.
 */
public final class CallerDisplayConfig {

    public enum DisplayStyle {
        APPLE("apple", R.string.caller_display_apple, "A", true, false, false),
        MINIMAL("minimal", R.string.caller_display_minimal, "M", false, false, false),
        HORIZON("horizon", R.string.caller_display_horizon, "H", false, false, true),
        SIMPLE("simple", R.string.caller_display_simple, "S", true, true, true),
        COMPACT("compact", R.string.caller_display_compact, "C", true, true, true),
        BLUEBERRY("blueberry", R.string.caller_display_blueberry, "B", false, false, true);

        @NonNull
        public final String id;
        @StringRes
        public final int titleRes;
        @NonNull
        public final String badgeLetter;
        public final boolean defaultShowPhoto;
        public final boolean defaultShowNumber;
        public final boolean defaultShowSim;

        DisplayStyle(
                @NonNull String id,
                @StringRes int titleRes,
                @NonNull String badgeLetter,
                boolean defaultShowPhoto,
                boolean defaultShowNumber,
                boolean defaultShowSim) {
            this.id = id;
            this.titleRes = titleRes;
            this.badgeLetter = badgeLetter;
            this.defaultShowPhoto = defaultShowPhoto;
            this.defaultShowNumber = defaultShowNumber;
            this.defaultShowSim = defaultShowSim;
        }

        @NonNull
        public static DisplayStyle fromId(@Nullable String id) {
            if (TextUtils.isEmpty(id)) {
                return APPLE;
            }
            for (DisplayStyle style : values()) {
                if (style.id.equals(id)) {
                    return style;
                }
            }
            return APPLE;
        }
    }

    @NonNull
    public final DisplayStyle style;
    public final boolean showPhoto;
    public final boolean showNumber;
    public final boolean showSim;

    public CallerDisplayConfig(
            @NonNull DisplayStyle style,
            boolean showPhoto,
            boolean showNumber,
            boolean showSim) {
        this.style = style;
        this.showPhoto = showPhoto;
        this.showNumber = showNumber;
        this.showSim = showSim;
    }

    @NonNull
    public static CallerDisplayConfig defaults() {
        return forStyleDefaults(DisplayStyle.APPLE);
    }

    @NonNull
    public static CallerDisplayConfig forStyleDefaults(@NonNull DisplayStyle style) {
        return new CallerDisplayConfig(
                style,
                style.defaultShowPhoto,
                style.defaultShowNumber,
                style.defaultShowSim);
    }

    @NonNull
    public CallerDisplayConfig withShowPhoto(boolean showPhoto) {
        return new CallerDisplayConfig(style, showPhoto, showNumber, showSim);
    }

    @NonNull
    public CallerDisplayConfig withShowNumber(boolean showNumber) {
        return new CallerDisplayConfig(style, showPhoto, showNumber, showSim);
    }

    @NonNull
    public CallerDisplayConfig withShowSim(boolean showSim) {
        return new CallerDisplayConfig(style, showPhoto, showNumber, showSim);
    }

    public boolean configEquals(@Nullable CallerDisplayConfig other) {
        if (other == null) {
            return false;
        }
        return style == other.style
                && showPhoto == other.showPhoto
                && showNumber == other.showNumber
                && showSim == other.showSim;
    }

    @NonNull
    public String getTitle(@NonNull Context context) {
        return context.getString(style.titleRes);
    }
}
