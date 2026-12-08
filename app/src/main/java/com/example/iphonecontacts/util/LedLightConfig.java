package com.example.iphonecontacts.util;

import android.graphics.Color;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.example.iphonecontacts.R;

import java.util.Arrays;

/**
 * Reusable configuration model for LED Light Display customization.
 * Shared identically by the live preview in {@code LedLightActivity} and the
 * real incoming call border effect in {@code InCallActivity}.
 */
public final class LedLightConfig {

    public static final int COLOR_MODE_4 = 4;
    public static final int COLOR_MODE_3 = 3;
    public static final int COLOR_MODE_2 = 2;
    public static final int COLOR_MODE_1 = 1;
    public static final int COLOR_MODE_CUSTOM = 0;

    public static final int MIN_SPEED = 1;
    public static final int MAX_SPEED = 10;
    public static final int DEFAULT_SPEED = 4;

    public static final int MIN_BORDER_SIZE = 1;
    public static final int MAX_BORDER_SIZE = 10;
    public static final int DEFAULT_BORDER_SIZE = 5;

    public static final int MIN_RADIUS = 0;
    public static final int MAX_RADIUS = 10;
    public static final int DEFAULT_TOP_RADIUS = 3;
    public static final int DEFAULT_BOTTOM_RADIUS = 3;

    public static final int DEFAULT_PRESET_INDEX_4 = 2;
    public static final int DEFAULT_PRESET_INDEX_OTHER = 0;

    public static final int CUSTOM_SLOT_COUNT = 3;
    public static final int[] DEFAULT_CUSTOM_COLORS = new int[]{
            0xFF0000FF, // Slot 1: Blue
            0xFFFF0000, // Slot 2: Red
            0xFF00FF00  // Slot 3: Green
    };

    /**
     * All 6 supported LED border animation rotation/flow directions.
     */
    public enum RotationMode {
        DEFAULT("default", R.string.led_rotation_default),
        REVERSE("reverse", R.string.led_rotation_reverse),
        TOP_RIGHT("top_right", R.string.led_rotation_top_right),
        TOP_DOWN("top_down", R.string.led_rotation_top_down),
        BOTTOM_UP("bottom_up", R.string.led_rotation_bottom_up),
        BOTTOM_LEFT("bottom_left", R.string.led_rotation_bottom_left);

        @NonNull
        public final String id;
        @StringRes
        public final int titleRes;

        RotationMode(@NonNull String id, @StringRes int titleRes) {
            this.id = id;
            this.titleRes = titleRes;
        }

        @NonNull
        public static RotationMode fromId(@Nullable String id) {
            if (id != null) {
                for (RotationMode mode : values()) {
                    if (mode.id.equals(id)) {
                        return mode;
                    }
                }
            }
            return DEFAULT;
        }
    }

    // 12 four-color presets matching Reference Image 1 (3 columns x 4 rows).
    private static final int[][] PRESETS_4_COLORS = new int[][]{
            {0xFFFF0000, 0xFF0018FF, 0xFFFF00FF, 0xFF00F0FF},
            {0xFFFF2A1F, 0xFFFFD026, 0xFF28B463, 0xFFA6F4EE},
            {0xFFFF00B8, 0xFF000000, 0xFFFF00B8, 0xFF000000},
            {0xFFA64B00, 0xFFFF9E00, 0xFFA68CE6, 0xFFF2A4BE},
            {0xFF008B8B, 0xFFF5ECE6, 0xFF20C997, 0xFFE5A492},
            {0xFFD4ECFA, 0xFFF2CE2E, 0xFF8EC5E8, 0xFFB094CC},
            {0xFF00E600, 0xFF000000, 0xFF00E600, 0xFF000000},
            {0xFFFF6666, 0xFFFFA726, 0xFF00ACC1, 0xFFFF0000},
            {0xFFFFC828, 0xFFB2EBF2, 0xFFFF9800, 0xFFFF867C},
            {0xFFFFEA00, 0xFF7B1FA2, 0xFFFF7A00, 0xFF0D2878},
            {0xFFFFE600, 0xFF000000, 0xFFFFE600, 0xFF000000},
            {0xFF4FC3F7, 0xFF000000, 0xFFFFB300, 0xFF000000}
    };

