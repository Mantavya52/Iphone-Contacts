package com.example.iphonecontacts.util;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.telecom.TelecomManager;
import android.telecom.VideoProfile;
import android.text.TextUtils;
import android.text.format.DateUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * Formatting helpers for phone numbers, call timestamps, durations, and call/message intents.
 */
public final class PhoneFormatUtils {

    private PhoneFormatUtils() {
    }

    public static String normalizeDigits(String raw) {
        if (TextUtils.isEmpty(raw)) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (Character.isDigit(c)) {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    public static String matchKey(String raw) {
        String digits = normalizeDigits(raw);
        if (digits.length() > 10) {
            return digits.substring(digits.length() - 10);
        }
        return digits;
    }

    public static String formatPhoneDisplay(String raw) {
        if (TextUtils.isEmpty(raw)) {
            return "";
        }
        String trimmed = raw.trim();
        String digits = normalizeDigits(trimmed);
        if (digits.length() == 10 && !trimmed.contains(" ") && !trimmed.contains("-")) {
            return digits.substring(0, 5) + " " + digits.substring(5);
        }
        if (trimmed.startsWith("+91") && digits.length() == 12 && !trimmed.contains("-")) {
            return "+91 " + digits.substring(2, 5) + "-" + digits.substring(5);
        }
        return trimmed;
    }

    public static String formatCount(int count) {
        return NumberFormat.getIntegerInstance(Locale.getDefault()).format(count);
    }

    public static String formatRecentsTime(long timeMillis) {
        if (timeMillis <= 0) {
            return "";
        }
        if (DateUtils.isToday(timeMillis)) {
            return new SimpleDateFormat("h:mm a", Locale.getDefault()).format(new Date(timeMillis));
        }
        Calendar now = Calendar.getInstance();
        Calendar target = Calendar.getInstance();
        target.setTimeInMillis(timeMillis);

        now.add(Calendar.DAY_OF_YEAR, -1);
        if (now.get(Calendar.YEAR) == target.get(Calendar.YEAR)
                && now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)) {
            return "Yesterday";
        }
        long diffDays = (System.currentTimeMillis() - timeMillis) / DateUtils.DAY_IN_MILLIS;
        if (diffDays < 7) {
            return new SimpleDateFormat("EEEE", Locale.getDefault()).format(new Date(timeMillis));
        }
        return new SimpleDateFormat("dd/MM/yy", Locale.getDefault()).format(new Date(timeMillis));
    }

    public static String formatDetailTimestamp(long timeMillis) {
        if (timeMillis <= 0) {
            return "";
        }
        String timeStr = new SimpleDateFormat("h:mm a", Locale.getDefault()).format(new Date(timeMillis));
        if (DateUtils.isToday(timeMillis)) {
            return "Today \u00B7 " + timeStr;
        }
        Calendar now = Calendar.getInstance();
        Calendar target = Calendar.getInstance();
        target.setTimeInMillis(timeMillis);
        now.add(Calendar.DAY_OF_YEAR, -1);
        if (now.get(Calendar.YEAR) == target.get(Calendar.YEAR)
                && now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)) {
            return "Yesterday \u00B7 " + timeStr;
        }
        long diffDays = (System.currentTimeMillis() - timeMillis) / DateUtils.DAY_IN_MILLIS;
        if (diffDays >= 0 && diffDays < 7) {
            String dayStr = new SimpleDateFormat("EEEE", Locale.getDefault()).format(new Date(timeMillis));
            return dayStr + " \u00B7 " + timeStr;
        }
        String dateStr = new SimpleDateFormat("MMM d", Locale.getDefault()).format(new Date(timeMillis));
        return dateStr + " \u00B7 " + timeStr;
    }

    public static String describeCallType(int type) {
        if (type == android.provider.CallLog.Calls.OUTGOING_TYPE) {
            return "Outgoing Call";
        } else if (type == android.provider.CallLog.Calls.MISSED_TYPE) {
            return "Missed Call";
        } else if (type == android.provider.CallLog.Calls.REJECTED_TYPE) {
            return "Declined Call";
        }
        return "Incoming Call";
    }

    public static String formatDuration(long seconds, int callType) {
        if (seconds <= 0) {
            if (callType == android.provider.CallLog.Calls.MISSED_TYPE) {
                return "Missed";
            }
            if (callType == android.provider.CallLog.Calls.REJECTED_TYPE) {
                return "Declined";
            }
            return "Cancelled";
        }
        if (seconds < 60) {
            return seconds == 1 ? "1 second" : seconds + " seconds";
        }
        long mins = seconds / 60;
        long rem = seconds % 60;
        if (rem == 0) {
            return mins == 1 ? "1 minute" : mins + " minutes";
        }
        return mins + "m " + rem + "s";
    }

    public static void placeCall(@Nullable Context context, @Nullable String phoneNumber) {
        placeCall(context, phoneNumber, false);
    }

    /**
     * Places an outgoing call directly via {@link TelecomManager#placeCall} when {@code CALL_PHONE}
     * is granted, avoiding an implicit {@code ACTION_CALL} app chooser, and falls back to
     * {@code ACTION_CALL}/{@code ACTION_DIAL} intents if Telecom cannot place the call directly.
     */
    @SuppressLint("MissingPermission")
    public static boolean placeCall(
            @Nullable Context context,
            @Nullable String phoneNumber,
            boolean isVideo) {
        if (context == null || TextUtils.isEmpty(phoneNumber)) {
            return false;
        }
        String trimmed = phoneNumber.trim();
        if (TextUtils.isEmpty(trimmed)) {
            return false;
        }

        Uri telUri = Uri.fromParts("tel", trimmed, null);
        if (PermissionHelper.hasCallPhone(context)) {
            TelecomManager telecomManager = context.getSystemService(TelecomManager.class);
            if (telecomManager != null) {
                Bundle extras = new Bundle();
                if (isVideo) {
                    extras.putInt(
                            TelecomManager.EXTRA_START_CALL_WITH_VIDEO_STATE,
                            VideoProfile.STATE_BIDIRECTIONAL);
                }
                try {
                    telecomManager.placeCall(telUri, extras);
                    return true;
                } catch (RuntimeException ignored) {
                    // Fall back to Activity-based intents if Telecom cannot place the call directly.
                }
            }

            Intent callIntent = new Intent(Intent.ACTION_CALL, telUri);
            if (isVideo) {
                callIntent.putExtra(
                        TelecomManager.EXTRA_START_CALL_WITH_VIDEO_STATE,
                        VideoProfile.STATE_BIDIRECTIONAL);
            }
            if (tryStartActivity(context, callIntent)) {
                return true;
            }
        }

        Intent dialIntent = new Intent(Intent.ACTION_DIAL, telUri);
        if (isVideo) {
            dialIntent.putExtra(
                    TelecomManager.EXTRA_START_CALL_WITH_VIDEO_STATE,
                    VideoProfile.STATE_BIDIRECTIONAL);
        }
        return tryStartActivity(context, dialIntent);
    }

    private static boolean tryStartActivity(@NonNull Context context, @NonNull Intent intent) {
        if (!(context instanceof Activity)) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        try {
            if (intent.resolveActivity(context.getPackageManager()) == null) {
                return false;
            }
            context.startActivity(intent);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }
}
