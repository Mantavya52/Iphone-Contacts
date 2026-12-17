package com.example.iphonecontacts.data.model;

import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * Persisted callback reminder associated with a Recent call log row.
 */
public class CallReminder {

    public final long callLogId;
    public final String number;
    public final String displayName;
    public final String cachedName;
    public final long contactId;
    public final String photoUri;
    public final int callType;
    public final long callDateMillis;
    public final String label;
    public final int simSlot;
    public final boolean isSpam;
    public final int groupCount;
    public final long triggerAtMillis;
    public final int notificationId;
    public final long createdAtMillis;

    public CallReminder(
            long callLogId,
            @Nullable String number,
            @Nullable String displayName,
            @Nullable String cachedName,
            long contactId,
            @Nullable String photoUri,
            int callType,
            long callDateMillis,
            @Nullable String label,
            boolean isSpam,
            int groupCount,
            long triggerAtMillis,
            int notificationId,
            long createdAtMillis) {
        this(
                callLogId,
                number,
                displayName,
                cachedName,
                contactId,
                photoUri,
                callType,
                callDateMillis,
                label,
                -1,
                isSpam,
                groupCount,
                triggerAtMillis,
                notificationId,
                createdAtMillis);
    }

    public CallReminder(
            long callLogId,
            @Nullable String number,
            @Nullable String displayName,
            @Nullable String cachedName,
            long contactId,
            @Nullable String photoUri,
            int callType,
            long callDateMillis,
            @Nullable String label,
            int simSlot,
            boolean isSpam,
            int groupCount,
            long triggerAtMillis,
            int notificationId,
            long createdAtMillis) {
        this.callLogId = callLogId;
        this.number = number == null ? "" : number;
        this.displayName = displayName == null ? "" : displayName;
        this.cachedName = cachedName == null ? "" : cachedName;
        this.contactId = contactId;
        this.photoUri = photoUri == null ? "" : photoUri;
        this.callType = callType;
        this.callDateMillis = callDateMillis;
        this.label = TextUtils.isEmpty(label) ? "mobile" : label;
        this.simSlot = simSlot;
        this.isSpam = isSpam;
        this.groupCount = Math.max(1, groupCount);
        this.triggerAtMillis = triggerAtMillis;
        this.notificationId = notificationId;
        this.createdAtMillis = createdAtMillis;
    }

    @NonNull
    public static CallReminder fromCallLogItem(
            @NonNull CallLogItem item,
            long triggerAtMillis,
            int notificationId,
            long createdAtMillis) {
        return new CallReminder(
                item.id,
                item.number,
                item.displayName,
                item.cachedName,
                item.contactId,
                item.photoUri,
                item.callType,
                item.dateMillis,
                item.label,
                item.simSlot,
                item.isSpam,
                item.groupCount,
                triggerAtMillis,
                notificationId,
                createdAtMillis);
    }

    @NonNull
    public CallLogItem toCallLogItem() {
        CallLogItem item = new CallLogItem(
                callLogId,
                number,
                cachedName,
                callType,
                callDateMillis,
                0L);
        item.displayName = displayName;
        item.contactId = contactId;
        item.photoUri = photoUri;
        item.label = label;
        item.simSlot = simSlot;
        item.isSpam = isSpam;
        item.groupCount = groupCount;
        return item;
    }

    @NonNull
    public JSONObject toJson() throws JSONException {
        JSONObject obj = new JSONObject();
        obj.put("callLogId", callLogId);
        obj.put("number", number);
        obj.put("displayName", displayName);
        obj.put("cachedName", cachedName);
        obj.put("contactId", contactId);
        obj.put("photoUri", photoUri);
        obj.put("callType", callType);
        obj.put("callDateMillis", callDateMillis);
        obj.put("label", label);
        obj.put("simSlot", simSlot);
        obj.put("isSpam", isSpam);
        obj.put("groupCount", groupCount);
        obj.put("triggerAtMillis", triggerAtMillis);
        obj.put("notificationId", notificationId);
        obj.put("createdAtMillis", createdAtMillis);
        return obj;
    }

    @Nullable
    public static CallReminder fromJson(@Nullable JSONObject obj) {
        if (obj == null) {
            return null;
        }
        long callLogId = obj.optLong("callLogId", -1L);
        if (callLogId < 0L) {
            return null;
        }
        return new CallReminder(
                callLogId,
                obj.optString("number", ""),
                obj.optString("displayName", ""),
                obj.optString("cachedName", ""),
                obj.optLong("contactId", 0L),
                obj.optString("photoUri", ""),
                obj.optInt("callType", 0),
                obj.optLong("callDateMillis", 0L),
                obj.optString("label", "mobile"),
                obj.optInt("simSlot", -1),
                obj.optBoolean("isSpam", false),
                obj.optInt("groupCount", 1),
                obj.optLong("triggerAtMillis", 0L),
                obj.optInt("notificationId", 0),
                obj.optLong("createdAtMillis", 0L));
    }
}
