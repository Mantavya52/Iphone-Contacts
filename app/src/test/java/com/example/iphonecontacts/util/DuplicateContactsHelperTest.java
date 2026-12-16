package com.example.iphonecontacts.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.iphonecontacts.data.model.Contact;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Unit tests for {@link DuplicateContactsHelper} duplicate detection and merge planning.
 */
public class DuplicateContactsHelperTest {

    @Test
    public void findDuplicates_matchesSameNameCaseInsensitiveAndWhitespaceNormalized() {
        Contact c1 = new Contact(1L, "k1", "Alice   Smith");
        c1.phones.add(new Contact.PhoneEntry("9876543210", "mobile", true));

        Contact c2 = new Contact(2L, "k2", "alice smith");
        c2.phones.add(new Contact.PhoneEntry("9123456789", "work", false));

        Contact c3 = new Contact(3L, "k3", "Bob Jones");
        c3.phones.add(new Contact.PhoneEntry("9999999999", "mobile", true));

        List<DuplicateContactsHelper.DuplicateGroup> groups =
                DuplicateContactsHelper.findDuplicates(Arrays.asList(c1, c2, c3));

        assertEquals(1, groups.size());
        DuplicateContactsHelper.DuplicateGroup group = groups.get(0);
        assertEquals(2, group.contacts.size());
        assertTrue(group.matchedByName);
        assertFalse(group.matchedByPhone);
    }

    @Test
    public void findDuplicates_matchesSamePhoneAcrossFormattingAndCountryCode() {
        Contact c1 = new Contact(10L, "k10", "Mom");
        c1.phones.add(new Contact.PhoneEntry("+91 98765-43210", "mobile", true));

        Contact c2 = new Contact(11L, "k11", "Mother");
        c2.phones.add(new Contact.PhoneEntry("9876543210", "home", false));

        List<DuplicateContactsHelper.DuplicateGroup> groups =
                DuplicateContactsHelper.findDuplicates(Arrays.asList(c1, c2));

        assertEquals(1, groups.size());
        DuplicateContactsHelper.DuplicateGroup group = groups.get(0);
        assertEquals(2, group.contacts.size());
        assertFalse(group.matchedByName);
        assertTrue(group.matchedByPhone);
    }

    @Test
    public void findDuplicates_mergesTransitiveMatchesIntoSingleGroup() {
        Contact c1 = new Contact(1L, "k1", "John Doe");
        c1.phones.add(new Contact.PhoneEntry("1112223333", "mobile", true));

        Contact c2 = new Contact(2L, "k2", "john doe");
        c2.phones.add(new Contact.PhoneEntry("4445556666", "work", false));

        Contact c3 = new Contact(3L, "k3", "Johnny");
        c3.phones.add(new Contact.PhoneEntry("444-555-6666", "mobile", true));

        List<DuplicateContactsHelper.DuplicateGroup> groups =
                DuplicateContactsHelper.findDuplicates(Arrays.asList(c1, c2, c3));

        assertEquals(1, groups.size());
        DuplicateContactsHelper.DuplicateGroup group = groups.get(0);
        assertEquals(3, group.contacts.size());
        assertTrue(group.matchedByName);
        assertTrue(group.matchedByPhone);
    }

    @Test
    public void findDuplicates_doesNotGroupBlankNamesOrUniqueContacts() {
        Contact c1 = new Contact(1L, "k1", "");
        c1.phones.add(new Contact.PhoneEntry("1111111111", "mobile", true));

        Contact c2 = new Contact(2L, "k2", "   ");
        c2.phones.add(new Contact.PhoneEntry("2222222222", "mobile", true));

        Contact c3 = new Contact(3L, "k3", "Unique Person");

        List<DuplicateContactsHelper.DuplicateGroup> groups =
                DuplicateContactsHelper.findDuplicates(Arrays.asList(c1, c2, c3));

        assertTrue(groups.isEmpty());
        assertTrue(DuplicateContactsHelper.findDuplicates(Collections.emptyList()).isEmpty());
    }

    @Test
    public void selectPrimaryAndBuildMergedData_combinesUniqueFieldsAndPrefersWritableStarred() {
        Contact readOnly = new Contact(1L, "k1", "Jane Doe");
        readOnly.starred = true;
        readOnly.phones.add(new Contact.PhoneEntry("9876543210", "mobile", true));

        Contact writable = new Contact(2L, "k2", "Jane Doe");
        writable.firstName = "Jane";
        writable.lastName = "Doe";
        writable.company = "Acme Corp";
        writable.notes = "Met at conference";
        writable.phones.add(new Contact.PhoneEntry("+91 98765 43210", "mobile", false));
        writable.phones.add(new Contact.PhoneEntry("9123456780", "work", false, true));
        writable.emails.add(new Contact.EmailEntry("Jane@Acme.com", "work"));

        Contact extra = new Contact(3L, "k3", "Jane Doe");
        extra.notes = "Met at conference\nPrefers email";
        extra.emails.add(new Contact.EmailEntry("jane@acme.com", "home"));
        extra.emails.add(new Contact.EmailEntry("jane.personal@example.com", "home"));

        Map<Long, Boolean> writableById = new HashMap<>();
        writableById.put(1L, false);
        writableById.put(2L, true);
        writableById.put(3L, true);

        List<Contact> group = Arrays.asList(readOnly, writable, extra);
        Contact primary = DuplicateContactsHelper.selectPrimaryContact(group, writableById);
        assertEquals(2L, primary.id);

        DuplicateContactsHelper.MergedContactData merged =
                DuplicateContactsHelper.buildMergedData(primary, group);

        assertEquals(2L, merged.primaryContactId);
        assertEquals("Jane", merged.firstName);
        assertEquals("Doe", merged.lastName);
        assertEquals("Acme Corp", merged.company);
        assertTrue(merged.starred);
        assertEquals(2, merged.phones.size());
        assertEquals("9123456780", merged.phones.get(1).number);
        assertTrue(merged.phones.get(1).isDefault);
        assertEquals(2, merged.emails.size());
        assertEquals("Jane@Acme.com", merged.emails.get(0).address);
        assertEquals("jane.personal@example.com", merged.emails.get(1).address);
        assertEquals("Met at conference\nMet at conference\nPrefers email", merged.notes);
        assertEquals(Arrays.asList(1L, 3L), merged.duplicateContactIds);
    }
}