    // 12 three-color presets (3 columns x 4 rows).
    private static final int[][] PRESETS_3_COLORS = new int[][]{
            {0xFFFF0000, 0xFF00E600, 0xFF0040FF},
            {0xFFFF00B8, 0xFF00E5FF, 0xFFFFEA00},
            {0xFFFF3B30, 0xFFFF9500, 0xFFFFCC00},
            {0xFF00C853, 0xFF00E5FF, 0xFF2979FF},
            {0xFF9C27B0, 0xFFFF4081, 0xFFFF9100},
            {0xFF00E5FF, 0xFF000000, 0xFF00E5FF},
            {0xFFFF00B8, 0xFF000000, 0xFF7C4DFF},
            {0xFFFFD600, 0xFF000000, 0xFFFF6D00},
            {0xFF00E676, 0xFF000000, 0xFF00B0FF},
            {0xFFFFFFFF, 0xFF64B5F6, 0xFF1E88E5},
            {0xFFFF5252, 0xFFFF80AB, 0xFFE040FB},
            {0xFF26A69A, 0xFFB2DFDB, 0xFFFFAB91}
    };

    // 12 two-color presets (3 columns x 4 rows).
    private static final int[][] PRESETS_2_COLORS = new int[][]{
            {0xFFFF00B8, 0xFF00E5FF},
            {0xFFFF3B30, 0xFF007AFF},
            {0xFF00E676, 0xFF00B0FF},
            {0xFFFF9500, 0xFFFF2D55},
            {0xFFFFEA00, 0xFF7C4DFF},
            {0xFFFF00B8, 0xFF000000},
            {0xFF00E5FF, 0xFF000000},
            {0xFF00E600, 0xFF000000},
            {0xFFFFD600, 0xFF000000},
            {0xFFFF5722, 0xFF000000},
            {0xFFFFFFFF, 0xFF40C4FF},
            {0xFF7C4DFF, 0xFF00E5FF}
    };

    // 12 single-color presets (3 columns x 4 rows).
    private static final int[][] PRESETS_1_COLOR = new int[][]{
            {0xFFFF0000},
            {0xFFFF7A00},
            {0xFFFFEA00},
            {0xFF00E600},
            {0xFF00E5FF},
            {0xFF0066FF},
            {0xFF7C4DFF},
            {0xFFFF00B8},
            {0xFFFF4081},
            {0xFF20C997},
            {0xFFFFFFFF},
            {0xFFFFAB40}
    };

    public boolean enabled;
    public int colorMode;
    public int presetIndex4;
    public int presetIndex3;
    public int presetIndex2;
    public int presetIndex1;
    @NonNull
    public final int[] customColors;
    public int lightSpeed;
    public int borderSize;
    public int topRadius;
    public int bottomRadius;
    @NonNull
    public RotationMode rotationMode;

    public LedLightConfig(
            boolean enabled,
            int colorMode,
            int presetIndex4,
            int presetIndex3,
            int presetIndex2,
            int presetIndex1,
            @Nullable int[] customColors,
            int lightSpeed,
            int borderSize,
            int topRadius,
            int bottomRadius,
            @Nullable RotationMode rotationMode) {
        this.enabled = enabled;
        this.colorMode = sanitizeColorMode(colorMode);
        this.presetIndex4 = clamp(presetIndex4, 0, PRESETS_4_COLORS.length - 1);
        this.presetIndex3 = clamp(presetIndex3, 0, PRESETS_3_COLORS.length - 1);
        this.presetIndex2 = clamp(presetIndex2, 0, PRESETS_2_COLORS.length - 1);
        this.presetIndex1 = clamp(presetIndex1, 0, PRESETS_1_COLOR.length - 1);
        this.customColors = new int[CUSTOM_SLOT_COUNT];
        for (int i = 0; i < CUSTOM_SLOT_COUNT; i++) {
            this.customColors[i] = (customColors != null && i < customColors.length)
                    ? customColors[i]
                    : DEFAULT_CUSTOM_COLORS[i];
        }
        this.lightSpeed = clamp(lightSpeed, MIN_SPEED, MAX_SPEED);
        this.borderSize = clamp(borderSize, MIN_BORDER_SIZE, MAX_BORDER_SIZE);
        this.topRadius = clamp(topRadius, MIN_RADIUS, MAX_RADIUS);
        this.bottomRadius = clamp(bottomRadius, MIN_RADIUS, MAX_RADIUS);
        this.rotationMode = rotationMode != null ? rotationMode : RotationMode.DEFAULT;
    }

