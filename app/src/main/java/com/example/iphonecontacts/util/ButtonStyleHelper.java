package com.example.iphonecontacts.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.media.AudioManager;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.ColorInt;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;
import androidx.core.widget.ImageViewCompat;

import com.example.iphonecontacts.R;

/**
 * Central manager for customizable Call / Answer & Decline button styles.
 *
 * <p>Persistence: Reuses the app's single SharedPreferences store ({@link #PREFS_NAME},
 * {@code "iphone_contacts_prefs"}) under {@link #KEY_BUTTON_STYLE} so the user's chosen
 * button style survives app close, removal from recents, force-stop, and device reboot.
 */
public final class ButtonStyleHelper {

    /** Shared preference file reused across MainViewModel and ContactDetailActivity. */
    public static final String PREFS_NAME = "iphone_contacts_prefs";
    /** Preference key storing the persisted {@link ButtonStyle#id}. */
    public static final String KEY_BUTTON_STYLE = "button_style";
    /** Independent preference key storing the incoming call screen wallpaper identifier. */
    public static final String KEY_INCOMING_CALL_WALLPAPER = "incoming_call_wallpaper";
    /** Independent preference key storing the outgoing call screen wallpaper identifier. */
    public static final String KEY_OUTGOING_CALL_WALLPAPER = "outgoing_call_wallpaper";
    /** Preference key storing the user-selected app theme ("light" or "dark"). */
    public static final String KEY_THEME_MODE = "theme_mode";
    /** Preference key storing whether Flash on Call is enabled (boolean). */
    public static final String KEY_FLASH_ON_CALL = "flash_on_call";
    /** Preference key storing whether Flash in Silent Mode Only is enabled (boolean). */
    public static final String KEY_FLASH_IN_SILENT_MODE_ONLY = "flash_in_silent_mode_only";

    /** Preference key storing whether Flip to Silence is enabled (boolean). */
    public static final String KEY_FLIP_TO_SILENCE = "flip_to_silence";
    /** Preference key storing whether pressing power button ends active calls (boolean). */
    public static final String KEY_POWER_BUTTON_ENDS_CALL = "power_button_ends_call";
    /** Preference key storing whether the After-Call screen is enabled (boolean). */
    public static final String KEY_AFTER_CALL_ENABLED = "after_call_enabled";
    /** Preference keys storing LED Light Display customization inside the single shared prefs file. */
    public static final String KEY_LED_ENABLED = "led_light_enabled";
    public static final String KEY_LED_COLOR_MODE = "led_color_mode";
    public static final String KEY_LED_PRESET_INDEX_4 = "led_preset_idx_4";
    public static final String KEY_LED_PRESET_INDEX_3 = "led_preset_idx_3";
    public static final String KEY_LED_PRESET_INDEX_2 = "led_preset_idx_2";
    public static final String KEY_LED_PRESET_INDEX_1 = "led_preset_idx_1";
    public static final String KEY_LED_CUSTOM_COLOR_1 = "led_custom_color_1";
    public static final String KEY_LED_CUSTOM_COLOR_2 = "led_custom_color_2";
    public static final String KEY_LED_CUSTOM_COLOR_3 = "led_custom_color_3";
    public static final String KEY_LED_SPEED = "led_light_speed";
    public static final String KEY_LED_BORDER_SIZE = "led_border_size";
    public static final String KEY_LED_TOP_RADIUS = "led_top_radius";
    public static final String KEY_LED_BOTTOM_RADIUS = "led_bottom_radius";
    public static final String KEY_LED_ROTATION = "led_light_rotation";
    /** Preference keys storing Customize Call -> Caller Display Info configuration. */
    public static final String KEY_CALLER_DISPLAY_STYLE = "caller_display_style";
    public static final String KEY_CALLER_DISPLAY_SHOW_PHOTO = "caller_display_show_photo";
    public static final String KEY_CALLER_DISPLAY_SHOW_NUMBER = "caller_display_show_number";
    public static final String KEY_CALLER_DISPLAY_SHOW_SIM = "caller_display_show_sim";
    /** Preference keys storing Customize Call -> Caller Buttons configuration. */
    public static final String KEY_CALLER_BUTTONS_STYLE = "caller_buttons_style";
    public static final String KEY_CALLER_BUTTONS_LED_BORDER = "caller_buttons_led_border";
    /** Preference key storing the user-selected Call Theme identifier. */
    public static final String KEY_CALL_THEME = "call_theme";
    /** Persisted value representing Light Mode. */
    public static final String THEME_MODE_LIGHT = "light";
    /** Persisted value representing Dark Mode. */
    public static final String THEME_MODE_DARK = "dark";

