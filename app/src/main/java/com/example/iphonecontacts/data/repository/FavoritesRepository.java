package com.example.iphonecontacts.data.repository;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.data.model.FavoriteContact;
import com.example.iphonecontacts.util.PhoneFormatUtils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Persists per-phone-number Favourite entries locally and keeps them synchronized
 * with device Contacts and Android's starred state.
 */
public final class FavoritesRepository {

    public static final class FavoriteEntry {
        public long contactId;
        @NonNull
        public String phoneNumber;
        @NonNull
        public String phoneKey;
        @NonNull
        public String phoneLabel;
        public final long addedAtMillis;

        public FavoriteEntry(
                long contactId,
                @NonNull String phoneNumber,
                @NonNull String phoneLabel,
                long addedAtMillis) {
            this.contactId = contactId;
            this.phoneNumber = phoneNumber;
            this.phoneKey = normalizeKey(phoneNumber);
            this.phoneLabel = TextUtils.isEmpty(phoneLabel) ? "mobile" : phoneLabel;
            this.addedAtMillis = addedAtMillis;
        }
    }

    private static final String PREFS_NAME = "ios_favorites_prefs";
    private static final String KEY_ENTRIES_JSON = "favorite_entries_json";
    private static final String KEY_SUPPRESSED_IDS_JSON = "suppressed_starred_ids_json";
    private static final String KEY_SEEDED = "seeded_from_device_starred";

    private static volatile FavoritesRepository instance;

    private final SharedPreferences prefs;
    @Nullable
    private List<FavoriteEntry> cachedEntries;
    @Nullable
    private Set<Long> cachedSuppressedIds;

