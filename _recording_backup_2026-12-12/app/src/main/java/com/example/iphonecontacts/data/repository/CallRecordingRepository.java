package com.example.iphonecontacts.data.repository;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.FileProvider;

import com.example.iphonecontacts.data.model.CallLogItem;
import com.example.iphonecontacts.data.model.CallRecording;

import org.json.JSONArray;
import org.json.JSONException;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Persists and queries recorded phone call metadata, retention policies, and internal audio files.
 */
public final class CallRecordingRepository {

    public static final int RETENTION_NEVER = 0;
    public static final int RETENTION_7_DAYS = 7;
    public static final int RETENTION_14_DAYS = 14;
    public static final int RETENTION_30_DAYS = 30;

    private static final long MILLIS_PER_DAY = 86_400_000L;
    private static final String PREFS_NAME = "call_recordings_prefs";
    private static final String KEY_RECORDINGS_JSON = "recordings_json";
    private static final String KEY_RETENTION_DAYS = "retention_days";
    private static final String KEY_ANNOUNCEMENT_ENABLED = "announcement_enabled";
    private static final String RECORDINGS_DIR = "call_recordings";

    private static volatile CallRecordingRepository instance;

    private final Context appContext;
    private final SharedPreferences prefs;
    @Nullable
    private List<CallRecording> cachedRecordings;

