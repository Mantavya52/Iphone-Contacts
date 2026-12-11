package com.example.iphonecontacts.data.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Represents a device contact with phones, emails, account metadata, and display helpers.
 */
public class Contact {

    public static class PhoneEntry {
        public final String number;
        public final String label;
        public final boolean isPrimary;
        public final boolean isDefault;

        public PhoneEntry(String number, String label, boolean isPrimary) {
            this(number, label, isPrimary, false);
        }

        public PhoneEntry(String number, String label, boolean isPrimary, boolean isDefault) {
            this.number = number == null ? "" : number;
            this.label = isEmpty(label) ? "mobile" : label;
            this.isPrimary = isPrimary;
            this.isDefault = isDefault;
        }
    }

    public static class EmailEntry {
        public final String address;
        public final String label;

        public EmailEntry(String address, String label) {
            this.address = address == null ? "" : address;
            this.label = isEmpty(label) ? "home" : label;
        }
    }

    private static boolean isEmpty(String value) {
        return value == null || value.isEmpty();
    }

    public long id;
    public String lookupKey;
    public String displayName;
    public String firstName;
    public String lastName;
    public String company;
    public String notes;
    public String photoUri;
    public String accountName;
    public String accountType;
    public boolean starred;
    public int timesContacted;
    public final List<PhoneEntry> phones = new ArrayList<>();
    public final List<EmailEntry> emails = new ArrayList<>();

    public Contact(long id, String lookupKey, String displayName) {
        this.id = id;
        this.lookupKey = lookupKey;
        this.displayName = displayName == null ? "" : displayName;
    }

    public List<PhoneEntry> getValidPhones() {
        List<PhoneEntry> valid = new ArrayList<>();
        for (PhoneEntry entry : phones) {
            if (entry != null && !isEmpty(entry.number) && !isEmpty(entry.number.trim())) {
                valid.add(entry);
            }
        }
        return valid;
    }

    public boolean hasMultiplePhones() {
        return getValidPhones().size() >= 2;
    }

    public String getDefaultPhone() {
        for (PhoneEntry entry : phones) {
            if (entry != null && entry.isDefault && !isEmpty(entry.number)) {
                return entry.number;
            }
        }
        return "";
    }

    public boolean hasExplicitDefaultPhone() {
        return !isEmpty(getDefaultPhone());
    }

    public String getPrimaryPhone() {
        if (phones.isEmpty()) {
            return "";
        }
        String defaultPhone = getDefaultPhone();
        if (!isEmpty(defaultPhone)) {
            return defaultPhone;
        }
        for (PhoneEntry entry : phones) {
            if (entry.isPrimary && !isEmpty(entry.number)) {
                return entry.number;
            }
        }
        return phones.get(0).number;
    }

    public String getPrimaryEmail() {
        return emails.isEmpty() ? "" : emails.get(0).address;
    }

    public String getInitials() {
        String source = !isEmpty(displayName) ? displayName.trim() : "";
        if (source.isEmpty()) {
            return "#";
        }
        String[] parts = source.split("\\s+");
        if (parts.length >= 2) {
            String first = extractFirstLetterOrDigit(parts[0]);
            String second = extractFirstLetterOrDigit(parts[1]);
            if (!first.isEmpty() && !second.isEmpty()) {
                return (first + second).toUpperCase();
            }
        }
        String single = extractFirstLetterOrDigit(source);
        return single.isEmpty() ? "#" : single.toUpperCase();
    }

    private String extractFirstLetterOrDigit(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                return String.valueOf(c);
            }
        }
        return "";
    }

    public String getSectionLetter() {
        if (isEmpty(displayName)) {
            return "#";
        }
        String trimmed = displayName.trim();
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (Character.isLetter(c)) {
                return String.valueOf(Character.toUpperCase(c));
            }
            if (Character.isDigit(c)) {
                return "#";
            }
        }
        return "#";
    }

    public String getSubtitle() {
        if (!isEmpty(company)) {
            return company;
        }
        return "";
    }
}