    /**
     * All available button styles: the existing Liquid Glass default plus all 7 reference styles.
     */
    public enum ButtonStyle {
        DEFAULT("default", R.string.button_style_default, 0, 0),
        SLIDE_TO_ANSWER("slide_to_answer", R.string.button_style_slide_to_answer, 0, 0),
        CYBER_GLOW(
                "cyber_glow",
                R.string.button_style_cyber_glow,
                R.drawable.btn_style_cyber_accept,
                R.drawable.btn_style_cyber_decline),
        CLASSIC_GRADIENT(
                "classic_gradient",
                R.string.button_style_classic_gradient,
                R.drawable.btn_style_gradient_accept,
                R.drawable.btn_style_gradient_decline),
        OCEAN_ECHO(
                "ocean_echo",
                R.string.button_style_ocean_echo,
                R.drawable.btn_style_ocean_accept,
                R.drawable.btn_style_ocean_decline),
        GLASS_OUTLINE(
                "glass_outline",
                R.string.button_style_glass_outline,
                R.drawable.btn_style_outline_accept,
                R.drawable.btn_style_outline_decline),
        EMOJI_MOOD(
                "emoji_mood",
                R.string.button_style_emoji_mood,
                R.drawable.btn_style_emoji_accept,
                R.drawable.btn_style_emoji_decline),
        HEXAGON_FADE(
                "hexagon_fade",
                R.string.button_style_hexagon_fade,
                R.drawable.btn_style_hexagon_accept,
                R.drawable.btn_style_hexagon_decline),
        SQUIRCLE_OUTLINE(
                "squircle_outline",
                R.string.button_style_squircle_outline,
                R.drawable.btn_style_squircle_accept,
                R.drawable.btn_style_squircle_decline);

        @NonNull
        public final String id;
        @StringRes
        public final int titleRes;
        @DrawableRes
        public final int acceptDrawableRes;
        @DrawableRes
        public final int declineDrawableRes;

        ButtonStyle(
                @NonNull String id,
                @StringRes int titleRes,
                @DrawableRes int acceptDrawableRes,
                @DrawableRes int declineDrawableRes) {
            this.id = id;
            this.titleRes = titleRes;
            this.acceptDrawableRes = acceptDrawableRes;
            this.declineDrawableRes = declineDrawableRes;
        }

        @NonNull
        public static ButtonStyle fromId(@Nullable String id) {
            if (TextUtils.isEmpty(id)) {
                return DEFAULT;
            }
            for (ButtonStyle style : values()) {
                if (style.id.equals(id)) {
                    return style;
                }
            }
            return DEFAULT;
        }
    }

    private ButtonStyleHelper() {
    }

    /**
     * Retrieves the permanently saved button style from SharedPreferences.
     * Falls back to {@link ButtonStyle#DEFAULT} only if no style has ever been saved.
     */
    @NonNull
    public static ButtonStyle getSavedStyle(@NonNull Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String savedId = prefs.getString(KEY_BUTTON_STYLE, ButtonStyle.DEFAULT.id);
        return ButtonStyle.fromId(savedId);
    }

