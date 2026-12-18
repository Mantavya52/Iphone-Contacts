package com.example.iphonecontacts.data.model;

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * Represents the user's own personal "My Card" stored privately inside the app,
 * separate from device contacts so it never displays or modifies another contact's details.
 */
public class MyCard {

    public String firstName = "";
    public String lastName = "";
    public String pronouns = "";
    public String company = "";
    public final List<Contact.PhoneEntry> phones = new ArrayList<>();
    public final List<Contact.EmailEntry> emails = new ArrayList<>();
    public String street = "";
    public String city = "";
    public String state = "";
    public String postalCode = "";
    public String country = "";
    /**
     * Stored in ISO format: "yyyy-MM-dd" (or "--MM-dd" when year is omitted).
     */
    public String birthdayIso = "";
    public String notes = "";
    public String photoPath = "";
    public long photoUpdatedAt = 0L;

    public MyCard() {
    }

    public MyCard(MyCard other) {
        if (other == null) {
            return;
        }
        this.firstName = safe(other.firstName);
        this.lastName = safe(other.lastName);
        this.pronouns = safe(other.pronouns);
        this.company = safe(other.company);
        for (Contact.PhoneEntry p : other.phones) {
            if (p != null) {
                this.phones.add(new Contact.PhoneEntry(p.number, p.label, p.isPrimary, p.isDefault));
            }
        }
        for (Contact.EmailEntry e : other.emails) {
            if (e != null) {
                this.emails.add(new Contact.EmailEntry(e.address, e.label));
            }
        }
        this.street = safe(other.street);
        this.city = safe(other.city);
        this.state = safe(other.state);
        this.postalCode = safe(other.postalCode);
        this.country = safe(other.country);
        this.birthdayIso = safe(other.birthdayIso);
        this.notes = safe(other.notes);
        this.photoPath = safe(other.photoPath);
        this.photoUpdatedAt = other.photoUpdatedAt;
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }

    public String getDisplayName() {
        String first = safe(firstName).trim();
        String last = safe(lastName).trim();
        if (!first.isEmpty() && !last.isEmpty()) {
            return first + " " + last;
        }
        if (!first.isEmpty()) {
            return first;
        }
        if (!last.isEmpty()) {
            return last;
        }
        String comp = safe(company).trim();
        if (!comp.isEmpty()) {
            return comp;
        }
        return "";
    }

    public String getInitials() {
        String first = safe(firstName).trim();
        String last = safe(lastName).trim();
        if (!first.isEmpty() && !last.isEmpty()) {
            String f = extractFirstLetterOrDigit(first);
            String l = extractFirstLetterOrDigit(last);
            if (!f.isEmpty() && !l.isEmpty()) {
                return (f + l).toUpperCase(Locale.ROOT);
            }
        }
        String source = getDisplayName();
        if (source.isEmpty()) {
            return "";
        }
        String[] parts = source.split("\\s+");
        if (parts.length >= 2) {
            String f = extractFirstLetterOrDigit(parts[0]);
            String l = extractFirstLetterOrDigit(parts[1]);
            if (!f.isEmpty() && !l.isEmpty()) {
                return (f + l).toUpperCase(Locale.ROOT);
            }
        }
        String single = extractFirstLetterOrDigit(source);
        return single.isEmpty() ? "" : single.toUpperCase(Locale.ROOT);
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

    public List<Contact.PhoneEntry> getValidPhones() {
        List<Contact.PhoneEntry> valid = new ArrayList<>();
        for (Contact.PhoneEntry entry : phones) {
            if (entry != null && !isBlank(entry.number)) {
                valid.add(entry);
            }
        }
        return valid;
    }

    public List<Contact.EmailEntry> getValidEmails() {
        List<Contact.EmailEntry> valid = new ArrayList<>();
        for (Contact.EmailEntry entry : emails) {
            if (entry != null && !isBlank(entry.address)) {
                valid.add(entry);
            }
        }
        return valid;
    }

    public String getPrimaryPhone() {
        List<Contact.PhoneEntry> valid = getValidPhones();
        if (valid.isEmpty()) {
            return "";
        }
        for (Contact.PhoneEntry entry : valid) {
            if (entry.isDefault) {
                return entry.number;
            }
        }
        for (Contact.PhoneEntry entry : valid) {
            if (entry.isPrimary) {
                return entry.number;
            }
        }
        return valid.get(0).number;
    }

    public String getPrimaryEmail() {
        List<Contact.EmailEntry> valid = getValidEmails();
        return valid.isEmpty() ? "" : valid.get(0).address;
    }

    public boolean hasAddress() {
        return !isBlank(street)
                || !isBlank(city)
                || !isBlank(state)
                || !isBlank(postalCode)
                || !isBlank(country);
    }

    public String getFormattedAddress() {
        List<String> lines = new ArrayList<>();
        String st = safe(street).trim();
        if (!st.isEmpty()) {
            lines.add(st);
        }
        String c = safe(city).trim();
        String s = safe(state).trim();
        String p = safe(postalCode).trim();
        StringBuilder cityLine = new StringBuilder();
        if (!c.isEmpty()) {
            cityLine.append(c);
        }
        if (!s.isEmpty()) {
            if (cityLine.length() > 0) {
                cityLine.append(", ");
            }
            cityLine.append(s);
        }
        if (!p.isEmpty()) {
            if (cityLine.length() > 0) {
                cityLine.append(" ");
            }
            cityLine.append(p);
        }
        if (cityLine.length() > 0) {
            lines.add(cityLine.toString());
        }
        String co = safe(country).trim();
        if (!co.isEmpty()) {
            lines.add(co);
        }
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) {
                result.append('\n');
            }
            result.append(lines.get(i));
        }
        return result.toString();
    }

    public boolean hasBirthday() {
        return !isBlank(birthdayIso);
    }

    public String getFormattedBirthday() {
        String iso = safe(birthdayIso).trim();
        if (iso.isEmpty()) {
            return "";
        }
        try {
            if (iso.startsWith("--")) {
                String[] parts = iso.substring(2).split("-");
                if (parts.length == 2) {
                    int month = Integer.parseInt(parts[0]) - 1;
                    int day = Integer.parseInt(parts[1]);
                    Calendar cal = Calendar.getInstance();
                    cal.set(Calendar.YEAR, 2000);
                    cal.set(Calendar.MONTH, month);
                    cal.set(Calendar.DAY_OF_MONTH, day);
                    return new SimpleDateFormat("MMMM d", Locale.getDefault()).format(cal.getTime());
                }
            } else {
                String[] parts = iso.split("-");
                if (parts.length == 3) {
                    int year = Integer.parseInt(parts[0]);
                    int month = Integer.parseInt(parts[1]) - 1;
                    int day = Integer.parseInt(parts[2]);
                    Calendar cal = Calendar.getInstance();
                    cal.set(year, month, day, 0, 0, 0);
                    return DateFormat.getDateInstance(DateFormat.LONG, Locale.getDefault())
                            .format(cal.getTime());
                }
            }
        } catch (Exception ignored) {
        }
        return iso;
    }

    public boolean hasAnyDetails() {
        return !isBlank(firstName)
                || !isBlank(lastName)
                || !isBlank(pronouns)
                || !isBlank(company)
                || !getValidPhones().isEmpty()
                || !getValidEmails().isEmpty()
                || hasAddress()
                || hasBirthday()
                || !isBlank(notes)
                || !isBlank(photoPath);
    }
}
