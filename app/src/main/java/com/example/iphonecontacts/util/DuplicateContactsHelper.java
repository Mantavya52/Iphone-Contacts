package com.example.iphonecontacts.util;

import com.example.iphonecontacts.data.model.Contact;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pure detection and merge-planning utilities for duplicate contacts sharing
 * a display name (case-insensitive) or normalized phone number.
 */
public final class DuplicateContactsHelper {

    public static final class DuplicateGroup {
        public final List<Contact> contacts;
        public final boolean matchedByName;
        public final boolean matchedByPhone;
        public final String groupTitle;

        public DuplicateGroup(
                List<Contact> contacts,
                boolean matchedByName,
                boolean matchedByPhone,
                String groupTitle) {
            this.contacts = Collections.unmodifiableList(new ArrayList<>(contacts));
            this.matchedByName = matchedByName;
            this.matchedByPhone = matchedByPhone;
            this.groupTitle = groupTitle == null ? "" : groupTitle;
        }
    }

    public static final class MergedContactData {
        public final long primaryContactId;
        public final String firstName;
        public final String lastName;
        public final String displayName;
        public final String company;
        public final String notes;
        public final boolean starred;
        public final List<Contact.PhoneEntry> phones;
        public final List<Contact.EmailEntry> emails;
        public final List<Long> duplicateContactIds;

        public MergedContactData(
                long primaryContactId,
                String firstName,
                String lastName,
                String displayName,
                String company,
                String notes,
                boolean starred,
                List<Contact.PhoneEntry> phones,
                List<Contact.EmailEntry> emails,
                List<Long> duplicateContactIds) {
            this.primaryContactId = primaryContactId;
            this.firstName = firstName == null ? "" : firstName;
            this.lastName = lastName == null ? "" : lastName;
            this.displayName = displayName == null ? "" : displayName;
            this.company = company == null ? "" : company;
            this.notes = notes == null ? "" : notes;
            this.starred = starred;
            this.phones = Collections.unmodifiableList(new ArrayList<>(phones));
            this.emails = Collections.unmodifiableList(new ArrayList<>(emails));
            this.duplicateContactIds = Collections.unmodifiableList(new ArrayList<>(duplicateContactIds));
        }
    }

    private DuplicateContactsHelper() {
    }

    public static String normalizeNameKey(Contact contact) {
        if (contact == null) {
            return "";
        }
        String raw = contact.displayName;
        if (isBlank(raw)) {
            String first = contact.firstName == null ? "" : contact.firstName.trim();
            String last = contact.lastName == null ? "" : contact.lastName.trim();
            raw = (first + " " + last).trim();
        }
        if (isBlank(raw)) {
            return "";
        }
        return raw.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    public static String normalizePhoneKey(String raw) {
        if (isBlank(raw)) {
            return "";
        }
        StringBuilder digits = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (Character.isDigit(c)) {
                digits.append(c);
            }
        }
        if (digits.length() == 0) {
            return "";
        }
        String result = digits.toString();
        if (result.length() > 10) {
            return result.substring(result.length() - 10);
        }
        return result;
    }

    public static List<DuplicateGroup> findDuplicates(List<Contact> contacts) {
        if (contacts == null || contacts.size() < 2) {
            return Collections.emptyList();
        }

        List<Contact> valid = new ArrayList<>();
        Set<Long> seenIds = new HashSet<>();
        for (Contact c : contacts) {
            if (c != null && c.id > 0 && seenIds.add(c.id)) {
                valid.add(c);
            }
        }
        int n = valid.size();
        if (n < 2) {
            return Collections.emptyList();
        }

        int[] parent = new int[n];
        for (int i = 0; i < n; i++) {
            parent[i] = i;
        }

        Map<String, Integer> firstByName = new HashMap<>();
        Map<String, Integer> firstByPhone = new HashMap<>();

        for (int i = 0; i < n; i++) {
            Contact c = valid.get(i);
            String nameKey = normalizeNameKey(c);
            if (!nameKey.isEmpty()) {
                Integer existing = firstByName.get(nameKey);
                if (existing == null) {
                    firstByName.put(nameKey, i);
                } else {
                    union(parent, i, existing);
                }
            }

            for (Contact.PhoneEntry entry : c.getValidPhones()) {
                String phoneKey = normalizePhoneKey(entry.number);
                if (!phoneKey.isEmpty()) {
                    Integer existing = firstByPhone.get(phoneKey);
                    if (existing == null) {
                        firstByPhone.put(phoneKey, i);
                    } else {
                        union(parent, i, existing);
                    }
                }
            }
        }

        Map<Integer, List<Contact>> components = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) {
            int root = find(parent, i);
            List<Contact> list = components.get(root);
            if (list == null) {
                list = new ArrayList<>();
                components.put(root, list);
            }
            list.add(valid.get(i));
        }

