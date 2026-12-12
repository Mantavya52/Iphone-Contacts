package com.example.iphonecontacts.ui.detail;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ImageView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.data.model.CallRecording;
import com.example.iphonecontacts.data.repository.CallRecordingRepository;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.LiquidGlassHelper;

import java.io.File;
import java.io.IOException;

/**
 * Shared Google Phone style call recording player & action controller used by both
 * {@link CallHistoryActivity} and {@link com.example.iphonecontacts.ui.calls.CallsFragment}.
 */
public final class CallRecordingPlayerController {

    public interface Listener {
        void onRecordingDeleted(@NonNull CallRecording recording, @Nullable Object rowKey);
    }

    public static final class PlayerViews {
        public final View btnPlay;
        public final ImageView ivPlay;
        public final TextView tvPlay;
        public final View btnSpeaker;
        public final ImageView ivSpeaker;
        public final View btnShare;
        public final View btnDelete;
        public final SeekBar seekBar;
        public final TextView tvElapsed;
        public final TextView tvTotal;

        public PlayerViews(
                @NonNull View btnPlay,
                @NonNull ImageView ivPlay,
                @NonNull TextView tvPlay,
                @NonNull View btnSpeaker,
                @NonNull ImageView ivSpeaker,
                @NonNull View btnShare,
                @NonNull View btnDelete,
                @NonNull SeekBar seekBar,
                @NonNull TextView tvElapsed,
                @NonNull TextView tvTotal) {
            this.btnPlay = btnPlay;
            this.ivPlay = ivPlay;
            this.tvPlay = tvPlay;
            this.btnSpeaker = btnSpeaker;
            this.ivSpeaker = ivSpeaker;
            this.btnShare = btnShare;
            this.btnDelete = btnDelete;
            this.seekBar = seekBar;
            this.tvElapsed = tvElapsed;
            this.tvTotal = tvTotal;
        }
    }

    private static final long PROGRESS_POLL_MS = 100L;

    private final Context context;
    @Nullable
    private final Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    @Nullable
    private final AudioManager audioManager;

    @Nullable
    private MediaPlayer mediaPlayer;
    @Nullable
    private CallRecording activeRecording;
    @Nullable
    private Object activeRowKey;
    @Nullable
    private PlayerViews activeViews;

    private boolean speakerOutput = true;
    private boolean userSeeking = false;
    private int savedAudioMode = AudioManager.MODE_NORMAL;
    private boolean savedSpeakerState = false;
    private boolean audioRouteOverridden = false;

    private final Runnable progressRunnable = new Runnable() {
        @Override
        public void run() {
            if (mediaPlayer == null || activeViews == null || activeRecording == null) {
                return;
            }
            try {
                int pos = mediaPlayer.getCurrentPosition();
                if (!userSeeking) {
                    activeViews.seekBar.setProgress(pos);
                    activeViews.tvElapsed.setText(CallRecording.formatAudioDuration(pos));
                }
                if (mediaPlayer.isPlaying()) {
                    handler.postDelayed(this, PROGRESS_POLL_MS);
                }
            } catch (IllegalStateException ignored) {
            }
        }
    };

    public CallRecordingPlayerController(@NonNull Context context, @Nullable Listener listener) {
        this.context = context;
        this.listener = listener;
        this.audioManager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
    }

    public boolean isPlayingRecording(@Nullable CallRecording recording, @Nullable Object rowKey) {
        if (mediaPlayer == null || activeRecording == null || recording == null) {
            return false;
        }
        boolean sameKey = activeRowKey == null || rowKey == null || activeRowKey.equals(rowKey);
        try {
            return sameKey && activeRecording.id.equals(recording.id) && mediaPlayer.isPlaying();
        } catch (IllegalStateException ignored) {
            return false;
        }
    }

    public boolean isActiveRecording(@Nullable CallRecording recording, @Nullable Object rowKey) {
        if (activeRecording == null || recording == null) {
            return false;
        }
        boolean sameKey = activeRowKey == null || rowKey == null || activeRowKey.equals(rowKey);
        return sameKey && activeRecording.id.equals(recording.id);
    }

