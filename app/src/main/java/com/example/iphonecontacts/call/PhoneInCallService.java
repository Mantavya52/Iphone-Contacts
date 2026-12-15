package com.example.iphonecontacts.call;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.telecom.Call;
import android.telecom.CallAudioState;
import android.telecom.InCallService;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.ui.call.InCallActivity;

/**
 * Telecom {@link InCallService} active whenever this app is selected as the Default Phone App.
 * Routes incoming and outgoing system calls to {@link InCallActivity}.
 */
public class PhoneInCallService extends InCallService {

    // New id: an existing channel's sound can't be changed after creation.
    private static final String CHANNEL_ID = "incoming_call_channel_silent";
    private static final int NOTIFICATION_ID = 4101;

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
        ensureNotificationChannel();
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
        cancelIncomingNotification();
        super.onDestroy();
    }

    @Override
    public void onCallAdded(@NonNull Call call) {
        super.onCallAdded(call);
        if (!CallManager.getInstance().onCallAdded(this, call)) {
            return;
        }

        Intent fullScreenIntent = new Intent(this, InCallActivity.class);
        fullScreenIntent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP
                        | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);

        if (call.getState() == Call.STATE_RINGING) {
            showIncomingCallNotification(fullScreenIntent);
        }
        try {
            startActivity(fullScreenIntent);
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onCallRemoved(@NonNull Call call) {
        super.onCallRemoved(call);
        cancelIncomingNotification();
        CallManager.getInstance().onCallRemoved(call);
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

    private void showIncomingCallNotification(@NonNull Intent fullScreenIntent) {
        PendingIntent fullScreenPending = PendingIntent.getActivity(
                this,
                0,
                fullScreenIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification notification = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_phone)
                .setContentTitle(CallManager.getInstance().getCallerName())
                .setContentText(getString(R.string.button_style_incoming_call))
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setOngoing(true)
                .setAutoCancel(false)
                .setFullScreenIntent(fullScreenPending, true)
                .setContentIntent(fullScreenPending)
                .build();

        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) {
            nm.notify(NOTIFICATION_ID, notification);
        }
        IncomingRingtonePlayer.getInstance().start(this);
    }

    public void cancelIncomingNotification() {
        IncomingRingtonePlayer.getInstance().stop();
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) {
            nm.cancel(NOTIFICATION_ID);
        }
    }

    private void ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null && nm.getNotificationChannel(CHANNEL_ID) == null) {
                NotificationChannel channel = new NotificationChannel(
                        CHANNEL_ID,
                        getString(R.string.in_call_notification_channel),
                        NotificationManager.IMPORTANCE_HIGH);
                channel.setDescription(getString(R.string.in_call_notification_channel_desc));
                channel.setSound(null, null);
                channel.enableVibration(false);
                channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
                nm.createNotificationChannel(channel);
            }
        }
    }
}
