package com.example.iphonecontacts.util;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.core.content.FileProvider;

import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.data.model.MyCard;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.util.List;
import java.util.Locale;

/**
 * Generates a vCard (.vcf) file and shares a contact or My Card via Intent.ACTION_SEND.
 */
public final class VCardHelper {

    private VCardHelper() {
    }

    public static void shareContact(Context context, Contact contact) {
        if (context == null || contact == null) {
            return;
        }
        String fn = TextUtils.isEmpty(contact.displayName) ? "Contact" : contact.displayName;
        StringBuilder vcard = new StringBuilder();
        vcard.append("BEGIN:VCARD\r\n");
        vcard.append("VERSION:3.0\r\n");
        vcard.append("FN:").append(fn).append("\r\n");
        String last = contact.lastName == null ? "" : contact.lastName;
        String first = contact.firstName == null ? fn : contact.firstName;
        vcard.append("N:").append(last).append(";").append(first).append(";;;\r\n");
        if (!TextUtils.isEmpty(contact.company)) {
            vcard.append("ORG:").append(contact.company).append("\r\n");
        }
        for (Contact.PhoneEntry phone : contact.phones) {
            vcard.append("TEL;TYPE=CELL:").append(phone.number).append("\r\n");
        }
        for (Contact.EmailEntry email : contact.emails) {
            vcard.append("EMAIL;TYPE=INTERNET:").append(email.address).append("\r\n");
        }
        if (!TextUtils.isEmpty(contact.notes)) {
            vcard.append("NOTE:").append(escapeVCardValue(contact.notes)).append("\r\n");
        }
        vcard.append("END:VCARD\r\n");

        StringBuilder fallbackText = new StringBuilder(fn);
        if (!TextUtils.isEmpty(contact.getPrimaryPhone())) {
            fallbackText.append("\nPhone: ").append(contact.getPrimaryPhone());
        }
        if (!TextUtils.isEmpty(contact.getPrimaryEmail())) {
            fallbackText.append("\nEmail: ").append(contact.getPrimaryEmail());
        }

        shareVCardOrText(context, fn, vcard.toString(), fallbackText.toString());
    }

    public static void shareMyCard(Context context, MyCard myCard) {
        if (context == null || myCard == null) {
            return;
        }
        String fn = myCard.getDisplayName();
        if (isBlank(fn)) {
            fn = myCard.getPrimaryPhone();
        }
        if (isBlank(fn)) {
            fn = "My Card";
        }
        String vcard = buildMyCardVCard(myCard);
        String fallbackText = buildMyCardPlainText(myCard, fn);
        shareVCardOrText(context, fn, vcard, fallbackText);
    }

    @NonNull
    public static String buildMyCardVCard(@NonNull MyCard myCard) {
        String fn = myCard.getDisplayName();
        if (isBlank(fn)) {
            fn = myCard.getPrimaryPhone();
        }
        if (isBlank(fn)) {
            fn = "My Card";
        }

        StringBuilder vcard = new StringBuilder();
        vcard.append("BEGIN:VCARD\r\n");
        vcard.append("VERSION:3.0\r\n");
        vcard.append("FN:").append(escapeVCardValue(fn)).append("\r\n");
        String last = safeTrim(myCard.lastName);
        String first = safeTrim(myCard.firstName);
        if (first.isEmpty() && last.isEmpty()) {
            first = fn;
        }
        vcard.append("N:")
                .append(escapeVCardValue(last))
                .append(";")
                .append(escapeVCardValue(first))
                .append(";;;\r\n");

        if (!isBlank(myCard.company)) {
            vcard.append("ORG:").append(escapeVCardValue(myCard.company.trim())).append("\r\n");
        }
        if (!isBlank(myCard.pronouns)) {
            vcard.append("X-PRONOUNS:").append(escapeVCardValue(myCard.pronouns.trim())).append("\r\n");
        }
        for (Contact.PhoneEntry phone : myCard.getValidPhones()) {
            vcard.append("TEL;TYPE=")
                    .append(mapPhoneVCardType(phone.label))
                    .append(":")
                    .append(phone.number.trim())
                    .append("\r\n");
        }
        for (Contact.EmailEntry email : myCard.getValidEmails()) {
            vcard.append("EMAIL;TYPE=INTERNET,")
                    .append(mapEmailVCardType(email.label))
                    .append(":")
                    .append(email.address.trim())
                    .append("\r\n");
        }
        if (myCard.hasAddress()) {
            vcard.append("ADR;TYPE=HOME:;;")
                    .append(escapeVCardValue(safeTrim(myCard.street)))
                    .append(";")
                    .append(escapeVCardValue(safeTrim(myCard.city)))
                    .append(";")
                    .append(escapeVCardValue(safeTrim(myCard.state)))
                    .append(";")
                    .append(escapeVCardValue(safeTrim(myCard.postalCode)))
                    .append(";")
                    .append(escapeVCardValue(safeTrim(myCard.country)))
                    .append("\r\n");
        }
        if (myCard.hasBirthday()) {
            vcard.append("BDAY:").append(myCard.birthdayIso.trim()).append("\r\n");
        }
        if (!isBlank(myCard.notes)) {
            vcard.append("NOTE:").append(escapeVCardValue(myCard.notes.trim())).append("\r\n");
        }
        vcard.append("END:VCARD\r\n");
        return vcard.toString();
    }

