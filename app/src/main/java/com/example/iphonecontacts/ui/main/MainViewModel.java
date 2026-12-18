package com.example.iphonecontacts.ui.main;

import android.app.Application;
import android.content.Context;
import com.example.iphonecontacts.R;
import android.content.SharedPreferences;
import android.os.Looper;
import android.provider.CallLog;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.example.iphonecontacts.data.model.CallLogItem;
import com.example.iphonecontacts.data.model.CallReminder;
import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.data.model.ContactAccountGroup;
import com.example.iphonecontacts.data.model.FavoriteContact;
import com.example.iphonecontacts.data.model.MyCard;
import com.example.iphonecontacts.data.repository.BlockedNumbersRepository;
import com.example.iphonecontacts.data.repository.CallLogRepository;
import com.example.iphonecontacts.data.repository.ContactsRepository;
import com.example.iphonecontacts.data.repository.FavoritesRepository;
import com.example.iphonecontacts.data.repository.MyCardRepository;
import com.example.iphonecontacts.util.CallReminderHelper;
import com.example.iphonecontacts.util.PermissionHelper;
import com.example.iphonecontacts.util.PhoneFormatUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Shared ViewModel across MainActivity tabs so 1,500+ contacts and call logs load once
 * and filter instantaneously across Lists, Directory, Calls, and Search.
 */
public class MainViewModel extends AndroidViewModel {

    public enum CallLayoutMode {
        CLASSIC,
        UNIFIED
    }

    public enum CallFilterType {
        ALL,
        MISSED,
        SPAM,
        BLOCKED
    }

    public static class KeypadMatch {
        public final Contact contact;
        public final String matchedPhone;
        public final int score;
        public final boolean matchedByPhone;

        public KeypadMatch(Contact contact, String matchedPhone, int score, boolean matchedByPhone) {
            this.contact = contact;
            this.matchedPhone = matchedPhone;
            this.score = score;
            this.matchedByPhone = matchedByPhone;
        }
    }

    private static final String PREFS_NAME = "iphone_contacts_prefs";
    private static final String KEY_CALL_LAYOUT_MODE = "call_layout_mode";

    private final ContactsRepository contactsRepository;
    private final CallLogRepository callLogRepository;
    private final BlockedNumbersRepository blockedNumbersRepository;
    private final FavoritesRepository favoritesRepository;
    private final MyCardRepository myCardRepository;
    private final SharedPreferences prefs;

    private final MutableLiveData<List<Contact>> allContactsLive = new MutableLiveData<>(Collections.emptyList());
    private final MutableLiveData<List<ContactAccountGroup>> accountGroupsLive = new MutableLiveData<>(Collections.emptyList());
    private final MutableLiveData<MyCard> myCardLive = new MutableLiveData<>(new MyCard());

    private final MutableLiveData<List<CallLogItem>> filteredCallsLive = new MutableLiveData<>(Collections.emptyList());
    private final MutableLiveData<List<CallReminder>> activeRemindersLive = new MutableLiveData<>(Collections.emptyList());
    private final MutableLiveData<List<FavoriteContact>> favoritesGridLive = new MutableLiveData<>(Collections.emptyList());
    private final MutableLiveData<List<FavoriteContact>> allFavoritesLive = new MutableLiveData<>(Collections.emptyList());
    private final MutableLiveData<Set<String>> blockedMatchKeysLive = new MutableLiveData<>(Collections.emptySet());
    private final MutableLiveData<Set<Long>> blockedContactIdsLive = new MutableLiveData<>(Collections.emptySet());

    private final MutableLiveData<CallLayoutMode> callLayoutModeLive = new MutableLiveData<>(CallLayoutMode.CLASSIC);
    private final MutableLiveData<CallFilterType> callFilterTypeLive = new MutableLiveData<>(CallFilterType.ALL);

    private final MutableLiveData<String> selectedAccountFilterLive = new MutableLiveData<>("");
    private final MutableLiveData<String> selectedAccountTitleLive = new MutableLiveData<>("Contacts");
    private final MutableLiveData<Boolean> permissionsGrantedLive = new MutableLiveData<>(false);

