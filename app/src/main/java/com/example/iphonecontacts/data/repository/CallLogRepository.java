package com.example.iphonecontacts.data.repository;

import android.content.ContentResolver;
import android.content.Context;
import com.example.iphonecontacts.R;
import android.database.Cursor;
import android.provider.CallLog;
import android.text.TextUtils;

import com.example.iphonecontacts.data.model.CallLogItem;
import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.util.PermissionHelper;
import com.example.iphonecontacts.util.PhoneFormatUtils;
import com.example.iphonecontacts.util.SimSelector;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Repository wrapping CallLog.Calls queries and deletions on background threads.
 */
public class CallLogRepository {

    public interface CallLogCallback {
        void onLoaded(List<CallLogItem> items);
    }

    private final Context appContext;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    public CallLogRepository(Context context) {
        this.appContext = context.getApplicationContext();
    }

    public void loadCallLogs(Map<String, Contact> phoneLookup, CallLogCallback callback) {
        executor.execute(() -> {
            if (!PermissionHelper.hasReadCallLog(appContext)) {
                callback.onLoaded(Collections.emptyList());
                return;
            }
            List<CallLogItem> rawItems = queryCallLogsSync(phoneLookup, null, 500);
            List<CallLogItem> grouped = groupConsecutiveCalls(rawItems);
            callback.onLoaded(grouped);
        });
    }

    public interface LastDialedCallback {
        /** {@code number} is null when there is no outgoing call or no call-log permission. */
        void onLoaded(String number);
    }

    /** Finds the number of the most recent outgoing call (for the keypad's redial). */
    public void loadLastDialedNumber(LastDialedCallback callback) {
        executor.execute(() -> {
            String number = null;
            if (PermissionHelper.hasReadCallLog(appContext)) {
                try (Cursor c = appContext.getContentResolver().query(
                        CallLog.Calls.CONTENT_URI,
                        new String[]{CallLog.Calls.NUMBER},
                        CallLog.Calls.TYPE + "=?",
                        new String[]{String.valueOf(CallLog.Calls.OUTGOING_TYPE)},
                        CallLog.Calls.DATE + " DESC")) {
                    while (c != null && c.moveToNext()) {
                        String n = c.getString(0);
                        if (!TextUtils.isEmpty(n)) {
                            number = n;
                            break;
                        }
                    }
                } catch (Exception ignored) {
                }
            }
            callback.onLoaded(number);
        });
    }

    public void loadCallsForContact(Contact contact, CallLogCallback callback) {
        executor.execute(() -> {
            if (!PermissionHelper.hasReadCallLog(appContext) || contact == null || contact.phones.isEmpty()) {
                callback.onLoaded(Collections.emptyList());
                return;
            }
            List<String> keys = new ArrayList<>();
            for (Contact.PhoneEntry entry : contact.phones) {
                String k = PhoneFormatUtils.matchKey(entry.number);
                if (!TextUtils.isEmpty(k)) {
                    keys.add(k);
                }
            }
            List<CallLogItem> all = queryCallLogsSync(null, null, 400);
            List<CallLogItem> matching = new ArrayList<>();
            for (CallLogItem item : all) {
                String itemKey = PhoneFormatUtils.matchKey(item.number);
                if (!TextUtils.isEmpty(itemKey) && keys.contains(itemKey)) {
                    item.displayName = contact.displayName;
                    item.contactId = contact.id;
                    item.photoUri = contact.photoUri;
                    matching.add(item);
                }
            }
            callback.onLoaded(matching);
        });
    }

    public void deleteCallLogItem(CallLogItem item, Runnable onDone) {
        executor.execute(() -> {
            if (PermissionHelper.hasWriteCallLog(appContext) && item != null && !item.groupedIds.isEmpty()) {
                ContentResolver cr = appContext.getContentResolver();
                for (Long id : item.groupedIds) {
                    try {
                        cr.delete(CallLog.Calls.CONTENT_URI, CallLog.Calls._ID + "=?",
                                new String[]{String.valueOf(id)});
                    } catch (Exception ignored) {
                    }
                }
            }
            if (onDone != null) {
                onDone.run();
            }
        });
    }

