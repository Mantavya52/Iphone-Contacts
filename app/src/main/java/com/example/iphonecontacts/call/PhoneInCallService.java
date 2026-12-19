package com.example.iphonecontacts.call;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.telecom.Call;
import android.telecom.CallAudioState;
import android.telecom.InCallService;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.core.app.Person;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.ui.call.InCallActivity;

/**
 * Telecom {@link InCallService} active whenever this app is selected as the Default Phone App.
 * Routes incoming and outgoing system calls to {@link InCallActivity} and maintains the ongoing
 * call card in the notification panel until all calls end.
 */
public class PhoneInCallService extends InCallService {

    // New ids: an existing channel's sound or importance can't be changed after creation.
    private static final String INCOMING_CHANNEL_ID = "incoming_call_channel_silent";
    private static final String LEGACY_ONGOING_CHANNEL_ID = "ongoing_call_channel_silent";
    private static final String ONGOING_CHANNEL_ID = "ongoing_call_channel_low";
    private static final int NOTIFICATION_ID = 4101;

    private static final int REQ_OPEN_IN_CALL = 0;
    private static final int REQ_ANSWER_CALL = 1;
    private static final int REQ_DECLINE_CALL = 2;
    private static final int REQ_HANG_UP_CALL = 3;

    private boolean isForeground = false;

