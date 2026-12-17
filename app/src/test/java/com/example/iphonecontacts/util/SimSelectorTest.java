package com.example.iphonecontacts.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Unit tests for {@link SimSelector} account matching and SIM slot resolution helpers.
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

    @Test
    public void simSlotLookup_resolvesSim1AndSim2AndIgnoresVoip() {
        String telComp = "com.android.phone/com.android.services.telephony.TelephonyConnectionService";
        Map<String, Integer> exactKeys = new HashMap<>();
        exactKeys.put(telComp + "|899100001", 0);
        exactKeys.put(telComp + "|899100002", 1);

        Map<String, Integer> idKeys = new HashMap<>();
        idKeys.put("899100001", 0);
        idKeys.put("899100002", 1);
        idKeys.put("1", 0);
        idKeys.put("2", 1);

        Set<String> simComponents = new HashSet<>();
        simComponents.add(telComp);

        SimSelector.SimSlotLookup lookup =
                new SimSelector.SimSlotLookup(exactKeys, idKeys, simComponents);

        assertEquals(0, lookup.resolve(telComp, "899100001"));
        assertEquals(1, lookup.resolve(telComp, "899100002"));
        assertEquals(0, lookup.resolve(telComp, "1"));
        assertEquals(1, lookup.resolve("", "2"));
        assertEquals(-1, lookup.resolve("com.whatsapp/.VoiceService", "1"));
        assertEquals(-1, lookup.resolve(telComp, ""));
        assertEquals(-1, lookup.resolve(telComp, null));
        assertEquals(-1, lookup.resolve(telComp, "999"));
    }
}