    private FavoritesRepository(@NonNull Context context) {
        this.prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    @NonNull
    public static FavoritesRepository getInstance(@NonNull Context context) {
        if (instance == null) {
            synchronized (FavoritesRepository.class) {
                if (instance == null) {
                    instance = new FavoritesRepository(context);
                }
            }
        }
        return instance;
    }

    @NonNull
    public synchronized List<FavoriteEntry> getEntries() {
        return new ArrayList<>(getEntriesInternal());
    }

    public synchronized boolean hasAnyFavoriteForContact(long contactId) {
        if (contactId <= 0) {
            return false;
        }
        for (FavoriteEntry entry : getEntriesInternal()) {
            if (entry.contactId == contactId) {
                return true;
            }
        }
        return false;
    }

    public synchronized boolean isContactFavorited(@Nullable Contact contact) {
        if (contact == null || contact.id <= 0) {
            return false;
        }
        if (hasAnyFavoriteForContact(contact.id)) {
            return true;
        }
        for (Contact.PhoneEntry phone : contact.getValidPhones()) {
            if (isFavoriteNumber(contact.id, phone.number)) {
                return true;
            }
        }
        return contact.starred && !getSuppressedIdsInternal().contains(contact.id);
    }

    public synchronized boolean isFavoriteNumber(long contactId, @Nullable String phoneNumber) {
        String key = normalizeKey(phoneNumber);
        if (TextUtils.isEmpty(key)) {
            return false;
        }
        for (FavoriteEntry entry : getEntriesInternal()) {
            if ((contactId <= 0 || entry.contactId == contactId) && key.equals(entry.phoneKey)) {
                return true;
            }
        }
        return false;
    }

    @NonNull
    public synchronized List<FavoriteEntry> getEntriesForContact(long contactId) {
        if (contactId <= 0) {
            return Collections.emptyList();
        }
        List<FavoriteEntry> matches = new ArrayList<>();
        for (FavoriteEntry entry : getEntriesInternal()) {
            if (entry.contactId == contactId) {
                matches.add(entry);
            }
        }
        return matches;
    }

    public synchronized void addFavoriteNumber(
            long contactId,
            @Nullable String phoneNumber,
            @Nullable String phoneLabel) {
        if (contactId <= 0 || TextUtils.isEmpty(phoneNumber)) {
            return;
        }
        String trimmed = phoneNumber.trim();
        String key = normalizeKey(trimmed);
        if (TextUtils.isEmpty(key)) {
            return;
        }
        String label = TextUtils.isEmpty(phoneLabel) ? "mobile" : phoneLabel.trim();

        List<FavoriteEntry> entries = getEntriesInternal();
        for (FavoriteEntry existing : entries) {
            if (existing.contactId == contactId && key.equals(existing.phoneKey)) {
                existing.phoneNumber = trimmed;
                existing.phoneLabel = label;
                getSuppressedIdsInternal().remove(contactId);
                saveState();
                return;
            }
        }
        entries.add(new FavoriteEntry(contactId, trimmed, label, System.currentTimeMillis()));
        getSuppressedIdsInternal().remove(contactId);
        saveState();
    }

    public synchronized void addFavoriteNumbers(
            long contactId,
            @Nullable List<Contact.PhoneEntry> phoneEntries) {
        if (contactId <= 0 || phoneEntries == null || phoneEntries.isEmpty()) {
            return;
        }
        boolean changed = false;
        List<FavoriteEntry> entries = getEntriesInternal();
        long now = System.currentTimeMillis();
        for (Contact.PhoneEntry phone : phoneEntries) {
            if (phone == null || TextUtils.isEmpty(phone.number)) {
                continue;
            }
            String trimmed = phone.number.trim();
            String key = normalizeKey(trimmed);
            if (TextUtils.isEmpty(key)) {
                continue;
            }
            String label = TextUtils.isEmpty(phone.label) ? "mobile" : phone.label.trim();
            boolean exists = false;
            for (FavoriteEntry existing : entries) {
                if (existing.contactId == contactId && key.equals(existing.phoneKey)) {
                    existing.phoneNumber = trimmed;
                    existing.phoneLabel = label;
                    exists = true;
                    changed = true;
                    break;
                }
            }
            if (!exists) {
                entries.add(new FavoriteEntry(contactId, trimmed, label, now++));
                changed = true;
            }
        }
        if (changed) {
            getSuppressedIdsInternal().remove(contactId);
            saveState();
        }
    }

    /**
     * Removes a single favourite number for a contact.
     * @return true if the contact STILL has at least one remaining favourite number.
     */
    public synchronized boolean removeFavoriteNumber(long contactId, @Nullable String phoneNumber) {
        String key = normalizeKey(phoneNumber);
        List<FavoriteEntry> entries = getEntriesInternal();
        boolean removed = false;
        Iterator<FavoriteEntry> it = entries.iterator();
        while (it.hasNext()) {
            FavoriteEntry entry = it.next();
            if (entry.contactId == contactId
                    && (TextUtils.isEmpty(key) || key.equals(entry.phoneKey))) {
                it.remove();
                removed = true;
            }
        }
        boolean hasRemaining = hasAnyFavoriteForContact(contactId);
        if (!hasRemaining && contactId > 0) {
            getSuppressedIdsInternal().add(contactId);
        }
        if (removed || !hasRemaining) {
            saveState();
        }
        return hasRemaining;
    }

    public synchronized void removeAllForContact(long contactId) {
        if (contactId <= 0) {
            return;
        }
        List<FavoriteEntry> entries = getEntriesInternal();
        Iterator<FavoriteEntry> it = entries.iterator();
        while (it.hasNext()) {
            if (it.next().contactId == contactId) {
                it.remove();
            }
        }
        getSuppressedIdsInternal().add(contactId);
        saveState();
    }

    /**
     * Replaces the set of favourite numbers for a single contact in one batch.
     * @return true if the contact now has at least one favourite number.
     */
    public synchronized boolean replaceContactFavorites(
            long contactId,
            @Nullable List<Contact.PhoneEntry> desiredNumbers) {
        if (contactId <= 0) {
            return false;
        }
        List<FavoriteEntry> entries = getEntriesInternal();
        Map<String, FavoriteEntry> oldByKey = new HashMap<>();
        Iterator<FavoriteEntry> it = entries.iterator();
        while (it.hasNext()) {
            FavoriteEntry entry = it.next();
            if (entry.contactId == contactId) {
                oldByKey.put(entry.phoneKey, entry);
                it.remove();
            }
        }
        if (desiredNumbers != null && !desiredNumbers.isEmpty()) {
            long now = System.currentTimeMillis();
            Set<String> seenKeys = new HashSet<>();
            for (Contact.PhoneEntry phone : desiredNumbers) {
                if (phone == null || TextUtils.isEmpty(phone.number)) {
                    continue;
                }
                String trimmed = phone.number.trim();
                String key = normalizeKey(trimmed);
                if (TextUtils.isEmpty(key) || !seenKeys.add(key)) {
                    continue;
                }
                FavoriteEntry previous = oldByKey.get(key);
                String label = TextUtils.isEmpty(phone.label) ? "mobile" : phone.label.trim();
                long addedAt = previous != null ? previous.addedAtMillis : now++;
                entries.add(new FavoriteEntry(contactId, trimmed, label, addedAt));
            }
        }
        boolean hasAny = hasAnyFavoriteForContact(contactId);
        if (hasAny) {
            getSuppressedIdsInternal().remove(contactId);
        } else {
            getSuppressedIdsInternal().add(contactId);
        }
        saveState();
        return hasAny;
    }

    public synchronized void moveEntry(int fromIndex, int toIndex) {
        List<FavoriteEntry> entries = getEntriesInternal();
        if (fromIndex < 0 || toIndex < 0
                || fromIndex >= entries.size() || toIndex >= entries.size()
                || fromIndex == toIndex) {
            return;
        }
        FavoriteEntry moved = entries.remove(fromIndex);
        entries.add(toIndex, moved);
        saveState();
    }

    /** Reorders grouped contact entries so dragging a deduplicated contact row moves all its numbers together. */
    public synchronized void moveGroupedContact(int fromContactIndex, int toContactIndex) {
        List<FavoriteEntry> entries = getEntriesInternal();
        LinkedHashMap<Long, List<FavoriteEntry>> grouped = new LinkedHashMap<>();
        for (FavoriteEntry entry : entries) {
            List<FavoriteEntry> group = grouped.get(entry.contactId);
            if (group == null) {
                group = new ArrayList<>();
                grouped.put(entry.contactId, group);
            }
            group.add(entry);
        }
        List<List<FavoriteEntry>> groups = new ArrayList<>(grouped.values());
        if (fromContactIndex < 0 || toContactIndex < 0
                || fromContactIndex >= groups.size() || toContactIndex >= groups.size()
                || fromContactIndex == toContactIndex) {
            return;
        }
        List<FavoriteEntry> movedGroup = groups.remove(fromContactIndex);
        groups.add(toContactIndex, movedGroup);
        entries.clear();
        for (List<FavoriteEntry> group : groups) {
            entries.addAll(group);
        }
        saveState();
    }

    /**
     * Synchronizes stored entries with live device contacts (pruning deleted contacts/numbers,
     * refreshing labels & contact IDs, and importing starred contacts from device Contacts).
     */
    @NonNull
    public synchronized List<FavoriteContact> syncAndBuildFavoriteContacts(
            @Nullable List<Contact> contacts) {
        if (contacts == null || contacts.isEmpty()) {
            return Collections.emptyList();
        }
        Map<Long, Contact> byId = new HashMap<>(contacts.size());
        Map<String, Contact> byPhoneKey = new HashMap<>(contacts.size() * 2);
        for (Contact c : contacts) {
            byId.put(c.id, c);
            for (Contact.PhoneEntry phone : c.getValidPhones()) {
                String key = normalizeKey(phone.number);
                if (!TextUtils.isEmpty(key) && !byPhoneKey.containsKey(key)) {
                    byPhoneKey.put(key, c);
                }
            }
        }

        List<FavoriteEntry> entries = getEntriesInternal();
        Set<Long> suppressedIds = getSuppressedIdsInternal();
        boolean seeded = prefs.getBoolean(KEY_SEEDED, false);
        boolean dirty = false;

        // Clean stale suppressed IDs if device contact is no longer starred
        Iterator<Long> supIt = suppressedIds.iterator();
        while (supIt.hasNext()) {
            Long id = supIt.next();
            Contact c = byId.get(id);
            if (c == null || !c.starred) {
                supIt.remove();
                dirty = true;
            }
        }

        // Reconcile existing entries against live device contacts
        Set<String> seenCompositeKeys = new HashSet<>();
        Iterator<FavoriteEntry> entryIt = entries.iterator();
        while (entryIt.hasNext()) {
            FavoriteEntry entry = entryIt.next();
            Contact matched = byId.get(entry.contactId);
            if (matched == null && !TextUtils.isEmpty(entry.phoneKey)) {
                matched = byPhoneKey.get(entry.phoneKey);
                if (matched != null) {
                    entry.contactId = matched.id;
                    dirty = true;
                }
            }
            if (matched == null) {
                entryIt.remove();
                dirty = true;
                continue;
            }
            List<Contact.PhoneEntry> validPhones = matched.getValidPhones();
            if (validPhones.isEmpty()) {
                entryIt.remove();
                dirty = true;
                continue;
            }
            Contact.PhoneEntry matchedPhone = findMatchingPhoneEntry(validPhones, entry.phoneKey);
            if (matchedPhone == null) {
                if (validPhones.size() == 1) {
                    matchedPhone = validPhones.get(0);
                    entry.phoneNumber = matchedPhone.number;
                    entry.phoneKey = normalizeKey(matchedPhone.number);
                    entry.phoneLabel = matchedPhone.label;
                    dirty = true;
                } else {
                    entryIt.remove();
                    dirty = true;
                    continue;
                }
            } else if (!TextUtils.equals(entry.phoneLabel, matchedPhone.label)
                    || !TextUtils.equals(entry.phoneNumber, matchedPhone.number)) {
                entry.phoneNumber = matchedPhone.number;
                entry.phoneLabel = matchedPhone.label;
                dirty = true;
            }

            String composite = entry.contactId + "|" + entry.phoneKey;
            if (!seenCompositeKeys.add(composite)) {
                entryIt.remove();
                dirty = true;
            }
        }

        // Import any externally starred contacts (or initial seed on first run)
        Set<Long> activeContactIds = new HashSet<>();
        for (FavoriteEntry e : entries) {
            activeContactIds.add(e.contactId);
        }
        for (Contact c : contacts) {
            if (c.starred
                    && !suppressedIds.contains(c.id)
                    && !activeContactIds.contains(c.id)) {
                String primary = c.getPrimaryPhone();
                if (!TextUtils.isEmpty(primary)) {
                    Contact.PhoneEntry primaryEntry = findMatchingPhoneEntry(
                            c.getValidPhones(), normalizeKey(primary));
                    String label = primaryEntry != null ? primaryEntry.label : "mobile";
                    entries.add(new FavoriteEntry(c.id, primary, label, System.currentTimeMillis()));
                    activeContactIds.add(c.id);
                    dirty = true;
                }
            }
        }

        if (!seeded) {
            prefs.edit().putBoolean(KEY_SEEDED, true).apply();
        }
        if (dirty) {
            saveState();
        }

        LinkedHashMap<Long, List<FavoriteEntry>> groupedByContact = new LinkedHashMap<>();
        for (FavoriteEntry entry : entries) {
            List<FavoriteEntry> group = groupedByContact.get(entry.contactId);
            if (group == null) {
                group = new ArrayList<>();
                groupedByContact.put(entry.contactId, group);
            }
            group.add(entry);
        }

        List<FavoriteContact> resolved = new ArrayList<>(groupedByContact.size());
        for (Map.Entry<Long, List<FavoriteEntry>> groupEntry : groupedByContact.entrySet()) {
            Contact c = byId.get(groupEntry.getKey());
            List<FavoriteEntry> contactEntries = groupEntry.getValue();
            if (c != null && contactEntries != null && !contactEntries.isEmpty()) {
                FavoriteEntry primaryEntry = contactEntries.get(0);
                String combinedLabel = buildFavoriteLabelsSummary(contactEntries);
                resolved.add(new FavoriteContact(c, primaryEntry.phoneNumber, combinedLabel));
            }
        }
        return resolved;
    }

    private String buildFavoriteLabelsSummary(@NonNull List<FavoriteEntry> contactEntries) {
        if (contactEntries.size() == 1) {
            return contactEntries.get(0).phoneLabel;
        }
        LinkedHashSet<String> distinctLabels = new LinkedHashSet<>();
        for (FavoriteEntry entry : contactEntries) {
            if (!TextUtils.isEmpty(entry.phoneLabel)) {
                distinctLabels.add(entry.phoneLabel.trim());
            }
        }
        if (distinctLabels.isEmpty()) {
            return contactEntries.size() + " numbers";
        }
        if (distinctLabels.size() == 1) {
            return distinctLabels.iterator().next() + " (" + contactEntries.size() + ")";
        }
        return TextUtils.join(", ", distinctLabels);
    }

    @Nullable
    private static Contact.PhoneEntry findMatchingPhoneEntry(
            @NonNull List<Contact.PhoneEntry> phones,
            @Nullable String targetKey) {
        if (TextUtils.isEmpty(targetKey)) {
            return null;
        }
        for (Contact.PhoneEntry p : phones) {
            if (targetKey.equals(normalizeKey(p.number))) {
                return p;
            }
        }
        return null;
    }

    @NonNull
    public static String normalizeKey(@Nullable String number) {
        if (TextUtils.isEmpty(number)) {
            return "";
        }
        String key = PhoneFormatUtils.matchKey(number);
        return !TextUtils.isEmpty(key) ? key : PhoneFormatUtils.normalizeDigits(number);
    }

    @NonNull
    private List<FavoriteEntry> getEntriesInternal() {
        if (cachedEntries != null) {
            return cachedEntries;
        }
        List<FavoriteEntry> loaded = new ArrayList<>();
        String json = prefs.getString(KEY_ENTRIES_JSON, "[]");
        try {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.optJSONObject(i);
                if (obj == null) {
                    continue;
                }
                long cid = obj.optLong("contactId", -1L);
                String num = obj.optString("phoneNumber", "");
                String lbl = obj.optString("phoneLabel", "mobile");
                long addedAt = obj.optLong("addedAtMillis", 0L);
                if (cid > 0 && !TextUtils.isEmpty(num)) {
                    loaded.add(new FavoriteEntry(cid, num, lbl, addedAt));
                }
            }
        } catch (JSONException ignored) {
        }
        cachedEntries = loaded;
        return cachedEntries;
    }

