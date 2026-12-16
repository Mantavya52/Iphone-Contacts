package com.example.iphonecontacts.util;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;

import com.example.iphonecontacts.R;

import java.util.Locale;

/**
 * Per-app language support built on AppCompat's application-locale API. The choice is persisted
 * by the framework on Android 13+ and by AppCompat's metadata-holder service on older versions,
 * so the selected language survives restarts. Contact names are user data and never translated.
 */
public final class AppLanguageStore {

    private static final String KEY_LANGUAGE_ONBOARDING_DONE = "language_onboarding_done";

    /** A language the app is translated into. {@code tag} is a BCP-47 tag; names are endonyms. */
    public static final class Language {
        public final String tag;
        public final String nativeName;
        @DrawableRes
        public final int flagRes;

        Language(String tag, String nativeName, @DrawableRes int flagRes) {
            this.tag = tag;
            this.nativeName = nativeName;
            this.flagRes = flagRes;
        }
    }

    /** Top 15 languages offered by the app (keep in sync with res/xml/locales_config.xml). */
    public static final Language[] LANGUAGES = {
            new Language("en", "English", R.drawable.ic_flag_us),
            new Language("zh-CN", "中文（简体）", R.drawable.ic_flag_cn),
            new Language("hi", "हिन्दी", R.drawable.ic_flag_in),
            new Language("es", "Español", R.drawable.ic_flag_es),
            new Language("fr", "Français", R.drawable.ic_flag_fr),
            new Language("ar", "العربية", R.drawable.ic_flag_ae),
            new Language("bn", "বাংলা", R.drawable.ic_flag_bd),
            new Language("pt", "Português", R.drawable.ic_flag_pt),
            new Language("ru", "Русский", R.drawable.ic_flag_ru),
            new Language("ja", "日本語", R.drawable.ic_flag_jp),
            new Language("de", "Deutsch", R.drawable.ic_flag_de),
            new Language("ko", "한국어", R.drawable.ic_flag_kr),
            new Language("tr", "Türkçe", R.drawable.ic_flag_tr),
            new Language("it", "Italiano", R.drawable.ic_flag_it),
            new Language("id", "Bahasa Indonesia", R.drawable.ic_flag_id),
    };

    private AppLanguageStore() {
    }

    /** Returns the index in {@link #LANGUAGES} of the selected language, or -1 for system default. */
    public static int getSelectedIndex() {
        LocaleListCompat locales = AppCompatDelegate.getApplicationLocales();
        if (locales.isEmpty() || locales.get(0) == null) {
            return -1;
        }
        Locale selected = locales.get(0);
        String lang = selected.getLanguage();
        // Legacy ISO code for Indonesian.
        if ("in".equals(lang)) {
            lang = "id";
        }
        for (int i = 0; i < LANGUAGES.length; i++) {
            Locale candidate = Locale.forLanguageTag(LANGUAGES[i].tag);
            if (candidate.getLanguage().equals(lang)) {
                return i;
            }
        }
        return -1;
    }

    /** Applies the language at {@code index} (or the system default when -1) and recreates UI. */
    public static void apply(int index) {
        LocaleListCompat list = index < 0 || index >= LANGUAGES.length
                ? LocaleListCompat.getEmptyLocaleList()
                : LocaleListCompat.forLanguageTags(LANGUAGES[index].tag);
        AppCompatDelegate.setApplicationLocales(list);
    }

    @NonNull
    public static String getSelectedLabel(@NonNull Context context) {
        int index = getSelectedIndex();
        return index < 0
                ? context.getString(R.string.language_system_default)
                : LANGUAGES[index].nativeName;
    }

    /** Returns whether the first-launch language onboarding screen has already been completed. */
    public static boolean isOnboardingCompleted(@NonNull Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(ButtonStyleHelper.PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getBoolean(KEY_LANGUAGE_ONBOARDING_DONE, false);
    }

    /** Persists synchronously that first-launch language onboarding is completed. */
    public static void markOnboardingCompleted(@NonNull Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(ButtonStyleHelper.PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putBoolean(KEY_LANGUAGE_ONBOARDING_DONE, true).commit();
    }
}
