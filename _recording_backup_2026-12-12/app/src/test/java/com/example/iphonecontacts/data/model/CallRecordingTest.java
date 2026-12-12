package com.example.iphonecontacts.data.model;

import com.example.iphonecontacts.data.repository.CallRecordingRepository;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class CallRecordingTest {

    @Test
    public void normalizeMatchKey_keepsLastTenDigits() {
        assertEquals("9876543210", CallRecording.normalizeMatchKey("+91 98765-43210"));
        assertEquals("123456", CallRecording.normalizeMatchKey("123-456"));
        assertEquals("", CallRecording.normalizeMatchKey(null));
    }

    @Test
    public void formatAudioDuration_formatsMinutesAndSeconds() {
        assertEquals("00:00", CallRecording.formatAudioDuration(0L));
        assertEquals("00:09", CallRecording.formatAudioDuration(9_400L));
        assertEquals("01:25", CallRecording.formatAudioDuration(85_000L));
    }

    @Test
    public void matchesCallEntry_matchesNumberAndTimestampWindow() {
        long callStart = 1_700_000_000_000L;
        CallRecording rec = new CallRecording(
                "r1",
                "call_r1.m4a",
                "+91 98765 43210",
                callStart + 1_200L,
                callStart + 45_000L,
                callStart + 10_000L,
                35_000L);

        assertTrue(rec.matchesCallEntry("9876543210", callStart, 45L));
        assertFalse(rec.matchesCallEntry("9999999999", callStart, 45L));
        assertFalse(rec.matchesCallEntry("9876543210", callStart + 600_000L, 45L));
    }

    @Test
    public void matchRecordingsToCalls_assignsRecordingOnceToClosestRow() {
        long firstCall = 1_700_000_000_000L;
        long secondCall = firstCall + 18_000L; // nearby call within tolerance window
        CallRecording rec = new CallRecording(
                "r2",
                "call_r2.m4a",
                "+919876543210",
                secondCall + 500L,
                secondCall + 12_000L,
                secondCall + 1_000L,
                11_000L);

        List<CallRecording> list = Collections.singletonList(rec);
        String[] numbers = {"9876543210", "+91 98765 43210"};
        long[] dates = {firstCall, secondCall};
        long[] durations = {10L, 12L};

        CallRecording[] matched = CallRecordingRepository.matchRecordingsToCalls(
                list, numbers, dates, durations);

        assertEquals(2, matched.length);
        assertNull(matched[0]);
        assertNotNull(matched[1]);
        assertEquals("r2", matched[1].id);
    }

    @Test
    public void retainNonExpiredRecordings_prunesOlderThanRetentionDays() {
        long now = 1_700_000_000_000L;
        long oneDay = 86_400_000L;
        CallRecording fresh = new CallRecording(
                "fresh", "f.m4a", "9876543210", now - 2 * oneDay, now - 2 * oneDay + 5000, now - 2 * oneDay, 5000L);
        CallRecording old = new CallRecording(
                "old", "o.m4a", "9876543210", now - 10 * oneDay, now - 10 * oneDay + 5000, now - 10 * oneDay, 5000L);

        List<CallRecording> kept7 = CallRecordingRepository.retainNonExpiredRecordings(
                Arrays.asList(fresh, old), CallRecordingRepository.RETENTION_7_DAYS, now);
        assertEquals(1, kept7.size());
        assertEquals("fresh", kept7.get(0).id);

        List<CallRecording> keptNever = CallRecordingRepository.retainNonExpiredRecordings(
                Arrays.asList(fresh, old), CallRecordingRepository.RETENTION_NEVER, now);
        assertEquals(2, keptNever.size());
    }

    @Test
    public void formatStorageSize_formatsKilobytesAndMegabytes() {
        assertEquals("0 KB", CallRecordingRepository.formatStorageSize(0L));
        assertEquals("512 KB", CallRecordingRepository.formatStorageSize(512 * 1024L));
        assertEquals("1.5 MB", CallRecordingRepository.formatStorageSize(1536 * 1024L));
    }
}
