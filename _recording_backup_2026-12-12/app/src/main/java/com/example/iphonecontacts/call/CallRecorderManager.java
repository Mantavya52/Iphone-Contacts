package com.example.iphonecontacts.call;

import android.content.Context;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.telecom.Call;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.data.model.CallRecording;
import com.example.iphonecontacts.data.repository.CallRecordingRepository;
import com.example.iphonecontacts.util.PermissionHelper;

import java.io.File;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Manages live call audio capture using silent audio source fallback
 * (VOICE_CALL -> VOICE_COMMUNICATION -> MIC) and saves recordings cleanly when stopped or on hangup.
 */
public final class CallRecorderManager {

    public interface RecordingListener {
        void onRecordingStateChanged(boolean recording, long startedElapsedRealtimeMs);
        default void onRecordingSaved(@NonNull CallRecording recording) {
        }
        default void onRecordingError(@NonNull String message) {
        }
    }

    private static final CallRecorderManager INSTANCE = new CallRecorderManager();

    private static final int[] AUDIO_SOURCE_FALLBACK = {
            MediaRecorder.AudioSource.VOICE_CALL,
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.MIC
    };

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final List<RecordingListener> listeners = new CopyOnWriteArrayList<>();

    @Nullable
    private MediaRecorder mediaRecorder;
    @Nullable
    private Context appContext;
    @Nullable
    private Call activeRecordedCall;
    @Nullable
    private File currentOutputFile;
    @Nullable
    private String currentRecordingId;
    @Nullable
    private String currentPhoneNumber;
    private long callStartWallMillis = 0L;
    private long recordedAtWallMillis = 0L;
    private long startedElapsedRealtimeMs = 0L;
    private boolean recording = false;

    private CallRecorderManager() {
    }

    @NonNull
    public static CallRecorderManager getInstance() {
        return INSTANCE;
    }

    public void addListener(@NonNull RecordingListener listener) {
        if (!listeners.contains(listener)) {
            listeners.add(listener);
        }
        listener.onRecordingStateChanged(recording, startedElapsedRealtimeMs);
    }

    public void removeListener(@NonNull RecordingListener listener) {
        listeners.remove(listener);
    }

    public synchronized boolean isRecording() {
        return recording;
    }

    public synchronized long getStartedElapsedRealtimeMs() {
        return startedElapsedRealtimeMs;
    }

    public synchronized void toggleRecording(
            @NonNull Context context,
            @Nullable Call call,
            @Nullable String fallbackNumber) {
        if (recording) {
            stopRecording(true);
        } else {
            startRecording(context, call, fallbackNumber);
        }
    }

    public synchronized boolean startRecording(
            @NonNull Context context,
            @Nullable Call call,
            @Nullable String fallbackNumber) {
        Context app = context.getApplicationContext();
        this.appContext = app;

        if (recording) {
            return true;
        }
        if (!PermissionHelper.hasRecordAudio(app)) {
            notifyError(app.getString(R.string.in_call_record_permission_required));
            return false;
        }
        if (call == null) {
            notifyError(app.getString(R.string.in_call_record_requires_active));
            return false;
        }
        int state = call.getState();
        if (state == Call.STATE_RINGING || state == Call.STATE_DISCONNECTED || state == Call.STATE_NEW) {
            notifyError(app.getString(R.string.in_call_record_requires_active));
            return false;
        }

        String resolvedPhone = extractCallNumber(call, fallbackNumber);
        long callCreation = resolveCallCreationTime(call);

        CallRecordingRepository repo = CallRecordingRepository.getInstance(app);
        File dir = repo.getRecordingsDir();
        String recId = System.currentTimeMillis() + "_" + UUID.randomUUID().toString().substring(0, 8);
        String fileName = "call_" + recId + ".m4a";
        File outFile = new File(dir, fileName);

        MediaRecorder startedRecorder = tryStartWithFallback(app, outFile);
        if (startedRecorder == null) {
            if (outFile.exists()) {
                outFile.delete();
            }
            notifyError(app.getString(R.string.in_call_record_unavailable));
            return false;
        }

        this.mediaRecorder = startedRecorder;
        this.activeRecordedCall = call;
        this.currentOutputFile = outFile;
        this.currentRecordingId = recId;
        this.currentPhoneNumber = resolvedPhone;
        this.recordedAtWallMillis = System.currentTimeMillis();
        this.callStartWallMillis = callCreation > 0L ? callCreation : this.recordedAtWallMillis;
        this.startedElapsedRealtimeMs = SystemClock.elapsedRealtime();
        this.recording = true;

        CallRecordingAnnouncementHelper.getInstance(app).announceRecordingStarted();
        notifyStateChanged(true, startedElapsedRealtimeMs);
        return true;
    }

