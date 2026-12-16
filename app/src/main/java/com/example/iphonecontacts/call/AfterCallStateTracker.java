package com.example.iphonecontacts.call;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.CallLog;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.iphonecontacts.util.PhoneFormatUtils;

import java.util.Locale;

/**
 * Tracks call-end metadata, deduplicates Default-Phone-App vs. PHONE_STATE broadcasts,
 * and formats after-call duration/outcome values.
 */
public final class AfterCallStateTracker {

    public static final String OUTCOME_COMPLETED = "COMPLETED";
    public static final String OUTCOME_MISSED = "MISSED";
    public static final String OUTCOME_UNANSWERED = "UNANSWERED";

    private static final String PREFS_TRACKER = "after_call_tracker_prefs";
    private static final String KEY_SAW_RINGING = "saw_ringing";
    private static final String KEY_SAW_OFFHOOK = "saw_offhook";
    private static final String KEY_RINGING_START_MS = "ringing_start_ms";
    private static final String KEY_OFFHOOK_START_MS = "offhook_start_ms";
    private static final String KEY_TRACKED_NUMBER = "tracked_number";
    private static final String KEY_LAST_INCALL_HANDLED_MS = "last_incall_handled_ms";
    private static final String KEY_LAST_INCALL_NUMBER = "last_incall_number";
    private static final String KEY_LAST_LAUNCHED_MS = "last_launched_ms";
    private static final String KEY_LAST_LAUNCHED_KEY = "last_launched_key";

    private static final long INCALL_DEDUP_WINDOW_MS = 10_000L;
    private static final long LAUNCH_DEDUP_WINDOW_MS = 4_000L;

    public static final class TrackedPhoneStateCall {
        public final boolean sawRinging;
        public final boolean sawOffhook;
        public final long startWindowMs;
        public final long offhookStartMs;
        public final long endedAtMs;
        @NonNull
        public final String phoneNumber;

        TrackedPhoneStateCall(
                boolean sawRinging,
                boolean sawOffhook,
                long startWindowMs,
                long offhookStartMs,
                long endedAtMs,
                @NonNull String phoneNumber) {
            this.sawRinging = sawRinging;
            this.sawOffhook = sawOffhook;
            this.startWindowMs = startWindowMs;
            this.offhookStartMs = offhookStartMs;
            this.endedAtMs = endedAtMs;
            this.phoneNumber = phoneNumber;
        }
    }

    private AfterCallStateTracker() {
    }

    public static synchronized void onPhoneStateRinging(
            @NonNull Context context,
            @Nullable String incomingNumber,
            long nowMs) {
        SharedPreferences prefs = getPrefs(context);
        SharedPreferences.Editor editor = prefs.edit()
                .putBoolean(KEY_SAW_RINGING, true)
                .putLong(KEY_RINGING_START_MS, nowMs);
        if (!TextUtils.isEmpty(incomingNumber)) {
            editor.putString(KEY_TRACKED_NUMBER, incomingNumber.trim());
        }
        editor.commit();
    }

    public static synchronized void onPhoneStateOffhook(
            @NonNull Context context,
            @Nullable String number,
            long nowMs) {
        SharedPreferences prefs = getPrefs(context);
        SharedPreferences.Editor editor = prefs.edit()
                .putBoolean(KEY_SAW_OFFHOOK, true);
        if (prefs.getLong(KEY_OFFHOOK_START_MS, 0L) <= 0L) {
            editor.putLong(KEY_OFFHOOK_START_MS, nowMs);
        }
        if (!TextUtils.isEmpty(number)) {
            editor.putString(KEY_TRACKED_NUMBER, number.trim());
        }
        editor.commit();
    }

    @Nullable
    public static synchronized TrackedPhoneStateCall consumeEndedCallOnIdle(
            @NonNull Context context,
            long nowMs) {
        SharedPreferences prefs = getPrefs(context);
        boolean sawRinging = prefs.getBoolean(KEY_SAW_RINGING, false);
        boolean sawOffhook = prefs.getBoolean(KEY_SAW_OFFHOOK, false);
        long ringingStart = prefs.getLong(KEY_RINGING_START_MS, 0L);
        long offhookStart = prefs.getLong(KEY_OFFHOOK_START_MS, 0L);
        String trackedNumber = prefs.getString(KEY_TRACKED_NUMBER, "");

        prefs.edit()
                .putBoolean(KEY_SAW_RINGING, false)
                .putBoolean(KEY_SAW_OFFHOOK, false)
                .putLong(KEY_RINGING_START_MS, 0L)
                .putLong(KEY_OFFHOOK_START_MS, 0L)
                .putString(KEY_TRACKED_NUMBER, "")
                .commit();

        if (!sawRinging && !sawOffhook) {
            return null;
        }
        long startWindow = ringingStart > 0L ? ringingStart : offhookStart;
        if (startWindow <= 0L) {
            startWindow = nowMs;
        }
        return new TrackedPhoneStateCall(
                sawRinging,
                sawOffhook,
                startWindow,
                offhookStart,
                nowMs,
                trackedNumber != null ? trackedNumber : "");
    }

