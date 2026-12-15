package com.example.iphonecontacts.util;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.SoundPool;
import android.media.ToneGenerator;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

/**
 * Plays the dialer keypad touch sound according to {@link KeypadSoundStore}: the phone's
 * default DTMF tone, a custom audio file, or silence.
 */
public final class KeypadSoundPlayer {

    private static final int TONE_MS = 120;
    /** A custom sound is already trimmed to at most 1 s; this is only a safety net. */
    private static final int CUSTOM_MAX_MS = 1100;
    /** Built-in sounds are short already; this only guards against a long one being added. */
    private static final int BUILTIN_MAX_MS = 700;

    private final Context context;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private ToneGenerator toneGenerator;
    private SoundPool soundPool;
    private int soundId;
    private boolean soundLoaded;
    private int activeStream;
    private int mode;

    public KeypadSoundPlayer(@NonNull Context context) {
        this.context = context.getApplicationContext();
        try {
            toneGenerator = new ToneGenerator(AudioManager.STREAM_DTMF, 65);
        } catch (Exception ignored) {
            toneGenerator = null;
        }
        reload();
    }

    /** Re-reads the saved choice; call after returning from the settings screen. */
    public void reload() {
        releaseSoundPool();
        mode = KeypadSoundStore.getMode(context);
        if (mode == KeypadSoundStore.MODE_BUILTIN) {
            KeypadSoundCatalog.Sound builtin = KeypadSoundStore.getBuiltin(context);
            if (builtin != null) {
                createPool();
                soundId = soundPool.load(context, builtin.rawRes, 1);
            }
            return;
        }
        if (mode != KeypadSoundStore.MODE_CUSTOM) {
            return;
        }
        Uri uri = KeypadSoundStore.getCustomUri(context);
        if (uri == null) {
            return;
        }
        try (AssetFileDescriptor afd = context.getContentResolver().openAssetFileDescriptor(uri, "r")) {
            if (afd == null) {
                return;
            }
            createPool();
            soundId = soundPool.load(afd, 1);
        } catch (Exception e) {
            // Unreadable / revoked file: fall back to the default tone.
            releaseSoundPool();
        }
    }

    private void createPool() {
        soundPool = new SoundPool.Builder()
                .setMaxStreams(4)
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build())
                .build();
        soundPool.setOnLoadCompleteListener((pool, id, status) -> soundLoaded = status == 0);
    }

    /** Plays the sound for one key press; {@code dtmfTone} is a {@link ToneGenerator} constant. */
    public void play(int dtmfTone) {
        if (mode == KeypadSoundStore.MODE_OFF) {
            return;
        }
        if ((mode == KeypadSoundStore.MODE_CUSTOM || mode == KeypadSoundStore.MODE_BUILTIN)
                && playCustom()) {
            return;
        }
        playDefault(dtmfTone);
    }

    private boolean playCustom() {
        if (soundPool == null || !soundLoaded) {
            return false;
        }
        if (activeStream != 0) {
            soundPool.stop(activeStream);
        }
        final int stream = soundPool.play(soundId, 1f, 1f, 1, 0, 1f);
        if (stream == 0) {
            return false;
        }
        activeStream = stream;
        handler.postDelayed(() -> {
            if (soundPool != null) {
                soundPool.stop(stream);
            }
        }, mode == KeypadSoundStore.MODE_CUSTOM ? CUSTOM_MAX_MS : BUILTIN_MAX_MS);
        return true;
    }

    private void playDefault(int dtmfTone) {
        if (toneGenerator == null) {
            return;
        }
        try {
            toneGenerator.startTone(dtmfTone, TONE_MS);
        } catch (Exception ignored) {
        }
    }

    private void releaseSoundPool() {
        handler.removeCallbacksAndMessages(null);
        if (soundPool != null) {
            soundPool.release();
            soundPool = null;
        }
        soundLoaded = false;
        activeStream = 0;
    }

    public void release() {
        releaseSoundPool();
        if (toneGenerator != null) {
            toneGenerator.release();
            toneGenerator = null;
        }
    }
}