    @Nullable
    public synchronized CallRecording stopRecordingIfForCall(@Nullable Call call) {
        if (!recording) {
            return null;
        }
        if (call == null || call == activeRecordedCall) {
            return stopRecording(false);
        }
        return null;
    }

    @Nullable
    public synchronized CallRecording stopRecording(boolean notifySavedToast) {
        if (!recording) {
            return null;
        }

        MediaRecorder recorder = this.mediaRecorder;
        File outFile = this.currentOutputFile;
        String recId = this.currentRecordingId;
        String phone = this.currentPhoneNumber;
        long callStart = this.callStartWallMillis;
        long recAt = this.recordedAtWallMillis;
        long durationMs = Math.max(0L, SystemClock.elapsedRealtime() - this.startedElapsedRealtimeMs);
        Context app = this.appContext;

        resetActiveState();

        boolean stopOk = false;
        if (recorder != null) {
            try {
                recorder.stop();
                stopOk = true;
            } catch (RuntimeException ignored) {
                stopOk = false;
            } finally {
                try {
                    recorder.release();
                } catch (Exception ignored) {
                }
            }
        }

        notifyStateChanged(false, 0L);

        if (!stopOk || outFile == null || !outFile.exists() || outFile.length() == 0L || app == null) {
            if (outFile != null && outFile.exists()) {
                outFile.delete();
            }
            return null;
        }

        CallRecordingAnnouncementHelper.getInstance(app).announceRecordingStopped();

        long callEnd = System.currentTimeMillis();
        CallRecording saved = new CallRecording(
                recId != null ? recId : String.valueOf(callEnd),
                outFile.getName(),
                phone,
                callStart,
                callEnd,
                recAt,
                Math.max(1000L, durationMs));
        CallRecordingRepository.getInstance(app).saveRecording(saved);

        mainHandler.post(() -> {
            for (RecordingListener listener : listeners) {
                listener.onRecordingSaved(saved);
            }
        });
        return saved;
    }

    @Nullable
    private MediaRecorder tryStartWithFallback(@NonNull Context context, @NonNull File outFile) {
        for (int source : AUDIO_SOURCE_FALLBACK) {
            MediaRecorder candidate = createRecorder(context);
            try {
                candidate.setAudioSource(source);
                candidate.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
                candidate.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
                candidate.setAudioSamplingRate(44100);
                candidate.setAudioEncodingBitRate(96000);
                candidate.setOutputFile(outFile.getAbsolutePath());
                candidate.prepare();
                candidate.start();
                return candidate;
            } catch (Exception ignored) {
                try {
                    candidate.reset();
                } catch (Exception ignored2) {
                }
                try {
                    candidate.release();
                } catch (Exception ignored2) {
                }
                if (outFile.exists()) {
                    outFile.delete();
                }
            }
        }
        return null;
    }

    @NonNull
    @SuppressWarnings("deprecation")
    private MediaRecorder createRecorder(@NonNull Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return new MediaRecorder(context);
        }
        return new MediaRecorder();
    }

    @NonNull
    private String extractCallNumber(@NonNull Call call, @Nullable String fallbackNumber) {
        Call.Details details = call.getDetails();
        Uri handle = details != null ? details.getHandle() : null;
        if (handle != null && !TextUtils.isEmpty(handle.getSchemeSpecificPart())) {
            return handle.getSchemeSpecificPart();
        }
        return fallbackNumber == null ? "" : fallbackNumber;
    }

    private long resolveCallCreationTime(@NonNull Call call) {
        Call.Details details = call.getDetails();
        if (details != null) {
            long connect = details.getConnectTimeMillis();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                long creation = details.getCreationTimeMillis();
                if (creation > 0L) {
                    return creation;
                }
            }
            if (connect > 0L) {
                return connect;
            }
        }
        return 0L;
    }

    private void resetActiveState() {
        mediaRecorder = null;
        activeRecordedCall = null;
        currentOutputFile = null;
        currentRecordingId = null;
        currentPhoneNumber = null;
        callStartWallMillis = 0L;
        recordedAtWallMillis = 0L;
        startedElapsedRealtimeMs = 0L;
        recording = false;
    }

    private void notifyStateChanged(boolean active, long startElapsedMs) {
        mainHandler.post(() -> {
            for (RecordingListener listener : listeners) {
                listener.onRecordingStateChanged(active, startElapsedMs);
            }
        });
    }

    private void notifyError(@NonNull String message) {
        mainHandler.post(() -> {
            for (RecordingListener listener : listeners) {
                listener.onRecordingError(message);
            }
        });
    }
}
