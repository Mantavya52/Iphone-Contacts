package com.example.iphonecontacts.data.repository;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.provider.BlockedNumberContract;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.util.PhoneFormatUtils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Persists blocked contacts and phone numbers locally and syncs with Android's
 * {@link BlockedNumberContract} when this app is the active Default Phone App.
 */
public final class BlockedNumbersRepository {

    public static final class BlockedEntry {
        public final long contactId;
        @NonNull
        public final String number;
        @NonNull
        public final String displayName;
        public final long blockedAtMillis;

        public BlockedEntry(
                long contactId,
                @NonNull String number,
                @NonNull String displayName,
                long blockedAtMillis) {
            this.contactId = contactId;
            this.number = number;
            this.displayName = displayName;
            this.blockedAtMillis = blockedAtMillis;
        }
    }

    private static final String PREF_BLOCKED = "ios_blocked_contacts_prefs";
    private static final String KEY_BLOCKED_JSON = "blocked_entries_json";

    private static volatile BlockedNumbersRepository instance;

    private final Context appContext;
    private final SharedPreferences prefs;
    @Nullable
    private List<BlockedEntry> cachedLocalEntries;
    @Nullable
    private List<String> cachedSystemNumbers;
    private long lastSystemSyncMillis = 0L;

    private BlockedNumbersRepository(@NonNull Context context) {
        this.appContext = context.getApplicationContext();
        this.prefs = appContext.getSharedPreferences(PREF_BLOCKED, Context.MODE_PRIVATE);
    }

    @NonNull
    public static BlockedNumbersRepository getInstance(@NonNull Context context) {
        if (instance == null) {
            synchronized (BlockedNumbersRepository.class) {
                if (instance == null) {
                    instance = new BlockedNumbersRepository(context);
                }
            }
        }
        return instance;
    }

    public synchronized boolean isNumberBlocked(@Nullable String phoneNumber) {
        String targetKey = normalizeKey(phoneNumber);
        if (TextUtils.isEmpty(targetKey)) {
            return false;
        }
        if (getBlockedMatchKeys().contains(targetKey)) {
            return true;
        }
        if (canUseSystemBlockedContract() && !TextUtils.isEmpty(phoneNumber)) {
            try {
                if (BlockedNumberContract.isBlocked(appContext, phoneNumber)) {
                    return true;
                }
            } catch (Exception ignored) {
            }
        }
        return false;
    }

    public synchronized boolean isContactBlocked(@Nullable Contact contact, @Nullable String fallbackPhone) {
        List<BlockedEntry> entries = getBlockedEntriesInternal();
        if (contact != null && contact.id > 0) {
            for (BlockedEntry entry : entries) {
                if (entry.contactId == contact.id) {
                    return true;
                }
            }
            for (Contact.PhoneEntry phone : contact.phones) {
                if (isNumberBlocked(phone.number)) {
                    return true;
                }
            }
        }
        return !TextUtils.isEmpty(fallbackPhone) && isNumberBlocked(fallbackPhone);
    }

    public synchronized boolean isContactIdBlocked(long contactId) {
        if (contactId <= 0) {
            return false;
        }
        for (BlockedEntry entry : getBlockedEntriesInternal()) {
            if (entry.contactId == contactId) {
                return true;
            }
        }
        return false;
    }

