package com.example.iphonecontacts.util;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.example.iphonecontacts.R;

/**
 * Switches the launcher icon by enabling exactly one of the {@code <activity-alias>} entries
 * declared in the manifest (each alias points at MainActivity and carries its own icon).
 */
public final class AppIconHelper {

    private static final String ALIAS_PACKAGE = "com.example.iphonecontacts.";

    private AppIconHelper() {
    }

    public enum AppIcon {
        GLOSSY("glossy", R.string.app_icon_glossy, R.drawable.glossy_icon, "LauncherGlossy"),
        CONTACTS("contacts", R.string.app_icon_contacts, R.drawable.app_icon, "LauncherContacts"),
        SUNSET("sunset", R.string.app_icon_sunset, R.drawable.ic_app_icon_sunset, "LauncherSunset"),
        EMERALD("emerald", R.string.app_icon_emerald, R.drawable.ic_app_icon_emerald, "LauncherEmerald"),
        MIDNIGHT("midnight", R.string.app_icon_midnight, R.drawable.ic_app_icon_midnight, "LauncherMidnight");

        /** Icon enabled in the manifest by default. */
        public static final AppIcon DEFAULT = GLOSSY;

        public final String id;
        @StringRes
        public final int titleRes;
        @DrawableRes
        public final int drawableRes;
        final String aliasName;

        AppIcon(String id, @StringRes int titleRes, @DrawableRes int drawableRes, String aliasName) {
            this.id = id;
            this.titleRes = titleRes;
            this.drawableRes = drawableRes;
            this.aliasName = aliasName;
        }

        @NonNull
        public static AppIcon fromId(@Nullable String id) {
            for (AppIcon icon : values()) {
                if (icon.id.equals(id)) {
                    return icon;
                }
            }
            return DEFAULT;
        }
    }

    private static ComponentName component(Context context, AppIcon icon) {
        return new ComponentName(context.getPackageName(), ALIAS_PACKAGE + icon.aliasName);
    }

    /** The icon currently enabled as the launcher entry. */
    @NonNull
    public static AppIcon getCurrent(@NonNull Context context) {
        PackageManager pm = context.getPackageManager();
        for (AppIcon icon : AppIcon.values()) {
            int state = pm.getComponentEnabledSetting(component(context, icon));
            if (state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
                return icon;
            }
        }
        // No explicit choice yet: the manifest default alias is the active one.
        return AppIcon.DEFAULT;
    }

    /** Enables the chosen alias first, then disables the others, without killing the app. */
    public static void apply(@NonNull Context context, @NonNull AppIcon selected) {
        PackageManager pm = context.getPackageManager();
        pm.setComponentEnabledSetting(component(context, selected),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP);
        for (AppIcon icon : AppIcon.values()) {
            if (icon != selected) {
                pm.setComponentEnabledSetting(component(context, icon),
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
            }
        }
    }
}