    private List<CallLogItem> allCallsCache = new ArrayList<>();
    private volatile Map<String, Contact> phoneLookupCache = new HashMap<>();
    private volatile boolean hasLoadedContacts = false;

    public MainViewModel(@NonNull Application application) {
        super(application);
        this.contactsRepository = new ContactsRepository(application);
        this.callLogRepository = new CallLogRepository(application);
        this.blockedNumbersRepository = BlockedNumbersRepository.getInstance(application);
        this.favoritesRepository = FavoritesRepository.getInstance(application);
        this.myCardRepository = MyCardRepository.getInstance(application);
        this.prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        myCardLive.setValue(myCardRepository.loadMyCard());
        String savedMode = prefs.getString(KEY_CALL_LAYOUT_MODE, CallLayoutMode.CLASSIC.name());
        CallLayoutMode initialMode = CallLayoutMode.UNIFIED.name().equals(savedMode)
                ? CallLayoutMode.UNIFIED
                : CallLayoutMode.CLASSIC;
        callLayoutModeLive.setValue(initialMode);
        refreshActiveReminders();
    }

    public LiveData<List<Contact>> getAllContacts() {
        return allContactsLive;
    }

    public LiveData<List<ContactAccountGroup>> getAccountGroups() {
        return accountGroupsLive;
    }

    public LiveData<MyCard> getMyCard() {
        return myCardLive;
    }

    public void refreshMyCard() {
        MyCard card = myCardRepository.loadMyCard();
        if (Looper.myLooper() == Looper.getMainLooper()) {
            myCardLive.setValue(card);
        } else {
            myCardLive.postValue(card);
        }
    }

    public LiveData<List<CallLogItem>> getFilteredCalls() {
        return filteredCallsLive;
    }

    public LiveData<List<CallReminder>> getActiveReminders() {
        return activeRemindersLive;
    }

    public LiveData<List<FavoriteContact>> getFavoritesGrid() {
        return favoritesGridLive;
    }

    public LiveData<List<FavoriteContact>> getAllFavorites() {
        return allFavoritesLive;
    }

    public LiveData<Set<String>> getBlockedMatchKeys() {
        return blockedMatchKeysLive;
    }

    public LiveData<Set<Long>> getBlockedContactIds() {
        return blockedContactIdsLive;
    }

    public boolean isNumberAlreadyBlocked(@Nullable String phoneNumber) {
        return blockedNumbersRepository.isNumberBlocked(phoneNumber);
    }

    public void blockPhoneNumber(@Nullable String rawPhone) {
        if (rawPhone == null) {
            return;
        }
        String trimmed = rawPhone.trim();
        if (TextUtils.isEmpty(trimmed)) {
            return;
        }
        blockedNumbersRepository.blockContact(null, trimmed);
        refreshBlockedState();
    }

    public void blockContacts(@Nullable List<Long> contactIds) {
        if (contactIds == null || contactIds.isEmpty()) {
            return;
        }
        List<Contact> allContacts = allContactsLive.getValue();
        if (allContacts == null || allContacts.isEmpty()) {
            return;
        }
        Set<Long> targetIds = new HashSet<>(contactIds);
        boolean blockedAny = false;
        for (Contact c : allContacts) {
            if (c != null && targetIds.contains(c.id)) {
                blockedNumbersRepository.blockContact(c, null);
                blockedAny = true;
            }
        }
        if (blockedAny) {
            refreshBlockedState();
        }
    }