    /**
     * Saves the chosen button style synchronously to SharedPreferences so it persists
     * across app closure, swipe-away from recents, force-stop, and device restarts.
     */
    public static void saveSelectedStyle(@NonNull Context context, @NonNull ButtonStyle style) {
        savePreference(context, KEY_BUTTON_STYLE, style.id);
    }

    /**
     * Retrieves the saved incoming or outgoing call wallpaper identifier from the existing
     * SharedPreferences store ({@link #PREFS_NAME}). Returns empty string if unset.
     */
    @NonNull
    public static String getSavedWallpaperId(@NonNull Context context, boolean incomingCall) {
        String key = incomingCall ? KEY_INCOMING_CALL_WALLPAPER : KEY_OUTGOING_CALL_WALLPAPER;
        return getSavedPreference(context, key, "");
    }

    /**
     * Persists the selected wallpaper identifier independently for incoming or outgoing calls
     * into the existing SharedPreferences store ({@link #PREFS_NAME}) using synchronous commit.
     */
    public static void saveSelectedWallpaperId(
            @NonNull Context context,
            boolean incomingCall,
            @NonNull String wallpaperId) {
        String key = incomingCall ? KEY_INCOMING_CALL_WALLPAPER : KEY_OUTGOING_CALL_WALLPAPER;
        savePreference(context, key, wallpaperId);
    }

    /**
     * Retrieves the saved Call Theme identifier from the existing SharedPreferences store
     * ({@link #PREFS_NAME}). Returns empty string if unset (which maps to Default).
     */
    @NonNull
    public static String getSavedCallThemeId(@NonNull Context context) {
        return getSavedPreference(context, KEY_CALL_THEME, "");
    }

    /**
     * Persists the selected Call Theme identifier synchronously into the existing
     * SharedPreferences store ({@link #PREFS_NAME}).
     */
    public static void saveSelectedCallThemeId(
            @NonNull Context context,
            @NonNull String callThemeId) {
        savePreference(context, KEY_CALL_THEME, callThemeId);
    }

    /**
     * Retrieves the saved theme mode ("light" or "dark") from the existing SharedPreferences
     * store ({@link #PREFS_NAME}). Returns an empty string when no theme preference has been
     * saved yet so the app preserves its default follow-system theme behavior.
     */
    @NonNull
    public static String getSavedThemeMode(@NonNull Context context) {
        return getSavedPreference(context, KEY_THEME_MODE, "");
    }

    /**
     * Persists the selected theme mode ("light" or "dark") synchronously into the existing
     * SharedPreferences store ({@link #PREFS_NAME}) so it survives app closure, removal from
     * recents, force-stop, and device reboot.
     */
    public static void saveThemeMode(@NonNull Context context, @NonNull String themeMode) {
        savePreference(context, KEY_THEME_MODE, themeMode);
    }

    /**
     * Returns whether Dark Mode is currently active, checking the saved SharedPreferences
     * theme first and falling back to the active system configuration when unset.
     */
    public static boolean isDarkThemeActive(@NonNull Context context) {
        String savedTheme = getSavedThemeMode(context);
        if (THEME_MODE_DARK.equals(savedTheme)) {
            return true;
        }
        if (THEME_MODE_LIGHT.equals(savedTheme)) {
            return false;
        }
        int nightModeFlags = context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;
        return nightModeFlags == Configuration.UI_MODE_NIGHT_YES;
    }

    /**
     * Retrieves the saved theme from SharedPreferences and applies it globally via
     * {@link AppCompatDelegate#setDefaultNightMode(int)}. Preserves the default
     * follow-system behavior when no preference has been stored yet.
     */
    public static void applySavedTheme(@NonNull Context context) {
        String savedTheme = getSavedThemeMode(context);
        int targetNightMode;
        if (THEME_MODE_DARK.equals(savedTheme)) {
            targetNightMode = AppCompatDelegate.MODE_NIGHT_YES;
        } else if (THEME_MODE_LIGHT.equals(savedTheme)) {
            targetNightMode = AppCompatDelegate.MODE_NIGHT_NO;
        } else {
            targetNightMode = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
        }
        if (AppCompatDelegate.getDefaultNightMode() != targetNightMode) {
            AppCompatDelegate.setDefaultNightMode(targetNightMode);
        }
    }

