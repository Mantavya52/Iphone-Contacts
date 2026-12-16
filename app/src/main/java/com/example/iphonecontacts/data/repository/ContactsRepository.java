package com.example.iphonecontacts.data.repository;

import android.content.ContentProviderOperation;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;
import android.text.TextUtils;
import android.util.LongSparseArray;

import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.data.model.ContactAccountGroup;
import com.example.iphonecontacts.util.DuplicateContactsHelper;
import com.example.iphonecontacts.util.PermissionHelper;
import com.example.iphonecontacts.util.PhoneFormatUtils;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Repository wrapping ContactsContract queries and mutations on background threads.
 */
public class ContactsRepository {

    public static class ContactsSnapshot {
        public final List<Contact> contacts;
        public final List<ContactAccountGroup> accountGroups;
        public final Contact myCard;
        public final Map<String, Contact> phoneLookupMap;

        public ContactsSnapshot(
                List<Contact> contacts,
                List<ContactAccountGroup> accountGroups,
                Contact myCard,
                Map<String, Contact> phoneLookupMap) {
            this.contacts = contacts;
            this.accountGroups = accountGroups;
            this.myCard = myCard;
            this.phoneLookupMap = phoneLookupMap;
        }
    }

    public interface SnapshotCallback {
        void onLoaded(ContactsSnapshot snapshot);
    }

    public interface ContactDetailCallback {
        void onLoaded(Contact contact);
    }

    public interface MutationCallback {
        void onComplete(boolean success, long contactId, String errorMessage);
    }

    public interface DuplicateCheckCallback {
        void onLoaded(List<DuplicateContactsHelper.DuplicateGroup> groups);
    }

    public interface MergeDuplicatesCallback {
        void onComplete(boolean success, int mergedGroupsCount, int removedContactsCount, String errorMessage);
    }

    private static final String PREF_CUSTOM_LISTS = "ios_custom_lists";
    private static final String KEY_LISTS_JSON = "lists_json";

    private final Context appContext;
    private final ExecutorService executor = Executors.newFixedThreadPool(2);

    public ContactsRepository(Context context) {
        this.appContext = context.getApplicationContext();
    }

    public void loadAllContacts(SnapshotCallback callback) {
        executor.execute(() -> {
            if (!PermissionHelper.hasReadContacts(appContext)) {
                callback.onLoaded(new ContactsSnapshot(
                        Collections.emptyList(),
                        buildEmptyAllGroup(),
                        null,
                        Collections.emptyMap()));
                return;
            }
            ContactsSnapshot snapshot = querySnapshotSync();
            callback.onLoaded(snapshot);
        });
    }

    public void loadContactDetail(long contactId, ContactDetailCallback callback) {
        loadContactDetail(contactId, null, callback);
    }

    public void loadContactDetail(long contactId, String fallbackPhone, ContactDetailCallback callback) {
        executor.execute(() -> {
            if (!PermissionHelper.hasReadContacts(appContext)) {
                callback.onLoaded(null);
                return;
            }
            Contact contact = contactId > 0 ? querySingleContactSync(contactId) : null;
            if (contact == null && !TextUtils.isEmpty(fallbackPhone)) {
                long resolvedId = findContactIdByPhoneSync(fallbackPhone);
                if (resolvedId > 0) {
                    contact = querySingleContactSync(resolvedId);
                }
            }
            callback.onLoaded(contact);
        });
    }

    public void saveContact(
            long existingContactId,
            String firstName,
            String lastName,
            String company,
            String phone,
            String email,
            String notes,
            byte[] photoBytes,
            MutationCallback callback) {
        List<Contact.PhoneEntry> phones = new ArrayList<>();
        if (!TextUtils.isEmpty(phone)) {
            phones.add(new Contact.PhoneEntry(phone.trim(), "mobile", true));
        }
        saveContact(existingContactId, firstName, lastName, company, phones, email, notes, photoBytes, callback);
    }

    public void saveContact(
            long existingContactId,
            String firstName,
            String lastName,
            String company,
            List<Contact.PhoneEntry> phones,
            String email,
            String notes,
            byte[] photoBytes,
            MutationCallback callback) {
        executor.execute(() -> {
            if (!PermissionHelper.hasWriteContacts(appContext)) {
                callback.onComplete(false, -1, "WRITE_CONTACTS permission is required.");
                return;
            }
            try {
                if (existingContactId > 0) {
                    long updatedId = updateExistingContactSync(
                            existingContactId, firstName, lastName, company, phones, email, notes, photoBytes);
                    callback.onComplete(updatedId > 0, updatedId > 0 ? updatedId : existingContactId,
                            updatedId > 0 ? null : "Could not update contact.");
                } else {
                    long newId = insertNewContactSync(firstName, lastName, company, phones, email, notes, photoBytes);
                    callback.onComplete(newId > 0, newId, newId > 0 ? null : "Could not create contact.");
                }
            } catch (Exception e) {
                String msg = TextUtils.isEmpty(e.getMessage()) ? e.getClass().getSimpleName() : e.getMessage();
                callback.onComplete(false, existingContactId, msg);
            }
        });
    }

