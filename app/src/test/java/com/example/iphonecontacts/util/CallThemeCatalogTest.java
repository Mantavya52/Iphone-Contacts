package com.example.iphonecontacts.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.iphonecontacts.util.CallThemeCatalog.CallThemeOption;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

/**
 * Unit tests for {@link CallThemeCatalog} option mapping and metadata integrity.
 */
public class CallThemeCatalogTest {

    @Test
    public void fromId_returnsExpectedThemeOrDefaultFallback() {
        assertEquals(CallThemeOption.DEFAULT, CallThemeOption.fromId(null));
        assertEquals(CallThemeOption.DEFAULT, CallThemeOption.fromId(""));
        assertEquals(CallThemeOption.DEFAULT, CallThemeOption.fromId("unknown_theme"));

        for (CallThemeOption option : CallThemeOption.values()) {
            assertEquals(option, CallThemeOption.fromId(option.id));
        }
    }

    @Test
    public void customThemes_haveUniqueIdsAndFallbackAvatars() {
        Set<String> seenIds = new HashSet<>();
        assertFalse(CallThemeOption.DEFAULT.isCustomTheme());
        for (CallThemeOption option : CallThemeOption.values()) {
            assertTrue("Duplicate id: " + option.id, seenIds.add(option.id));
            assertTrue(option.titleRes != 0);
            if (option.isCustomTheme()
                    && option != CallThemeOption.NEON_CYBER
                    && option != CallThemeOption.AMOLED_PURE) {
                assertTrue("Missing fallback avatar for " + option.id, option.fallbackAvatarRes != 0);
            }
        }
    }
}