    private CallRecordingRepository(@NonNull Context context) {
        this.appContext = context.getApplicationContext();
        this.prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    @NonNull
    public static CallRecordingRepository getInstance(@NonNull Context context) {
        if (instance == null) {
            synchronized (CallRecordingRepository.class) {
                if (instance == null) {
                    instance = new CallRecordingRepository(context);
                }
            }
        }
        return instance;
    }

    public boolean isAnnouncementEnabled() {
        return prefs.getBoolean(KEY_ANNOUNCEMENT_ENABLED, true);
    }

    public void setAnnouncementEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_ANNOUNCEMENT_ENABLED, enabled).apply();
    }

    public int getRetentionDays() {
        int days = prefs.getInt(KEY_RETENTION_DAYS, RETENTION_NEVER);
        if (days == RETENTION_7_DAYS || days == RETENTION_14_DAYS || days == RETENTION_30_DAYS) {
            return days;
        }
        return RETENTION_NEVER;
    }

    public synchronized int setRetentionDays(int days) {
        int normalized = (days == RETENTION_7_DAYS || days == RETENTION_14_DAYS || days == RETENTION_30_DAYS)
                ? days
                : RETENTION_NEVER;
        prefs.edit().putInt(KEY_RETENTION_DAYS, normalized).apply();
        return pruneExpiredLocked(System.currentTimeMillis());
    }

    @NonNull
    public File getRecordingsDir() {
        File dir = new File(appContext.getFilesDir(), RECORDINGS_DIR);
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return dir;
    }

    @NonNull
    public File getRecordingFile(@NonNull CallRecording recording) {
        return new File(getRecordingsDir(), recording.fileName);
    }

    @NonNull
    public Uri getShareUri(@NonNull CallRecording recording) {
        File file = getRecordingFile(recording);
        return FileProvider.getUriForFile(
                appContext,
                appContext.getPackageName() + ".fileprovider",
                file);
    }

    @NonNull
    public synchronized List<CallRecording> getAllValidRecordings() {
        ensureLoaded();
        pruneExpiredLocked(System.currentTimeMillis());
        List<CallRecording> valid = new ArrayList<>();
        boolean prunedMissing = false;
        for (CallRecording rec : cachedRecordings) {
            File f = getRecordingFile(rec);
            if (f.exists() && f.length() > 0L) {
                valid.add(rec);
            } else {
                prunedMissing = true;
            }
        }
        if (prunedMissing) {
            cachedRecordings = new ArrayList<>(valid);
            persistLocked();
        }
        return valid;
    }

    public synchronized long getTotalStorageBytes() {
        long total = 0L;
        for (CallRecording rec : getAllValidRecordings()) {
            File f = getRecordingFile(rec);
            if (f.exists()) {
                total += f.length();
            }
        }
        return total;
    }

    @NonNull
    public static String formatStorageSize(long bytes) {
        if (bytes <= 0L) {
            return "0 KB";
        }
        if (bytes < 1024L * 1024L) {
            long kb = Math.max(1L, Math.round(bytes / 1024.0));
            return kb + " KB";
        }
        double mb = bytes / (1024.0 * 1024.0);
        return String.format(Locale.US, "%.1f MB", mb);
    }

    public synchronized void saveRecording(@NonNull CallRecording recording) {
        ensureLoaded();
        cachedRecordings.add(0, recording);
        persistLocked();
    }

    public synchronized boolean deleteRecording(@Nullable CallRecording recording) {
        if (recording == null) {
            return false;
        }
        ensureLoaded();
        File file = getRecordingFile(recording);
        if (file.exists()) {
            file.delete();
        }
        boolean removed = false;
        List<CallRecording> remaining = new ArrayList<>(cachedRecordings.size());
        for (CallRecording rec : cachedRecordings) {
            if (rec.id.equals(recording.id)) {
                removed = true;
            } else {
                remaining.add(rec);
            }
        }
        if (removed) {
            cachedRecordings = remaining;
            persistLocked();
        }
        return removed || !file.exists();
    }

    public synchronized int deleteAllRecordings() {
        ensureLoaded();
        int count = 0;
        for (CallRecording rec : cachedRecordings) {
            File f = getRecordingFile(rec);
            if (f.exists()) {
                f.delete();
            }
            count++;
        }
        File dir = getRecordingsDir();
        File[] leftovers = dir.listFiles();
        if (leftovers != null) {
            for (File leftover : leftovers) {
                if (leftover.isFile()) {
                    leftover.delete();
                }
            }
        }
        cachedRecordings.clear();
        persistLocked();
        return count;
    }

    @Nullable
    public synchronized CallRecording findRecordingForCallItem(@Nullable CallLogItem item) {
        if (item == null || item.isSyntheticBlockedEntry) {
            return null;
        }
        List<CallRecording> recordings = getAllValidRecordings();
        if (recordings.isEmpty()) {
            return null;
        }
        CallRecording bestMatch = null;
        long bestDistance = Long.MAX_VALUE;
        int entryCount = Math.min(item.groupedDates.size(), item.groupedDurations.size());
        for (CallRecording rec : recordings) {
            if (rec.matchesCallEntry(item.number, item.dateMillis, item.durationSeconds)) {
                long d = rec.getTimestampDistanceMillis(item.dateMillis);
                if (d < bestDistance) {
                    bestDistance = d;
                    bestMatch = rec;
                }
            }
            for (int i = 0; i < entryCount; i++) {
                long dMillis = item.groupedDates.get(i);
                long durSec = item.groupedDurations.get(i);
                if (rec.matchesCallEntry(item.number, dMillis, durSec)) {
                    long dist = rec.getTimestampDistanceMillis(dMillis);
                    if (dist < bestDistance) {
                        bestDistance = dist;
                        bestMatch = rec;
                    }
                }
            }
        }
        return bestMatch;
    }

    public synchronized boolean hasRecordingForCallItem(@Nullable CallLogItem item) {
        return findRecordingForCallItem(item) != null;
    }

    @NonNull
    public synchronized CallRecording[] matchRecordingsToCalls(
            @Nullable String[] numbers,
            @Nullable long[] dates,
            @Nullable long[] durations) {
        return matchRecordingsToCalls(getAllValidRecordings(), numbers, dates, durations);
    }

    /**
     * Pure greedy closest-match assignment linking each saved recording to at most one call row.
     */
    @NonNull
    public static CallRecording[] matchRecordingsToCalls(
            @Nullable List<CallRecording> recordings,
            @Nullable String[] numbers,
            @Nullable long[] dates,
            @Nullable long[] durations) {
        if (dates == null || durations == null) {
            return new CallRecording[0];
        }
        int count = Math.min(dates.length, durations.length);
        CallRecording[] matched = new CallRecording[count];
        if (recordings == null || recordings.isEmpty() || count == 0) {
            return matched;
        }

        List<CandidateMatch> candidates = new ArrayList<>();
        for (int rowIdx = 0; rowIdx < count; rowIdx++) {
            String number = (numbers != null && rowIdx < numbers.length) ? numbers[rowIdx] : "";
            long date = dates[rowIdx];
            long duration = durations[rowIdx];
            for (CallRecording rec : recordings) {
                if (rec.matchesCallEntry(number, date, duration)) {
                    candidates.add(new CandidateMatch(
                            rowIdx,
                            rec,
                            rec.getTimestampDistanceMillis(date)));
                }
            }
        }

        Collections.sort(candidates, (a, b) -> Long.compare(a.distanceMs, b.distanceMs));
        Set<String> usedRecordings = new HashSet<>();
        for (CandidateMatch c : candidates) {
            if (matched[c.rowIndex] == null && !usedRecordings.contains(c.recording.id)) {
                matched[c.rowIndex] = c.recording;
                usedRecordings.add(c.recording.id);
            }
        }
        return matched;
    }

    /**
     * Pure-Java helper returning recordings NOT expired under the given retention threshold.
     */
    @NonNull
    public static List<CallRecording> retainNonExpiredRecordings(
            @NonNull List<CallRecording> recordings,
            int retentionDays,
            long nowMillis) {
        if (retentionDays <= 0) {
            return new ArrayList<>(recordings);
        }
        long maxAgeMs = retentionDays * MILLIS_PER_DAY;
        List<CallRecording> kept = new ArrayList<>(recordings.size());
        for (CallRecording rec : recordings) {
            long anchor = rec.recordedAtMillis > 0L ? rec.recordedAtMillis : rec.callStartMillis;
            if (anchor <= 0L || (nowMillis - anchor) < maxAgeMs) {
                kept.add(rec);
            }
        }
        return kept;
    }

    private int pruneExpiredLocked(long nowMillis) {
        ensureLoaded();
        int retentionDays = getRetentionDays();
        if (retentionDays <= 0 || cachedRecordings.isEmpty()) {
            return 0;
        }
        List<CallRecording> kept = retainNonExpiredRecordings(cachedRecordings, retentionDays, nowMillis);
        int removedCount = cachedRecordings.size() - kept.size();
        if (removedCount <= 0) {
            return 0;
        }
        Set<String> keptIds = new HashSet<>();
        for (CallRecording k : kept) {
            keptIds.add(k.id);
        }
        for (CallRecording rec : cachedRecordings) {
            if (!keptIds.contains(rec.id)) {
                File f = getRecordingFile(rec);
                if (f.exists()) {
                    f.delete();
                }
            }
        }
        cachedRecordings = kept;
        persistLocked();
        return removedCount;
    }

    private void ensureLoaded() {
        if (cachedRecordings != null) {
            return;
        }
        cachedRecordings = new ArrayList<>();
        String json = prefs.getString(KEY_RECORDINGS_JSON, null);
        if (json == null || json.isEmpty()) {
            return;
        }
        try {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                CallRecording rec = CallRecording.fromJson(array.optJSONObject(i));
                if (rec != null) {
                    cachedRecordings.add(rec);
                }
            }
        } catch (JSONException ignored) {
        }
    }

    private void persistLocked() {
        if (cachedRecordings == null) {
            return;
        }
        JSONArray array = new JSONArray();
        for (CallRecording rec : cachedRecordings) {
            try {
                array.put(rec.toJson());
            } catch (JSONException ignored) {
            }
        }
        prefs.edit().putString(KEY_RECORDINGS_JSON, array.toString()).apply();
    }

    private static final class CandidateMatch {
        final int rowIndex;
        final CallRecording recording;
        final long distanceMs;

        CandidateMatch(int rowIndex, @NonNull CallRecording recording, long distanceMs) {
            this.rowIndex = rowIndex;
            this.recording = recording;
            this.distanceMs = distanceMs;
        }
    }
}
