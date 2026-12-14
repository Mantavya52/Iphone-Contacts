package com.example.iphonecontacts.util;

import android.content.Context;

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

    /** A language the app is translated into. {@code tag} is a BCP-47 tag; names are endonyms. */
    public static final class Language {
        public final String tag;
        public final String nativeName;

        Language(String tag, String nativeName) {
            this.tag = tag;
            this.nativeName = nativeName;
        }
    }

    /** Top 15 languages offered by the app (keep in sync with res/xml/locales_config.xml). */
    public static final Language[] LANGUAGES = {
            new Language("en", "English"),
            new Language("zh-CN", "中文（简体）"),
            new Language("hi", "हिन्दी"),
            new Language("es", "Español"),
            new Language("fr", "Français"),
            new Language("ar", "العربية"),
            new Language("bn", "বাংলা"),
            new Language("pt", "Português"),
            new Language("ru", "Русский"),
            new Language("ja", "日本語"),
            new Language("de", "Deutsch"),
            new Language("ko", "한국어"),
            new Language("tr", "Türkçe"),
            new Language("it", "Italiano"),
            new Language("id", "Bahasa Indonesia"),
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
}
