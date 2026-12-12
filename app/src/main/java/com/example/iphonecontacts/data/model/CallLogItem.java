package com.example.iphonecontacts.data.model;

import android.provider.CallLog;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Represents a recent call entry (or consecutive grouped call) from CallLog.Calls.
 */
public class CallLogItem {

    public long id;
    public String number;
    public String cachedName;
    public String displayName;
    public long contactId;
    public String photoUri;
    public int callType;
    public long dateMillis;
    public long durationSeconds;
    public String label;
    public boolean isSpam;
    public boolean isBlocked;
    public boolean isSyntheticBlockedEntry;
    public int groupCount = 1;
    public final List<Long> groupedIds = new ArrayList<>();
    public final List<Long> groupedDates = new ArrayList<>();
    public final List<Long> groupedDurations = new ArrayList<>();

    public CallLogItem(long id, String number, String cachedName, int callType, long dateMillis, long durationSeconds) {
        this.id = id;
        this.number = number == null ? "" : number;
        this.cachedName = cachedName == null ? "" : cachedName;
        this.callType = callType;
        this.dateMillis = dateMillis;
        this.durationSeconds = durationSeconds;
        this.groupedIds.add(id);
        this.groupedDates.add(dateMillis);
        this.groupedDurations.add(durationSeconds);
    }

    public CallLogItem(CallLogItem other) {
        this.id = other.id;
        this.number = other.number;
        this.cachedName = other.cachedName;
        this.displayName = other.displayName;
        this.contactId = other.contactId;
        this.photoUri = other.photoUri;
        this.callType = other.callType;
        this.dateMillis = other.dateMillis;
        this.durationSeconds = other.durationSeconds;
        this.label = other.label;
        this.isSpam = other.isSpam;
        this.isBlocked = other.isBlocked;
        this.isSyntheticBlockedEntry = other.isSyntheticBlockedEntry;
        this.groupCount = other.groupCount;
        this.groupedIds.addAll(other.groupedIds);
        this.groupedDates.addAll(other.groupedDates);
        this.groupedDurations.addAll(other.groupedDurations);
    }

    public boolean isMissed() {
        return callType == CallLog.Calls.MISSED_TYPE;
    }

    public boolean isOutgoing() {
        return callType == CallLog.Calls.OUTGOING_TYPE;
    }

    public boolean isVoicemail() {
        return callType == CallLog.Calls.VOICEMAIL_TYPE;
    }

    public boolean isUnknownCaller() {
        return TextUtils.isEmpty(displayName) && TextUtils.isEmpty(cachedName);
    }

    public String getTitleText() {
        String base = !TextUtils.isEmpty(displayName)
                ? displayName
                : (!TextUtils.isEmpty(cachedName) ? cachedName : number);
        if (TextUtils.isEmpty(base)) {
            return "Unknown";
        }
        return base;
    }

    public String getInitials() {
        String source = !TextUtils.isEmpty(displayName) ? displayName : cachedName;
        if (TextUtils.isEmpty(source)) {
            return "";
        }
        String[] parts = source.trim().split("\\s+");
        if (parts.length >= 2) {
            char a = firstAlphaNum(parts[0]);
            char b = firstAlphaNum(parts[1]);
            if (a != 0 && b != 0) {
                return ("" + a + b).toUpperCase();
            }
        }
        char a = firstAlphaNum(source);
        return a == 0 ? "" : String.valueOf(a).toUpperCase();
    }

    private char firstAlphaNum(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                return c;
            }
        }
        return 0;
    }
}
