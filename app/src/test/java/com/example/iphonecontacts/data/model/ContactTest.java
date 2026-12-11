package com.example.iphonecontacts.data.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Unit tests for multi-number and explicit default phone helpers on {@link Contact}.
 */
public class ContactTest {

    @Test
    public void singleAndEmptyPhones_doNotReportMultipleOrDefault() {
        Contact contact = new Contact(1L, "k1", "Alice");
        assertFalse(contact.hasMultiplePhones());
        assertFalse(contact.hasExplicitDefaultPhone());
        assertEquals("", contact.getDefaultPhone());
        assertEquals("", contact.getPrimaryPhone());

        contact.phones.add(new Contact.PhoneEntry("1234567890", "mobile", true, false));
        contact.phones.add(new Contact.PhoneEntry("   ", "home", false, false));
        assertEquals(1, contact.getValidPhones().size());
        assertFalse(contact.hasMultiplePhones());
        assertFalse(contact.hasExplicitDefaultPhone());
        assertEquals("1234567890", contact.getPrimaryPhone());
    }

    @Test
    public void multiplePhonesWithoutDefault_hasNoExplicitDefaultButHasPrimaryFallback() {
        Contact contact = new Contact(2L, "k2", "Bob");
        contact.phones.add(new Contact.PhoneEntry("1111111111", "mobile", true, false));
        contact.phones.add(new Contact.PhoneEntry("2222222222", "work", false, false));
        contact.phones.add(new Contact.PhoneEntry("3333333333", "home", false, false));

        assertEquals(3, contact.getValidPhones().size());
        assertTrue(contact.hasMultiplePhones());
        assertFalse(contact.hasExplicitDefaultPhone());
        assertEquals("", contact.getDefaultPhone());
        assertEquals("1111111111", contact.getPrimaryPhone());
    }

    @Test
    public void multiplePhonesWithDefault_prefersDefaultOverIsPrimary() {
        Contact contact = new Contact(3L, "k3", "Charlie");
        contact.phones.add(new Contact.PhoneEntry("1111111111", "mobile", true, false));
        contact.phones.add(new Contact.PhoneEntry("2222222222", "work", false, true));

        assertTrue(contact.hasMultiplePhones());
        assertTrue(contact.hasExplicitDefaultPhone());
        assertEquals("2222222222", contact.getDefaultPhone());
        assertEquals("2222222222", contact.getPrimaryPhone());
    }
}