    public static boolean isContactInBlockedSets(
            @Nullable Contact c,
            @Nullable Set<String> blockedKeys,
            @Nullable Set<Long> blockedIds) {
        if (c == null) {
            return false;
        }
        if (c.id > 0 && blockedIds != null && blockedIds.contains(c.id)) {
            return true;
        }
        if (blockedKeys == null || blockedKeys.isEmpty()) {
            return false;
        }
        for (Contact.PhoneEntry entry : c.phones) {
            String key = PhoneFormatUtils.matchKey(entry.number);
            if (TextUtils.isEmpty(key)) {
                key = PhoneFormatUtils.normalizeDigits(entry.number);
            }
            if (!TextUtils.isEmpty(key) && blockedKeys.contains(key)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isNumberOrContactInBlockedSets(
            long contactId,
            @Nullable String number,
            @Nullable Set<String> blockedKeys,
            @Nullable Set<Long> blockedIds) {
        if (contactId > 0 && blockedIds != null && blockedIds.contains(contactId)) {
            return true;
        }
        if (blockedKeys == null || blockedKeys.isEmpty() || TextUtils.isEmpty(number)) {
            return false;
        }
        String key = PhoneFormatUtils.matchKey(number);
        if (TextUtils.isEmpty(key)) {
            key = PhoneFormatUtils.normalizeDigits(number);
        }
        return !TextUtils.isEmpty(key) && blockedKeys.contains(key);
    }

    @NonNull
    public synchronized Set<String> getBlockedMatchKeys() {
        Set<String> keys = new HashSet<>();
        for (BlockedEntry entry : getBlockedEntriesInternal()) {
            String key = normalizeKey(entry.number);
            if (!TextUtils.isEmpty(key)) {
                keys.add(key);
            }
        }
        for (String sysNum : querySystemBlockedNumbers()) {
            String key = normalizeKey(sysNum);
            if (!TextUtils.isEmpty(key)) {
                keys.add(key);
            }
        }
        return keys;
    }

    @NonNull
    public synchronized List<BlockedEntry> getAllBlockedEntries() {
        List<BlockedEntry> combined = new ArrayList<>(getBlockedEntriesInternal());
        Set<String> seenKeys = new HashSet<>();
        for (BlockedEntry entry : combined) {
            String key = normalizeKey(entry.number);
            if (!TextUtils.isEmpty(key)) {
                seenKeys.add(key);
            }
        }
        for (String sysNum : querySystemBlockedNumbers()) {
            String key = normalizeKey(sysNum);
            if (!TextUtils.isEmpty(key) && !seenKeys.contains(key)) {
                seenKeys.add(key);
                combined.add(new BlockedEntry(-1L, sysNum, "", 0L));
            }
        }
        Collections.sort(combined, (a, b) -> Long.compare(b.blockedAtMillis, a.blockedAtMillis));
        return combined;
    }

    public synchronized void blockContact(@Nullable Contact contact, @Nullable String fallbackPhone) {
        List<BlockedEntry> entries = getBlockedEntriesInternal();
        long now = System.currentTimeMillis();
        long contactId = contact != null ? contact.id : -1L;
        String displayName = contact != null && !TextUtils.isEmpty(contact.displayName)
                ? contact.displayName
                : "";

        List<String> numbersToBlock = new ArrayList<>();
        if (contact != null && !contact.phones.isEmpty()) {
            for (Contact.PhoneEntry p : contact.phones) {
                if (!TextUtils.isEmpty(p.number)) {
                    numbersToBlock.add(p.number.trim());
                }
            }
        }
        if (numbersToBlock.isEmpty() && !TextUtils.isEmpty(fallbackPhone)) {
            numbersToBlock.add(fallbackPhone.trim());
        }

        if (numbersToBlock.isEmpty()) {
            if (contactId > 0 && !containsContactId(entries, contactId)) {
                entries.add(new BlockedEntry(contactId, "", displayName, now));
            }
        } else {
            for (String num : numbersToBlock) {
                String key = normalizeKey(num);
                boolean updatedExisting = false;
                for (int i = 0; i < entries.size(); i++) {
                    BlockedEntry existing = entries.get(i);
                    if (!TextUtils.isEmpty(key) && key.equals(normalizeKey(existing.number))) {
                        entries.set(i, new BlockedEntry(
                                contactId > 0 ? contactId : existing.contactId,
                                num,
                                !TextUtils.isEmpty(displayName) ? displayName : existing.displayName,
                                existing.blockedAtMillis > 0 ? existing.blockedAtMillis : now));
                        updatedExisting = true;
                        break;
                    }
                }
                if (!updatedExisting) {
                    entries.add(new BlockedEntry(contactId, num, displayName, now));
                }
                syncBlockToSystem(num);
            }
        }
        saveBlockedEntriesInternal(entries);
    }

    public synchronized void unblockContact(@Nullable Contact contact, @Nullable String fallbackPhone) {
        List<BlockedEntry> entries = getBlockedEntriesInternal();
        Set<String> keysToRemove = new HashSet<>();
        List<String> rawNumbersToUnblock = new ArrayList<>();
        long contactId = contact != null ? contact.id : -1L;

        if (contact != null) {
            for (Contact.PhoneEntry p : contact.phones) {
                if (!TextUtils.isEmpty(p.number)) {
                    rawNumbersToUnblock.add(p.number.trim());
                    String k = normalizeKey(p.number);
                    if (!TextUtils.isEmpty(k)) {
                        keysToRemove.add(k);
                    }
                }
            }
        }
        if (!TextUtils.isEmpty(fallbackPhone)) {
            rawNumbersToUnblock.add(fallbackPhone.trim());
            String k = normalizeKey(fallbackPhone);
            if (!TextUtils.isEmpty(k)) {
                keysToRemove.add(k);
            }
        }

        List<BlockedEntry> remaining = new ArrayList<>();
        for (BlockedEntry entry : entries) {
            boolean matchesId = contactId > 0 && entry.contactId == contactId;
            String entryKey = normalizeKey(entry.number);
            boolean matchesKey = !TextUtils.isEmpty(entryKey) && keysToRemove.contains(entryKey);
            if (matchesId || matchesKey) {
                if (!TextUtils.isEmpty(entry.number)) {
                    rawNumbersToUnblock.add(entry.number);
                }
            } else {
                remaining.add(entry);
            }
        }
        saveBlockedEntriesInternal(remaining);

        for (String num : rawNumbersToUnblock) {
            syncUnblockFromSystem(num);
        }
    }

    public synchronized void unblockNumber(@Nullable String phoneNumber) {
        unblockContact(null, phoneNumber);
    }

    private boolean containsContactId(@NonNull List<BlockedEntry> entries, long contactId) {
        for (BlockedEntry entry : entries) {
            if (entry.contactId == contactId) {
                return true;
            }
        }
        return false;
    }

    @NonNull
    private String normalizeKey(@Nullable String number) {
        if (TextUtils.isEmpty(number)) {
            return "";
        }
        String key = PhoneFormatUtils.matchKey(number);
        if (!TextUtils.isEmpty(key)) {
            return key;
        }
        return PhoneFormatUtils.normalizeDigits(number);
    }

    private boolean canUseSystemBlockedContract() {
        try {
            return BlockedNumberContract.canCurrentUserBlockNumbers(appContext);
        } catch (Exception ignored) {
            return false;
        }
    }

    @NonNull
    private List<String> querySystemBlockedNumbers() {
        long now = System.currentTimeMillis();
        if (cachedSystemNumbers != null && (now - lastSystemSyncMillis) < 5000L) {
            return cachedSystemNumbers;
        }
        if (!canUseSystemBlockedContract()) {
            cachedSystemNumbers = Collections.emptyList();
            lastSystemSyncMillis = now;
            return cachedSystemNumbers;
        }
        List<String> list = new ArrayList<>();
        ContentResolver cr = appContext.getContentResolver();
        try (Cursor c = cr.query(
                BlockedNumberContract.BlockedNumbers.CONTENT_URI,
                new String[]{BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER},
                null,
                null,
                null)) {
            if (c != null) {
                while (c.moveToNext()) {
                    String num = c.getString(0);
                    if (!TextUtils.isEmpty(num)) {
                        list.add(num);
                    }
                }
            }
        } catch (Exception ignored) {
        }
        cachedSystemNumbers = list;
        lastSystemSyncMillis = now;
        return list;
    }

    private void syncBlockToSystem(@NonNull String number) {
        cachedSystemNumbers = null;
        if (!canUseSystemBlockedContract() || TextUtils.isEmpty(number)) {
            return;
        }
        try {
            if (!BlockedNumberContract.isBlocked(appContext, number)) {
                ContentValues values = new ContentValues();
                values.put(BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER, number);
                appContext.getContentResolver().insert(
                        BlockedNumberContract.BlockedNumbers.CONTENT_URI, values);
            }
        } catch (Exception ignored) {
        }
    }

    private void syncUnblockFromSystem(@NonNull String number) {
        cachedSystemNumbers = null;
        if (!canUseSystemBlockedContract() || TextUtils.isEmpty(number)) {
            return;
        }
        try {
            BlockedNumberContract.unblock(appContext, number);
        } catch (Exception ignored) {
        }
        String targetKey = normalizeKey(number);
        if (TextUtils.isEmpty(targetKey)) {
            return;
        }
        ContentResolver cr = appContext.getContentResolver();
        try (Cursor c = cr.query(
                BlockedNumberContract.BlockedNumbers.CONTENT_URI,
                new String[]{
                        BlockedNumberContract.BlockedNumbers.COLUMN_ID,
                        BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER,
                        BlockedNumberContract.BlockedNumbers.COLUMN_E164_NUMBER
                },
                null,
                null,
                null)) {
            if (c != null) {
                while (c.moveToNext()) {
                    long rowId = c.getLong(0);
                    String origNum = c.getString(1);
                    String e164Num = c.getString(2);
                    if (targetKey.equals(normalizeKey(origNum)) || targetKey.equals(normalizeKey(e164Num))) {
                        cr.delete(
                                BlockedNumberContract.BlockedNumbers.CONTENT_URI,
                                BlockedNumberContract.BlockedNumbers.COLUMN_ID + "=?",
                                new String[]{String.valueOf(rowId)});
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    @NonNull
    private List<BlockedEntry> getBlockedEntriesInternal() {
        if (cachedLocalEntries != null) {
            return new ArrayList<>(cachedLocalEntries);
        }
        String json = prefs.getString(KEY_BLOCKED_JSON, "[]");
        List<BlockedEntry> list = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.optJSONObject(i);
                if (obj == null) {
                    continue;
                }
                long contactId = obj.optLong("contactId", -1L);
                String number = obj.optString("number", "");
                String name = obj.optString("displayName", "");
                long blockedAt = obj.optLong("blockedAt", 0L);
                if (contactId > 0 || !TextUtils.isEmpty(number)) {
                    list.add(new BlockedEntry(contactId, number, name, blockedAt));
                }
            }
        } catch (JSONException ignored) {
        }
        cachedLocalEntries = new ArrayList<>(list);
        return list;
    }

    private void saveBlockedEntriesInternal(@NonNull List<BlockedEntry> entries) {
        cachedLocalEntries = new ArrayList<>(entries);
        JSONArray array = new JSONArray();
        for (BlockedEntry entry : entries) {
            JSONObject obj = new JSONObject();
            try {
                obj.put("contactId", entry.contactId);
                obj.put("number", entry.number);
                obj.put("displayName", entry.displayName);
                obj.put("blockedAt", entry.blockedAtMillis);
                array.put(obj);
            } catch (JSONException ignored) {
            }
        }
        prefs.edit().putString(KEY_BLOCKED_JSON, array.toString()).apply();
    }
}
