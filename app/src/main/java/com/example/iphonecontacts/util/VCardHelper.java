package com.example.iphonecontacts.util;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.TextUtils;

import androidx.core.content.FileProvider;

import com.example.iphonecontacts.data.model.Contact;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;

/**
 * Generates a vCard (.vcf) file and shares a contact via Intent.ACTION_SEND.
 */
public final class VCardHelper {

    private VCardHelper() {
    }

    public static void shareContact(Context context, Contact contact) {
        if (context == null || contact == null) {
            return;
        }
        StringBuilder vcard = new StringBuilder();
        vcard.append("BEGIN:VCARD\r\n");
        vcard.append("VERSION:3.0\r\n");
        String fn = TextUtils.isEmpty(contact.displayName) ? "Contact" : contact.displayName;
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
            vcard.append("NOTE:").append(contact.notes.replace("\n", "\\n")).append("\r\n");
        }
        vcard.append("END:VCARD\r\n");

        try {
            File dir = new File(context.getCacheDir(), "vcards");
            if (!dir.exists()) {
                //noinspection ResultOfMethodCallIgnored
                dir.mkdirs();
            }
            String safeName = fn.replaceAll("[^a-zA-Z0-9_-]", "_");
            if (safeName.isEmpty()) {
                safeName = "contact";
            }
            File vcfFile = new File(dir, safeName + ".vcf");
            try (FileWriter writer = new FileWriter(vcfFile, false)) {
                writer.write(vcard.toString());
            }
            Uri uri = FileProvider.getUriForFile(
                    context,
                    context.getPackageName() + ".fileprovider",
                    vcfFile);
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("text/x-vcard");
            intent.putExtra(Intent.EXTRA_STREAM, uri);
            intent.putExtra(Intent.EXTRA_SUBJECT, fn);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            context.startActivity(Intent.createChooser(intent, "Share Contact"));
        } catch (IOException e) {
            StringBuilder text = new StringBuilder(fn);
            if (!TextUtils.isEmpty(contact.getPrimaryPhone())) {
                text.append("\nPhone: ").append(contact.getPrimaryPhone());
            }
            if (!TextUtils.isEmpty(contact.getPrimaryEmail())) {
                text.append("\nEmail: ").append(contact.getPrimaryEmail());
            }
            Intent fallback = new Intent(Intent.ACTION_SEND);
            fallback.setType("text/plain");
            fallback.putExtra(Intent.EXTRA_TEXT, text.toString());
            context.startActivity(Intent.createChooser(fallback, "Share Contact"));
        }
    }
}
