package com.example.iphonecontacts.util;

import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.ui.main.MainActivity;

/**
 * Displays a local notification when a scheduled "Remind Me" callback timer fires.
 */
public class CallReminderReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(@NonNull Context context, @NonNull Intent intent) {
        if (!CallReminderHelper.hasNotificationPermission(context)) {
            return;
        }
        CallReminderHelper.ensureNotificationChannel(context);

        String displayName = intent.getStringExtra(CallReminderHelper.EXTRA_DISPLAY_NAME);
        String phoneNumber = intent.getStringExtra(CallReminderHelper.EXTRA_PHONE_NUMBER);
        int notificationId = intent.getIntExtra(
                CallReminderHelper.EXTRA_NOTIFICATION_ID,
                (int) (System.currentTimeMillis() & 0x7FFFFFFF));

        if (TextUtils.isEmpty(displayName)) {
            displayName = !TextUtils.isEmpty(phoneNumber)
                    ? PhoneFormatUtils.formatPhoneDisplay(phoneNumber)
                    : context.getString(R.string.app_name);
        }

        Intent openAppIntent = new Intent(context, MainActivity.class);
        openAppIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentPendingIntent = PendingIntent.getActivity(
                context,
                notificationId,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(
                context, CallReminderHelper.CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_phone)
                .setColor(ContextCompat.getColor(context, R.color.ios_blue))
                .setContentTitle(context.getString(R.string.reminder_notification_title, displayName))
                .setContentText(context.getString(R.string.reminder_notification_body, displayName))
                .setContentIntent(contentPendingIntent)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_REMINDER);

        if (!TextUtils.isEmpty(phoneNumber)) {
            Intent dialIntent = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(phoneNumber)));
            PendingIntent dialPendingIntent = PendingIntent.getActivity(
                    context,
                    notificationId + 1,
                    dialIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            builder.addAction(
                    R.drawable.ic_phone,
                    context.getString(R.string.reminder_action_call),
                    dialPendingIntent);
        }

        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager != null) {
            manager.notify(notificationId, builder.build());
        }
    }
}