    public void deleteContact(long contactId, MutationCallback callback) {
        executor.execute(() -> {
            if (!PermissionHelper.hasWriteContacts(appContext)) {
                callback.onComplete(false, contactId, "WRITE_CONTACTS permission is required.");
                return;
            }
            try {
                Uri uri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId);
                int rows = appContext.getContentResolver().delete(uri, null, null);
                callback.onComplete(rows > 0, contactId, rows > 0 ? null : "Delete failed.");
            } catch (Exception e) {
                callback.onComplete(false, contactId, e.getMessage());
            }
        });
    }

    public void findDuplicateContacts(DuplicateCheckCallback callback) {
        executor.execute(() -> {
            if (!PermissionHelper.hasReadContacts(appContext)) {
                if (callback != null) {
                    callback.onLoaded(Collections.emptyList());
                }
                return;
            }
            ContactsSnapshot snapshot = querySnapshotSync();
            List<DuplicateContactsHelper.DuplicateGroup> groups =
                    DuplicateContactsHelper.findDuplicates(snapshot.contacts);
            if (callback != null) {
                callback.onLoaded(groups);
            }
        });
    }

    public void mergeDuplicateGroup(List<Long> contactIds, MergeDuplicatesCallback callback) {
        executor.execute(() -> {
            if (!PermissionHelper.hasWriteContacts(appContext)) {
                if (callback != null) {
                    callback.onComplete(false, 0, 0, "WRITE_CONTACTS permission is required.");
                }
                return;
            }
            try {
                int removed = mergeDuplicateGroupSync(contactIds);
                if (callback != null) {
                    callback.onComplete(removed > 0, removed > 0 ? 1 : 0, removed,
                            removed > 0 ? null : "Could not merge duplicate contacts.");
                }
            } catch (Exception e) {
                String msg = TextUtils.isEmpty(e.getMessage()) ? e.getClass().getSimpleName() : e.getMessage();
                if (callback != null) {
                    callback.onComplete(false, 0, 0, msg);
                }
            }
        });
    }

    public void mergeAllDuplicateGroups(List<List<Long>> groups, MergeDuplicatesCallback callback) {
        executor.execute(() -> {
            if (!PermissionHelper.hasWriteContacts(appContext)) {
                if (callback != null) {
                    callback.onComplete(false, 0, 0, "WRITE_CONTACTS permission is required.");
                }
                return;
            }
            if (groups == null || groups.isEmpty()) {
                if (callback != null) {
                    callback.onComplete(false, 0, 0, "No duplicate groups to merge.");
                }
                return;
            }
            int mergedGroups = 0;
            int totalRemoved = 0;
            String lastError = null;
            for (List<Long> ids : groups) {
                try {
                    int removed = mergeDuplicateGroupSync(ids);
                    if (removed > 0) {
                        mergedGroups++;
                        totalRemoved += removed;
                    }
                } catch (Exception e) {
                    lastError = TextUtils.isEmpty(e.getMessage())
                            ? e.getClass().getSimpleName()
                            : e.getMessage();
                }
            }
            if (callback != null) {
                callback.onComplete(mergedGroups > 0, mergedGroups, totalRemoved,
                        mergedGroups > 0 ? null : (lastError != null ? lastError : "Could not merge duplicate contacts."));
            }
        });
    }

    public void updateContactNotes(long contactId, String notes, MutationCallback callback) {
        executor.execute(() -> {
            if (!PermissionHelper.hasWriteContacts(appContext)) {
                if (callback != null) {
                    callback.onComplete(false, contactId, "WRITE_CONTACTS permission is required.");
                }
                return;
            }
            if (contactId <= 0) {
                if (callback != null) {
                    callback.onComplete(false, contactId, "Invalid contact.");
                }
                return;
            }
            try {
                ContentResolver cr = appContext.getContentResolver();
                String trimmedNote = notes == null ? "" : notes.trim();
                long rawContactId = resolveWritableRawContactIdOrThrow(contactId, false);
                if (rawContactId > 0) {
                    ArrayList<ContentProviderOperation> ops = new ArrayList<>();
                    upsertSingleValue(cr, ops, rawContactId,
                            ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE,
                            ContactsContract.CommonDataKinds.Note.NOTE,
                            trimmedNote);
                    if (!ops.isEmpty()) {
                        cr.applyBatch(ContactsContract.AUTHORITY, ops);
                    }
                    long resolvedId = resolveUpdatedContactId(contactId, rawContactId);
                    if (callback != null) {
                        callback.onComplete(true, resolvedId, null);
                    }
                    return;
                }

                long anchorRawId = findAnchorRawContactIdOrThrow(contactId);
                Contact existing = querySingleContactSync(contactId);
                String first = existing == null ? null : (!TextUtils.isEmpty(existing.firstName) ? existing.firstName : existing.displayName);
                String last = existing == null ? null : existing.lastName;
                long newRawId = insertLocalRawContactAndAggregate(
                        anchorRawId, first, last, null, null, null, trimmedNote, null);
                long resolvedId = resolveUpdatedContactId(contactId, newRawId);
                if (callback != null) {
                    callback.onComplete(true, resolvedId, null);
                }
            } catch (Exception e) {
                if (callback != null) {
                    callback.onComplete(false, contactId, e.getMessage());
                }
            }
        });
    }

    public void updateContactPhoto(long contactId, byte[] photoBytes, MutationCallback callback) {
        executor.execute(() -> {
            if (!PermissionHelper.hasWriteContacts(appContext)) {
                if (callback != null) {
                    callback.onComplete(false, contactId, "WRITE_CONTACTS permission is required.");
                }
                return;
            }
            if (contactId <= 0 || photoBytes == null || photoBytes.length == 0) {
                if (callback != null) {
                    callback.onComplete(false, contactId, "Invalid photo or contact.");
                }
                return;
            }
            try {
                ContentResolver cr = appContext.getContentResolver();
                long rawContactId = resolveWritableRawContactIdOrThrow(contactId, false);
                if (rawContactId > 0) {
                    ArrayList<ContentProviderOperation> ops = new ArrayList<>();
                    appendReplacePhotoOps(ops, rawContactId, photoBytes);
                    cr.applyBatch(ContactsContract.AUTHORITY, ops);
                    long resolvedId = resolveUpdatedContactId(contactId, rawContactId);
                    if (callback != null) {
                        callback.onComplete(true, resolvedId, null);
                    }
                    return;
                }

                long anchorRawId = findAnchorRawContactIdOrThrow(contactId);
                Contact existing = querySingleContactSync(contactId);
                String first = existing == null ? null : (!TextUtils.isEmpty(existing.firstName) ? existing.firstName : existing.displayName);
                String last = existing == null ? null : existing.lastName;
                long newRawId = insertLocalRawContactAndAggregate(
                        anchorRawId, first, last, null, null, null, null, photoBytes);
                long resolvedId = resolveUpdatedContactId(contactId, newRawId);
                if (callback != null) {
                    callback.onComplete(true, resolvedId, null);
                }
            } catch (Exception e) {
                if (callback != null) {
                    callback.onComplete(false, contactId, e.getMessage());
                }
            }
        });
    }

    public void setDefaultPhone(long contactId, String defaultNumber, MutationCallback callback) {
        executor.execute(() -> {
            if (!PermissionHelper.hasWriteContacts(appContext)) {
                if (callback != null) {
                    callback.onComplete(false, contactId, "WRITE_CONTACTS permission is required.");
                }
                return;
            }
            if (contactId <= 0) {
                if (callback != null) {
                    callback.onComplete(false, contactId, "Invalid contact.");
                }
                return;
            }
            try {
                setDefaultPhoneSync(contactId, defaultNumber);
                if (callback != null) {
                    callback.onComplete(true, contactId, null);
                }
            } catch (Exception e) {
                if (callback != null) {
                    callback.onComplete(false, contactId, e.getMessage());
                }
            }
        });
    }

    public void setContactStarred(long contactId, boolean starred, Runnable onDone) {
        executor.execute(() -> {
            if (PermissionHelper.hasWriteContacts(appContext) && contactId > 0) {
                android.content.ContentValues values = new android.content.ContentValues();
                values.put(ContactsContract.Contacts.STARRED, starred ? 1 : 0);
                Uri uri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId);
                try {
                    appContext.getContentResolver().update(uri, values, null, null);
                } catch (Exception ignored) {
                }
            }
            if (onDone != null) {
                onDone.run();
            }
        });
    }

    public void setContactsStarred(List<Long> contactIds, boolean starred, Runnable onDone) {
        executor.execute(() -> {
            if (PermissionHelper.hasWriteContacts(appContext) && contactIds != null) {
                android.content.ContentValues values = new android.content.ContentValues();
                values.put(ContactsContract.Contacts.STARRED, starred ? 1 : 0);
                for (Long contactId : contactIds) {
                    if (contactId != null && contactId > 0) {
                        Uri uri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId);
                        try {
                            appContext.getContentResolver().update(uri, values, null, null);
                        } catch (Exception ignored) {
                        }
                    }
                }
            }
            if (onDone != null) {
                onDone.run();
            }
        });
    }

    public void addCustomList(String title, Runnable onDone) {
        executor.execute(() -> {
            if (!TextUtils.isEmpty(title)) {
                List<String> current = getCustomListNames();
                String trimmed = title.trim();
                if (!current.contains(trimmed)) {
                    current.add(trimmed);
                    saveCustomListNames(current);
                }
            }
            if (onDone != null) {
                onDone.run();
            }
        });
    }

    public void removeCustomList(String title, Runnable onDone) {
        executor.execute(() -> {
            List<String> current = getCustomListNames();
            current.remove(title);
            saveCustomListNames(current);
            if (onDone != null) {
                onDone.run();
            }
        });
    }

    private List<String> getCustomListNames() {
        SharedPreferences prefs = appContext.getSharedPreferences(PREF_CUSTOM_LISTS, Context.MODE_PRIVATE);
        String json = prefs.getString(KEY_LISTS_JSON, "[]");
        List<String> list = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                String item = array.optString(i);
                if (!TextUtils.isEmpty(item)) {
                    list.add(item);
                }
            }
        } catch (JSONException ignored) {
        }
        return list;
    }

    private void saveCustomListNames(List<String> names) {
        JSONArray array = new JSONArray();
        for (String name : names) {
            array.put(name);
        }
        appContext.getSharedPreferences(PREF_CUSTOM_LISTS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LISTS_JSON, array.toString())
                .apply();
    }

    private List<ContactAccountGroup> buildEmptyAllGroup() {
        List<ContactAccountGroup> list = new ArrayList<>();
        list.add(new ContactAccountGroup(
                "all", "", "All Contacts", "", ContactAccountGroup.TYPE_ALL, 0, true, false, -1));
        return list;
    }

    private ContactsSnapshot querySnapshotSync() {
        ContentResolver cr = appContext.getContentResolver();
        LongSparseArray<Contact> byId = new LongSparseArray<>();
        List<Contact> ordered = new ArrayList<>();

        String[] contactProj = new String[]{
                ContactsContract.Contacts._ID,
                ContactsContract.Contacts.LOOKUP_KEY,
                ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
                ContactsContract.Contacts.PHOTO_URI,
                ContactsContract.Contacts.PHOTO_THUMBNAIL_URI,
                ContactsContract.Contacts.STARRED,
                ContactsContract.Contacts.TIMES_CONTACTED
        };

        try (Cursor c = cr.query(
                ContactsContract.Contacts.CONTENT_URI,
                contactProj,
                null,
                null,
                ContactsContract.Contacts.DISPLAY_NAME_PRIMARY + " COLLATE NOCASE ASC")) {
            if (c != null) {
                int idIdx = c.getColumnIndex(ContactsContract.Contacts._ID);
                int keyIdx = c.getColumnIndex(ContactsContract.Contacts.LOOKUP_KEY);
                int nameIdx = c.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY);
                int photoIdx = c.getColumnIndex(ContactsContract.Contacts.PHOTO_URI);
                int thumbIdx = c.getColumnIndex(ContactsContract.Contacts.PHOTO_THUMBNAIL_URI);
                int starIdx = c.getColumnIndex(ContactsContract.Contacts.STARRED);
                int timesIdx = c.getColumnIndex(ContactsContract.Contacts.TIMES_CONTACTED);

                while (c.moveToNext()) {
                    long id = c.getLong(idIdx);
                    String key = keyIdx >= 0 ? c.getString(keyIdx) : "";
                    String name = nameIdx >= 0 ? c.getString(nameIdx) : "";
                    Contact contact = new Contact(id, key, name);
                    String fullPhoto = photoIdx >= 0 ? c.getString(photoIdx) : null;
                    String thumbPhoto = thumbIdx >= 0 ? c.getString(thumbIdx) : null;
                    contact.photoUri = !TextUtils.isEmpty(fullPhoto) ? fullPhoto : thumbPhoto;
                    contact.starred = starIdx >= 0 && c.getInt(starIdx) == 1;
                    contact.timesContacted = timesIdx >= 0 ? c.getInt(timesIdx) : 0;
                    byId.put(id, contact);
                    ordered.add(contact);
                }
            }
        } catch (Exception ignored) {
        }

        // Bulk load phones
        Map<String, Contact> phoneLookup = new HashMap<>();
        String[] phoneProj = new String[]{
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.TYPE,
                ContactsContract.CommonDataKinds.Phone.LABEL,
                ContactsContract.CommonDataKinds.Phone.IS_PRIMARY,
                ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY
        };
        try (Cursor pc = cr.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, phoneProj, null, null, null)) {
            if (pc != null) {
                int cidIdx = pc.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID);
                int numIdx = pc.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER);
                int typeIdx = pc.getColumnIndex(ContactsContract.CommonDataKinds.Phone.TYPE);
                int lblIdx = pc.getColumnIndex(ContactsContract.CommonDataKinds.Phone.LABEL);
                int primIdx = pc.getColumnIndex(ContactsContract.CommonDataKinds.Phone.IS_PRIMARY);
                int superPrimIdx = pc.getColumnIndex(ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY);
                while (pc.moveToNext()) {
                    long cid = pc.getLong(cidIdx);
                    Contact contact = byId.get(cid);
                    if (contact == null) {
                        continue;
                    }
                    String num = numIdx >= 0 ? pc.getString(numIdx) : "";
                    if (TextUtils.isEmpty(num)) {
                        continue;
                    }
                    int type = typeIdx >= 0 ? pc.getInt(typeIdx) : ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE;
                    String customLbl = lblIdx >= 0 ? pc.getString(lblIdx) : null;
                    String label = ContactsContract.CommonDataKinds.Phone.getTypeLabel(
                            appContext.getResources(), type, customLbl).toString().toLowerCase();
                    boolean isPrimary = primIdx >= 0 && pc.getInt(primIdx) > 0;
                    boolean isDefault = superPrimIdx >= 0 && pc.getInt(superPrimIdx) > 0;
                    addOrMergePhoneEntry(contact.phones, num, label, isPrimary, isDefault);
                    String key = PhoneFormatUtils.matchKey(num);
                    if (!TextUtils.isEmpty(key) && !phoneLookup.containsKey(key)) {
                        phoneLookup.put(key, contact);
                    }
                }
            }
        } catch (Exception ignored) {
        }

        // Bulk load emails
        String[] emailProj = new String[]{
                ContactsContract.CommonDataKinds.Email.CONTACT_ID,
                ContactsContract.CommonDataKinds.Email.ADDRESS,
                ContactsContract.CommonDataKinds.Email.TYPE,
                ContactsContract.CommonDataKinds.Email.LABEL
        };
        try (Cursor ec = cr.query(ContactsContract.CommonDataKinds.Email.CONTENT_URI, emailProj, null, null, null)) {
            if (ec != null) {
                int cidIdx = ec.getColumnIndex(ContactsContract.CommonDataKinds.Email.CONTACT_ID);
                int addrIdx = ec.getColumnIndex(ContactsContract.CommonDataKinds.Email.ADDRESS);
                int typeIdx = ec.getColumnIndex(ContactsContract.CommonDataKinds.Email.TYPE);
                int lblIdx = ec.getColumnIndex(ContactsContract.CommonDataKinds.Email.LABEL);
                while (ec.moveToNext()) {
                    long cid = ec.getLong(cidIdx);
                    Contact contact = byId.get(cid);
                    if (contact == null) {
                        continue;
                    }
                    String addr = addrIdx >= 0 ? ec.getString(addrIdx) : "";
                    if (!TextUtils.isEmpty(addr)) {
                        int type = typeIdx >= 0 ? ec.getInt(typeIdx) : ContactsContract.CommonDataKinds.Email.TYPE_HOME;
                        String customLbl = lblIdx >= 0 ? ec.getString(lblIdx) : null;
                        String label = ContactsContract.CommonDataKinds.Email.getTypeLabel(
                                appContext.getResources(), type, customLbl).toString().toLowerCase();
                        contact.emails.add(new Contact.EmailEntry(addr, label));
                    }
                }
            }
        } catch (Exception ignored) {
        }

        // Bulk load company/organization
        String[] orgProj = new String[]{
                ContactsContract.Data.CONTACT_ID,
                ContactsContract.CommonDataKinds.Organization.COMPANY
        };
        String orgSel = ContactsContract.Data.MIMETYPE + " = ?";
        String[] orgArgs = new String[]{ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE};
        try (Cursor oc = cr.query(ContactsContract.Data.CONTENT_URI, orgProj, orgSel, orgArgs, null)) {
            if (oc != null) {
                int cidIdx = oc.getColumnIndex(ContactsContract.Data.CONTACT_ID);
                int compIdx = oc.getColumnIndex(ContactsContract.CommonDataKinds.Organization.COMPANY);
                while (oc.moveToNext()) {
                    long cid = oc.getLong(cidIdx);
                    Contact contact = byId.get(cid);
                    if (contact != null && TextUtils.isEmpty(contact.company)) {
                        String comp = compIdx >= 0 ? oc.getString(compIdx) : "";
                        if (!TextUtils.isEmpty(comp)) {
                            contact.company = comp;
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }

        // Bulk load RawContacts account info
        Map<String, Set<Long>> accountContactIds = new LinkedHashMap<>();
        Map<String, String> accountTypes = new HashMap<>();
        String[] rawProj = new String[]{
                ContactsContract.RawContacts.CONTACT_ID,
                ContactsContract.RawContacts.ACCOUNT_NAME,
                ContactsContract.RawContacts.ACCOUNT_TYPE
        };
        try (Cursor rc = cr.query(ContactsContract.RawContacts.CONTENT_URI, rawProj,
                ContactsContract.RawContacts.DELETED + "=0", null, null)) {
            if (rc != null) {
                int cidIdx = rc.getColumnIndex(ContactsContract.RawContacts.CONTACT_ID);
                int accNameIdx = rc.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_NAME);
                int accTypeIdx = rc.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_TYPE);
                while (rc.moveToNext()) {
                    long cid = rc.getLong(cidIdx);
                    if (byId.get(cid) == null) {
                        continue;
                    }
                    String accName = accNameIdx >= 0 ? rc.getString(accNameIdx) : null;
                    String accType = accTypeIdx >= 0 ? rc.getString(accTypeIdx) : null;
                    String normalizedName = TextUtils.isEmpty(accName) ? "On This Device" : accName;
                    String normalizedType = TextUtils.isEmpty(accType) ? "local" : accType;

                    Contact contact = byId.get(cid);
                    if (TextUtils.isEmpty(contact.accountName)) {
                        contact.accountName = normalizedName;
                        contact.accountType = normalizedType;
                    }
                    String mapKey = normalizedName + "||" + normalizedType;
                    Set<Long> set = accountContactIds.get(mapKey);
                    if (set == null) {
                        set = new HashSet<>();
                        accountContactIds.put(mapKey, set);
                        accountTypes.put(mapKey, normalizedType);
                    }
                    set.add(cid);
                }
            }
        } catch (Exception ignored) {
        }

        // Sort contacts alphabetically with # last
        Collections.sort(ordered, new Comparator<Contact>() {
            @Override
            public int compare(Contact a, Contact b) {
                String sa = a.getSectionLetter();
                String sb = b.getSectionLetter();
                boolean aHash = "#".equals(sa);
                boolean bHash = "#".equals(sb);
                if (aHash != bHash) {
                    return aHash ? 1 : -1;
                }
                String na = a.displayName == null ? "" : a.displayName;
                String nb = b.displayName == null ? "" : b.displayName;
                return na.compareToIgnoreCase(nb);
            }
        });

        // Build account groups for Lists screen
        List<ContactAccountGroup> groups = new ArrayList<>();
        groups.add(new ContactAccountGroup(
                "all",
                "",
                "All Contacts",
                "",
                ContactAccountGroup.TYPE_ALL,
                ordered.size(),
                true,
                false,
                -1));

        for (Map.Entry<String, Set<Long>> entry : accountContactIds.entrySet()) {
            String key = entry.getKey();
            String[] parts = key.split("\\|\\|", 2);
            String accName = parts[0];
            String accType = parts.length > 1 ? parts[1] : "local";
            groups.add(new ContactAccountGroup(
                    key,
                    accName,
                    "All " + accName,
                    accName,
                    accType,
                    entry.getValue().size(),
                    false,
                    false,
                    -1));
        }

        // Add any custom lists created via Add List
        List<String> customLists = getCustomListNames();
        for (String listName : customLists) {
            groups.add(new ContactAccountGroup(
                    "custom_" + listName,
                    listName,
                    listName,
                    listName,
                    ContactAccountGroup.TYPE_CUSTOM,
                    0,
                    false,
                    true,
                    -1));
        }

        Contact myCard = queryMyCardSync();
        return new ContactsSnapshot(ordered, groups, myCard, phoneLookup);
    }

    private Contact queryMyCardSync() {
        ContentResolver cr = appContext.getContentResolver();
        String[] proj = new String[]{
                ContactsContract.Profile._ID,
                ContactsContract.Profile.DISPLAY_NAME_PRIMARY,
                ContactsContract.Profile.PHOTO_URI,
                ContactsContract.Profile.PHOTO_THUMBNAIL_URI
        };
        try (Cursor c = cr.query(ContactsContract.Profile.CONTENT_URI, proj, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                long id = c.getLong(0);
                String name = c.getString(1);
                String fullPhoto = c.getString(2);
                String thumbPhoto = c.getString(3);
                if (!TextUtils.isEmpty(name)) {
                    Contact profile = new Contact(id, "", name);
                    profile.photoUri = !TextUtils.isEmpty(fullPhoto) ? fullPhoto : thumbPhoto;
                    return profile;
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private Contact querySingleContactSync(long contactId) {
        ContentResolver cr = appContext.getContentResolver();
        boolean isProfile = ContactsContract.isProfileId(contactId);
        Uri uri = isProfile
                ? ContactsContract.Profile.CONTENT_URI
                : ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId);
        Contact contact = null;
        try (Cursor c = cr.query(uri, new String[]{
                ContactsContract.Contacts._ID,
                ContactsContract.Contacts.LOOKUP_KEY,
                ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
                ContactsContract.Contacts.PHOTO_URI,
                ContactsContract.Contacts.PHOTO_THUMBNAIL_URI,
                ContactsContract.Contacts.STARRED
        }, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                contact = new Contact(
                        c.getLong(0),
                        c.getString(1),
                        c.getString(2));
                String fullPhoto = c.getString(3);
                String thumbPhoto = c.getString(4);
                contact.photoUri = !TextUtils.isEmpty(fullPhoto) ? fullPhoto : thumbPhoto;
                contact.starred = c.getInt(5) == 1;
            }
        } catch (Exception ignored) {
        }
        if (contact == null) {
            return null;
        }

        Uri dataUri = isProfile
                ? Uri.withAppendedPath(ContactsContract.Profile.CONTENT_URI,
                        ContactsContract.Contacts.Data.CONTENT_DIRECTORY)
                : ContactsContract.Data.CONTENT_URI;
        String sel = isProfile ? null : (ContactsContract.Data.CONTACT_ID + " = ?");
        String[] args = isProfile ? null : new String[]{String.valueOf(contactId)};
        try (Cursor dc = cr.query(dataUri, null, sel, args, null)) {
            if (dc != null) {
                int mimeIdx = dc.getColumnIndex(ContactsContract.Data.MIMETYPE);
                while (dc.moveToNext()) {
                    String mime = mimeIdx >= 0 ? dc.getString(mimeIdx) : null;
                    if (ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE.equals(mime)) {
                        int gIdx = dc.getColumnIndex(ContactsContract.CommonDataKinds.StructuredName.GIVEN_NAME);
                        int fIdx = dc.getColumnIndex(ContactsContract.CommonDataKinds.StructuredName.FAMILY_NAME);
                        if (gIdx >= 0) contact.firstName = dc.getString(gIdx);
                        if (fIdx >= 0) contact.lastName = dc.getString(fIdx);
                    } else if (ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE.equals(mime)) {
                        int nIdx = dc.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER);
                        int tIdx = dc.getColumnIndex(ContactsContract.CommonDataKinds.Phone.TYPE);
                        int lIdx = dc.getColumnIndex(ContactsContract.CommonDataKinds.Phone.LABEL);
                        int pIdx = dc.getColumnIndex(ContactsContract.CommonDataKinds.Phone.IS_PRIMARY);
                        int spIdx = dc.getColumnIndex(ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY);
                        String num = nIdx >= 0 ? dc.getString(nIdx) : "";
                        if (!TextUtils.isEmpty(num)) {
                            int type = tIdx >= 0 ? dc.getInt(tIdx) : ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE;
                            String customLbl = lIdx >= 0 ? dc.getString(lIdx) : null;
                            String label = ContactsContract.CommonDataKinds.Phone.getTypeLabel(
                                    appContext.getResources(), type, customLbl).toString().toLowerCase();
                            boolean isPrim = pIdx >= 0 && dc.getInt(pIdx) > 0;
                            boolean isDef = spIdx >= 0 && dc.getInt(spIdx) > 0;
                            addOrMergePhoneEntry(contact.phones, num, label, isPrim, isDef);
                        }
                    } else if (ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE.equals(mime)) {
                        int eIdx = dc.getColumnIndex(ContactsContract.CommonDataKinds.Email.ADDRESS);
                        int tIdx = dc.getColumnIndex(ContactsContract.CommonDataKinds.Email.TYPE);
                        int lIdx = dc.getColumnIndex(ContactsContract.CommonDataKinds.Email.LABEL);
                        String addr = eIdx >= 0 ? dc.getString(eIdx) : "";
                        if (!TextUtils.isEmpty(addr)) {
                            int type = tIdx >= 0 ? dc.getInt(tIdx) : ContactsContract.CommonDataKinds.Email.TYPE_HOME;
                            String customLbl = lIdx >= 0 ? dc.getString(lIdx) : null;
                            String label = ContactsContract.CommonDataKinds.Email.getTypeLabel(
                                    appContext.getResources(), type, customLbl).toString().toLowerCase();
                            contact.emails.add(new Contact.EmailEntry(addr, label));
                        }
                    } else if (ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE.equals(mime)) {
                        int cIdx = dc.getColumnIndex(ContactsContract.CommonDataKinds.Organization.COMPANY);
                        if (cIdx >= 0) contact.company = dc.getString(cIdx);
                    } else if (ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE.equals(mime)) {
                        int noteIdx = dc.getColumnIndex(ContactsContract.CommonDataKinds.Note.NOTE);
                        if (noteIdx >= 0) contact.notes = dc.getString(noteIdx);
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return contact;
    }

    private long insertNewContactSync(
            String firstName,
            String lastName,
            String company,
            List<Contact.PhoneEntry> phones,
            String email,
            String notes,
            byte[] photoBytes) throws Exception {
        ArrayList<ContentProviderOperation> ops = new ArrayList<>();
        appendNewRawContactWithDataOps(ops, firstName, lastName, company, phones, email, notes, photoBytes);

        android.content.ContentProviderResult[] results =
                appContext.getContentResolver().applyBatch(ContactsContract.AUTHORITY, ops);
        if (results.length > 0 && results[0].uri != null) {
            long rawId = ContentUris.parseId(results[0].uri);
            return lookupContactIdForRaw(rawId);
        }
        return -1;
    }

    private void appendNewRawContactWithDataOps(
            ArrayList<ContentProviderOperation> ops,
            String firstName,
            String lastName,
            String company,
            List<Contact.PhoneEntry> phones,
            String email,
            String notes,
            byte[] photoBytes) {
        ops.add(ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
                .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null)
                .build());

        if (!TextUtils.isEmpty(firstName) || !TextUtils.isEmpty(lastName)) {
            ops.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(ContactsContract.Data.MIMETYPE,
                            ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.StructuredName.GIVEN_NAME,
                            firstName == null ? "" : firstName.trim())
                    .withValue(ContactsContract.CommonDataKinds.StructuredName.FAMILY_NAME,
                            lastName == null ? "" : lastName.trim())
                    .build());
        }

        if (!TextUtils.isEmpty(company)) {
            ops.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(ContactsContract.Data.MIMETYPE,
                            ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.Organization.COMPANY, company.trim())
                    .withValue(ContactsContract.CommonDataKinds.Organization.TYPE,
                            ContactsContract.CommonDataKinds.Organization.TYPE_WORK)
                    .build());
        }

        if (phones != null) {
            boolean defaultAssigned = false;
            for (int i = 0; i < phones.size(); i++) {
                Contact.PhoneEntry entry = phones.get(i);
                if (entry == null || TextUtils.isEmpty(entry.number)) {
                    continue;
                }
                boolean markDefault = entry.isDefault && !defaultAssigned;
                if (markDefault) {
                    defaultAssigned = true;
                }
                ops.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                        .withValue(ContactsContract.Data.MIMETYPE,
                                ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                        .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, entry.number.trim())
                        .withValue(ContactsContract.CommonDataKinds.Phone.TYPE, mapPhoneLabelToType(entry.label))
                        .withValue(ContactsContract.CommonDataKinds.Phone.IS_PRIMARY, markDefault ? 1 : 0)
                        .withValue(ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY, markDefault ? 1 : 0)
                        .build());
            }
        }

        if (!TextUtils.isEmpty(email)) {
            ops.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(ContactsContract.Data.MIMETYPE,
                            ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.Email.ADDRESS, email.trim())
                    .withValue(ContactsContract.CommonDataKinds.Email.TYPE,
                            ContactsContract.CommonDataKinds.Email.TYPE_HOME)
                    .build());
        }

        if (!TextUtils.isEmpty(notes)) {
            ops.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(ContactsContract.Data.MIMETYPE,
                            ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.Note.NOTE, notes.trim())
                    .build());
        }

        if (photoBytes != null && photoBytes.length > 0) {
            ops.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(ContactsContract.Data.MIMETYPE,
                            ContactsContract.CommonDataKinds.Photo.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.Photo.PHOTO, photoBytes)
                    .withValue(ContactsContract.Data.IS_PRIMARY, 1)
                    .withValue(ContactsContract.Data.IS_SUPER_PRIMARY, 1)
                    .build());
        }
    }

    private long updateExistingContactSync(
            long contactId,
            String firstName,
            String lastName,
            String company,
            List<Contact.PhoneEntry> phones,
            String email,
            String notes,
            byte[] photoBytes) throws Exception {
        long rawContactId = resolveWritableRawContactIdOrThrow(contactId, true);
        if (rawContactId <= 0) {
            long anchorRawId = findAnchorRawContactIdOrThrow(contactId);
            long newRawId = insertLocalRawContactAndAggregate(
                    anchorRawId, firstName, lastName, company, phones, email, notes, photoBytes);
            long resolvedId = resolveUpdatedContactId(contactId, newRawId);
            if (resolvedId > 0) {
                try {
                    setDefaultPhoneSync(resolvedId, findSelectedDefaultNumber(phones));
                } catch (Exception ignored) {
                }
            }
            return resolvedId;
        }

        ContentResolver cr = appContext.getContentResolver();
        Uri dataUri = dataUriForRawContact(rawContactId);
        ArrayList<ContentProviderOperation> ops = new ArrayList<>();

        upsertMimeField(cr, ops, rawContactId,
                ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE,
                new String[]{
                        ContactsContract.CommonDataKinds.StructuredName.GIVEN_NAME,
                        ContactsContract.CommonDataKinds.StructuredName.FAMILY_NAME
                },
                new String[]{
                        firstName == null ? "" : firstName.trim(),
                        lastName == null ? "" : lastName.trim()
                });

        upsertSingleValue(cr, ops, rawContactId,
                ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE,
                ContactsContract.CommonDataKinds.Organization.COMPANY,
                company == null ? "" : company.trim());

        // Replace phone rows on this writable raw contact so multiple numbers are preserved/added cleanly
        ops.add(ContentProviderOperation.newDelete(dataUri)
                .withSelection(ContactsContract.Data.RAW_CONTACT_ID + "=? AND " + ContactsContract.Data.MIMETYPE + "=?",
                        new String[]{String.valueOf(rawContactId),
                                ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE})
                .build());
        String selectedDefaultNumber = findSelectedDefaultNumber(phones);
        if (phones != null) {
            boolean defaultAssigned = false;
            for (Contact.PhoneEntry entry : phones) {
                if (entry == null || TextUtils.isEmpty(entry.number)) {
                    continue;
                }
                boolean markDefault = entry.isDefault && !defaultAssigned;
                if (markDefault) {
                    defaultAssigned = true;
                }
                ops.add(ContentProviderOperation.newInsert(dataUri)
                        .withValue(ContactsContract.Data.RAW_CONTACT_ID, rawContactId)
                        .withValue(ContactsContract.Data.MIMETYPE,
                                ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                        .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, entry.number.trim())
                        .withValue(ContactsContract.CommonDataKinds.Phone.TYPE, mapPhoneLabelToType(entry.label))
                        .withValue(ContactsContract.CommonDataKinds.Phone.IS_PRIMARY, markDefault ? 1 : 0)
                        .withValue(ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY, markDefault ? 1 : 0)
                        .build());
            }
        }

        upsertSingleValue(cr, ops, rawContactId,
                ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE,
                ContactsContract.CommonDataKinds.Email.ADDRESS,
                email == null ? "" : email.trim());

        upsertSingleValue(cr, ops, rawContactId,
                ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE,
                ContactsContract.CommonDataKinds.Note.NOTE,
                notes == null ? "" : notes.trim());

        if (photoBytes != null && photoBytes.length > 0) {
            appendReplacePhotoOps(ops, rawContactId, photoBytes);
        }

        if (!ops.isEmpty()) {
            cr.applyBatch(ContactsContract.AUTHORITY, ops);
        }
        long resolvedContactId = resolveUpdatedContactId(contactId, rawContactId);
        if (resolvedContactId > 0) {
            try {
                setDefaultPhoneSync(resolvedContactId, selectedDefaultNumber);
            } catch (Exception ignored) {
            }
        }
        return resolvedContactId;
    }

    private void appendReplacePhotoOps(
            ArrayList<ContentProviderOperation> ops,
            long rawContactId,
            byte[] photoBytes) {
        Uri dataUri = dataUriForRawContact(rawContactId);
        ops.add(ContentProviderOperation.newDelete(dataUri)
                .withSelection(ContactsContract.Data.RAW_CONTACT_ID + "=? AND " + ContactsContract.Data.MIMETYPE + "=?",
                        new String[]{String.valueOf(rawContactId),
                                ContactsContract.CommonDataKinds.Photo.CONTENT_ITEM_TYPE})
                .build());
        ops.add(ContentProviderOperation.newInsert(dataUri)
                .withValue(ContactsContract.Data.RAW_CONTACT_ID, rawContactId)
                .withValue(ContactsContract.Data.MIMETYPE,
                        ContactsContract.CommonDataKinds.Photo.CONTENT_ITEM_TYPE)
                .withValue(ContactsContract.CommonDataKinds.Photo.PHOTO, photoBytes)
                .withValue(ContactsContract.Data.IS_PRIMARY, 1)
                .withValue(ContactsContract.Data.IS_SUPER_PRIMARY, 1)
                .build());
    }

    private int mapPhoneLabelToType(String label) {
        if (label == null) {
            return ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE;
        }
        String lower = label.trim().toLowerCase();
        if ("home".equals(lower)) {
            return ContactsContract.CommonDataKinds.Phone.TYPE_HOME;
        }
        if ("work".equals(lower)) {
            return ContactsContract.CommonDataKinds.Phone.TYPE_WORK;
        }
        if ("main".equals(lower)) {
            return ContactsContract.CommonDataKinds.Phone.TYPE_MAIN;
        }
        if ("other".equals(lower)) {
            return ContactsContract.CommonDataKinds.Phone.TYPE_OTHER;
        }
        return ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE;
    }

    private int mapEmailLabelToType(String label) {
        if (label == null) {
            return ContactsContract.CommonDataKinds.Email.TYPE_HOME;
        }
        String lower = label.trim().toLowerCase();
        if ("work".equals(lower)) {
            return ContactsContract.CommonDataKinds.Email.TYPE_WORK;
        }
        if ("other".equals(lower)) {
            return ContactsContract.CommonDataKinds.Email.TYPE_OTHER;
        }
        return ContactsContract.CommonDataKinds.Email.TYPE_HOME;
    }

    private static final class RawContactMeta {
        final long writableRawId;
        final List<Long> allRawIds = new ArrayList<>();
        final List<Long> writableRawIds = new ArrayList<>();
        boolean hasReadOnlyRaw = false;

        RawContactMeta(long writableRawId) {
            this.writableRawId = writableRawId;
        }
    }

    private int mergeDuplicateGroupSync(List<Long> contactIds) throws Exception {
        if (contactIds == null || contactIds.size() < 2) {
            return 0;
        }
        List<Contact> detailed = new ArrayList<>();
        Map<Long, RawContactMeta> rawMetaById = new HashMap<>();
        Map<Long, Boolean> writableById = new HashMap<>();
        Set<Long> seenIds = new HashSet<>();

        for (Long idObj : contactIds) {
            if (idObj == null || idObj <= 0 || ContactsContract.isProfileId(idObj) || !seenIds.add(idObj)) {
                continue;
            }
            Contact contact = querySingleContactSync(idObj);
            if (contact != null) {
                detailed.add(contact);
                RawContactMeta meta = queryRawContactMeta(contact.id);
                rawMetaById.put(contact.id, meta);
                writableById.put(contact.id, meta.writableRawId > 0);
            }
        }
        if (detailed.size() < 2) {
            return 0;
        }

        Contact primary = DuplicateContactsHelper.selectPrimaryContact(detailed, writableById);
        DuplicateContactsHelper.MergedContactData merged =
                DuplicateContactsHelper.buildMergedData(primary, detailed);

        ContentResolver cr = appContext.getContentResolver();
        RawContactMeta primaryMeta = rawMetaById.get(primary.id);
        long primaryRawId = primaryMeta != null ? primaryMeta.writableRawId : -1;

        if (primaryRawId > 0) {
            byte[] primaryExistingPhoto = loadContactPhotoBytesSync(primary.id);
            byte[] fallbackPhoto = null;
            if (primaryExistingPhoto == null || primaryExistingPhoto.length == 0) {
                for (Contact c : detailed) {
                    if (c.id == primary.id) {
                        continue;
                    }
                    byte[] candidatePhoto = loadContactPhotoBytesSync(c.id);
                    if (candidatePhoto != null && candidatePhoto.length > 0) {
                        fallbackPhoto = candidatePhoto;
                        break;
                    }
                }
            }

            Uri dataUri = dataUriForRawContact(primaryRawId);
            ArrayList<ContentProviderOperation> ops = new ArrayList<>();

            upsertMimeField(cr, ops, primaryRawId,
                    ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE,
                    new String[]{
                            ContactsContract.CommonDataKinds.StructuredName.GIVEN_NAME,
                            ContactsContract.CommonDataKinds.StructuredName.FAMILY_NAME
                    },
                    new String[]{merged.firstName, merged.lastName});

            upsertSingleValue(cr, ops, primaryRawId,
                    ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE,
                    ContactsContract.CommonDataKinds.Organization.COMPANY,
                    merged.company);

            ops.add(ContentProviderOperation.newDelete(dataUri)
                    .withSelection(ContactsContract.Data.RAW_CONTACT_ID + "=? AND "
                                    + ContactsContract.Data.MIMETYPE + "=?",
                            new String[]{String.valueOf(primaryRawId),
                                    ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE})
                    .build());

            String selectedDefaultNumber = findSelectedDefaultNumber(merged.phones);
            boolean defaultAssigned = false;
            for (Contact.PhoneEntry entry : merged.phones) {
                if (entry == null || TextUtils.isEmpty(entry.number)) {
                    continue;
                }
                boolean markDefault = entry.isDefault && !defaultAssigned;
                if (markDefault) {
                    defaultAssigned = true;
                }
                ops.add(ContentProviderOperation.newInsert(dataUri)
                        .withValue(ContactsContract.Data.RAW_CONTACT_ID, primaryRawId)
                        .withValue(ContactsContract.Data.MIMETYPE,
                                ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                        .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, entry.number.trim())
                        .withValue(ContactsContract.CommonDataKinds.Phone.TYPE, mapPhoneLabelToType(entry.label))
                        .withValue(ContactsContract.CommonDataKinds.Phone.IS_PRIMARY, markDefault ? 1 : 0)
                        .withValue(ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY, markDefault ? 1 : 0)
                        .build());
            }

            ops.add(ContentProviderOperation.newDelete(dataUri)
                    .withSelection(ContactsContract.Data.RAW_CONTACT_ID + "=? AND "
                                    + ContactsContract.Data.MIMETYPE + "=?",
                            new String[]{String.valueOf(primaryRawId),
                                    ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE})
                    .build());
            for (Contact.EmailEntry email : merged.emails) {
                if (email == null || TextUtils.isEmpty(email.address)) {
                    continue;
                }
                ops.add(ContentProviderOperation.newInsert(dataUri)
                        .withValue(ContactsContract.Data.RAW_CONTACT_ID, primaryRawId)
                        .withValue(ContactsContract.Data.MIMETYPE,
                                ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE)
                        .withValue(ContactsContract.CommonDataKinds.Email.ADDRESS, email.address.trim())
                        .withValue(ContactsContract.CommonDataKinds.Email.TYPE, mapEmailLabelToType(email.label))
                        .build());
            }

            upsertSingleValue(cr, ops, primaryRawId,
                    ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE,
                    ContactsContract.CommonDataKinds.Note.NOTE,
                    merged.notes);

            if (fallbackPhoto != null && fallbackPhoto.length > 0) {
                appendReplacePhotoOps(ops, primaryRawId, fallbackPhoto);
            }

            if (!ops.isEmpty()) {
                cr.applyBatch(ContactsContract.AUTHORITY, ops);
            }

            long resolvedPrimaryId = resolveUpdatedContactId(primary.id, primaryRawId);
            if (merged.starred && resolvedPrimaryId > 0) {
                android.content.ContentValues starValues = new android.content.ContentValues();
                starValues.put(ContactsContract.Contacts.STARRED, 1);
                cr.update(ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, resolvedPrimaryId),
                        starValues, null, null);
            }
            if (resolvedPrimaryId > 0 && !TextUtils.isEmpty(selectedDefaultNumber)) {
                try {
                    setDefaultPhoneSync(resolvedPrimaryId, selectedDefaultNumber);
                } catch (Exception ignored) {
                }
            }

            int removedCount = 0;
            for (Long dupIdObj : merged.duplicateContactIds) {
                long dupId = dupIdObj;
                RawContactMeta dupMeta = rawMetaById.get(dupId);
                if (dupMeta == null || !dupMeta.hasReadOnlyRaw) {
                    int deleted = cr.delete(
                            ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, dupId),
                            null, null);
                    if (deleted > 0) {
                        removedCount++;
                    }
                } else {
                    for (Long writableDupRaw : dupMeta.writableRawIds) {
                        cr.delete(ContentUris.withAppendedId(
                                ContactsContract.RawContacts.CONTENT_URI, writableDupRaw), null, null);
                    }
                    boolean linked = false;
                    for (Long rawId : dupMeta.allRawIds) {
                        if (!dupMeta.writableRawIds.contains(rawId)) {
                            if (keepRawContactsTogether(cr, primaryRawId, rawId)) {
                                linked = true;
                            }
                        }
                    }
                    if (linked) {
                        removedCount++;
                    }
                }
            }
            return removedCount;
        }

        // All contacts in this group are read-only; aggregate them together under the primary contact.
        long anchorRawId = findAnchorRawContactIdOrThrow(primary.id);
        int linkedCount = 0;
        for (Long dupId : merged.duplicateContactIds) {
            RawContactMeta dupMeta = rawMetaById.get(dupId);
            boolean linkedDup = false;
            if (dupMeta != null) {
                for (Long rawId : dupMeta.allRawIds) {
                    if (keepRawContactsTogether(cr, anchorRawId, rawId)) {
                        linkedDup = true;
                    }
                }
            }
            if (linkedDup) {
                linkedCount++;
            }
        }
        return linkedCount;
    }

    private RawContactMeta queryRawContactMeta(long contactId) {
        long firstWritable = -1;
        RawContactMeta meta = new RawContactMeta(-1);
        ContentResolver cr = appContext.getContentResolver();
        try (Cursor c = cr.query(
                ContactsContract.RawContacts.CONTENT_URI,
                new String[]{
                        ContactsContract.RawContacts._ID,
                        ContactsContract.RawContacts.RAW_CONTACT_IS_READ_ONLY,
                        ContactsContract.RawContacts.ACCOUNT_TYPE
                },
                ContactsContract.RawContacts.CONTACT_ID + "=? AND " + ContactsContract.RawContacts.DELETED + "=0",
                new String[]{String.valueOf(contactId)},
                null)) {
            if (c != null) {
                while (c.moveToNext()) {
                    long id = c.getLong(0);
                    boolean readOnly = c.getInt(1) != 0 || isThirdPartyReadOnlyAccount(c.getString(2));
                    meta.allRawIds.add(id);
                    if (readOnly) {
                        meta.hasReadOnlyRaw = true;
                    } else {
                        meta.writableRawIds.add(id);
                        if (firstWritable <= 0) {
                            firstWritable = id;
                        }
                    }
                }
                RawContactMeta result = new RawContactMeta(firstWritable);
                result.allRawIds.addAll(meta.allRawIds);
                result.writableRawIds.addAll(meta.writableRawIds);
                result.hasReadOnlyRaw = meta.hasReadOnlyRaw;
                return result;
            }
        } catch (IllegalArgumentException ignored) {
        }

        try (Cursor c = cr.query(
                ContactsContract.RawContacts.CONTENT_URI,
                new String[]{
                        ContactsContract.RawContacts._ID,
                        ContactsContract.RawContacts.ACCOUNT_TYPE
                },
                ContactsContract.RawContacts.CONTACT_ID + "=? AND " + ContactsContract.RawContacts.DELETED + "=0",
                new String[]{String.valueOf(contactId)},
                null)) {
            if (c != null) {
                while (c.moveToNext()) {
                    long id = c.getLong(0);
                    boolean readOnly = isThirdPartyReadOnlyAccount(c.getString(1));
                    meta.allRawIds.add(id);
                    if (readOnly) {
                        meta.hasReadOnlyRaw = true;
                    } else {
                        meta.writableRawIds.add(id);
                        if (firstWritable <= 0) {
                            firstWritable = id;
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
        RawContactMeta result = new RawContactMeta(firstWritable);
        result.allRawIds.addAll(meta.allRawIds);
        result.writableRawIds.addAll(meta.writableRawIds);
        result.hasReadOnlyRaw = meta.hasReadOnlyRaw;
        return result;
    }

    private byte[] loadContactPhotoBytesSync(long contactId) {
        ContentResolver cr = appContext.getContentResolver();
        try (Cursor c = cr.query(
                ContactsContract.Data.CONTENT_URI,
                new String[]{ContactsContract.CommonDataKinds.Photo.PHOTO},
                ContactsContract.Data.CONTACT_ID + "=? AND " + ContactsContract.Data.MIMETYPE + "=?",
                new String[]{String.valueOf(contactId),
                        ContactsContract.CommonDataKinds.Photo.CONTENT_ITEM_TYPE},
                null)) {
            if (c != null && c.moveToFirst()) {
                byte[] blob = c.getBlob(0);
                if (blob != null && blob.length > 0) {
                    return blob;
                }
            }
        } catch (Exception ignored) {
        }

        Uri contactUri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId);
        try (InputStream is = ContactsContract.Contacts.openContactPhotoInputStream(cr, contactUri, true)) {
            if (is != null) {
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int read;
                while ((read = is.read(buf)) != -1) {
                    baos.write(buf, 0, read);
                }
                byte[] bytes = baos.toByteArray();
                if (bytes.length > 0) {
                    return bytes;
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private boolean keepRawContactsTogether(ContentResolver cr, long rawId1, long rawId2) {
        if (rawId1 <= 0 || rawId2 <= 0 || rawId1 == rawId2) {
            return false;
        }
        android.content.ContentValues aggValues = new android.content.ContentValues();
        aggValues.put(ContactsContract.AggregationExceptions.TYPE,
                ContactsContract.AggregationExceptions.TYPE_KEEP_TOGETHER);
        aggValues.put(ContactsContract.AggregationExceptions.RAW_CONTACT_ID1, rawId1);
        aggValues.put(ContactsContract.AggregationExceptions.RAW_CONTACT_ID2, rawId2);
        try {
            return cr.update(ContactsContract.AggregationExceptions.CONTENT_URI, aggValues, null, null) > 0;
        } catch (Exception ignored) {
            return false;
        }
    }

    private void upsertSingleValue(
            ContentResolver cr,
            ArrayList<ContentProviderOperation> ops,
            long rawContactId,
            String mimeType,
            String column,
            String value) {
        upsertMimeField(cr, ops, rawContactId, mimeType, new String[]{column}, new String[]{value});
    }

    private Uri dataUriForRawContact(long rawContactId) {
        return ContactsContract.isProfileId(rawContactId)
                ? Uri.withAppendedPath(ContactsContract.Profile.CONTENT_URI,
                        ContactsContract.Contacts.Data.CONTENT_DIRECTORY)
                : ContactsContract.Data.CONTENT_URI;
    }

    private void upsertMimeField(
            ContentResolver cr,
            ArrayList<ContentProviderOperation> ops,
            long rawContactId,
            String mimeType,
            String[] columns,
            String[] values) {
        Uri dataUri = dataUriForRawContact(rawContactId);
        boolean exists = false;
        try (Cursor c = cr.query(
                dataUri,
                new String[]{ContactsContract.Data._ID},
                ContactsContract.Data.RAW_CONTACT_ID + "=? AND " + ContactsContract.Data.MIMETYPE + "=?",
                new String[]{String.valueOf(rawContactId), mimeType},
                null)) {
            exists = c != null && c.moveToFirst();
        } catch (Exception ignored) {
        }

        boolean allEmpty = true;
        for (String v : values) {
            if (!TextUtils.isEmpty(v)) {
                allEmpty = false;
                break;
            }
        }

        if (exists) {
            if (allEmpty) {
                ops.add(ContentProviderOperation.newDelete(dataUri)
                        .withSelection(ContactsContract.Data.RAW_CONTACT_ID + "=? AND " + ContactsContract.Data.MIMETYPE + "=?",
                                new String[]{String.valueOf(rawContactId), mimeType})
                        .build());
            } else {
                ContentProviderOperation.Builder builder = ContentProviderOperation
                        .newUpdate(dataUri)
                        .withSelection(ContactsContract.Data.RAW_CONTACT_ID + "=? AND " + ContactsContract.Data.MIMETYPE + "=?",
                                new String[]{String.valueOf(rawContactId), mimeType});
                for (int i = 0; i < columns.length; i++) {
                    builder.withValue(columns[i], values[i]);
                }
                ops.add(builder.build());
            }
        } else if (!allEmpty) {
            ContentProviderOperation.Builder builder = ContentProviderOperation
                    .newInsert(dataUri)
                    .withValue(ContactsContract.Data.RAW_CONTACT_ID, rawContactId)
                    .withValue(ContactsContract.Data.MIMETYPE, mimeType);
            for (int i = 0; i < columns.length; i++) {
                builder.withValue(columns[i], values[i]);
            }
            ops.add(builder.build());
        }
    }

    private long resolveWritableRawContactIdOrThrow(long contactId, boolean createProfileIfMissing)
            throws Exception {
        if (ContactsContract.isProfileId(contactId)) {
            long profileRawId = findWritableProfileRawContactId();
            if (profileRawId > 0) {
                return profileRawId;
            }
            if (createProfileIfMissing) {
                return createProfileRawContactOrThrow();
            }
            return -1;
        }

        try (Cursor c = appContext.getContentResolver().query(
                ContactsContract.RawContacts.CONTENT_URI,
                new String[]{
                        ContactsContract.RawContacts._ID,
                        ContactsContract.RawContacts.RAW_CONTACT_IS_READ_ONLY,
                        ContactsContract.RawContacts.ACCOUNT_TYPE
                },
                ContactsContract.RawContacts.CONTACT_ID + "=? AND " + ContactsContract.RawContacts.DELETED + "=0",
                new String[]{String.valueOf(contactId)},
                null)) {
            if (c != null) {
                while (c.moveToNext()) {
                    long id = c.getLong(0);
                    boolean readOnly = c.getInt(1) != 0;
                    String accType = c.getString(2);
                    if (!readOnly && !isThirdPartyReadOnlyAccount(accType)) {
                        return id;
                    }
                }
                return -1;
            }
        } catch (IllegalArgumentException ignored) {
            // Fallback below if OEM provider rejects RAW_CONTACT_IS_READ_ONLY column.
        }

        try (Cursor c = appContext.getContentResolver().query(
                ContactsContract.RawContacts.CONTENT_URI,
                new String[]{
                        ContactsContract.RawContacts._ID,
                        ContactsContract.RawContacts.ACCOUNT_TYPE
                },
                ContactsContract.RawContacts.CONTACT_ID + "=? AND " + ContactsContract.RawContacts.DELETED + "=0",
                new String[]{String.valueOf(contactId)},
                null)) {
            if (c != null) {
                while (c.moveToNext()) {
                    long id = c.getLong(0);
                    String accType = c.getString(1);
                    if (!isThirdPartyReadOnlyAccount(accType)) {
                        return id;
                    }
                }
            }
        }
        return -1;
    }

    private long findAnchorRawContactIdOrThrow(long contactId) {
        try (Cursor c = appContext.getContentResolver().query(
                ContactsContract.RawContacts.CONTENT_URI,
                new String[]{ContactsContract.RawContacts._ID},
                ContactsContract.RawContacts.CONTACT_ID + "=? AND " + ContactsContract.RawContacts.DELETED + "=0",
                new String[]{String.valueOf(contactId)},
                null)) {
            if (c != null && c.moveToFirst()) {
                return c.getLong(0);
            }
        } catch (Exception ignored) {
        }

        try (Cursor dc = appContext.getContentResolver().query(
                ContactsContract.Data.CONTENT_URI,
                new String[]{ContactsContract.Data.RAW_CONTACT_ID},
                ContactsContract.Data.CONTACT_ID + "=?",
                new String[]{String.valueOf(contactId)},
                null)) {
            if (dc != null && dc.moveToFirst()) {
                return dc.getLong(0);
            }
        } catch (Exception ignored) {
        }

        throw new IllegalStateException("No editable raw contact found for this contact.");
    }

    private boolean isThirdPartyReadOnlyAccount(String accType) {
        if (accType == null) {
            return false;
        }
        String lower = accType.toLowerCase();
        return lower.contains("whatsapp")
                || lower.contains("telegram")
                || lower.contains("viber")
                || lower.contains("signal")
                || lower.contains("snapchat");
    }

    private long findWritableProfileRawContactId() {
        String[] selections = new String[]{ContactsContract.RawContacts.DELETED + "=0", null};
        for (String sel : selections) {
            try (Cursor c = appContext.getContentResolver().query(
                    ContactsContract.Profile.CONTENT_RAW_CONTACTS_URI,
                    new String[]{
                            ContactsContract.RawContacts._ID,
                            ContactsContract.RawContacts.ACCOUNT_TYPE
                    },
                    sel,
                    null,
                    null)) {
                if (c != null) {
                    while (c.moveToNext()) {
                        long id = c.getLong(0);
                        String accType = c.getString(1);
                        if (!isThirdPartyReadOnlyAccount(accType)) {
                            return id;
                        }
                    }
                }
                break;
            } catch (Exception ignored) {
            }
        }
        return -1;
    }

    private long createProfileRawContactOrThrow() {
        android.content.ContentValues values = new android.content.ContentValues();
        values.putNull(ContactsContract.RawContacts.ACCOUNT_NAME);
        values.putNull(ContactsContract.RawContacts.ACCOUNT_TYPE);
        Uri rawUri = appContext.getContentResolver().insert(
                ContactsContract.Profile.CONTENT_RAW_CONTACTS_URI, values);
        if (rawUri == null) {
            throw new IllegalStateException("Could not create profile contact entry.");
        }
        return ContentUris.parseId(rawUri);
    }

    private long insertLocalRawContactAndAggregate(
            long anchorRawId,
            String firstName,
            String lastName,
            String company,
            List<Contact.PhoneEntry> phones,
            String email,
            String notes,
            byte[] photoBytes) throws Exception {
        ContentResolver cr = appContext.getContentResolver();
        ArrayList<ContentProviderOperation> ops = new ArrayList<>();
        appendNewRawContactWithDataOps(ops, firstName, lastName, company, phones, email, notes, photoBytes);

        android.content.ContentProviderResult[] results = cr.applyBatch(ContactsContract.AUTHORITY, ops);
        if (results.length == 0 || results[0].uri == null) {
            throw new IllegalStateException("Could not create local contact entry.");
        }
        long newRawId = ContentUris.parseId(results[0].uri);
        if (newRawId > 0 && anchorRawId > 0) {
            android.content.ContentValues aggValues = new android.content.ContentValues();
            aggValues.put(ContactsContract.AggregationExceptions.TYPE,
                    ContactsContract.AggregationExceptions.TYPE_KEEP_TOGETHER);
            aggValues.put(ContactsContract.AggregationExceptions.RAW_CONTACT_ID1, newRawId);
            aggValues.put(ContactsContract.AggregationExceptions.RAW_CONTACT_ID2, anchorRawId);
            try {
                cr.update(ContactsContract.AggregationExceptions.CONTENT_URI, aggValues, null, null);
            } catch (Exception ignored) {
            }
        }
        return newRawId;
    }

    private long resolveUpdatedContactId(long fallbackContactId, long rawContactId) {
        if (ContactsContract.isProfileId(fallbackContactId)) {
            return fallbackContactId;
        }
        long resolved = lookupContactIdForRaw(rawContactId);
        return resolved > 0 ? resolved : fallbackContactId;
    }

    private long lookupContactIdForRaw(long rawContactId) {
        try (Cursor c = appContext.getContentResolver().query(
                ContactsContract.RawContacts.CONTENT_URI,
                new String[]{ContactsContract.RawContacts.CONTACT_ID},
                ContactsContract.RawContacts._ID + "=?",
                new String[]{String.valueOf(rawContactId)},
                null)) {
            if (c != null && c.moveToFirst()) {
                return c.getLong(0);
            }
        } catch (Exception ignored) {
        }
        return -1;
    }

    private long findContactIdByPhoneSync(String phoneNumber) {
        if (TextUtils.isEmpty(phoneNumber)) {
            return -1;
        }
        ContentResolver cr = appContext.getContentResolver();
        Uri lookupUri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(phoneNumber.trim()));
        try (Cursor c = cr.query(
                lookupUri,
                new String[]{ContactsContract.PhoneLookup._ID},
                null,
                null,
                null)) {
            if (c != null && c.moveToFirst()) {
                long id = c.getLong(0);
                if (id > 0) {
                    return id;
                }
            }
        } catch (Exception ignored) {
        }

        String targetKey = PhoneFormatUtils.matchKey(phoneNumber);
        if (TextUtils.isEmpty(targetKey)) {
            return -1;
        }
        try (Cursor pc = cr.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{
                        ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                        ContactsContract.CommonDataKinds.Phone.NUMBER
                },
                null,
                null,
                null)) {
            if (pc != null) {
                int cidIdx = pc.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID);
                int numIdx = pc.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER);
                while (pc.moveToNext()) {
                    String num = numIdx >= 0 ? pc.getString(numIdx) : null;
                    if (!TextUtils.isEmpty(num) && targetKey.equals(PhoneFormatUtils.matchKey(num))) {
                        long cid = cidIdx >= 0 ? pc.getLong(cidIdx) : -1;
                        if (cid > 0) {
                            return cid;
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return -1;
    }

    private void setDefaultPhoneSync(long contactId, String defaultNumber) throws Exception {
        ContentResolver cr = appContext.getContentResolver();
        boolean isProfile = ContactsContract.isProfileId(contactId);
        Uri dataUri = isProfile
                ? Uri.withAppendedPath(ContactsContract.Profile.CONTENT_URI,
                        ContactsContract.Contacts.Data.CONTENT_DIRECTORY)
                : ContactsContract.Data.CONTENT_URI;
        String sel = isProfile
                ? (ContactsContract.Data.MIMETYPE + "=?")
                : (ContactsContract.Data.CONTACT_ID + "=? AND " + ContactsContract.Data.MIMETYPE + "=?");
        String[] args = isProfile
                ? new String[]{ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE}
                : new String[]{String.valueOf(contactId), ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE};

        String targetKey = TextUtils.isEmpty(defaultNumber) ? "" : PhoneFormatUtils.matchKey(defaultNumber);
        ArrayList<ContentProviderOperation> ops = new ArrayList<>();
        boolean matchedOne = false;

        try (Cursor c = cr.query(
                dataUri,
                new String[]{
                        ContactsContract.Data._ID,
                        ContactsContract.CommonDataKinds.Phone.NUMBER
                },
                sel,
                args,
                null)) {
            if (c != null) {
                while (c.moveToNext()) {
                    long dataId = c.getLong(0);
                    String rowNum = c.getString(1);
                    String rowKey = TextUtils.isEmpty(rowNum) ? "" : PhoneFormatUtils.matchKey(rowNum);
                    boolean isTarget = !matchedOne
                            && !TextUtils.isEmpty(targetKey)
                            && targetKey.equals(rowKey);
                    if (isTarget) {
                        matchedOne = true;
                    }
                    ops.add(ContentProviderOperation.newUpdate(dataUri)
                            .withSelection(ContactsContract.Data._ID + "=?",
                                    new String[]{String.valueOf(dataId)})
                            .withValue(ContactsContract.Data.IS_PRIMARY, isTarget ? 1 : 0)
                            .withValue(ContactsContract.Data.IS_SUPER_PRIMARY, isTarget ? 1 : 0)
                            .build());
                }
            }
        }

        if (ops.isEmpty()) {
            return;
        }

        try {
            cr.applyBatch(ContactsContract.AUTHORITY, ops);
        } catch (Exception batchError) {
            // Fall back per-row if a linked read-only raw contact rejects batch update.
            boolean anyUpdated = false;
            for (ContentProviderOperation op : ops) {
                ArrayList<ContentProviderOperation> single = new ArrayList<>(1);
                single.add(op);
                try {
                    cr.applyBatch(ContactsContract.AUTHORITY, single);
                    anyUpdated = true;
                } catch (Exception ignored) {
                }
            }
            if (!anyUpdated) {
                throw batchError;
            }
        }
    }

    private String findSelectedDefaultNumber(List<Contact.PhoneEntry> phones) {
        if (phones == null) {
            return null;
        }
        for (Contact.PhoneEntry entry : phones) {
            if (entry != null && entry.isDefault && !TextUtils.isEmpty(entry.number)) {
                return entry.number.trim();
            }
        }
        return null;
    }

    private void addOrMergePhoneEntry(
            List<Contact.PhoneEntry> entries,
            String number,
            String label,
            boolean isPrimary,
            boolean isDefault) {
        String target = PhoneFormatUtils.matchKey(number);
        for (int i = 0; i < entries.size(); i++) {
            Contact.PhoneEntry existing = entries.get(i);
            if (!TextUtils.isEmpty(target) && PhoneFormatUtils.matchKey(existing.number).equals(target)) {
                boolean mergedPrimary = existing.isPrimary || isPrimary;
                boolean mergedDefault = existing.isDefault || isDefault;
                if (mergedPrimary != existing.isPrimary || mergedDefault != existing.isDefault) {
                    entries.set(i, new Contact.PhoneEntry(
                            existing.number, existing.label, mergedPrimary, mergedDefault));
                }
                return;
            }
        }
        entries.add(new Contact.PhoneEntry(number, label, isPrimary, isDefault));
    }

    private boolean containsNumber(List<Contact.PhoneEntry> entries, String number) {
        String target = PhoneFormatUtils.matchKey(number);
        for (Contact.PhoneEntry e : entries) {
            if (PhoneFormatUtils.matchKey(e.number).equals(target) && !TextUtils.isEmpty(target)) {
                return true;
            }
        }
        return false;
    }
}