    private final BroadcastReceiver screenOffReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                CallManager.getInstance().onScreenOff(PhoneInCallService.this);
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        CallManager.getInstance().attachService(this);
        ensureNotificationChannels();
        ContextCompat.registerReceiver(
                this,
                screenOffReceiver,
                new IntentFilter(Intent.ACTION_SCREEN_OFF),
                ContextCompat.RECEIVER_NOT_EXPORTED);
    }

    @Override
    public void onDestroy() {
        try {
            unregisterReceiver(screenOffReceiver);
        } catch (IllegalArgumentException ignored) {
        }
        CallManager.getInstance().detachService(this);
        stopCallNotification();
        super.onDestroy();
    }

    @Override
    public void onCallAdded(@NonNull Call call) {
        super.onCallAdded(call);
        if (!CallManager.getInstance().onCallAdded(this, call)) {
            return;
        }

        if (call.getState() == Call.STATE_RINGING) {
            IncomingRingtonePlayer.getInstance().start(this);
        }
        syncCallNotification();

        try {
            startActivity(buildInCallIntent(false));
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onCallRemoved(@NonNull Call call) {
        super.onCallRemoved(call);
        CallManager.getInstance().onCallRemoved(call);
        syncCallNotification();
    }

    @Override
    public void onCallAudioStateChanged(CallAudioState audioState) {
        super.onCallAudioStateChanged(audioState);
        CallManager.getInstance().onCallAudioStateChanged(audioState);
    }

    @Override
    public void onSilenceRinger() {
        super.onSilenceRinger();
        CallManager.getInstance().onSystemSilenceRinger();
    }

    /**
     * Updates or dismisses the incoming/ongoing call notification based on all active calls.
     */
    public void syncCallNotification() {
        ensureNotificationChannels();
        CallManager.NotificationSnapshot snapshot = CallManager.getInstance().getNotificationSnapshot(this);
        if (snapshot.mode == OngoingCallNotificationState.Mode.NONE) {
            stopCallNotification();
            return;
        }

        PendingIntent openInCallPending = PendingIntent.getActivity(
                this,
                REQ_OPEN_IN_CALL,
                buildInCallIntent(false),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        String safeTitle = TextUtils.isEmpty(snapshot.displayName)
                ? getString(R.string.unknown)
                : snapshot.displayName;
        Person caller = new Person.Builder()
                .setName(safeTitle)
                .setImportant(true)
                .build();

        if (snapshot.mode == OngoingCallNotificationState.Mode.INCOMING) {
            PendingIntent answerPending = PendingIntent.getActivity(
                    this,
                    REQ_ANSWER_CALL,
                    buildInCallIntent(true),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            PendingIntent declinePending = buildActionBroadcast(
                    REQ_DECLINE_CALL,
                    CallNotificationActionReceiver.ACTION_DECLINE_CALL);

            String incomingText = getString(R.string.button_style_incoming_call);
            Notification callStyle = new NotificationCompat.Builder(this, INCOMING_CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_phone)
                    .setContentTitle(safeTitle)
                    .setContentText(incomingText)
                    .setPriority(NotificationCompat.PRIORITY_MAX)
                    .setCategory(NotificationCompat.CATEGORY_CALL)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .setOngoing(true)
                    .setAutoCancel(false)
                    .setFullScreenIntent(openInCallPending, true)
                    .setContentIntent(openInCallPending)
                    .setStyle(NotificationCompat.CallStyle.forIncomingCall(
                            caller, declinePending, answerPending))
                    .build();

            Notification fallback = new NotificationCompat.Builder(this, INCOMING_CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_phone)
                    .setContentTitle(safeTitle)
                    .setContentText(incomingText)
                    .setPriority(NotificationCompat.PRIORITY_MAX)
                    .setCategory(NotificationCompat.CATEGORY_CALL)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .setOngoing(true)
                    .setAutoCancel(false)
                    .setFullScreenIntent(openInCallPending, true)
                    .setContentIntent(openInCallPending)
                    .build();

            postCallNotification(callStyle, fallback);
            return;
        }

        PendingIntent hangUpPending = buildActionBroadcast(
                REQ_HANG_UP_CALL,
                CallNotificationActionReceiver.ACTION_HANG_UP_CALL);
        String statusText = resolveOngoingStatusText(snapshot.state);
        boolean showChronometer = snapshot.state == Call.STATE_ACTIVE && snapshot.connectTimeMs > 0L;

        NotificationCompat.Builder ongoingBuilder = new NotificationCompat.Builder(this, ONGOING_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_phone)
                .setContentTitle(safeTitle)
                .setContentText(statusText)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setAutoCancel(false)
                .setOnlyAlertOnce(true)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .setContentIntent(openInCallPending)
                .setStyle(NotificationCompat.CallStyle.forOngoingCall(caller, hangUpPending));

        NotificationCompat.Builder fallbackBuilder = new NotificationCompat.Builder(this, ONGOING_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_phone)
                .setContentTitle(safeTitle)
                .setContentText(statusText)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setAutoCancel(false)
                .setOnlyAlertOnce(true)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .setContentIntent(openInCallPending)
                .addAction(R.drawable.ic_phone, getString(R.string.in_call_hang_up), hangUpPending);

        if (showChronometer) {
            ongoingBuilder.setWhen(snapshot.connectTimeMs)
                    .setShowWhen(true)
                    .setUsesChronometer(true);
            fallbackBuilder.setWhen(snapshot.connectTimeMs)
                    .setShowWhen(true)
                    .setUsesChronometer(true);
        } else {
            ongoingBuilder.setUsesChronometer(false);
            fallbackBuilder.setUsesChronometer(false);
        }

        postCallNotification(ongoingBuilder.build(), fallbackBuilder.build());
    }

    private void postCallNotification(
            @NonNull Notification primary,
            @NonNull Notification fallback) {
        try {
            int serviceType = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
                    ? ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
                    : 0;
            ServiceCompat.startForeground(this, NOTIFICATION_ID, primary, serviceType);
            isForeground = true;
            return;
        } catch (Exception ignored) {
        }
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) {
            try {
                nm.notify(NOTIFICATION_ID, isForeground ? primary : fallback);
            } catch (Exception ignored) {
            }
        }
    }

    private void stopCallNotification() {
        IncomingRingtonePlayer.getInstance().stop();
        if (isForeground) {
            try {
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
            } catch (Exception ignored) {
            }
            isForeground = false;
        }
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) {
            nm.cancel(NOTIFICATION_ID);
        }
    }

    @NonNull
    private Intent buildInCallIntent(boolean answerCall) {
        Intent intent = new Intent(this, InCallActivity.class);
        intent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP
                        | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        if (answerCall) {
            intent.putExtra(InCallActivity.EXTRA_ANSWER_CALL, true);
        }
        return intent;
    }

    @NonNull
    private PendingIntent buildActionBroadcast(int requestCode, @NonNull String action) {
        Intent intent = new Intent(this, CallNotificationActionReceiver.class);
        intent.setAction(action);
        intent.setPackage(getPackageName());
        return PendingIntent.getBroadcast(
                this,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    @NonNull
    private String resolveOngoingStatusText(int state) {
        if (state == Call.STATE_HOLDING) {
            return getString(R.string.in_call_on_hold);
        }
        if (state == Call.STATE_CONNECTING) {
            return getString(R.string.in_call_connecting);
        }
        if (state == Call.STATE_ACTIVE) {
            return getString(R.string.in_call_ongoing_status);
        }
        return getString(R.string.in_call_calling);
    }

    private void ensureNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm == null) {
                return;
            }
            if (nm.getNotificationChannel(INCOMING_CHANNEL_ID) == null) {
                NotificationChannel incomingChannel = new NotificationChannel(
                        INCOMING_CHANNEL_ID,
                        getString(R.string.in_call_notification_channel),
                        NotificationManager.IMPORTANCE_HIGH);
                incomingChannel.setDescription(getString(R.string.in_call_notification_channel_desc));
                incomingChannel.setSound(null, null);
                incomingChannel.enableVibration(false);
                incomingChannel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
                nm.createNotificationChannel(incomingChannel);
            }
            if (nm.getNotificationChannel(LEGACY_ONGOING_CHANNEL_ID) != null) {
                nm.deleteNotificationChannel(LEGACY_ONGOING_CHANNEL_ID);
            }
            if (nm.getNotificationChannel(ONGOING_CHANNEL_ID) == null) {
                NotificationChannel ongoingChannel = new NotificationChannel(
                        ONGOING_CHANNEL_ID,
                        getString(R.string.ongoing_call_notification_channel),
                        NotificationManager.IMPORTANCE_LOW);
                ongoingChannel.setDescription(getString(R.string.ongoing_call_notification_channel_desc));
                ongoingChannel.setSound(null, null);
                ongoingChannel.enableVibration(false);
                ongoingChannel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
                nm.createNotificationChannel(ongoingChannel);
            }
        }
    }
}