    public void bindPlayerViews(
            @NonNull PlayerViews views,
            @NonNull CallRecording recording,
            @Nullable Object rowKey,
            @NonNull String contactTitle,
            int activeSpeakerBgColor,
            int activeSpeakerIconTint,
            int idleSpeakerIconTint) {
        boolean isCurrent = isActiveRecording(recording, rowKey);
        boolean isPlayingNow = isPlayingRecording(recording, rowKey);

        views.tvTotal.setText(CallRecording.formatAudioDuration(recording.durationMillis));
        if (isCurrent && mediaPlayer != null) {
            activeViews = views;
            try {
                int dur = mediaPlayer.getDuration();
                int pos = mediaPlayer.getCurrentPosition();
                if (dur > 0) {
                    views.seekBar.setMax(dur);
                    views.tvTotal.setText(CallRecording.formatAudioDuration(dur));
                } else {
                    views.seekBar.setMax((int) Math.max(1000L, recording.durationMillis));
                }
                views.seekBar.setProgress(Math.max(0, pos));
                views.tvElapsed.setText(CallRecording.formatAudioDuration(Math.max(0, pos)));
            } catch (IllegalStateException ignored) {
            }
        } else {
            views.seekBar.setMax((int) Math.max(1000L, recording.durationMillis));
            views.seekBar.setProgress(0);
            views.tvElapsed.setText("00:00");
        }

        updatePlayUi(views, isPlayingNow);
        updateSpeakerUi(views, activeSpeakerBgColor, activeSpeakerIconTint, idleSpeakerIconTint);

        IosAnimHelper.applySpringTouch(views.btnPlay);
        IosAnimHelper.applySpringTouch(views.btnSpeaker);
        IosAnimHelper.applySpringTouch(views.btnShare);
        IosAnimHelper.applySpringTouch(views.btnDelete);

        views.btnPlay.setOnClickListener(v -> togglePlay(views, recording, rowKey));
        views.btnSpeaker.setOnClickListener(v -> {
            speakerOutput = !speakerOutput;
            updateSpeakerUi(views, activeSpeakerBgColor, activeSpeakerIconTint, idleSpeakerIconTint);
            if (mediaPlayer != null && isActiveRecording(recording, rowKey)) {
                boolean wasPlaying = false;
                int resumePos = 0;
                try {
                    wasPlaying = mediaPlayer.isPlaying();
                    resumePos = mediaPlayer.getCurrentPosition();
                } catch (IllegalStateException ignored) {
                }
                startPlaybackAt(views, recording, rowKey, resumePos, wasPlaying);
            }
        });
        views.btnShare.setOnClickListener(v -> shareRecording(recording, contactTitle));
        views.btnDelete.setOnClickListener(v -> confirmDelete(recording, rowKey));

        views.seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    views.tvElapsed.setText(CallRecording.formatAudioDuration(progress));
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                userSeeking = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                userSeeking = false;
                if (isActiveRecording(recording, rowKey) && mediaPlayer != null) {
                    try {
                        mediaPlayer.seekTo(seekBar.getProgress());
                    } catch (IllegalStateException ignored) {
                    }
                }
            }
        });
    }

    public void stopPlayback() {
        handler.removeCallbacks(progressRunnable);
        if (mediaPlayer != null) {
            try {
                if (mediaPlayer.isPlaying()) {
                    mediaPlayer.stop();
                }
            } catch (IllegalStateException ignored) {
            }
            try {
                mediaPlayer.release();
            } catch (Exception ignored) {
            }
            mediaPlayer = null;
        }
        restoreAudioRoute();
        if (activeViews != null) {
            updatePlayUi(activeViews, false);
            activeViews.seekBar.setProgress(0);
            activeViews.tvElapsed.setText("00:00");
        }
        activeRecording = null;
        activeRowKey = null;
        activeViews = null;
    }

    private void togglePlay(
            @NonNull PlayerViews views,
            @NonNull CallRecording recording,
            @Nullable Object rowKey) {
        if (isActiveRecording(recording, rowKey) && mediaPlayer != null) {
            try {
                if (mediaPlayer.isPlaying()) {
                    mediaPlayer.pause();
                    handler.removeCallbacks(progressRunnable);
                    updatePlayUi(views, false);
                    restoreAudioRoute();
                } else {
                    applyAudioRoute();
                    mediaPlayer.start();
                    updatePlayUi(views, true);
                    handler.post(progressRunnable);
                }
                return;
            } catch (IllegalStateException ignored) {
                stopPlayback();
            }
        }
        int requestedPos = views.seekBar.getProgress();
        startPlaybackAt(views, recording, rowKey, requestedPos, true);
    }

    private void startPlaybackAt(
            @NonNull PlayerViews views,
            @NonNull CallRecording recording,
            @Nullable Object rowKey,
            int seekMs,
            boolean autoStart) {
        stopPlayback();

        CallRecordingRepository repo = CallRecordingRepository.getInstance(context);
        File file = repo.getRecordingFile(recording);
        if (!file.exists() || file.length() == 0L) {
            Toast.makeText(context, R.string.call_history_recording_missing, Toast.LENGTH_SHORT).show();
            repo.deleteRecording(recording);
            if (listener != null) {
                listener.onRecordingDeleted(recording, rowKey);
            }
            return;
        }

        MediaPlayer player = new MediaPlayer();
        try {
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(speakerOutput
                            ? AudioAttributes.USAGE_MEDIA
                            : AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build());
            player.setDataSource(file.getAbsolutePath());
            player.prepare();
            int actualDuration = player.getDuration();
            if (actualDuration > 0) {
                views.seekBar.setMax(actualDuration);
                views.tvTotal.setText(CallRecording.formatAudioDuration(actualDuration));
            }
            if (seekMs > 0 && seekMs < Math.max(actualDuration, 0)) {
                player.seekTo(seekMs);
                views.seekBar.setProgress(seekMs);
                views.tvElapsed.setText(CallRecording.formatAudioDuration(seekMs));
            }
            player.setOnCompletionListener(mp -> {
                if (activeRecording != null && activeRecording.id.equals(recording.id)) {
                    handler.removeCallbacks(progressRunnable);
                    restoreAudioRoute();
                    updatePlayUi(views, false);
                    views.seekBar.setProgress(0);
                    views.tvElapsed.setText("00:00");
                    try {
                        mp.seekTo(0);
                    } catch (IllegalStateException ignored) {
                    }
                }
            });

            mediaPlayer = player;
            activeRecording = recording;
            activeRowKey = rowKey;
            activeViews = views;

            if (autoStart) {
                applyAudioRoute();
                player.start();
                updatePlayUi(views, true);
                handler.post(progressRunnable);
            } else {
                updatePlayUi(views, false);
            }
        } catch (IOException | IllegalStateException e) {
            try {
                player.release();
            } catch (Exception ignored) {
            }
            restoreAudioRoute();
            Toast.makeText(context, R.string.call_history_recording_missing, Toast.LENGTH_SHORT).show();
        }
    }

    @SuppressWarnings("deprecation")
    private void applyAudioRoute() {
        if (audioManager == null) {
            return;
        }
        try {
            if (!audioRouteOverridden) {
                savedAudioMode = audioManager.getMode();
                savedSpeakerState = audioManager.isSpeakerphoneOn();
                audioRouteOverridden = true;
            }
            if (speakerOutput) {
                audioManager.setMode(AudioManager.MODE_NORMAL);
                audioManager.setSpeakerphoneOn(true);
            } else {
                audioManager.setMode(AudioManager.MODE_IN_COMMUNICATION);
                audioManager.setSpeakerphoneOn(false);
            }
        } catch (Exception ignored) {
        }
    }

    @SuppressWarnings("deprecation")
    private void restoreAudioRoute() {
        if (audioManager == null || !audioRouteOverridden) {
            return;
        }
        try {
            audioManager.setSpeakerphoneOn(savedSpeakerState);
            audioManager.setMode(savedAudioMode);
        } catch (Exception ignored) {
        }
        audioRouteOverridden = false;
    }

    private void updatePlayUi(@NonNull PlayerViews views, boolean playing) {
        views.ivPlay.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        views.tvPlay.setText(playing ? R.string.call_history_pause : R.string.call_history_play);
    }

    private void updateSpeakerUi(
            @NonNull PlayerViews views,
            int activeBgColor,
            int activeTintColor,
            int idleTintColor) {
        views.ivSpeaker.setImageResource(
                speakerOutput ? R.drawable.ic_speaker : R.drawable.ic_earpiece);
        views.btnSpeaker.setContentDescription(context.getString(
                speakerOutput ? R.string.call_recording_output_speaker : R.string.call_recording_output_earpiece));
        if (speakerOutput) {
            views.btnSpeaker.setBackgroundTintList(ColorStateList.valueOf(activeBgColor));
            views.ivSpeaker.setImageTintList(ColorStateList.valueOf(activeTintColor));
        } else {
            views.btnSpeaker.setBackgroundTintList(null);
            views.ivSpeaker.setImageTintList(ColorStateList.valueOf(idleTintColor));
        }
    }

    private void shareRecording(@NonNull CallRecording recording, @NonNull String contactTitle) {
        CallRecordingRepository repo = CallRecordingRepository.getInstance(context);
        File file = repo.getRecordingFile(recording);
        if (!file.exists() || file.length() == 0L) {
            Toast.makeText(context, R.string.call_history_recording_missing, Toast.LENGTH_SHORT).show();
            return;
        }
        Uri uri = repo.getShareUri(recording);
        Intent shareIntent = new Intent(Intent.ACTION_SEND);
        shareIntent.setType("audio/mp4");
        shareIntent.putExtra(Intent.EXTRA_STREAM, uri);
        shareIntent.putExtra(Intent.EXTRA_SUBJECT, contactTitle);
        shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            context.startActivity(Intent.createChooser(
                    shareIntent,
                    context.getString(R.string.call_history_share_chooser)));
        } catch (Exception e) {
            Toast.makeText(context, R.string.call_history_recording_missing, Toast.LENGTH_SHORT).show();
        }
    }

    private void confirmDelete(@NonNull CallRecording recording, @Nullable Object rowKey) {
        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(R.string.call_history_delete_recording_title)
                .setMessage(R.string.call_history_delete_recording_confirm)
                .setPositiveButton(R.string.call_history_delete_recording, (d, w) -> {
                    if (isActiveRecording(recording, rowKey)) {
                        stopPlayback();
                    }
                    CallRecordingRepository.getInstance(context).deleteRecording(recording);
                    Toast.makeText(context, R.string.call_history_recording_deleted, Toast.LENGTH_SHORT).show();
                    if (listener != null) {
                        listener.onRecordingDeleted(recording, rowKey);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .create();
        LiquidGlassHelper.showGlassDialog(dialog);
    }
}
