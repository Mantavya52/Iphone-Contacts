package com.example.iphonecontacts.call;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.data.repository.CallRecordingRepository;

import java.util.Locale;

/**
 * Plays Google Phone style start/stop beep tone and spoken recording disclosure announcement.
 */
public final class CallRecordingAnnouncementHelper {

    private static volatile CallRecordingAnnouncementHelper instance;

    private final Context appContext;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    @Nullable
    private TextToSpeech tts;
    private boolean ttsReady = false;
    private boolean ttsInitializing = false;
    @Nullable
    private String pendingAnnouncement = null;

    private CallRecordingAnnouncementHelper(@NonNull Context context) {
        this.appContext = context.getApplicationContext();
    }

    @NonNull
    public static CallRecordingAnnouncementHelper getInstance(@NonNull Context context) {
        if (instance == null) {
            synchronized (CallRecordingAnnouncementHelper.class) {
                if (instance == null) {
                    instance = new CallRecordingAnnouncementHelper(context);
                }
            }
        }
        return instance;
    }

    /** Pre-warms TTS engine cleanly when entering an active call screen. */
    public synchronized void warmUp() {
        ensureTtsInitialized();
    }

    public void announceRecordingStarted() {
        if (!CallRecordingRepository.getInstance(appContext).isAnnouncementEnabled()) {
            return;
        }
        playBeep(ToneGenerator.TONE_PROP_BEEP);
        speakAnnouncement(appContext.getString(R.string.call_recording_announce_start));
    }

    public void announceRecordingStopped() {
        if (!CallRecordingRepository.getInstance(appContext).isAnnouncementEnabled()) {
            return;
        }
        playBeep(ToneGenerator.TONE_PROP_BEEP2);
        speakAnnouncement(appContext.getString(R.string.call_recording_announce_stop));
    }

    private void playBeep(int toneType) {
        try {
            AudioManager am = (AudioManager) appContext.getSystemService(Context.AUDIO_SERVICE);
            boolean inCall = am != null && (am.getMode() == AudioManager.MODE_IN_CALL
                    || am.getMode() == AudioManager.MODE_IN_COMMUNICATION);
            int stream = inCall ? AudioManager.STREAM_VOICE_CALL : AudioManager.STREAM_MUSIC;
            ToneGenerator tg = new ToneGenerator(stream, 75);
            tg.startTone(toneType, 160);
            mainHandler.postDelayed(() -> {
                try {
                    tg.release();
                } catch (Exception ignored) {
                }
            }, 240L);
        } catch (Exception ignored) {
        }
    }

    private synchronized void speakAnnouncement(@NonNull String phrase) {
        if (ttsReady && tts != null) {
            mainHandler.postDelayed(() -> speakInternal(phrase), 170L);
            return;
        }
        pendingAnnouncement = phrase;
        ensureTtsInitialized();
    }

    private synchronized void ensureTtsInitialized() {
        if (tts != null || ttsInitializing) {
            return;
        }
        ttsInitializing = true;
        try {
            tts = new TextToSpeech(appContext, status -> {
                synchronized (CallRecordingAnnouncementHelper.this) {
                    ttsInitializing = false;
                    if (status == TextToSpeech.SUCCESS && tts != null) {
                        Locale loc = Locale.getDefault();
                        int langRes = tts.setLanguage(loc);
                        if (langRes == TextToSpeech.LANG_MISSING_DATA
                                || langRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                            tts.setLanguage(Locale.US);
                        }
                        tts.setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build());
                        ttsReady = true;
                        String pending = pendingAnnouncement;
                        pendingAnnouncement = null;
                        if (pending != null) {
                            speakInternal(pending);
                        }
                    } else {
                        ttsReady = false;
                        pendingAnnouncement = null;
                    }
                }
            });
        } catch (Exception ignored) {
            ttsInitializing = false;
            ttsReady = false;
            pendingAnnouncement = null;
        }
    }

    private void speakInternal(@NonNull String phrase) {
        if (tts == null || !ttsReady) {
            return;
        }
        try {
            tts.speak(
                    phrase,
                    TextToSpeech.QUEUE_FLUSH,
                    null,
                    "call_rec_cue_" + System.currentTimeMillis());
        } catch (Exception ignored) {
        }
    }

    public synchronized void shutdown() {
        pendingAnnouncement = null;
        ttsReady = false;
        ttsInitializing = false;
        if (tts != null) {
            try {
                tts.stop();
                tts.shutdown();
            } catch (Exception ignored) {
            }
            tts = null;
        }
    }
}