    @NonNull
    public static String buildMyCardPlainText(@NonNull MyCard myCard, @NonNull String fallbackTitle) {
        StringBuilder text = new StringBuilder(fallbackTitle);
        if (!isBlank(myCard.pronouns)) {
            text.append(" (").append(myCard.pronouns.trim()).append(")");
        }
        if (!isBlank(myCard.company)) {
            text.append("\nCompany: ").append(myCard.company.trim());
        }
        List<Contact.PhoneEntry> phones = myCard.getValidPhones();
        for (Contact.PhoneEntry phone : phones) {
            text.append("\nPhone (").append(phone.label).append("): ").append(phone.number.trim());
        }
        List<Contact.EmailEntry> emails = myCard.getValidEmails();
        for (Contact.EmailEntry email : emails) {
            text.append("\nEmail (").append(email.label).append("): ").append(email.address.trim());
        }
        if (myCard.hasAddress()) {
            text.append("\nAddress: ").append(myCard.getFormattedAddress().replace("\n", ", "));
        }
        if (myCard.hasBirthday()) {
            text.append("\nBirthday: ").append(myCard.getFormattedBirthday());
        }
        if (!isBlank(myCard.notes)) {
            text.append("\nNotes: ").append(myCard.notes.trim());
        }
        return text.toString();
    }

    private static void shareVCardOrText(
            Context context,
            String displayName,
            String vcardContent,
            String fallbackText) {
        try {
            File dir = new File(context.getCacheDir(), "vcards");
            if (!dir.exists()) {
                //noinspection ResultOfMethodCallIgnored
                dir.mkdirs();
            }
            String safeName = displayName.replaceAll("[^a-zA-Z0-9_-]", "_");
            if (safeName.isEmpty()) {
                safeName = "contact";
            }
            File vcfFile = new File(dir, safeName + ".vcf");
            try (FileWriter writer = new FileWriter(vcfFile, false)) {
                writer.write(vcardContent);
            }
            Uri uri = FileProvider.getUriForFile(
                    context,
                    context.getPackageName() + ".fileprovider",
                    vcfFile);
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("text/x-vcard");
            intent.putExtra(Intent.EXTRA_STREAM, uri);
            intent.putExtra(Intent.EXTRA_SUBJECT, displayName);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            context.startActivity(Intent.createChooser(intent, "Share Contact"));
        } catch (IOException e) {
            Intent fallback = new Intent(Intent.ACTION_SEND);
            fallback.setType("text/plain");
            fallback.putExtra(Intent.EXTRA_TEXT, fallbackText);
            context.startActivity(Intent.createChooser(fallback, "Share Contact"));
        }
    }

    private static String mapPhoneVCardType(String label) {
        if (label == null) {
            return "CELL";
        }
        String lower = label.trim().toLowerCase(Locale.ROOT);
        if ("home".equals(lower)) {
            return "HOME";
        }
        if ("work".equals(lower)) {
            return "WORK";
        }
        if ("main".equals(lower)) {
            return "PREF";
        }
        if ("other".equals(lower)) {
            return "VOICE";
        }
        return "CELL";
    }

    private static String mapEmailVCardType(String label) {
        if (label == null) {
            return "HOME";
        }
        String lower = label.trim().toLowerCase(Locale.ROOT);
        if ("work".equals(lower)) {
            return "WORK";
        }
        if ("other".equals(lower)) {
            return "OTHER";
        }
        return "HOME";
    }

    private static String escapeVCardValue(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\")
                .replace("\r\n", "\\n")
                .replace("\n", "\\n")
                .replace(";", "\\;")
                .replace(",", "\\,");
    }

    private static String safeTrim(String s) {
        return s == null ? "" : s.trim();
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }
}
