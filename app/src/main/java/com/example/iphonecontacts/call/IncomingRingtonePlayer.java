package com.example.iphonecontacts.call;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Plays the user's system ringtone (and vibration) while an incoming call rings, honouring
 * the device ringer mode. Needed because the default phone app owns call ringing.
 */
public final class IncomingRingtonePlayer {

    private static final IncomingRingtonePlayer INSTANCE = new IncomingRingtonePlayer();
    private static final long[] VIBRATE_PATTERN = {0, 800, 800};

    @Nullable
    private Ringtone ringtone;
    @Nullable
    private Vibrator vibrator;

    private IncomingRingtonePlayer() {
    }

    @NonNull
    public static IncomingRingtonePlayer getInstance() {
        return INSTANCE;
    }

    public synchronized void start(@NonNull Context context) {
        if (ringtone != null || vibrator != null) {
            return;
        }
        Context app = context.getApplicationContext();
        AudioManager audio = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
        int mode = audio != null ? audio.getRingerMode() : AudioManager.RINGER_MODE_NORMAL;
        if (mode == AudioManager.RINGER_MODE_SILENT) {
            return;
        }
        if (mode == AudioManager.RINGER_MODE_NORMAL) {
            try {
                Uri uri = RingtoneManager.getActualDefaultRingtoneUri(app, RingtoneManager.TYPE_RINGTONE);
                if (uri == null) {
                    uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
                }
                Ringtone r = RingtoneManager.getRingtone(app, uri);
                if (r != null) {
                    r.setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build());
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        r.setLooping(true);
                    }
                    r.play();
                    ringtone = r;
                }
            } catch (Exception ignored) {
            }
        }
        try {
            Vibrator v = (Vibrator) app.getSystemService(Context.VIBRATOR_SERVICE);
            if (v != null && v.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    v.vibrate(VibrationEffect.createWaveform(VIBRATE_PATTERN, 0));
                } else {
                    v.vibrate(VIBRATE_PATTERN, 0);
                }
                vibrator = v;
            }
        } catch (Exception ignored) {
        }
    }

    public synchronized void stop() {
        if (ringtone != null) {
            try {
                ringtone.stop();
            } catch (Exception ignored) {
            }
            ringtone = null;
        }
        if (vibrator != null) {
            try {
                vibrator.cancel();
            } catch (Exception ignored) {
            }
            vibrator = null;
        }
    }
}