    /**
     * Retrieves whether Flash on Call is enabled from the existing SharedPreferences store
     * ({@link #PREFS_NAME}). Preserves the default disabled (OFF) behavior when no preference
     * has ever been saved without writing to SharedPreferences.
     */
    public static boolean isFlashOnCallEnabled(@NonNull Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getBoolean(KEY_FLASH_ON_CALL, false);
    }

    /**
     * Persists the Flash on Call ON/OFF state synchronously into the existing SharedPreferences
     * store ({@link #PREFS_NAME}) so it survives app closure, removal from recents, force-stop,
     * and device reboot.
     */
    public static void setFlashOnCallEnabled(@NonNull Context context, boolean enabled) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putBoolean(KEY_FLASH_ON_CALL, enabled).commit();
    }

    /**
     * Retrieves whether Flash in Silent Mode Only is enabled from the existing SharedPreferences
     * store ({@link #PREFS_NAME}). Defaults to OFF when no preference has been saved yet.
     */
    public static boolean isFlashInSilentModeOnlyEnabled(@NonNull Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getBoolean(KEY_FLASH_IN_SILENT_MODE_ONLY, false);
    }

    /**
     * Persists the Flash in Silent Mode Only ON/OFF state synchronously into
     * {@link #PREFS_NAME}.
     */
    public static void setFlashInSilentModeOnlyEnabled(@NonNull Context context, boolean enabled) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putBoolean(KEY_FLASH_IN_SILENT_MODE_ONLY, enabled).commit();
    }

    /**
     * Returns whether an incoming call should blink the camera flash given the saved flash toggles
     * and the device's current {@link AudioManager#getRingerMode()}.
     */
    public static boolean shouldFlashOnCall(@NonNull Context context) {
        Context app = context.getApplicationContext();
        boolean flashOnCall = isFlashOnCallEnabled(app);
        boolean flashSilentOnly = isFlashInSilentModeOnlyEnabled(app);
        if (flashOnCall) {
            return true;
        }
        if (!flashSilentOnly) {
            return false;
        }
        AudioManager audio = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
        int ringerMode = audio != null ? audio.getRingerMode() : AudioManager.RINGER_MODE_NORMAL;
        return shouldFlashForRingerMode(false, true, ringerMode);
    }

    /**
     * Evaluates whether flash should activate for the supplied toggle states and ringer mode.
     *
     * <p>"Flash on Call" applies across all ringer modes; "Flash in Silent Mode Only" operates
     * independently and triggers only when the device is in {@link AudioManager#RINGER_MODE_SILENT}
     * or {@link AudioManager#RINGER_MODE_VIBRATE}.
     */
    public static boolean shouldFlashForRingerMode(
            boolean flashOnCallEnabled,
            boolean flashSilentOnlyEnabled,
            int ringerMode) {
        if (flashOnCallEnabled) {
            return true;
        }
        if (!flashSilentOnlyEnabled) {
            return false;
        }
        return ringerMode == AudioManager.RINGER_MODE_SILENT
                || ringerMode == AudioManager.RINGER_MODE_VIBRATE;
    }

    /** Returns whether Flip to Silence is enabled (default OFF). */
    public static boolean isFlipToSilenceEnabled(@NonNull Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_FLIP_TO_SILENCE, false);
    }

    /** Persists the Flip to Silence ON/OFF state. */
    public static void setFlipToSilenceEnabled(@NonNull Context context, boolean enabled) {
        context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_FLIP_TO_SILENCE, enabled).commit();
    }

    /** Returns whether "Press power button to end calls" is enabled (default OFF). */
    public static boolean isPowerButtonEndsCallEnabled(@NonNull Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_POWER_BUTTON_ENDS_CALL, false);
    }

    /** Persists the "Press power button to end calls" ON/OFF state. */
    public static void setPowerButtonEndsCallEnabled(@NonNull Context context, boolean enabled) {
        context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_POWER_BUTTON_ENDS_CALL, enabled).commit();
    }

    /** Returns whether the After-Call screen is enabled (default ON). */
    public static boolean isAfterCallEnabled(@NonNull Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_AFTER_CALL_ENABLED, true);
    }

    /** Persists the After-Call screen ON/OFF state synchronously. */
    public static void setAfterCallEnabled(@NonNull Context context, boolean enabled) {
        context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_AFTER_CALL_ENABLED, enabled).commit();
    }

    /**
     * Returns whether LED Light Display is enabled from the existing SharedPreferences store.
     */
    public static boolean isLedLightEnabled(@NonNull Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getBoolean(KEY_LED_ENABLED, false);
    }

    /**
     * Retrieves the complete {@link LedLightConfig} from the existing SharedPreferences store
     * ({@link #PREFS_NAME}), falling back to sensible defaults when no values are saved yet.
     */
    @NonNull
    public static LedLightConfig getLedLightConfig(@NonNull Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        boolean enabled = prefs.getBoolean(KEY_LED_ENABLED, false);
        int colorMode = prefs.getInt(KEY_LED_COLOR_MODE, LedLightConfig.COLOR_MODE_4);
        int preset4 = prefs.getInt(KEY_LED_PRESET_INDEX_4, LedLightConfig.DEFAULT_PRESET_INDEX_4);
        int preset3 = prefs.getInt(KEY_LED_PRESET_INDEX_3, LedLightConfig.DEFAULT_PRESET_INDEX_OTHER);
        int preset2 = prefs.getInt(KEY_LED_PRESET_INDEX_2, LedLightConfig.DEFAULT_PRESET_INDEX_OTHER);
        int preset1 = prefs.getInt(KEY_LED_PRESET_INDEX_1, LedLightConfig.DEFAULT_PRESET_INDEX_OTHER);
        int[] customColors = new int[]{
                prefs.getInt(KEY_LED_CUSTOM_COLOR_1, LedLightConfig.DEFAULT_CUSTOM_COLORS[0]),
                prefs.getInt(KEY_LED_CUSTOM_COLOR_2, LedLightConfig.DEFAULT_CUSTOM_COLORS[1]),
                prefs.getInt(KEY_LED_CUSTOM_COLOR_3, LedLightConfig.DEFAULT_CUSTOM_COLORS[2])
        };
        int speed = prefs.getInt(KEY_LED_SPEED, LedLightConfig.DEFAULT_SPEED);
        int borderSize = prefs.getInt(KEY_LED_BORDER_SIZE, LedLightConfig.DEFAULT_BORDER_SIZE);
        int topRadius = prefs.getInt(KEY_LED_TOP_RADIUS, LedLightConfig.DEFAULT_TOP_RADIUS);
        int bottomRadius = prefs.getInt(KEY_LED_BOTTOM_RADIUS, LedLightConfig.DEFAULT_BOTTOM_RADIUS);
        LedLightConfig.RotationMode rotation = LedLightConfig.RotationMode.fromId(
                prefs.getString(KEY_LED_ROTATION, LedLightConfig.RotationMode.DEFAULT.id));

        return new LedLightConfig(
                enabled,
                colorMode,
                preset4,
                preset3,
                preset2,
                preset1,
                customColors,
                speed,
                borderSize,
                topRadius,
                bottomRadius,
                rotation);
    }

    /**
     * Persists all LED Light Display customization settings atomically and synchronously into
     * the existing SharedPreferences store ({@link #PREFS_NAME}).
     */
    public static void saveLedLightConfig(
            @NonNull Context context,
            @NonNull LedLightConfig config) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit()
                .putBoolean(KEY_LED_ENABLED, config.enabled)
                .putInt(KEY_LED_COLOR_MODE, config.colorMode)
                .putInt(KEY_LED_PRESET_INDEX_4, config.presetIndex4)
                .putInt(KEY_LED_PRESET_INDEX_3, config.presetIndex3)
                .putInt(KEY_LED_PRESET_INDEX_2, config.presetIndex2)
                .putInt(KEY_LED_PRESET_INDEX_1, config.presetIndex1)
                .putInt(KEY_LED_CUSTOM_COLOR_1, config.getCustomColor(0))
                .putInt(KEY_LED_CUSTOM_COLOR_2, config.getCustomColor(1))
                .putInt(KEY_LED_CUSTOM_COLOR_3, config.getCustomColor(2))
                .putInt(KEY_LED_SPEED, config.lightSpeed)
                .putInt(KEY_LED_BORDER_SIZE, config.borderSize)
                .putInt(KEY_LED_TOP_RADIUS, config.topRadius)
                .putInt(KEY_LED_BOTTOM_RADIUS, config.bottomRadius)
                .putString(KEY_LED_ROTATION, config.rotationMode.id)
                .commit();
    }

    /**
     * Retrieves the persisted {@link CallerDisplayConfig} from the existing SharedPreferences
     * store ({@link #PREFS_NAME}), defaulting to {@link CallerDisplayConfig.DisplayStyle#APPLE}
     * (the app's default UI) when no preference has been saved yet.
     */
    @NonNull
    public static CallerDisplayConfig getCallerDisplayConfig(@NonNull Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        CallerDisplayConfig.DisplayStyle style = CallerDisplayConfig.DisplayStyle.fromId(
                prefs.getString(KEY_CALLER_DISPLAY_STYLE, CallerDisplayConfig.DisplayStyle.APPLE.id));
        boolean showPhoto = prefs.getBoolean(KEY_CALLER_DISPLAY_SHOW_PHOTO, style.defaultShowPhoto);
        boolean showNumber = prefs.getBoolean(KEY_CALLER_DISPLAY_SHOW_NUMBER, style.defaultShowNumber);
        boolean showSim = prefs.getBoolean(KEY_CALLER_DISPLAY_SHOW_SIM, style.defaultShowSim);
        return new CallerDisplayConfig(style, showPhoto, showNumber, showSim);
    }

    /**
     * Persists the {@link CallerDisplayConfig} atomically and synchronously into the existing
     * SharedPreferences store ({@link #PREFS_NAME}).
     */
    public static void saveCallerDisplayConfig(
            @NonNull Context context,
            @NonNull CallerDisplayConfig config) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit()
                .putString(KEY_CALLER_DISPLAY_STYLE, config.style.id)
                .putBoolean(KEY_CALLER_DISPLAY_SHOW_PHOTO, config.showPhoto)
                .putBoolean(KEY_CALLER_DISPLAY_SHOW_NUMBER, config.showNumber)
                .putBoolean(KEY_CALLER_DISPLAY_SHOW_SIM, config.showSim)
                .commit();
    }

    /**
     * Retrieves the persisted {@link CallerButtonsConfig} from the existing SharedPreferences
     * store ({@link #PREFS_NAME}), defaulting to {@link CallerButtonsConfig.ButtonLayoutStyle#DEFAULT}
     * with LED border animation OFF when no preference has been saved yet.
     */
    @NonNull
    public static CallerButtonsConfig getCallerButtonsConfig(@NonNull Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        CallerButtonsConfig.ButtonLayoutStyle style = CallerButtonsConfig.ButtonLayoutStyle.fromId(
                prefs.getString(KEY_CALLER_BUTTONS_STYLE, CallerButtonsConfig.ButtonLayoutStyle.DEFAULT.id));
        boolean ledBorder = prefs.getBoolean(KEY_CALLER_BUTTONS_LED_BORDER, false);
        return new CallerButtonsConfig(style, ledBorder);
    }

    /**
     * Persists the {@link CallerButtonsConfig} atomically and synchronously into the existing
     * SharedPreferences store ({@link #PREFS_NAME}).
     */
    public static void saveCallerButtonsConfig(
            @NonNull Context context,
            @NonNull CallerButtonsConfig config) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit()
                .putString(KEY_CALLER_BUTTONS_STYLE, config.style.id)
                .putBoolean(KEY_CALLER_BUTTONS_LED_BORDER, config.ledBorderEnabled)
                .commit();
    }

    @NonNull
    private static String getSavedPreference(
            @NonNull Context context,
            @NonNull String key,
            @NonNull String defaultValue) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String value = prefs.getString(key, defaultValue);
        return value != null ? value : defaultValue;
    }

    private static void savePreference(
            @NonNull Context context,
            @NonNull String key,
            @NonNull String value) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(key, value).commit();
    }

    /**
     * Applies the active {@link ButtonStyle} to a call button container + inner ImageView.
     * For {@link ButtonStyle#DEFAULT}, restores the caller's original Liquid Glass background,
     * elevation, icon size, drawable, and tint. For any custom reference style, renders the
     * full-bleed button artwork cleanly without extra container borders or tinting.
     */
    public static void applyCallButtonStyle(
            @Nullable FrameLayout container,
            @Nullable ImageView iconView,
            @Nullable ButtonStyle style,
            @DrawableRes int defaultBgRes,
            @DrawableRes int defaultIconRes,
            int defaultIconSizeDp,
            @ColorInt int defaultIconTintColor,
            float defaultElevationDp) {
        if (container == null || iconView == null) {
            return;
        }
        ButtonStyle resolved = style != null ? style : ButtonStyle.DEFAULT;
        float density = container.getResources().getDisplayMetrics().density;

        if (resolved == ButtonStyle.DEFAULT || resolved.acceptDrawableRes == 0) {
            container.setBackgroundResource(defaultBgRes);
            container.setElevation(defaultElevationDp * density);

            int iconSizePx = Math.round(defaultIconSizeDp * density);
            FrameLayout.LayoutParams lp = ensureFrameLayoutParams(iconView);
            if (lp.width != iconSizePx || lp.height != iconSizePx || lp.gravity != Gravity.CENTER) {
                lp.width = iconSizePx;
                lp.height = iconSizePx;
                lp.gravity = Gravity.CENTER;
                iconView.setLayoutParams(lp);
            }
            iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iconView.setImageResource(defaultIconRes);
            ImageViewCompat.setImageTintList(iconView, ColorStateList.valueOf(defaultIconTintColor));
            return;
        }

        // Custom reference style: render full-size button artwork directly inside the container.
        container.setBackground(null);
        container.setElevation(0f);

        FrameLayout.LayoutParams lp = ensureFrameLayoutParams(iconView);
        if (lp.width != ViewGroup.LayoutParams.MATCH_PARENT
                || lp.height != ViewGroup.LayoutParams.MATCH_PARENT
                || lp.gravity != Gravity.CENTER) {
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
            lp.gravity = Gravity.CENTER;
            iconView.setLayoutParams(lp);
        }
        iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        ImageViewCompat.setImageTintList(iconView, null);
        iconView.setImageResource(resolved.acceptDrawableRes);
    }

    /**
     * Applies both Accept and Decline button visuals for preview cards and the Style Preview screen.
     */
    public static void applyPreviewButtonPair(
            @Nullable FrameLayout acceptContainer,
            @Nullable ImageView acceptIcon,
            @Nullable FrameLayout declineContainer,
            @Nullable ImageView declineIcon,
            @NonNull ButtonStyle style,
            int defaultIconSizeDp,
            float defaultElevationDp) {
        if (acceptContainer != null && acceptIcon != null) {
            int white = ContextCompat.getColor(acceptContainer.getContext(), R.color.white);
            applyCallButtonStyle(
                    acceptContainer,
                    acceptIcon,
                    style == ButtonStyle.SLIDE_TO_ANSWER ? ButtonStyle.DEFAULT : style,
                    R.drawable.bg_call_green_circle,
                    R.drawable.ic_phone,
                    defaultIconSizeDp,
                    white,
                    defaultElevationDp);
        }
        if (declineContainer != null && declineIcon != null) {
            applyEndCallButtonStyle(
                    declineContainer,
                    declineIcon,
                    style,
                    defaultIconSizeDp,
                    defaultElevationDp);
        }
    }

    /**
     * Applies the active style's Decline / End button to an incoming-call Decline button
     * or an ongoing-call End button.
     */
    public static void applyEndCallButtonStyle(
            @Nullable FrameLayout container,
            @Nullable ImageView iconView,
            @Nullable ButtonStyle style,
            int defaultIconSizeDp,
            float defaultElevationDp) {
        if (container == null || iconView == null) {
            return;
        }
        ButtonStyle resolved = style != null ? style : ButtonStyle.DEFAULT;
        int white = ContextCompat.getColor(container.getContext(), R.color.white);
        int customRes = (resolved == ButtonStyle.DEFAULT || resolved == ButtonStyle.SLIDE_TO_ANSWER)
                ? 0
                : resolved.declineDrawableRes;
        applyButtonVariant(
                container,
                iconView,
                customRes,
                R.drawable.bg_glass_red_circle,
                R.drawable.ic_phone_decline,
                defaultIconSizeDp,
                white,
                defaultElevationDp);
    }

    private static void applyButtonVariant(
            @NonNull FrameLayout container,
            @NonNull ImageView iconView,
            @DrawableRes int customDrawableRes,
            @DrawableRes int defaultBgRes,
            @DrawableRes int defaultIconRes,
            int defaultIconSizeDp,
            @ColorInt int defaultIconTintColor,
            float defaultElevationDp) {
        float density = container.getResources().getDisplayMetrics().density;
        if (customDrawableRes == 0) {
            container.setBackgroundResource(defaultBgRes);
            container.setElevation(defaultElevationDp * density);

            int iconSizePx = Math.round(defaultIconSizeDp * density);
            FrameLayout.LayoutParams lp = ensureFrameLayoutParams(iconView);
            if (lp.width != iconSizePx || lp.height != iconSizePx || lp.gravity != Gravity.CENTER) {
                lp.width = iconSizePx;
                lp.height = iconSizePx;
                lp.gravity = Gravity.CENTER;
                iconView.setLayoutParams(lp);
            }
            iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iconView.setImageResource(defaultIconRes);
            ImageViewCompat.setImageTintList(iconView, ColorStateList.valueOf(defaultIconTintColor));
            return;
        }

        container.setBackground(null);
        container.setElevation(0f);

        FrameLayout.LayoutParams lp = ensureFrameLayoutParams(iconView);
        if (lp.width != ViewGroup.LayoutParams.MATCH_PARENT
                || lp.height != ViewGroup.LayoutParams.MATCH_PARENT
                || lp.gravity != Gravity.CENTER) {
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
            lp.gravity = Gravity.CENTER;
            iconView.setLayoutParams(lp);
        }
        iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        ImageViewCompat.setImageTintList(iconView, null);
        iconView.setImageResource(customDrawableRes);
    }

    @NonNull
    private static FrameLayout.LayoutParams ensureFrameLayoutParams(@NonNull ImageView iconView) {
        ViewGroup.LayoutParams raw = iconView.getLayoutParams();
        if (raw instanceof FrameLayout.LayoutParams) {
            return (FrameLayout.LayoutParams) raw;
        }
        return new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER);
    }
}
