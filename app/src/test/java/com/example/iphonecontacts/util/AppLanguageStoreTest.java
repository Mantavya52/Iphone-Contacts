package com.example.iphonecontacts.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

/**
 * Unit tests for {@link AppLanguageStore} language catalog integrity.
 */
public class AppLanguageStoreTest {

    @Test
    public void languages_containsFifteenUniqueEntriesStartingWithEnglish() {
        assertEquals(15, AppLanguageStore.LANGUAGES.length);
        assertEquals("en", AppLanguageStore.LANGUAGES[0].tag);
        assertEquals("English", AppLanguageStore.LANGUAGES[0].nativeName);

        Set<String> seenTags = new HashSet<>();
        for (AppLanguageStore.Language lang : AppLanguageStore.LANGUAGES) {
            assertFalse("Tag must not be blank", lang.tag.trim().isEmpty());
            assertFalse("Native name must not be blank", lang.nativeName.trim().isEmpty());
            assertNotEquals("Flag drawable must be assigned", 0, lang.flagRes);
            assertTrue("Duplicate tag: " + lang.tag, seenTags.add(lang.tag));
        }
    }
}