        List<DuplicateGroup> groups = new ArrayList<>();
        for (List<Contact> component : components.values()) {
            if (component.size() < 2) {
                continue;
            }
            boolean matchedByName = hasSharedName(component);
            boolean matchedByPhone = hasSharedPhone(component);
            if (!matchedByName && !matchedByPhone) {
                continue;
            }

            Contact primary = selectPrimaryContact(component, null);
            List<Contact> ordered = new ArrayList<>(component.size());
            ordered.add(primary);
            List<Contact> others = new ArrayList<>();
            for (Contact c : component) {
                if (c.id != primary.id) {
                    others.add(c);
                }
            }
            Collections.sort(others, new Comparator<Contact>() {
                @Override
                public int compare(Contact a, Contact b) {
                    String na = a.displayName == null ? "" : a.displayName;
                    String nb = b.displayName == null ? "" : b.displayName;
                    int cmp = na.compareToIgnoreCase(nb);
                    return cmp != 0 ? cmp : Long.compare(a.id, b.id);
                }
            });
            ordered.addAll(others);

            String title = !isBlank(primary.displayName)
                    ? primary.displayName.trim()
                    : primary.getPrimaryPhone();
            groups.add(new DuplicateGroup(ordered, matchedByName, matchedByPhone, title));
        }

