package com.example.iphonecontacts.call;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Handles CallStyle notification action buttons (Hang up / Decline) without
 * requiring Activity trampolines or external service permissions.
 */
public class CallNotificationActionReceiver extends BroadcastReceiver {

    public static final String ACTION_HANG_UP_CALL =
            "com.example.iphonecontacts.action.HANG_UP_CALL";
    public static final String ACTION_DECLINE_CALL =
            "com.example.iphonecontacts.action.DECLINE_CALL";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) {
            return;
        }
        String action = intent.getAction();
        if (ACTION_HANG_UP_CALL.equals(action)) {
            CallManager.getInstance().disconnectCall();
        } else if (ACTION_DECLINE_CALL.equals(action)) {
            CallManager.getInstance().rejectRingingCall();
        }
    }
}