    @NonNull
    public LedLightConfig copy() {
        return new LedLightConfig(
                enabled,
                colorMode,
                presetIndex4,
                presetIndex3,
                presetIndex2,
                presetIndex1,
                Arrays.copyOf(customColors, customColors.length),
                lightSpeed,
                borderSize,
                topRadius,
                bottomRadius,
                rotationMode);
    }

    /**
     * Returns the preset color combinations for the specified color count (4, 3, 2, or 1).
     */
    @NonNull
    public static int[][] getPresetsForMode(int mode) {
        switch (mode) {
            case COLOR_MODE_3:
                return PRESETS_3_COLORS;
            case COLOR_MODE_2:
                return PRESETS_2_COLORS;
            case COLOR_MODE_1:
                return PRESETS_1_COLOR;
            case COLOR_MODE_4:
            default:
                return PRESETS_4_COLORS;
        }
    }

    public int getSelectedPresetIndexForCurrentMode() {
        switch (colorMode) {
            case COLOR_MODE_3:
                return presetIndex3;
            case COLOR_MODE_2:
                return presetIndex2;
            case COLOR_MODE_1:
                return presetIndex1;
            case COLOR_MODE_4:
            default:
                return presetIndex4;
        }
    }

    public void setSelectedPresetIndexForCurrentMode(int index) {
        int[][] presets = getPresetsForMode(colorMode);
        int clamped = clamp(index, 0, presets.length - 1);
        switch (colorMode) {
            case COLOR_MODE_4:
                presetIndex4 = clamped;
                break;
            case COLOR_MODE_3:
                presetIndex3 = clamped;
                break;
            case COLOR_MODE_2:
                presetIndex2 = clamped;
                break;
            case COLOR_MODE_1:
                presetIndex1 = clamped;
                break;
            default:
                break;
        }
    }

    /**
     * Resolves the exact color array that should be rendered by {@code LedBorderView}.
     * Maps pure opaque black preset gaps to transparent so unlit segments blend naturally,
     * and expands single-color selections into a glowing pulse sequence so rotation remains visible.
     */
    @NonNull
    public int[] resolveAnimationColors() {
        int[] raw;
        if (colorMode == COLOR_MODE_CUSTOM) {
            raw = Arrays.copyOf(customColors, customColors.length);
        } else {
            int[][] presets = getPresetsForMode(colorMode);
            int idx = clamp(getSelectedPresetIndexForCurrentMode(), 0, presets.length - 1);
            raw = Arrays.copyOf(presets[idx], presets[idx].length);
        }

        if (raw.length == 1) {
            int primary = raw[0];
            int soft = Color.argb(
                    Math.round(Color.alpha(primary) * 0.22f),
                    Color.red(primary),
                    Color.green(primary),
                    Color.blue(primary));
            return new int[]{primary, soft, primary, soft};
        }

        int[] resolved = new int[raw.length];
        for (int i = 0; i < raw.length; i++) {
            resolved[i] = (raw[i] == 0xFF000000) ? Color.TRANSPARENT : raw[i];
        }
        return resolved;
    }

    public boolean configEquals(@Nullable LedLightConfig other) {
        if (other == null) {
            return false;
        }
        return enabled == other.enabled
                && colorMode == other.colorMode
                && presetIndex4 == other.presetIndex4
                && presetIndex3 == other.presetIndex3
                && presetIndex2 == other.presetIndex2
                && presetIndex1 == other.presetIndex1
                && lightSpeed == other.lightSpeed
                && borderSize == other.borderSize
                && topRadius == other.topRadius
                && bottomRadius == other.bottomRadius
                && rotationMode == other.rotationMode
                && Arrays.equals(customColors, other.customColors);
    }

    private static int sanitizeColorMode(int mode) {
        if (mode == COLOR_MODE_4
                || mode == COLOR_MODE_3
                || mode == COLOR_MODE_2
                || mode == COLOR_MODE_1
                || mode == COLOR_MODE_CUSTOM) {
            return mode;
        }
        return COLOR_MODE_4;
    }

    public static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    @ColorInt
    public int getCustomColor(int slotIndex) {
        int idx = clamp(slotIndex, 0, CUSTOM_SLOT_COUNT - 1);
        return customColors[idx];
    }

    public void setCustomColor(int slotIndex, @ColorInt int color) {
        int idx = clamp(slotIndex, 0, CUSTOM_SLOT_COUNT - 1);
        customColors[idx] = color;
    }
}