        Collections.sort(groups, new Comparator<DuplicateGroup>() {
            @Override
            public int compare(DuplicateGroup a, DuplicateGroup b) {
                boolean aEmpty = isBlank(a.groupTitle);
                boolean bEmpty = isBlank(b.groupTitle);
                if (aEmpty != bEmpty) {
                    return aEmpty ? 1 : -1;
                }
                return a.groupTitle.compareToIgnoreCase(b.groupTitle);
            }
        });
        return groups;
    }

    public static Contact selectPrimaryContact(
            List<Contact> group,
            Map<Long, Boolean> writableById) {
        Contact best = group.get(0);
        long bestScore = scoreContact(best, writableById);
        for (int i = 1; i < group.size(); i++) {
            Contact candidate = group.get(i);
            long score = scoreContact(candidate, writableById);
            if (score > bestScore || (score == bestScore && candidate.id < best.id)) {
                best = candidate;
                bestScore = score;
            }
        }
        return best;
    }

    public static MergedContactData buildMergedData(Contact primary, List<Contact> group) {
        List<Contact> ordered = new ArrayList<>(group.size());
        ordered.add(primary);
        for (Contact c : group) {
            if (c != null && c.id != primary.id) {
                ordered.add(c);
            }
        }

        String firstName = trimOrEmpty(primary.firstName);
        String lastName = trimOrEmpty(primary.lastName);
        String displayName = trimOrEmpty(primary.displayName);

        if (firstName.isEmpty() && lastName.isEmpty()) {
            for (Contact c : ordered) {
                if (c.id == primary.id) {
                    continue;
                }
                String cFirst = trimOrEmpty(c.firstName);
                String cLast = trimOrEmpty(c.lastName);
                if (!cFirst.isEmpty() || !cLast.isEmpty()) {
                    String cDisplay = trimOrEmpty(c.displayName);
                    if (displayName.isEmpty() || cDisplay.equalsIgnoreCase(displayName)) {
                        firstName = cFirst;
                        lastName = cLast;
                        if (displayName.isEmpty()) {
                            displayName = cDisplay;
                        }
                        break;
                    }
                }
            }
        }
        if (firstName.isEmpty() && lastName.isEmpty() && !displayName.isEmpty()) {
            firstName = displayName;
        }
        if (displayName.isEmpty()) {
            displayName = (firstName + " " + lastName).trim();
        }

        Map<String, Contact.PhoneEntry> phoneMap = new LinkedHashMap<>();
        boolean defaultAssigned = false;
        for (Contact c : ordered) {
            for (Contact.PhoneEntry entry : c.getValidPhones()) {
                String trimmedNum = entry.number.trim();
                String key = normalizePhoneKey(trimmedNum);
                if (key.isEmpty()) {
                    continue;
                }
                Contact.PhoneEntry existing = phoneMap.get(key);
                boolean wantDefault = entry.isDefault && !defaultAssigned;
                if (existing == null) {
                    if (wantDefault) {
                        defaultAssigned = true;
                    }
                    phoneMap.put(key, new Contact.PhoneEntry(
                            trimmedNum,
                            entry.label,
                            entry.isPrimary,
                            wantDefault));
                } else {
                    boolean mergedPrimary = existing.isPrimary || entry.isPrimary;
                    boolean mergedDefault = existing.isDefault || wantDefault;
                    if (wantDefault) {
                        defaultAssigned = true;
                    }
                    if (mergedPrimary != existing.isPrimary || mergedDefault != existing.isDefault) {
                        phoneMap.put(key, new Contact.PhoneEntry(
                                existing.number,
                                existing.label,
                                mergedPrimary,
                                mergedDefault));
                    }
                }
            }
        }

        Map<String, Contact.EmailEntry> emailMap = new LinkedHashMap<>();
        for (Contact c : ordered) {
            for (Contact.EmailEntry entry : c.emails) {
                if (entry == null || isBlank(entry.address)) {
                    continue;
                }
                String trimmedAddr = entry.address.trim();
                String key = trimmedAddr.toLowerCase(Locale.ROOT);
                if (!emailMap.containsKey(key)) {
                    emailMap.put(key, new Contact.EmailEntry(trimmedAddr, entry.label));
                }
            }
        }

        String company = "";
        for (Contact c : ordered) {
            if (!isBlank(c.company)) {
                company = c.company.trim();
                break;
            }
        }

        Set<String> uniqueNotes = new LinkedHashSet<>();
        for (Contact c : ordered) {
            if (!isBlank(c.notes)) {
                uniqueNotes.add(c.notes.trim());
            }
        }
        StringBuilder notesBuilder = new StringBuilder();
        for (String note : uniqueNotes) {
            if (notesBuilder.length() > 0) {
                notesBuilder.append('\n');
            }
            notesBuilder.append(note);
        }

        boolean starred = false;
        List<Long> duplicateIds = new ArrayList<>();
        for (Contact c : ordered) {
            if (c.starred) {
                starred = true;
            }
            if (c.id != primary.id) {
                duplicateIds.add(c.id);
            }
        }

        return new MergedContactData(
                primary.id,
                firstName,
                lastName,
                displayName,
                company,
                notesBuilder.toString(),
                starred,
                new ArrayList<>(phoneMap.values()),
                new ArrayList<>(emailMap.values()),
                duplicateIds);
    }

    private static boolean hasSharedName(List<Contact> component) {
        Set<String> seen = new HashSet<>();
        for (Contact c : component) {
            String nk = normalizeNameKey(c);
            if (!nk.isEmpty() && !seen.add(nk)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasSharedPhone(List<Contact> component) {
        Set<String> seenAcrossContacts = new HashSet<>();
        for (Contact c : component) {
            Set<String> contactPhones = new HashSet<>();
            for (Contact.PhoneEntry pe : c.getValidPhones()) {
                String pk = normalizePhoneKey(pe.number);
                if (!pk.isEmpty()) {
                    contactPhones.add(pk);
                }
            }
            for (String pk : contactPhones) {
                if (!seenAcrossContacts.add(pk)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static long scoreContact(Contact c, Map<Long, Boolean> writableById) {
        long score = 0;
        if (writableById == null || Boolean.TRUE.equals(writableById.get(c.id))) {
            score += 100_000L;
        }
        if (c.starred) {
            score += 10_000L;
        }
        if (!isBlank(c.photoUri)) {
            score += 1_000L;
        }
        String name = trimOrEmpty(c.displayName);
        if (!name.isEmpty() && !isOnlyPhoneCharacters(name)) {
            score += 500L;
        }
        if (!isBlank(c.firstName) || !isBlank(c.lastName)) {
            score += 200L;
        }
        if (!isBlank(c.company)) {
            score += 50L;
        }
        if (!isBlank(c.notes)) {
            score += 50L;
        }
        score += c.getValidPhones().size() * 20L;
        score += c.emails.size() * 10L;
        score += Math.min(Math.max(c.timesContacted, 0), 100);
        return score;
    }

    private static boolean isOnlyPhoneCharacters(String text) {
        boolean hasDigit = false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (Character.isDigit(ch)) {
                hasDigit = true;
            } else if (ch != '+' && ch != '-' && ch != ' ' && ch != '(' && ch != ')') {
                return false;
            }
        }
        return hasDigit;
    }

    private static int find(int[] parent, int x) {
        while (parent[x] != x) {
            parent[x] = parent[parent[x]];
            x = parent[x];
        }
        return x;
    }

    private static void union(int[] parent, int a, int b) {
        int ra = find(parent, a);
        int rb = find(parent, b);
        if (ra != rb) {
            parent[rb] = ra;
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static String trimOrEmpty(String value) {
        return value == null ? "" : value.trim();
    }
}
