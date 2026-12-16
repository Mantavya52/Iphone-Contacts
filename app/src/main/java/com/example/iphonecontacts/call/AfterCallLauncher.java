package com.example.iphonecontacts.call;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.provider.Settings;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.data.repository.BlockedNumbersRepository;
import com.example.iphonecontacts.ui.call.AfterCallActivity;
import com.example.iphonecontacts.util.ButtonStyleHelper;
import com.example.iphonecontacts.util.PermissionHelper;
import com.example.iphonecontacts.util.PhoneFormatUtils;

/**
 * Launches {@link AfterCallActivity} directly when in foreground or overlay-permitted,
 * and falls back to a high-priority After-Call notification on Android 10+ background launches.
 */
public final class AfterCallLauncher {

    private static final String CHANNEL_ID = "after_call_summary_channel";
    private static final int NOTIFICATION_ID = 4205;

    private AfterCallLauncher() {
    }

    public static void launchAfterCall(
            @NonNull Context context,
            @Nullable String phoneNumber,
            @Nullable String callerName,
            @Nullable String photoUri,
            long contactId,
            long durationSeconds,
            long timestampMillis,
            @NonNull String outcome) {
        Context appContext = context.getApplicationContext();
        if (!ButtonStyleHelper.isAfterCallEnabled(appContext)) {
            return;
        }
        String safeNumber = phoneNumber == null ? "" : phoneNumber.trim();
        if (!TextUtils.isEmpty(safeNumber)
                && BlockedNumbersRepository.getInstance(appContext).isNumberBlocked(safeNumber)) {
            return;
        }
        if (!AfterCallStateTracker.shouldAllowLaunch(appContext, safeNumber, System.currentTimeMillis())) {
            return;
        }

        Intent intent = buildAfterCallIntent(
                appContext,
                safeNumber,
                callerName,
                photoUri,
                contactId,
                durationSeconds,
                timestampMillis,
                outcome);

        if (context instanceof Activity) {
            Activity activity = (Activity) context;
            if (!activity.isFinishing() && !activity.isDestroyed()) {
                try {
                    activity.startActivity(intent);
                    return;
                } catch (Exception ignored) {
                }
            }
        }

        intent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);

        if (canStartActivityFromBackground(appContext)) {
            try {
                appContext.startActivity(intent);
                return;
            } catch (Exception ignored) {
            }
        }

        showAfterCallNotification(appContext, intent, safeNumber, callerName, outcome);
    }

    @NonNull
    public static Intent buildAfterCallIntent(
            @NonNull Context context,
            @Nullable String phoneNumber,
            @Nullable String callerName,
            @Nullable String photoUri,
            long contactId,
            long durationSeconds,
            long timestampMillis,
            @NonNull String outcome) {
        Intent intent = new Intent(context, AfterCallActivity.class);
        intent.putExtra(AfterCallActivity.EXTRA_PHONE_NUMBER, phoneNumber == null ? "" : phoneNumber);
        intent.putExtra(AfterCallActivity.EXTRA_CALLER_NAME, callerName == null ? "" : callerName);
        if (!TextUtils.isEmpty(photoUri)) {
            intent.putExtra(AfterCallActivity.EXTRA_PHOTO_URI, photoUri);
        }
        intent.putExtra(AfterCallActivity.EXTRA_CONTACT_ID, contactId);
        intent.putExtra(AfterCallActivity.EXTRA_DURATION_SECONDS, Math.max(0L, durationSeconds));
        intent.putExtra(
                AfterCallActivity.EXTRA_CALL_TIMESTAMP_MS,
                timestampMillis > 0L ? timestampMillis : System.currentTimeMillis());
        intent.putExtra(AfterCallActivity.EXTRA_CALL_OUTCOME, outcome);
        return intent;
    }

    public static boolean canStartActivityFromBackground(@NonNull Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return true;
        }
        return Settings.canDrawOverlays(context);
    }

    public static void cancelAfterCallNotification(@NonNull Context context) {
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm != null) {
            nm.cancel(NOTIFICATION_ID);
        }
    }

    private static void showAfterCallNotification(
            @NonNull Context context,
            @NonNull Intent afterCallIntent,
            @NonNull String phoneNumber,
            @Nullable String callerName,
            @NonNull String outcome) {
        if (!PermissionHelper.hasNotificationPermission(context)) {
            return;
        }
        ensureNotificationChannel(context);

        PendingIntent pendingIntent = PendingIntent.getActivity(
                context,
                NOTIFICATION_ID,
                afterCallIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        String displayTitle = !TextUtils.isEmpty(callerName)
                ? callerName
                : (!TextUtils.isEmpty(phoneNumber)
                ? PhoneFormatUtils.formatPhoneDisplay(phoneNumber)
                : context.getString(R.string.unknown));
        String statusText;
        if (AfterCallStateTracker.OUTCOME_MISSED.equals(outcome)) {
            statusText = context.getString(R.string.after_call_missed);
        } else if (AfterCallStateTracker.OUTCOME_UNANSWERED.equals(outcome)) {
            statusText = context.getString(R.string.after_call_unanswered);
        } else {
            statusText = context.getString(R.string.after_call_ended);
        }

        Notification notification = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_phone)
                .setContentTitle(displayTitle)
                .setContentText(statusText + " · " + context.getString(R.string.after_call_notification_tap))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .setFullScreenIntent(pendingIntent, true)
                .build();

        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm != null) {
            try {
                nm.notify(NOTIFICATION_ID, notification);
            } catch (Exception ignored) {
            }
        }
    }

    private static void ensureNotificationChannel(@NonNull Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = context.getSystemService(NotificationManager.class);
            if (nm != null && nm.getNotificationChannel(CHANNEL_ID) == null) {
                NotificationChannel channel = new NotificationChannel(
                        CHANNEL_ID,
                        context.getString(R.string.after_call_notification_channel),
                        NotificationManager.IMPORTANCE_HIGH);
                channel.setDescription(context.getString(R.string.after_call_notification_channel_desc));
                channel.setSound(null, null);
                channel.enableVibration(false);
                channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
                nm.createNotificationChannel(channel);
            }
        }
    }
}
