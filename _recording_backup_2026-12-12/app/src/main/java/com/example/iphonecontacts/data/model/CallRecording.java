package com.example.iphonecontacts.data.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Locale;

/**
 * Metadata for a recorded phone call stored inside the app's private call_recordings directory.
 */
public class CallRecording {

    private static final long MATCH_TIME_TOLERANCE_MS = 25_000L;

    public final String id;
    public final String fileName;
    public final String phoneNumber;
    public final String matchKey;
    public final long callStartMillis;
    public final long callEndMillis;
    public final long recordedAtMillis;
    public final long durationMillis;

    public CallRecording(
            @NonNull String id,
            @NonNull String fileName,
            @Nullable String phoneNumber,
            long callStartMillis,
            long callEndMillis,
            long recordedAtMillis,
            long durationMillis) {
        this.id = id;
        this.fileName = fileName;
        this.phoneNumber = phoneNumber == null ? "" : phoneNumber;
        this.matchKey = normalizeMatchKey(this.phoneNumber);
        this.callStartMillis = callStartMillis;
        this.callEndMillis = callEndMillis;
        this.recordedAtMillis = recordedAtMillis;
        this.durationMillis = Math.max(0L, durationMillis);
    }

    @NonNull
    public JSONObject toJson() throws JSONException {
        JSONObject obj = new JSONObject();
        obj.put("id", id);
        obj.put("fileName", fileName);
        obj.put("phoneNumber", phoneNumber);
        obj.put("callStartMillis", callStartMillis);
        obj.put("callEndMillis", callEndMillis);
        obj.put("recordedAtMillis", recordedAtMillis);
        obj.put("durationMillis", durationMillis);
        return obj;
    }

    @Nullable
    public static CallRecording fromJson(@Nullable JSONObject obj) {
        if (obj == null) {
            return null;
        }
        String id = obj.optString("id", "");
        String fileName = obj.optString("fileName", "");
        if (id.isEmpty() || fileName.isEmpty()) {
            return null;
        }
        String phone = obj.optString("phoneNumber", "");
        long callStart = obj.optLong("callStartMillis", 0L);
        long callEnd = obj.optLong("callEndMillis", 0L);
        long recordedAt = obj.optLong("recordedAtMillis", callStart);
        long duration = obj.optLong("durationMillis", 0L);
        return new CallRecording(id, fileName, phone, callStart, callEnd, recordedAt, duration);
    }

    /**
     * Pure-Java 10-digit phone normalization matching {@code PhoneFormatUtils.matchKey}.
     */
    @NonNull
    public static String normalizeMatchKey(@Nullable String raw) {
        if (raw == null) {
            return "";
        }
        StringBuilder digits = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (Character.isDigit(c)) {
                digits.append(c);
            }
        }
        if (digits.length() > 10) {
            return digits.substring(digits.length() - 10);
        }
        return digits.toString();
    }

    @NonNull
    public static String formatAudioDuration(long durationMillis) {
        long totalSec = Math.max(0L, durationMillis / 1000L);
        long mins = totalSec / 60L;
        long secs = totalSec % 60L;
        return String.format(Locale.US, "%02d:%02d", mins, secs);
    }

    /**
     * Returns true if this recording correlates with the given call log entry by number and
     * overlapping wall-clock call window.
     */
    public boolean matchesCallEntry(
            @Nullable String callNumber,
            long callDateMillis,
            long callDurationSeconds) {
        String callKey = normalizeMatchKey(callNumber);
        if (!matchKey.isEmpty() || !callKey.isEmpty()) {
            if (!matchKey.equals(callKey)) {
                return false;
            }
        }
        if (callDateMillis <= 0L) {
            return false;
        }
        long windowStart = callDateMillis - MATCH_TIME_TOLERANCE_MS;
        long windowEnd = callDateMillis + Math.max(0L, callDurationSeconds) * 1000L + MATCH_TIME_TOLERANCE_MS;

        if (recordedAtMillis >= windowStart && recordedAtMillis <= windowEnd) {
            return true;
        }
        if (callStartMillis > 0L && Math.abs(callStartMillis - callDateMillis) <= MATCH_TIME_TOLERANCE_MS) {
            return true;
        }
        return callStartMillis > 0L
                && callEndMillis >= callStartMillis
                && callStartMillis <= windowEnd
                && callEndMillis >= windowStart;
    }

    /**
     * Distance metric (ms) used to break ties when multiple calls to the same contact occur nearby.
     */
    public long getTimestampDistanceMillis(long callDateMillis) {
        long anchor = callStartMillis > 0L ? callStartMillis : recordedAtMillis;
        return Math.abs(anchor - callDateMillis);
    }
}