    @NonNull
    private Set<Long> getSuppressedIdsInternal() {
        if (cachedSuppressedIds != null) {
            return cachedSuppressedIds;
        }
        Set<Long> loaded = new HashSet<>();
        String json = prefs.getString(KEY_SUPPRESSED_IDS_JSON, "[]");
        try {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                long id = array.optLong(i, -1L);
                if (id > 0) {
                    loaded.add(id);
                }
            }
        } catch (JSONException ignored) {
        }
        cachedSuppressedIds = loaded;
        return cachedSuppressedIds;
    }

    private void saveState() {
        JSONArray entriesArray = new JSONArray();
        for (FavoriteEntry e : getEntriesInternal()) {
            try {
                JSONObject obj = new JSONObject();
                obj.put("contactId", e.contactId);
                obj.put("phoneNumber", e.phoneNumber);
                obj.put("phoneLabel", e.phoneLabel);
                obj.put("addedAtMillis", e.addedAtMillis);
                entriesArray.put(obj);
            } catch (JSONException ignored) {
            }
        }
        JSONArray supArray = new JSONArray();
        for (Long id : getSuppressedIdsInternal()) {
            if (id != null && id > 0) {
                supArray.put(id);
            }
        }
        prefs.edit()
                .putString(KEY_ENTRIES_JSON, entriesArray.toString())
                .putString(KEY_SUPPRESSED_IDS_JSON, supArray.toString())
                .putBoolean(KEY_SEEDED, true)
                .apply();
    }
}