    public void refreshBlockedState() {
        List<BlockedNumbersRepository.BlockedEntry> entries = blockedNumbersRepository.getAllBlockedEntries();
        Set<String> keys = blockedNumbersRepository.getBlockedMatchKeys();
        Set<Long> ids = new HashSet<>();
        for (BlockedNumbersRepository.BlockedEntry entry : entries) {
            if (entry.contactId > 0) {
                ids.add(entry.contactId);
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            blockedMatchKeysLive.setValue(keys);
            blockedContactIdsLive.setValue(ids);
        } else {
            blockedMatchKeysLive.postValue(keys);
            blockedContactIdsLive.postValue(ids);
        }
        applyCallFilterPost();
    }

    public LiveData<CallLayoutMode> getCallLayoutMode() {
        return callLayoutModeLive;
    }

    public LiveData<CallFilterType> getCallFilterType() {
        return callFilterTypeLive;
    }

    public LiveData<String> getSelectedAccountFilter() {
        return selectedAccountFilterLive;
    }

    public LiveData<String> getSelectedAccountTitle() {
        return selectedAccountTitleLive;
    }

    public LiveData<Boolean> getPermissionsGranted() {
        return permissionsGrantedLive;
    }

    public void setPermissionsGranted(boolean granted) {
        permissionsGrantedLive.setValue(granted);
    }

    public void refreshActiveReminders() {
        activeRemindersLive.postValue(loadResolvedActiveReminders());
    }

    @NonNull
    public String saveReminder(@NonNull CallLogItem item, long triggerAtMillis) {
        String formattedTime = CallReminderHelper.scheduleReminder(getApplication(), item, triggerAtMillis);
        activeRemindersLive.setValue(loadResolvedActiveReminders());
        return formattedTime;
    }

    public void completeReminder(long callLogId) {
        CallReminderHelper.completeReminder(getApplication(), callLogId);
        activeRemindersLive.setValue(loadResolvedActiveReminders());
    }

    private List<CallReminder> loadResolvedActiveReminders() {
        List<CallReminder> raw = CallReminderHelper.getActiveReminders(getApplication());
        if (!hasLoadedContacts || raw.isEmpty()) {
            return raw;
        }
        List<CallReminder> resolved = new ArrayList<>(raw.size());
        for (CallReminder r : raw) {
            Contact matched = findContactByPhone(r.number);
            if (matched != null) {
                resolved.add(new CallReminder(
                        r.callLogId,
                        r.number,
                        matched.displayName,
                        "",
                        matched.id,
                        matched.photoUri,
                        r.callType,
                        r.callDateMillis,
                        r.label,
                        r.simSlot,
                        r.isSpam,
                        r.groupCount,
                        r.triggerAtMillis,
                        r.notificationId,
                        r.createdAtMillis));
            } else {
                resolved.add(new CallReminder(
                        r.callLogId,
                        r.number,
                        "",
                        "",
                        0L,
                        "",
                        r.callType,
                        r.callDateMillis,
                        r.label,
                        r.simSlot,
                        r.isSpam,
                        r.groupCount,
                        r.triggerAtMillis,
                        r.notificationId,
                        r.createdAtMillis));
            }
        }
        return resolved;
    }

    public boolean hasActiveReminder(long callLogId) {
        List<CallReminder> current = activeRemindersLive.getValue();
        if (current != null) {
            for (CallReminder r : current) {
                if (r.callLogId == callLogId) {
                    return true;
                }
            }
            return false;
        }
        return CallReminderHelper.getActiveReminderForCall(getApplication(), callLogId) != null;
    }

    public void refreshAllData() {
        refreshActiveReminders();
        refreshBlockedState();
        refreshMyCard();
        contactsRepository.loadAllContacts(snapshot -> {
            phoneLookupCache = snapshot.phoneLookupMap;
            hasLoadedContacts = true;
            allContactsLive.postValue(snapshot.contacts);
            accountGroupsLive.postValue(snapshot.accountGroups);

            buildFavorites(snapshot.contacts);
            refreshActiveReminders();

            callLogRepository.loadCallLogs(phoneLookupCache, items -> {
                allCallsCache = items;
                applyCallFilterPost();
            });
        });
    }

    public void setSelectedAccount(ContactAccountGroup group) {
        if (group == null || group.isAllContacts) {
            selectedAccountFilterLive.setValue("");
            selectedAccountTitleLive.setValue("Contacts");
        } else {
            selectedAccountFilterLive.setValue(group.accountName);
            selectedAccountTitleLive.setValue(group.rowTitle);
        }
    }

    public List<Contact> getContactsForActiveAccount() {
        List<Contact> all = allContactsLive.getValue();
        if (all == null) {
            return Collections.emptyList();
        }
        String filter = selectedAccountFilterLive.getValue();
        if (TextUtils.isEmpty(filter)) {
            return all;
        }
        List<Contact> filtered = new ArrayList<>();
        for (Contact c : all) {
            if (filter.equals(c.accountName)) {
                filtered.add(c);
            }
        }
        return filtered;
    }

    public void setCallLayoutMode(CallLayoutMode mode) {
        callLayoutModeLive.setValue(mode);
        prefs.edit().putString(KEY_CALL_LAYOUT_MODE, mode.name()).apply();
        if (mode == CallLayoutMode.CLASSIC) {
            CallFilterType current = callFilterTypeLive.getValue();
            if (current != CallFilterType.ALL && current != CallFilterType.MISSED) {
                setCallFilterType(CallFilterType.ALL);
            }
        }
    }

    public void setCallFilterType(CallFilterType filterType) {
        callFilterTypeLive.setValue(filterType);
        applyCallFilterPost();
    }

    public boolean isFavoriteNumber(long contactId, @Nullable String phoneNumber) {
        return favoritesRepository.isFavoriteNumber(contactId, phoneNumber);
    }

    public void addFavoriteNumbers(Map<Long, List<Contact.PhoneEntry>> selectionsByContact) {
        if (selectionsByContact == null || selectionsByContact.isEmpty()) {
            return;
        }
        List<Long> contactIdsToStar = new ArrayList<>();
        for (Map.Entry<Long, List<Contact.PhoneEntry>> entry : selectionsByContact.entrySet()) {
            Long contactId = entry.getKey();
            List<Contact.PhoneEntry> numbers = entry.getValue();
            if (contactId == null || contactId <= 0 || numbers == null || numbers.isEmpty()) {
                continue;
            }
            favoritesRepository.addFavoriteNumbers(contactId, numbers);
            contactIdsToStar.add(contactId);
        }
        if (contactIdsToStar.isEmpty()) {
            return;
        }
        refreshFavoritesFromCurrentContacts();
        contactsRepository.setContactsStarred(contactIdsToStar, true, null);
    }

    public void removeFavorite(@Nullable FavoriteContact fav) {
        if (fav == null || fav.contact == null || fav.contact.id <= 0) {
            return;
        }
        long contactId = fav.contact.id;
        favoritesRepository.removeAllForContact(contactId);
        refreshFavoritesFromCurrentContacts();
        contactsRepository.setContactStarred(contactId, false, null);
    }

    public void moveFavorite(int fromPosition, int toPosition) {
        favoritesRepository.moveGroupedContact(fromPosition, toPosition);
        refreshFavoritesFromCurrentContacts();
    }

    private void refreshFavoritesFromCurrentContacts() {
        List<Contact> current = allContactsLive.getValue();
        if (current != null) {
            buildFavorites(current);
        }
    }

    public void deleteCallItem(CallLogItem item) {
        if (item == null) {
            return;
        }
        if (item.isSyntheticBlockedEntry) {
            Contact matched = findContactByIdOrPhone(item.contactId, item.number);
            blockedNumbersRepository.unblockContact(matched, item.number);
            refreshBlockedState();
            return;
        }
        if (PermissionHelper.hasWriteCallLog(getApplication())) {
            CallReminderHelper.completeReminder(getApplication(), item.id);
            activeRemindersLive.setValue(loadResolvedActiveReminders());
            if (allCallsCache != null) {
                List<CallLogItem> updated = new ArrayList<>(allCallsCache.size());
                for (CallLogItem entry : allCallsCache) {
                    if (entry.id != item.id) {
                        updated.add(entry);
                    }
                }
                allCallsCache = updated;
                applyCallFilterPost();
            }
        }
        callLogRepository.deleteCallLogItem(item, this::refreshAllData);
    }

    public void deleteCallItems(List<CallLogItem> items) {
        if (items == null || items.isEmpty()) {
            return;
        }
        Set<Long> deleteIds = new HashSet<>();
        List<CallLogItem> realLogsToDelete = new ArrayList<>();
        for (CallLogItem item : items) {
            if (item == null) {
                continue;
            }
            if (item.isSyntheticBlockedEntry) {
                Contact matched = findContactByIdOrPhone(item.contactId, item.number);
                blockedNumbersRepository.unblockContact(matched, item.number);
            } else {
                deleteIds.add(item.id);
                realLogsToDelete.add(item);
            }
        }
        refreshBlockedState();

        if (realLogsToDelete.isEmpty()) {
            return;
        }
        if (PermissionHelper.hasWriteCallLog(getApplication())) {
            for (Long id : deleteIds) {
                CallReminderHelper.completeReminder(getApplication(), id);
            }
            activeRemindersLive.setValue(loadResolvedActiveReminders());
            if (allCallsCache != null) {
                List<CallLogItem> updated = new ArrayList<>(allCallsCache.size());
                for (CallLogItem entry : allCallsCache) {
                    if (!deleteIds.contains(entry.id)) {
                        updated.add(entry);
                    }
                }
                allCallsCache = updated;
                applyCallFilterPost();
            }
        }
        callLogRepository.deleteCallLogItems(realLogsToDelete, this::refreshAllData);
    }

    public void clearNonMissedRecentCalls() {
        if (PermissionHelper.hasWriteCallLog(getApplication())
                && PermissionHelper.hasReadCallLog(getApplication())) {
            if (allCallsCache != null) {
                List<CallLogItem> kept = new ArrayList<>(allCallsCache.size());
                for (CallLogItem entry : allCallsCache) {
                    boolean isStandardRecent = !entry.isSpam
                            && (entry.callType == CallLog.Calls.INCOMING_TYPE
                            || entry.callType == CallLog.Calls.OUTGOING_TYPE);
                    if (isStandardRecent) {
                        CallReminderHelper.completeReminder(getApplication(), entry.id);
                    } else {
                        kept.add(entry);
                    }
                }
                activeRemindersLive.setValue(loadResolvedActiveReminders());
                allCallsCache = kept;
                applyCallFilterPost();
            }
        }
        callLogRepository.clearNonMissedRecentCalls(this::refreshAllData);
    }

    public void addCustomList(String name) {
        contactsRepository.addCustomList(name, this::refreshAllData);
    }

    public void removeCustomList(String name) {
        contactsRepository.removeCustomList(name, this::refreshAllData);
    }

    public Contact findContactByPhone(String phone) {
        if (TextUtils.isEmpty(phone) || phoneLookupCache == null) {
            return null;
        }
        return phoneLookupCache.get(PhoneFormatUtils.matchKey(phone));
    }

    public Contact findContactByIdOrPhone(long contactId, String phone) {
        if (contactId > 0) {
            List<Contact> all = allContactsLive.getValue();
            if (all != null) {
                for (Contact c : all) {
                    if (c.id == contactId) {
                        return c;
                    }
                }
            }
        }
        return findContactByPhone(phone);
    }

    public List<CallLogItem> searchCalls(String query) {
        if (allCallsCache == null) {
            return Collections.emptyList();
        }
        if (TextUtils.isEmpty(query)) {
            return allCallsCache;
        }
        String q = query.trim().toLowerCase();
        String qDigits = PhoneFormatUtils.normalizeDigits(q);
        List<CallLogItem> matches = new ArrayList<>();
        for (CallLogItem item : allCallsCache) {
            String title = item.getTitleText().toLowerCase();
            String numDigits = PhoneFormatUtils.normalizeDigits(item.number);
            if (title.contains(q)
                    || (!TextUtils.isEmpty(qDigits) && numDigits.contains(qDigits))
                    || (item.number != null && item.number.toLowerCase().contains(q))) {
                matches.add(item);
            }
        }
        return matches;
    }

    public List<Contact> searchContacts(String query) {
        List<Contact> all = allContactsLive.getValue();
        if (all == null) {
            return Collections.emptyList();
        }
        if (TextUtils.isEmpty(query)) {
            return Collections.emptyList();
        }
        String q = query.trim().toLowerCase();
        String qDigits = PhoneFormatUtils.normalizeDigits(q);
        List<Contact> matches = new ArrayList<>();
        for (Contact c : all) {
            boolean nameMatch = c.displayName != null && c.displayName.toLowerCase().contains(q);
            boolean companyMatch = c.company != null && c.company.toLowerCase().contains(q);
            boolean phoneMatch = false;
            if (!TextUtils.isEmpty(qDigits)) {
                for (Contact.PhoneEntry p : c.phones) {
                    if (PhoneFormatUtils.normalizeDigits(p.number).contains(qDigits)) {
                        phoneMatch = true;
                        break;
                    }
                }
            }
            if (nameMatch || companyMatch || phoneMatch) {
                matches.add(c);
            }
        }
        return matches;
    }

    public List<KeypadMatch> searchContactsForKeypad(String dialedQuery) {
        List<Contact> all = allContactsLive.getValue();
        if (all == null || TextUtils.isEmpty(dialedQuery)) {
            return Collections.emptyList();
        }
        String rawTrimmed = dialedQuery.trim();
        String qDigits = PhoneFormatUtils.normalizeDigits(rawTrimmed);
        if (TextUtils.isEmpty(qDigits)) {
            if (rawTrimmed.isEmpty()) {
                return Collections.emptyList();
            }
            List<KeypadMatch> rawMatches = new ArrayList<>();
            for (Contact c : all) {
                for (Contact.PhoneEntry p : c.phones) {
                    if (p.number != null && p.number.contains(rawTrimmed)) {
                        rawMatches.add(new KeypadMatch(c, p.number, 500, true));
                        break;
                    }
                }
            }
            return rawMatches;
        }

        boolean hasStarOrHash = rawTrimmed.contains("*") || rawTrimmed.contains("#");
        List<KeypadMatch> matches = new ArrayList<>();
        for (Contact c : all) {
            if (c.phones.isEmpty()) {
                continue;
            }
            int bestPhoneScore = 0;
            String bestPhone = null;
            for (Contact.PhoneEntry p : c.phones) {
                if (TextUtils.isEmpty(p.number)) {
                    continue;
                }
                if (hasStarOrHash) {
                    if (p.number.contains(rawTrimmed)) {
                        bestPhoneScore = 900;
                        bestPhone = p.number;
                        break;
                    }
                    continue;
                }
                String numDigits = PhoneFormatUtils.normalizeDigits(p.number);
                String matchKey = PhoneFormatUtils.matchKey(p.number);
                int score = 0;
                if (numDigits.equals(qDigits) || matchKey.equals(qDigits)) {
                    score = 1000;
                } else if (matchKey.startsWith(qDigits) || numDigits.startsWith(qDigits)) {
                    score = 800;
                } else if (numDigits.contains(qDigits)) {
                    score = 600;
                }
                if (score > bestPhoneScore) {
                    bestPhoneScore = score;
                    bestPhone = p.number;
                }
            }

            if (bestPhoneScore > 0 && bestPhone != null) {
                matches.add(new KeypadMatch(c, bestPhone, bestPhoneScore, true));
                continue;
            }

            if (!hasStarOrHash && !TextUtils.isEmpty(c.displayName)) {
                int t9Score = scoreT9Name(c.displayName, qDigits);
                if (t9Score > 0) {
                    matches.add(new KeypadMatch(c, c.getPrimaryPhone(), t9Score, false));
                }
            }
        }

        Collections.sort(matches, (a, b) -> {
            if (a.score != b.score) {
                return Integer.compare(b.score, a.score);
            }
            if (a.contact.starred != b.contact.starred) {
                return a.contact.starred ? -1 : 1;
            }
            if (a.contact.timesContacted != b.contact.timesContacted) {
                return Integer.compare(b.contact.timesContacted, a.contact.timesContacted);
            }
            String na = a.contact.displayName == null ? "" : a.contact.displayName;
            String nb = b.contact.displayName == null ? "" : b.contact.displayName;
            return na.compareToIgnoreCase(nb);
        });
        return matches;
    }

    private int scoreT9Name(String displayName, String qDigits) {
        StringBuilder fullT9 = new StringBuilder();
        StringBuilder wordT9 = new StringBuilder();
        boolean inWord = false;
        int bestWordScore = 0;

        for (int i = 0; i < displayName.length(); i++) {
            char ch = displayName.charAt(i);
            char digit = mapCharToT9(ch);
            if (digit != 0) {
                fullT9.append(digit);
                wordT9.append(digit);
                inWord = true;
            } else if (Character.isWhitespace(ch)) {
                if (inWord) {
                    if (wordT9.toString().startsWith(qDigits)) {
                        bestWordScore = Math.max(bestWordScore, 400);
                    }
                    wordT9.setLength(0);
                    inWord = false;
                }
            }
        }
        if (inWord && wordT9.toString().startsWith(qDigits)) {
            bestWordScore = Math.max(bestWordScore, 400);
        }

        String full = fullT9.toString();
        if (full.startsWith(qDigits)) {
            return 450;
        }
        if (bestWordScore > 0) {
            return bestWordScore;
        }
        if (full.contains(qDigits)) {
            return 250;
        }
        return 0;
    }

    private char mapCharToT9(char ch) {
        char lower = Character.toLowerCase(ch);
        if (lower >= 'a' && lower <= 'c') return '2';
        if (lower >= 'd' && lower <= 'f') return '3';
        if (lower >= 'g' && lower <= 'i') return '4';
        if (lower >= 'j' && lower <= 'l') return '5';
        if (lower >= 'm' && lower <= 'o') return '6';
        if (lower >= 'p' && lower <= 's') return '7';
        if (lower >= 't' && lower <= 'v') return '8';
        if (lower >= 'w' && lower <= 'z') return '9';
        if (lower >= '0' && lower <= '9') return lower;
        return 0;
    }

    private void applyCallFilterPost() {
        CallFilterType filter = callFilterTypeLive.getValue();
        if (filter == null) {
            filter = CallFilterType.ALL;
        }
        List<BlockedNumbersRepository.BlockedEntry> blockedEntries =
                blockedNumbersRepository.getAllBlockedEntries();
        Set<String> blockedKeys = blockedNumbersRepository.getBlockedMatchKeys();
        Set<Long> blockedIds = new HashSet<>();
        for (BlockedNumbersRepository.BlockedEntry entry : blockedEntries) {
            if (entry.contactId > 0) {
                blockedIds.add(entry.contactId);
            }
        }

        List<CallLogItem> filtered;
        if (filter == CallFilterType.BLOCKED) {
            filtered = buildBlockedFilterItems(
                    blockedEntries,
                    allContactsLive.getValue(),
                    phoneLookupCache,
                    getApplication().getString(R.string.blocked_subtitle));
        } else {
            filtered = new ArrayList<>();
            for (CallLogItem rawItem : allCallsCache) {
                boolean blocked = isCallItemBlocked(rawItem, blockedKeys, blockedIds);
                CallLogItem item = new CallLogItem(rawItem);
                item.isBlocked = blocked;
                switch (filter) {
                    case ALL:
                        filtered.add(item);
                        break;
                    case MISSED:
                        if (item.callType == CallLog.Calls.MISSED_TYPE
                                || item.callType == CallLog.Calls.REJECTED_TYPE) {
                            filtered.add(item);
                        }
                        break;
                    case SPAM:
                        if (item.isSpam || item.callType == CallLog.Calls.BLOCKED_TYPE) {
                            filtered.add(item);
                        }
                        break;
                }
            }
        }

        if (Looper.myLooper() == Looper.getMainLooper()) {
            filteredCallsLive.setValue(filtered);
        } else {
            filteredCallsLive.postValue(filtered);
        }
    }

    /**
     * Builds the Blocked Contacts list exclusively from blocked entries (contacts and numbers),
     * excluding their call log history.
     */
    @NonNull
    static List<CallLogItem> buildBlockedFilterItems(
            @Nullable List<BlockedNumbersRepository.BlockedEntry> blockedEntries,
            @Nullable List<Contact> allContacts,
            @Nullable Map<String, Contact> phoneLookup,
            @NonNull String blockedSubtitle) {
        if (blockedEntries == null || blockedEntries.isEmpty()) {
            return Collections.emptyList();
        }
        List<CallLogItem> result = new ArrayList<>();
        Set<Long> coveredContactIds = new HashSet<>();
        Set<String> coveredPhoneKeys = new HashSet<>();
        for (int i = 0; i < blockedEntries.size(); i++) {
            BlockedNumbersRepository.BlockedEntry entry = blockedEntries.get(i);
            if (entry == null) {
                continue;
            }
            Contact matched = resolveBlockedEntryContact(entry.contactId, entry.number, allContacts, phoneLookup);
            long effectiveContactId = matched != null ? matched.id : entry.contactId;
            String key = normalizeMatchKey(entry.number);
            boolean alreadyCovered = (effectiveContactId > 0 && coveredContactIds.contains(effectiveContactId))
                    || (!TextUtils.isEmpty(key) && coveredPhoneKeys.contains(key));
            if (alreadyCovered) {
                continue;
            }
            CallLogItem synthetic = new CallLogItem(
                    -1000L - i,
                    entry.number,
                    "",
                    CallLog.Calls.BLOCKED_TYPE,
                    entry.blockedAtMillis,
                    0L);
            if (matched != null) {
                synthetic.contactId = matched.id;
                synthetic.displayName = matched.displayName;
                synthetic.photoUri = matched.photoUri;
                if (TextUtils.isEmpty(synthetic.number)) {
                    synthetic.number = matched.getPrimaryPhone();
                }
            } else if (TextUtils.isEmpty(entry.number)) {
                synthetic.contactId = entry.contactId;
                synthetic.displayName = entry.displayName;
            }
            synthetic.label = blockedSubtitle;
            synthetic.isBlocked = true;
            synthetic.isSyntheticBlockedEntry = true;
            result.add(synthetic);

            if (synthetic.contactId > 0) {
                coveredContactIds.add(synthetic.contactId);
            }
            if (!TextUtils.isEmpty(key)) {
                coveredPhoneKeys.add(key);
            }
        }
        return result;
    }

    @Nullable
    private static Contact resolveBlockedEntryContact(
            long contactId,
            @Nullable String phone,
            @Nullable List<Contact> allContacts,
            @Nullable Map<String, Contact> phoneLookup) {
        if (contactId > 0 && allContacts != null) {
            for (Contact c : allContacts) {
                if (c.id == contactId) {
                    return c;
                }
            }
        }
        if (!TextUtils.isEmpty(phone) && phoneLookup != null) {
            return phoneLookup.get(PhoneFormatUtils.matchKey(phone));
        }
        return null;
    }

    private boolean isCallItemBlocked(
            @NonNull CallLogItem item,
            @NonNull Set<String> blockedKeys,
            @NonNull Set<Long> blockedIds) {
        if (item.contactId > 0 && blockedIds.contains(item.contactId)) {
            return true;
        }
        String key = normalizeMatchKey(item.number);
        return !TextUtils.isEmpty(key) && blockedKeys.contains(key);
    }

    @NonNull
    private static String normalizeMatchKey(String number) {
        if (number == null || number.isEmpty()) {
            return "";
        }
        String key = PhoneFormatUtils.matchKey(number);
        return (key != null && !key.isEmpty()) ? key : PhoneFormatUtils.normalizeDigits(number);
    }

    private void buildFavorites(List<Contact> contacts) {
        List<FavoriteContact> resolved = favoritesRepository.syncAndBuildFavoriteContacts(contacts);
        List<FavoriteContact> grid = new ArrayList<>();
        if (resolved.size() <= 7) {
            grid.addAll(resolved);
        } else {
            for (int i = 0; i < 7; i++) {
                grid.add(resolved.get(i));
            }
            List<Contact> collage = new ArrayList<>();
            for (int i = 7; i < Math.min(resolved.size(), 11); i++) {
                FavoriteContact item = resolved.get(i);
                if (item.contact != null) {
                    collage.add(item.contact);
                }
            }
            grid.add(new FavoriteContact(collage));
        }

        if (Looper.myLooper() == Looper.getMainLooper()) {
            allFavoritesLive.setValue(resolved);
            favoritesGridLive.setValue(grid);
        } else {
            allFavoritesLive.postValue(resolved);
            favoritesGridLive.postValue(grid);
        }
    }
}
