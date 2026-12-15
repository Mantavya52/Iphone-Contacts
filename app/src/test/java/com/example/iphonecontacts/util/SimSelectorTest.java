package com.example.iphonecontacts.util;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Unit tests for {@link SimSelector} account matching helpers.
 */
public class SimSelectorTest {

    @Test
    public void matchesSavedAccount_matchesExactComponentAndId() {
        assertTrue(SimSelector.matchesSavedAccount(
                "com.android.phone/.TelephonyConnectionService",
                "sub_1",
                "com.android.phone/.TelephonyConnectionService",
                "sub_1"));
    }

    @Test
    public void matchesSavedAccount_rejectsMismatchedOrMissingValues() {
        assertFalse(SimSelector.matchesSavedAccount(
                "com.android.phone/.TelephonyConnectionService",
                "sub_2",
                "com.android.phone/.TelephonyConnectionService",
                "sub_1"));
        assertFalse(SimSelector.matchesSavedAccount(
                "com.other/.Service",
                "sub_1",
                "com.android.phone/.TelephonyConnectionService",
                "sub_1"));
        assertFalse(SimSelector.matchesSavedAccount(null, "sub_1", "comp", "sub_1"));
        assertFalse(SimSelector.matchesSavedAccount("comp", null, "comp", "sub_1"));
        assertFalse(SimSelector.matchesSavedAccount("comp", "sub_1", null, "sub_1"));
        assertFalse(SimSelector.matchesSavedAccount("comp", "sub_1", "comp", null));
        assertFalse(SimSelector.matchesSavedAccount("comp", "sub_1", "", "sub_1"));
        assertFalse(SimSelector.matchesSavedAccount("comp", "sub_1", "comp", ""));
    }
}