    public static synchronized void markHandledByInCall(
            @NonNull Context context,
            @Nullable String phoneNumber,
            long nowMs) {
        getPrefs(context).edit()
                .putLong(KEY_LAST_INCALL_HANDLED_MS, nowMs)
                .putString(KEY_LAST_INCALL_NUMBER, normalizeDedupKey(phoneNumber))
                .commit();
    }

    public static synchronized boolean wasRecentlyHandledByInCall(
            @NonNull Context context,
            @Nullable String phoneNumber,
            long nowMs) {
        SharedPreferences prefs = getPrefs(context);
        long lastMs = prefs.getLong(KEY_LAST_INCALL_HANDLED_MS, 0L);
        if (lastMs <= 0L || (nowMs - lastMs) > INCALL_DEDUP_WINDOW_MS || nowMs < lastMs) {
            return false;
        }
        String lastKey = prefs.getString(KEY_LAST_INCALL_NUMBER, "");
        String currentKey = normalizeDedupKey(phoneNumber);
        if (TextUtils.isEmpty(lastKey) || TextUtils.isEmpty(currentKey)) {
            return true;
        }
        return lastKey.equals(currentKey);
    }

    public static synchronized boolean shouldAllowLaunch(
            @NonNull Context context,
            @Nullable String phoneNumber,
            long nowMs) {
        SharedPreferences prefs = getPrefs(context);
        long lastMs = prefs.getLong(KEY_LAST_LAUNCHED_MS, 0L);
        String lastKey = prefs.getString(KEY_LAST_LAUNCHED_KEY, "");
        String currentKey = normalizeDedupKey(phoneNumber);
        if (lastMs > 0L && nowMs >= lastMs && (nowMs - lastMs) < LAUNCH_DEDUP_WINDOW_MS) {
            if (TextUtils.isEmpty(lastKey) || TextUtils.isEmpty(currentKey) || lastKey.equals(currentKey)) {
                return false;
            }
        }
        prefs.edit()
                .putLong(KEY_LAST_LAUNCHED_MS, nowMs)
                .putString(KEY_LAST_LAUNCHED_KEY, currentKey)
                .commit();
        return true;
    }

    @NonNull
    public static String resolveOutcomeFromCallLogType(int callLogType, long durationSeconds) {
        if (callLogType == CallLog.Calls.MISSED_TYPE) {
            return OUTCOME_MISSED;
        }
        if (callLogType == CallLog.Calls.OUTGOING_TYPE && durationSeconds <= 0L) {
            return OUTCOME_UNANSWERED;
        }
        return OUTCOME_COMPLETED;
    }

    @NonNull
    public static String resolveOutcomeFromCallState(
            boolean isIncoming,
            boolean wasConnected,
            boolean wasRejectedLocally) {
        if (wasConnected) {
            return OUTCOME_COMPLETED;
        }
        if (isIncoming) {
            return wasRejectedLocally ? OUTCOME_COMPLETED : OUTCOME_MISSED;
        }
        return OUTCOME_UNANSWERED;
    }

    @NonNull
    public static String formatClockDuration(long durationSeconds) {
        long safeSeconds = Math.max(0L, durationSeconds);
        long hours = safeSeconds / 3600L;
        long minutes = (safeSeconds % 3600L) / 60L;
        long seconds = safeSeconds % 60L;
        if (hours > 0L) {
            return String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format(Locale.US, "%02d:%02d", minutes, seconds);
    }

    @NonNull
    private static String normalizeDedupKey(@Nullable String number) {
        if (TextUtils.isEmpty(number)) {
            return "";
        }
        String key = PhoneFormatUtils.matchKey(number);
        return !TextUtils.isEmpty(key) ? key : PhoneFormatUtils.normalizeDigits(number);
    }

    @NonNull
    private static SharedPreferences getPrefs(@NonNull Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS_TRACKER, Context.MODE_PRIVATE);
    }
}