    public void deleteCallLogItems(List<CallLogItem> items, Runnable onDone) {
        executor.execute(() -> {
            if (PermissionHelper.hasWriteCallLog(appContext) && items != null && !items.isEmpty()) {
                ContentResolver cr = appContext.getContentResolver();
                for (CallLogItem item : items) {
                    if (item == null || item.groupedIds == null) {
                        continue;
                    }
                    for (Long id : item.groupedIds) {
                        try {
                            cr.delete(CallLog.Calls.CONTENT_URI, CallLog.Calls._ID + "=?",
                                    new String[]{String.valueOf(id)});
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

    /**
     * Deletes only standard recent call logs (incoming and outgoing, excluding missed,
     * rejected, blocked, and spam entries).
     */
    public void clearNonMissedRecentCalls(Runnable onDone) {
        executor.execute(() -> {
            if (PermissionHelper.hasWriteCallLog(appContext)
                    && PermissionHelper.hasReadCallLog(appContext)) {
                ContentResolver cr = appContext.getContentResolver();
                List<Long> idsToDelete = new ArrayList<>();
                String selection = CallLog.Calls.TYPE + " IN (?, ?)";
                String[] args = new String[]{
                        String.valueOf(CallLog.Calls.INCOMING_TYPE),
                        String.valueOf(CallLog.Calls.OUTGOING_TYPE)
                };
                try (Cursor c = cr.query(
                        CallLog.Calls.CONTENT_URI,
                        new String[]{CallLog.Calls._ID, CallLog.Calls.CACHED_NAME},
                        selection,
                        args,
                        null)) {
                    if (c != null) {
                        int idIdx = c.getColumnIndex(CallLog.Calls._ID);
                        int nameIdx = c.getColumnIndex(CallLog.Calls.CACHED_NAME);
                        while (c.moveToNext()) {
                            String cachedName = nameIdx >= 0 ? c.getString(nameIdx) : "";
                            boolean isSpam = cachedName != null && cachedName.toLowerCase().contains("spam");
                            if (!isSpam && idIdx >= 0) {
                                idsToDelete.add(c.getLong(idIdx));
                            }
                        }
                    }
                } catch (Exception ignored) {
                }

                for (Long id : idsToDelete) {
                    try {
                        cr.delete(CallLog.Calls.CONTENT_URI, CallLog.Calls._ID + "=?",
                                new String[]{String.valueOf(id)});
                    } catch (Exception ignored) {
                    }
                }
            }
            if (onDone != null) {
                onDone.run();
            }
        });
    }

    private List<CallLogItem> queryCallLogsSync(Map<String, Contact> phoneLookup, String selection, int limit) {
        List<CallLogItem> result = new ArrayList<>();
        ContentResolver cr = appContext.getContentResolver();
        String[] proj = new String[]{
                CallLog.Calls._ID,
                CallLog.Calls.NUMBER,
                CallLog.Calls.CACHED_NAME,
                CallLog.Calls.TYPE,
                CallLog.Calls.DATE,
                CallLog.Calls.DURATION,
                CallLog.Calls.CACHED_NUMBER_LABEL,
                CallLog.Calls.PHONE_ACCOUNT_COMPONENT_NAME,
                CallLog.Calls.PHONE_ACCOUNT_ID
        };

        SimSelector.SimSlotLookup simLookup = SimSelector.createSimSlotLookup(appContext);

        try (Cursor c = cr.query(
                CallLog.Calls.CONTENT_URI,
                proj,
                selection,
                null,
                CallLog.Calls.DATE + " DESC")) {
            if (c != null) {
                int idIdx = c.getColumnIndex(CallLog.Calls._ID);
                int numIdx = c.getColumnIndex(CallLog.Calls.NUMBER);
                int nameIdx = c.getColumnIndex(CallLog.Calls.CACHED_NAME);
                int typeIdx = c.getColumnIndex(CallLog.Calls.TYPE);
                int dateIdx = c.getColumnIndex(CallLog.Calls.DATE);
                int durIdx = c.getColumnIndex(CallLog.Calls.DURATION);
                int lblIdx = c.getColumnIndex(CallLog.Calls.CACHED_NUMBER_LABEL);
                int compIdx = c.getColumnIndex(CallLog.Calls.PHONE_ACCOUNT_COMPONENT_NAME);
                int accIdIdx = c.getColumnIndex(CallLog.Calls.PHONE_ACCOUNT_ID);

                int count = 0;
                while (c.moveToNext() && count < limit) {
                    long id = c.getLong(idIdx);
                    String number = numIdx >= 0 ? c.getString(numIdx) : "";
                    String cachedName = nameIdx >= 0 ? c.getString(nameIdx) : "";
                    int type = typeIdx >= 0 ? c.getInt(typeIdx) : CallLog.Calls.INCOMING_TYPE;
                    long date = dateIdx >= 0 ? c.getLong(dateIdx) : 0;
                    long duration = durIdx >= 0 ? c.getLong(durIdx) : 0;
                    String cachedLbl = lblIdx >= 0 ? c.getString(lblIdx) : "";
                    String accountComp = compIdx >= 0 ? c.getString(compIdx) : "";
                    String accountId = accIdIdx >= 0 ? c.getString(accIdIdx) : "";

                    CallLogItem item = new CallLogItem(id, number, cachedName, type, date, duration);

                    if (phoneLookup != null) {
                        String key = PhoneFormatUtils.matchKey(number);
                        Contact matched = !TextUtils.isEmpty(key) ? phoneLookup.get(key) : null;
                        if (matched != null) {
                            item.contactId = matched.id;
                            item.displayName = matched.displayName;
                            item.photoUri = matched.photoUri;
                        }
                    }

                    boolean isBlockedOrSpam = type == CallLog.Calls.BLOCKED_TYPE
                            || (cachedName != null && cachedName.toLowerCase().contains("spam"));
                    item.isSpam = isBlockedOrSpam;
                    item.simSlot = isBlockedOrSpam ? -1 : simLookup.resolve(accountComp, accountId);

                    if (isBlockedOrSpam) {
                        item.label = TextUtils.isEmpty(cachedName) ? appContext.getString(R.string.spam_alert) : cachedName;
                    } else if (accountComp != null && accountComp.toLowerCase().contains("whatsapp")) {
                        item.label = appContext.getString(R.string.whatsapp_audio_label);
                    } else if (!TextUtils.isEmpty(cachedLbl)) {
                        item.label = cachedLbl;
                    } else {
                        item.label = "mobile";
                    }

                    result.add(item);
                    count++;
                }
            }
        } catch (Exception ignored) {
        }
        return result;
    }

    static List<CallLogItem> groupConsecutiveCalls(List<CallLogItem> raw) {
        if (raw.isEmpty()) {
            return raw;
        }
        List<CallLogItem> grouped = new ArrayList<>();
        for (CallLogItem current : raw) {
            if (grouped.isEmpty()) {
                grouped.add(current);
                continue;
            }
            CallLogItem prev = grouped.get(grouped.size() - 1);
            String prevKey = PhoneFormatUtils.matchKey(prev.number);
            String currKey = PhoneFormatUtils.matchKey(current.number);
            boolean sameNumber = !TextUtils.isEmpty(prevKey) && prevKey.equals(currKey);
            boolean sameType = prev.callType == current.callType;
            boolean sameLabel = TextUtils.equals(prev.label, current.label);
            boolean sameSim = prev.simSlot == current.simSlot;
            if (sameNumber && sameType && sameLabel && sameSim) {
                prev.groupCount++;
                prev.groupedIds.add(current.id);
                prev.groupedDates.add(current.dateMillis);
                prev.groupedDurations.add(current.durationSeconds);
            } else {
                grouped.add(current);
            }
        }
        return grouped;
    }
}
