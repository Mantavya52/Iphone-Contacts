package com.example.iphonecontacts.util;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Unit tests for speed dial key eligibility rules.
 */
public class SpeedDialStoreTest {

    @Test
    public void assignableKeys_onlyTwoThroughNine() {
        assertArrayEquals(
                new String[]{"2", "3", "4", "5", "6", "7", "8", "9"},
                SpeedDialStore.ASSIGNABLE_KEYS);
        for (char c = '2'; c <= '9'; c++) {
            assertTrue(SpeedDialStore.isAssignable(String.valueOf(c)));
        }
    }

    @Test
    public void restrictedKeys_areNotAssignable() {
        assertFalse(SpeedDialStore.isAssignable("0"));
        assertFalse(SpeedDialStore.isAssignable("1"));
        assertFalse(SpeedDialStore.isAssignable("*"));
        assertFalse(SpeedDialStore.isAssignable("#"));
        assertFalse(SpeedDialStore.isAssignable(null));
        assertFalse(SpeedDialStore.isAssignable(""));
    }
}
