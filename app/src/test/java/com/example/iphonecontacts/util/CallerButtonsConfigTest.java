package com.example.iphonecontacts.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.iphonecontacts.util.CallerButtonsConfig.ButtonLayoutStyle;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

/**
 * Unit tests for {@link CallerButtonsConfig}.
 */
public class CallerButtonsConfigTest {

    @Test
    public void defaults_usesDefaultLayoutWithLedBorderDisabled() {
        CallerButtonsConfig config = CallerButtonsConfig.defaults();
        assertEquals(ButtonLayoutStyle.DEFAULT, config.style);
        assertFalse(config.ledBorderEnabled);
    }

    @Test
    public void fromId_resolvesAllStylesAndFallsBackToDefault() {
        assertEquals(ButtonLayoutStyle.DEFAULT, ButtonLayoutStyle.fromId(null));
        assertEquals(ButtonLayoutStyle.DEFAULT, ButtonLayoutStyle.fromId(""));
        assertEquals(ButtonLayoutStyle.DEFAULT, ButtonLayoutStyle.fromId("invalid_style"));

        Set<String> seenIds = new HashSet<>();
        for (ButtonLayoutStyle style : ButtonLayoutStyle.values()) {
            assertTrue("Duplicate id: " + style.id, seenIds.add(style.id));
            assertEquals(style, ButtonLayoutStyle.fromId(style.id));
            assertTrue(style.titleRes != 0);
        }
    }

    @Test
    public void usesWhiteCircleAppearance_matchesExpectedStyles() {
        assertFalse(ButtonLayoutStyle.DEFAULT.usesWhiteCircleAppearance());
        assertTrue(ButtonLayoutStyle.ENLARGE.usesWhiteCircleAppearance());
        assertTrue(ButtonLayoutStyle.CLASSIC.usesWhiteCircleAppearance());
        assertTrue(ButtonLayoutStyle.SLEEK.usesWhiteCircleAppearance());
        assertTrue(ButtonLayoutStyle.COMPACT.usesWhiteCircleAppearance());
    }

    @Test
    public void immutableBuildersAndEquality_workCorrectly() {
        CallerButtonsConfig base = CallerButtonsConfig.defaults();
        CallerButtonsConfig compact = base.withStyle(ButtonLayoutStyle.COMPACT);
        CallerButtonsConfig compactLed = compact.withLedBorderEnabled(true);

        assertEquals(ButtonLayoutStyle.DEFAULT, base.style);
        assertFalse(base.ledBorderEnabled);
        assertEquals(ButtonLayoutStyle.COMPACT, compact.style);
        assertFalse(compact.ledBorderEnabled);
        assertEquals(ButtonLayoutStyle.COMPACT, compactLed.style);
        assertTrue(compactLed.ledBorderEnabled);

        assertFalse(base.configEquals(compact));
        assertFalse(compact.configEquals(compactLed));
        assertFalse(base.configEquals(null));
        assertTrue(compactLed.configEquals(new CallerButtonsConfig(ButtonLayoutStyle.COMPACT, true)));
    }
}
