package com.example.iphonecontacts.util;

import android.Manifest;
import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.data.model.CallLogItem;

import java.text.DateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.concurrent.TimeUnit;

/**
 * Schedules iOS 26 style "Remind Me" callback notifications for Recent call items.
 */
public final class CallReminderHelper {

    public static final String CHANNEL_ID = "call_reminders";
    public static final String EXTRA_DISPLAY_NAME = "extra_display_name";
    public static final String EXTRA_PHONE_NUMBER = "extra_phone_number";
    public static final String EXTRA_NOTIFICATION_ID = "extra_notification_id";

    public static final class ReminderOption {
        public final String label;
        public final long triggerAtMillis;

        public ReminderOption(@NonNull String label, long triggerAtMillis) {
            this.label = label;
            this.triggerAtMillis = triggerAtMillis;
        }
    }

    private CallReminderHelper() {
    }

    public static boolean hasNotificationPermission(@NonNull Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return true;
        }
        return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
    }

    public static void ensureNotificationChannel(@NonNull Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) {
            return;
        }
        NotificationChannel existing = manager.getNotificationChannel(CHANNEL_ID);
        if (existing != null) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.reminder_channel_name),
                NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription(context.getString(R.string.reminder_channel_desc));
        channel.enableVibration(true);
        manager.createNotificationChannel(channel);
    }

    @NonNull
    public static ReminderOption[] buildPresetOptions(@NonNull Context context) {
        long now = System.currentTimeMillis();
        long oneHourMillis = now + TimeUnit.HOURS.toMillis(1);

        Calendar tonight = Calendar.getInstance();
        tonight.set(Calendar.HOUR_OF_DAY, 20);
        tonight.set(Calendar.MINUTE, 0);
        tonight.set(Calendar.SECOND, 0);
        tonight.set(Calendar.MILLISECOND, 0);
        String tonightLabel;
        if (tonight.getTimeInMillis() > now + TimeUnit.MINUTES.toMillis(15)) {
            tonightLabel = context.getString(R.string.remind_tonight);
        } else {
            tonight.add(Calendar.DAY_OF_YEAR, 1);
            tonightLabel = "Tomorrow (8:00 PM)";
        }

        Calendar tomorrow = Calendar.getInstance();
        tomorrow.add(Calendar.DAY_OF_YEAR, 1);
        tomorrow.set(Calendar.HOUR_OF_DAY, 9);
        tomorrow.set(Calendar.MINUTE, 0);
        tomorrow.set(Calendar.SECOND, 0);
        tomorrow.set(Calendar.MILLISECOND, 0);

        return new ReminderOption[]{
                new ReminderOption(context.getString(R.string.remind_in_1_hour), oneHourMillis),
                new ReminderOption(tonightLabel, tonight.getTimeInMillis()),
                new ReminderOption(context.getString(R.string.remind_tomorrow), tomorrow.getTimeInMillis())
        };
    }

    @NonNull
    public static String scheduleReminder(
            @NonNull Context context,
            @NonNull CallLogItem item,
            long triggerAtMillis) {
        Context appContext = context.getApplicationContext();
        ensureNotificationChannel(appContext);

        String displayName = item.getTitleText();
        if (TextUtils.equals(displayName, item.number)) {
            displayName = PhoneFormatUtils.formatPhoneDisplay(item.number);
        }

        int notificationId = (int) ((item.id ^ (triggerAtMillis >>> 16)) & 0x7FFFFFFF);
        if (notificationId == 0) {
            notificationId = (int) (System.currentTimeMillis() & 0x7FFFFFFF);
        }

        Intent receiverIntent = new Intent(appContext, CallReminderReceiver.class);
        receiverIntent.putExtra(EXTRA_DISPLAY_NAME, displayName);
        receiverIntent.putExtra(EXTRA_PHONE_NUMBER, item.number);
        receiverIntent.putExtra(EXTRA_NOTIFICATION_ID, notificationId);

        PendingIntent pendingIntent = PendingIntent.getBroadcast(
                appContext,
                notificationId,
                receiverIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        AlarmManager alarmManager = (AlarmManager) appContext.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager != null) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent);
        }

        return DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date(triggerAtMillis));
    }
}
