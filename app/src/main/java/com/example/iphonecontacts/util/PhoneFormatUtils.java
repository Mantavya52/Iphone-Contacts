package com.example.iphonecontacts.util;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.TextUtils;
import android.text.format.DateUtils;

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

    public static void placeCall(Context context, String phoneNumber) {
        if (context == null || TextUtils.isEmpty(phoneNumber)) {
            return;
        }
        String action = PermissionHelper.hasCallPhone(context)
                ? Intent.ACTION_CALL
                : Intent.ACTION_DIAL;
        Intent intent = new Intent(action, Uri.parse("tel:" + Uri.encode(phoneNumber.trim())));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(intent);
        } catch (Exception ignored) {
            Intent dialFallback = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(phoneNumber.trim())));
            dialFallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(dialFallback);
        }
    }
}
