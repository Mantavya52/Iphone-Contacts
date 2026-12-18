package com.example.iphonecontacts.data.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.iphonecontacts.util.VCardHelper;

import org.junit.Test;

/**
 * Unit tests for {@link MyCard} personal details helpers and vCard export.
 */
public class MyCardTest {

    @Test
    public void emptyCard_reportsNoDetailsAndEmptyFields() {
        MyCard card = new MyCard();
        assertFalse(card.hasAnyDetails());
        assertFalse(card.hasAddress());
        assertFalse(card.hasBirthday());
        assertEquals("", card.getDisplayName());
        assertEquals("", card.getInitials());
        assertEquals("", card.getPrimaryPhone());
        assertEquals("", card.getPrimaryEmail());
        assertEquals("", card.getFormattedAddress());
        assertEquals("", card.getFormattedBirthday());
    }

    @Test
    public void populatedCard_formatsNameInitialsAddressAndBirthday() {
        MyCard card = new MyCard();
        card.firstName = "Jane";
        card.lastName = "Doe";
        card.pronouns = "she/her";
        card.company = "Acme Corp";
        card.phones.add(new Contact.PhoneEntry("+1 555 123 4567", "mobile", false, false));
        card.phones.add(new Contact.PhoneEntry("+1 555 987 6543", "work", false, true));
        card.emails.add(new Contact.EmailEntry("jane@example.com", "home"));
        card.street = "1 Infinite Loop";
        card.city = "Cupertino";
        card.state = "CA";
        card.postalCode = "95014";
        card.country = "USA";
        card.birthdayIso = "1995-05-14";
        card.notes = "Personal card note";

        assertTrue(card.hasAnyDetails());
        assertTrue(card.hasAddress());
        assertTrue(card.hasBirthday());
        assertEquals("Jane Doe", card.getDisplayName());
        assertEquals("JD", card.getInitials());
        assertEquals("+1 555 987 6543", card.getPrimaryPhone());
        assertEquals("jane@example.com", card.getPrimaryEmail());
        assertEquals("1 Infinite Loop\nCupertino, CA 95014\nUSA", card.getFormattedAddress());
        assertFalse(card.getFormattedBirthday().isEmpty());
    }

    @Test
    public void buildMyCardVCard_includesAllPersonalFields() {
        MyCard card = new MyCard();
        card.firstName = "Alex";
        card.lastName = "Rivera";
        card.pronouns = "they/them";
        card.company = "Studio";
        card.phones.add(new Contact.PhoneEntry("555-0100", "mobile", true, true));
        card.emails.add(new Contact.EmailEntry("alex@studio.io", "work"));
        card.street = "42 Main St";
        card.city = "Austin";
        card.state = "TX";
        card.postalCode = "78701";
        card.country = "USA";
        card.birthdayIso = "1992-11-03";
        card.notes = "Line 1\nLine 2";

        String vcf = VCardHelper.buildMyCardVCard(card);
        assertTrue(vcf.contains("BEGIN:VCARD"));
        assertTrue(vcf.contains("FN:Alex Rivera"));
        assertTrue(vcf.contains("N:Rivera;Alex;;;"));
        assertTrue(vcf.contains("ORG:Studio"));
        assertTrue(vcf.contains("X-PRONOUNS:they/them"));
        assertTrue(vcf.contains("TEL;TYPE=CELL:555-0100"));
        assertTrue(vcf.contains("EMAIL;TYPE=INTERNET,WORK:alex@studio.io"));
        assertTrue(vcf.contains("ADR;TYPE=HOME:;;42 Main St;Austin;TX;78701;USA"));
        assertTrue(vcf.contains("BDAY:1992-11-03"));
        assertTrue(vcf.contains("NOTE:Line 1\\nLine 2"));
        assertTrue(vcf.contains("END:VCARD"));

        String plain = VCardHelper.buildMyCardPlainText(card, "Alex Rivera");
        assertTrue(plain.contains("Alex Rivera (they/them)"));
        assertTrue(plain.contains("555-0100"));
        assertTrue(plain.contains("alex@studio.io"));
        assertTrue(plain.contains("42 Main St, Austin, TX 78701, USA"));
    }
}
