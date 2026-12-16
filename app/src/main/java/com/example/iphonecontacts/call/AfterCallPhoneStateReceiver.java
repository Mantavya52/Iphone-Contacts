package com.example.iphonecontacts.call;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CallLog;
import android.provider.ContactsContract;
import android.telephony.TelephonyManager;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.iphonecontacts.util.ButtonStyleHelper;
import com.example.iphonecontacts.util.PermissionHelper;
import com.example.iphonecontacts.util.PhoneFormatUtils;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Listens for system {@code PHONE_STATE} changes so completed, missed, or unanswered calls
 * handled outside {@link PhoneInCallService} (e.g., when another dialer is default) still
 * redirect the user to {@link com.example.iphonecontacts.ui.call.AfterCallActivity}.
 */
public class AfterCallPhoneStateReceiver extends BroadcastReceiver {

    private static final ExecutorService RECEIVER_EXECUTOR = Executors.newSingleThreadExecutor();
    private static final long CALL_LOG_SETTLE_DELAY_MS = 750L;

    @Override
    @SuppressWarnings("deprecation")
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) {
            return;
        }
        if (!TelephonyManager.ACTION_PHONE_STATE_CHANGED.equals(intent.getAction())) {
            return;
        }
        Context appContext = context.getApplicationContext();
        if (!ButtonStyleHelper.isAfterCallEnabled(appContext)) {
            return;
        }

        String stateStr = intent.getStringExtra(TelephonyManager.EXTRA_STATE);
        if (TextUtils.isEmpty(stateStr)) {
            return;
        }
        String incomingNumber = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER);
        long nowMs = System.currentTimeMillis();

        if (TelephonyManager.EXTRA_STATE_RINGING.equals(stateStr)) {
            AfterCallStateTracker.onPhoneStateRinging(appContext, incomingNumber, nowMs);
            return;
        }
        if (TelephonyManager.EXTRA_STATE_OFFHOOK.equals(stateStr)) {
            AfterCallStateTracker.onPhoneStateOffhook(appContext, incomingNumber, nowMs);
            return;
        }
        if (!TelephonyManager.EXTRA_STATE_IDLE.equals(stateStr)) {
            return;
        }

        AfterCallStateTracker.TrackedPhoneStateCall endedCall =
                AfterCallStateTracker.consumeEndedCallOnIdle(appContext, nowMs);
        if (endedCall == null) {
            return;
        }
        if (CallManager.getInstance().getCurrentCall() != null
                || AfterCallStateTracker.wasRecentlyHandledByInCall(appContext, endedCall.phoneNumber, nowMs)) {
            return;
        }

        final PendingResult pendingResult = goAsync();
        RECEIVER_EXECUTOR.execute(() -> {
            try {
                try {
                    Thread.sleep(CALL_LOG_SETTLE_DELAY_MS);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }

                long checkMs = System.currentTimeMillis();
                if (CallManager.getInstance().getCurrentCall() != null
                        || AfterCallStateTracker.wasRecentlyHandledByInCall(
                                appContext, endedCall.phoneNumber, checkMs)) {
                    return;
                }

                ResolvedCallDetails details = resolveCallDetails(appContext, endedCall);
                AfterCallLauncher.launchAfterCall(
                        appContext,
                        details.phoneNumber,
                        details.callerName,
                        details.photoUri,
                        details.contactId,
                        details.durationSeconds,
                        details.timestampMillis,
                        details.outcome);
            } finally {
                pendingResult.finish();
            }
        });
    }

    @NonNull
    private ResolvedCallDetails resolveCallDetails(
            @NonNull Context context,
            @NonNull AfterCallStateTracker.TrackedPhoneStateCall tracked) {
        String phoneNumber = tracked.phoneNumber;
        String callerName = "";
        String photoUri = null;
        long contactId = -1L;
        long durationSeconds = 0L;
        long timestampMillis = tracked.endedAtMs;
        String outcome = AfterCallStateTracker.resolveOutcomeFromCallState(
                tracked.sawRinging,
                tracked.sawOffhook,
                false);

        if (PermissionHelper.hasReadCallLog(context)) {
            String[] projection = new String[]{
                    CallLog.Calls.NUMBER,
                    CallLog.Calls.CACHED_NAME,
                    CallLog.Calls.TYPE,
                    CallLog.Calls.DATE,
                    CallLog.Calls.DURATION
            };
            String selection = CallLog.Calls.DATE + ">=?";
            String[] args = new String[]{String.valueOf(Math.max(0L, tracked.startWindowMs - 10_000L))};
            try (Cursor cursor = context.getContentResolver().query(
                    CallLog.Calls.CONTENT_URI,
                    projection,
                    selection,
                    args,
                    CallLog.Calls.DATE + " DESC")) {
                if (cursor != null && cursor.moveToFirst()) {
                    String logNumber = cursor.getString(0);
                    String cachedName = cursor.getString(1);
                    int callType = cursor.getInt(2);
                    long logDate = cursor.getLong(3);
                    long logDuration = cursor.getLong(4);

                    if (!TextUtils.isEmpty(logNumber)) {
                        phoneNumber = logNumber.trim();
                    }
                    if (!TextUtils.isEmpty(cachedName)) {
                        callerName = cachedName.trim();
                    }
                    if (logDate > 0L) {
                        timestampMillis = logDate;
                    }
                    durationSeconds = Math.max(0L, logDuration);
                    outcome = AfterCallStateTracker.resolveOutcomeFromCallLogType(callType, durationSeconds);
                }
            } catch (Exception ignored) {
            }
        } else if (tracked.sawOffhook && tracked.offhookStartMs > 0L) {
            durationSeconds = Math.max(0L, (tracked.endedAtMs - tracked.offhookStartMs) / 1000L);
        }

        if (!TextUtils.isEmpty(phoneNumber) && PermissionHelper.hasReadContacts(context)) {
            Uri lookupUri = Uri.withAppendedPath(
                    ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                    Uri.encode(phoneNumber));
            String[] contactProj = new String[]{
                    ContactsContract.PhoneLookup._ID,
                    ContactsContract.PhoneLookup.DISPLAY_NAME,
                    ContactsContract.PhoneLookup.PHOTO_URI
            };
            try (Cursor c = context.getContentResolver().query(
                    lookupUri, contactProj, null, null, null)) {
                if (c != null && c.moveToFirst()) {
                    long id = c.getLong(0);
                    String name = c.getString(1);
                    String photo = c.getString(2);
                    if (id > 0L) {
                        contactId = id;
                    }
                    if (!TextUtils.isEmpty(name)) {
                        callerName = name;
                    }
                    if (!TextUtils.isEmpty(photo)) {
                        photoUri = photo;
                    }
                }
            } catch (Exception ignored) {
            }
        }

        if (TextUtils.isEmpty(callerName) && !TextUtils.isEmpty(phoneNumber)) {
            callerName = PhoneFormatUtils.formatPhoneDisplay(phoneNumber);
        }

        return new ResolvedCallDetails(
                phoneNumber,
                callerName,
                photoUri,
                contactId,
                durationSeconds,
                timestampMillis,
                outcome);
    }

    private static final class ResolvedCallDetails {
        @NonNull
        final String phoneNumber;
        @NonNull
        final String callerName;
        @Nullable
        final String photoUri;
        final long contactId;
        final long durationSeconds;
        final long timestampMillis;
        @NonNull
        final String outcome;

        ResolvedCallDetails(
                @NonNull String phoneNumber,
                @NonNull String callerName,
                @Nullable String photoUri,
                long contactId,
                long durationSeconds,
                long timestampMillis,
                @NonNull String outcome) {
            this.phoneNumber = phoneNumber;
            this.callerName = callerName;
            this.photoUri = photoUri;
            this.contactId = contactId;
            this.durationSeconds = durationSeconds;
            this.timestampMillis = timestampMillis;
            this.outcome = outcome;
        }
    }
}
