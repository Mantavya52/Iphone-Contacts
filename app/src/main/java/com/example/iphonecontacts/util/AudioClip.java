package com.example.iphonecontacts.util;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import androidx.annotation.NonNull;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/**
 * A decoded mono 16-bit PCM clip, with helpers to cut a slice, preview it and save it as WAV.
 * Used by the keypad-sound trimmer so the app keeps its own short copy of the chosen sound.
 */
public final class AudioClip {

    /** Only the first part of a long file is decoded; keypad sounds never need more. */
    private static final int MAX_DECODE_SECONDS = 60;
    /** Fade length applied to both ends of a saved / previewed slice to avoid clicks. */
    private static final int FADE_MS = 8;

    public final short[] pcm;
    public final int sampleRate;

    private AudioTrack previewTrack;

    private AudioClip(short[] pcm, int sampleRate) {
        this.pcm = pcm;
        this.sampleRate = sampleRate;
    }

    public long durationMs() {
        return pcm.length * 1000L / sampleRate;
    }

    /** Decodes any audio file Android can read (MP3, OGG, M4A, WAV, ...) to mono PCM. */
    @NonNull
    public static AudioClip decode(@NonNull Context context, @NonNull Uri uri) throws IOException {
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec codec = null;
        try {
            extractor.setDataSource(context, uri, null);
            int track = -1;
            MediaFormat format = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat f = extractor.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    track = i;
                    format = f;
                    break;
                }
            }
            if (track < 0) {
                throw new IOException("No audio track");
            }
            extractor.selectTrack(track);
            codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
            codec.configure(format, null, null, 0);
            codec.start();

            int sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            int channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            short[] out = new short[sampleRate * 4];
            int outLen = 0;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inputDone = false;
            boolean outputDone = false;

            while (!outputDone) {
                if (!inputDone) {
                    int inIdx = codec.dequeueInputBuffer(10_000);
                    if (inIdx >= 0) {
                        ByteBuffer in = codec.getInputBuffer(inIdx);
                        int size = in == null ? -1 : extractor.readSampleData(in, 0);
                        if (size < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            codec.queueInputBuffer(inIdx, 0, size, extractor.getSampleTime(), 0);
                            extractor.advance();
                        }
                    }
                }
                int outIdx = codec.dequeueOutputBuffer(info, 10_000);
                if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat nf = codec.getOutputFormat();
                    sampleRate = nf.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    channels = nf.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                } else if (outIdx >= 0) {
                    ByteBuffer buf = codec.getOutputBuffer(outIdx);
                    if (buf != null && info.size > 0) {
                        buf.position(info.offset);
                        buf.limit(info.offset + info.size);
                        java.nio.ShortBuffer sb = buf.order(ByteOrder.nativeOrder()).asShortBuffer();
                        int frames = sb.remaining() / Math.max(1, channels);
                        if (outLen + frames > out.length) {
                            out = Arrays.copyOf(out, Math.max(out.length * 2, outLen + frames));
                        }
                        for (int f = 0; f < frames; f++) {
                            int sum = 0;
                            for (int ch = 0; ch < channels; ch++) {
                                sum += sb.get();
                            }
                            out[outLen++] = (short) (sum / channels);
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                            || outLen >= (long) sampleRate * MAX_DECODE_SECONDS) {
                        outputDone = true;
                    }
                }
            }
            if (outLen == 0) {
                throw new IOException("Empty audio");
            }
            return new AudioClip(Arrays.copyOf(out, outLen), sampleRate);
        } catch (IllegalStateException | IllegalArgumentException e) {
            throw new IOException("Unsupported audio", e);
        } finally {
            if (codec != null) {
                try {
                    codec.stop();
                } catch (Exception ignored) {
                }
                codec.release();
            }
            extractor.release();
        }
    }

    /** Returns [startMs, startMs + lengthMs) as a new array with short fades on both ends. */
    @NonNull
    public short[] slice(long startMs, long lengthMs) {
        int from = (int) Math.min(pcm.length, Math.max(0, startMs * sampleRate / 1000));
        int to = (int) Math.min(pcm.length, from + Math.max(1, lengthMs * sampleRate / 1000));
        short[] s = Arrays.copyOfRange(pcm, from, to);
        int fade = Math.min(s.length / 2, FADE_MS * sampleRate / 1000);
        for (int i = 0; i < fade; i++) {
            float g = (float) i / fade;
            s[i] = (short) (s[i] * g);
            s[s.length - 1 - i] = (short) (s[s.length - 1 - i] * g);
        }
        return s;
    }

    /** Plays a slice once (replacing any preview still playing). */
    public void preview(long startMs, long lengthMs) {
        stopPreview();
        short[] s = slice(startMs, lengthMs);
        if (s.length == 0) {
            return;
        }
        try {
            AudioTrack t = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build())
                    .setBufferSizeInBytes(s.length * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build();
            t.write(s, 0, s.length);
            t.play();
            previewTrack = t;
        } catch (Exception ignored) {
            previewTrack = null;
        }
    }

    public void stopPreview() {
        if (previewTrack != null) {
            try {
                previewTrack.stop();
            } catch (Exception ignored) {
            }
            previewTrack.release();
            previewTrack = null;
        }
    }

    /** Writes a slice as a mono 16-bit WAV file. */
    public void saveWav(@NonNull File file, long startMs, long lengthMs) throws IOException {
        short[] s = slice(startMs, lengthMs);
        int dataLen = s.length * 2;
        ByteBuffer header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        header.put(new byte[]{'R', 'I', 'F', 'F'}).putInt(36 + dataLen)
                .put(new byte[]{'W', 'A', 'V', 'E', 'f', 'm', 't', ' '})
                .putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(sampleRate).putInt(sampleRate * 2).putShort((short) 2).putShort((short) 16)
                .put(new byte[]{'d', 'a', 't', 'a'}).putInt(dataLen);
        ByteBuffer body = ByteBuffer.allocate(dataLen).order(ByteOrder.LITTLE_ENDIAN);
        for (short v : s) {
            body.putShort(v);
        }
        try (OutputStream os = new FileOutputStream(file)) {
            os.write(header.array());
            os.write(body.array());
        }
    }
}
