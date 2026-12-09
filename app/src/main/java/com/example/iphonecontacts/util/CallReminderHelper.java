package com.example.iphonecontacts.util;

import android.Manifest;
import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.text.TextUtils;
import android.text.format.DateUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.data.model.CallLogItem;
import com.example.iphonecontacts.data.model.CallReminder;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Schedules and persists iOS 26 style "Remind Me" callback notifications for Recent call items.
 */
public final class CallReminderHelper {

    public static final String CHANNEL_ID = "call_reminders";
    public static final String EXTRA_DISPLAY_NAME = "extra_display_name";
    public static final String EXTRA_PHONE_NUMBER = "extra_phone_number";
    public static final String EXTRA_NOTIFICATION_ID = "extra_notification_id";

    private static final String PREFS_NAME = "call_reminders_prefs";
    private static final String KEY_ACTIVE_REMINDERS = "active_reminders_json";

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
        return PermissionHelper.hasNotificationPermission(context);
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

        // Cancel any previously scheduled reminder alarm for this call row first.
        CallReminder existing = getActiveReminderForCall(appContext, item.id);
        if (existing != null) {
            cancelScheduledNotification(appContext, existing.notificationId);
        }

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

        List<CallReminder> reminders = new ArrayList<>(loadRemindersRaw(appContext));
        for (int i = reminders.size() - 1; i >= 0; i--) {
            if (reminders.get(i).callLogId == item.id) {
                reminders.remove(i);
            }
        }
        long createdAtMillis = Math.max(
                System.currentTimeMillis(),
                getAppFirstInstallTimeMillis(appContext));
        reminders.add(CallReminder.fromCallLogItem(
                item, triggerAtMillis, notificationId, createdAtMillis));
        saveRemindersRaw(appContext, reminders);

        return DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date(triggerAtMillis));
    }

    public static void completeReminder(@NonNull Context context, long callLogId) {
        Context appContext = context.getApplicationContext();
        List<CallReminder> reminders = new ArrayList<>(loadRemindersRaw(appContext));
        boolean changed = false;
        for (int i = reminders.size() - 1; i >= 0; i--) {
            CallReminder r = reminders.get(i);
            if (r.callLogId == callLogId) {
                cancelScheduledNotification(appContext, r.notificationId);
                reminders.remove(i);
                changed = true;
            }
        }
        if (changed) {
            saveRemindersRaw(appContext, reminders);
        }
    }

    @NonNull
    public static List<CallReminder> getActiveReminders(@NonNull Context context) {
        List<CallReminder> reminders = new ArrayList<>(loadRemindersRaw(context.getApplicationContext()));
        Collections.sort(reminders, Comparator.comparingLong(r -> r.triggerAtMillis));
        return reminders;
    }

    @NonNull
    public static Map<Long, CallReminder> getActiveReminderMap(@NonNull Context context) {
        List<CallReminder> reminders = loadRemindersRaw(context.getApplicationContext());
        Map<Long, CallReminder> map = new HashMap<>(reminders.size());
        for (CallReminder r : reminders) {
            map.put(r.callLogId, r);
        }
        return map;
    }

    @Nullable
    public static CallReminder getActiveReminderForCall(@NonNull Context context, long callLogId) {
        for (CallReminder r : loadRemindersRaw(context.getApplicationContext())) {
            if (r.callLogId == callLogId) {
                return r;
            }
        }
        return null;
    }

    @NonNull
    public static String formatReminderTime(long triggerAtMillis) {
        if (triggerAtMillis <= 0L) {
            return "";
        }
        if (DateUtils.isToday(triggerAtMillis)) {
            return new SimpleDateFormat("h:mm a", Locale.getDefault()).format(new Date(triggerAtMillis));
        }
        Calendar tomorrow = Calendar.getInstance();
        tomorrow.add(Calendar.DAY_OF_YEAR, 1);
        Calendar target = Calendar.getInstance();
        target.setTimeInMillis(triggerAtMillis);
        if (tomorrow.get(Calendar.YEAR) == target.get(Calendar.YEAR)
                && tomorrow.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)) {
            return "Tomorrow";
        }
        return new SimpleDateFormat("MMM d", Locale.getDefault()).format(new Date(triggerAtMillis));
    }

    private static void cancelScheduledNotification(@NonNull Context appContext, int notificationId) {
        if (notificationId == 0) {
            return;
        }
        Intent receiverIntent = new Intent(appContext, CallReminderReceiver.class);
        PendingIntent pendingIntent = PendingIntent.getBroadcast(
                appContext,
                notificationId,
                receiverIntent,
                PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
        if (pendingIntent != null) {
            AlarmManager alarmManager = (AlarmManager) appContext.getSystemService(Context.ALARM_SERVICE);
            if (alarmManager != null) {
                alarmManager.cancel(pendingIntent);
            }
            pendingIntent.cancel();
        }
        NotificationManager manager = appContext.getSystemService(NotificationManager.class);
        if (manager != null) {
            manager.cancel(notificationId);
        }
    }

    @NonNull
    private static List<CallReminder> loadRemindersRaw(@NonNull Context appContext) {
        SharedPreferences prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_ACTIVE_REMINDERS, "");
        if (TextUtils.isEmpty(raw)) {
            return Collections.emptyList();
        }
        long firstInstallTime = getAppFirstInstallTimeMillis(appContext);
        List<CallReminder> result = new ArrayList<>();
        boolean needsPrune = false;
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                CallReminder reminder = CallReminder.fromJson(array.optJSONObject(i));
                if (reminder == null) {
                    needsPrune = true;
                    continue;
                }
                // Discard reminders restored from a previous installation backup.
                if (firstInstallTime > 0L
                        && (reminder.createdAtMillis <= 0L || reminder.createdAtMillis < firstInstallTime)) {
                    needsPrune = true;
                    continue;
                }
                result.add(reminder);
            }
        } catch (JSONException ignored) {
            needsPrune = true;
        }
        if (needsPrune) {
            if (result.isEmpty()) {
                prefs.edit().remove(KEY_ACTIVE_REMINDERS).apply();
            } else {
                saveRemindersRaw(appContext, result);
            }
        }
        return result;
    }

    private static long getAppFirstInstallTimeMillis(@NonNull Context appContext) {
        try {
            PackageManager pm = appContext.getPackageManager();
            String pkg = appContext.getPackageName();
            PackageInfo info;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                info = pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0));
            } else {
                info = pm.getPackageInfo(pkg, 0);
            }
            return info != null ? info.firstInstallTime : 0L;
        } catch (Exception ignored) {
            return 0L;
        }
    }

    private static void saveRemindersRaw(@NonNull Context appContext, @NonNull List<CallReminder> reminders) {
        JSONArray array = new JSONArray();
        for (CallReminder reminder : reminders) {
            try {
                array.put(reminder.toJson());
            } catch (JSONException ignored) {
            }
        }
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_ACTIVE_REMINDERS, array.toString())
                .apply();
    }
}
