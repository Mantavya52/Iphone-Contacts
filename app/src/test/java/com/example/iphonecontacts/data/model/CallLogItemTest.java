package com.example.iphonecontacts.data.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.provider.CallLog;

import org.junit.Test;

/**
 * Unit tests for {@link CallLogItem} title, initials, and unknown-caller behavior.
 */
public class CallLogItemTest {

    @Test
    public void deletedContactWithStaleCachedName_displaysNumberOnly() {
        CallLogItem item = new CallLogItem(
                1L,
                "+15551234567",
                "Deleted Contact",
                CallLog.Calls.INCOMING_TYPE,
                1000L,
                30L);

        assertTrue(item.isUnknownCaller());
        assertEquals("+15551234567", item.getTitleText());
        assertEquals("", item.getInitials());
    }

    @Test
    public void existingContactWithDisplayName_displaysNameAndInitials() {
        CallLogItem item = new CallLogItem(
                2L,
                "+15551234567",
                "Old Cached Name",
                CallLog.Calls.OUTGOING_TYPE,
                2000L,
                45L);
        item.contactId = 42L;
        item.displayName = "Alice Smith";

        assertFalse(item.isUnknownCaller());
        assertEquals("Alice Smith", item.getTitleText());
        assertEquals("AS", item.getInitials());
    }

    @Test
    public void emptyDisplayNameAndNumber_displaysUnknown() {
        CallLogItem item = new CallLogItem(
                3L,
                "",
                "Deleted Contact",
                CallLog.Calls.MISSED_TYPE,
                3000L,
                0L);

        assertTrue(item.isUnknownCaller());
        assertEquals("Unknown", item.getTitleText());
        assertEquals("", item.getInitials());
    }
}
