package com.example.iphonecontacts.call;

import static org.junit.Assert.assertEquals;

import android.provider.CallLog;

import org.junit.Test;

/**
 * Unit tests for {@link AfterCallStateTracker} outcome resolution and duration formatting.
 */
public class AfterCallStateTrackerTest {

    @Test
    public void formatClockDuration_formatsZeroMinutesAndHours() {
        assertEquals("00:00", AfterCallStateTracker.formatClockDuration(-5L));
        assertEquals("00:00", AfterCallStateTracker.formatClockDuration(0L));
        assertEquals("00:09", AfterCallStateTracker.formatClockDuration(9L));
        assertEquals("02:36", AfterCallStateTracker.formatClockDuration(156L));
        assertEquals("1:01:05", AfterCallStateTracker.formatClockDuration(3665L));
    }

    @Test
    public void resolveOutcomeFromCallLogType_distinguishesCompletedMissedUnanswered() {
        assertEquals(
                AfterCallStateTracker.OUTCOME_MISSED,
                AfterCallStateTracker.resolveOutcomeFromCallLogType(CallLog.Calls.MISSED_TYPE, 0L));
        assertEquals(
                AfterCallStateTracker.OUTCOME_UNANSWERED,
                AfterCallStateTracker.resolveOutcomeFromCallLogType(CallLog.Calls.OUTGOING_TYPE, 0L));
        assertEquals(
                AfterCallStateTracker.OUTCOME_COMPLETED,
                AfterCallStateTracker.resolveOutcomeFromCallLogType(CallLog.Calls.OUTGOING_TYPE, 42L));
        assertEquals(
                AfterCallStateTracker.OUTCOME_COMPLETED,
                AfterCallStateTracker.resolveOutcomeFromCallLogType(CallLog.Calls.INCOMING_TYPE, 156L));
        assertEquals(
                AfterCallStateTracker.OUTCOME_COMPLETED,
                AfterCallStateTracker.resolveOutcomeFromCallLogType(CallLog.Calls.REJECTED_TYPE, 0L));
    }

    @Test
    public void resolveOutcomeFromCallState_handlesIncomingOutgoingAndLocalReject() {
        assertEquals(
                AfterCallStateTracker.OUTCOME_COMPLETED,
                AfterCallStateTracker.resolveOutcomeFromCallState(true, true, false));
        assertEquals(
                AfterCallStateTracker.OUTCOME_MISSED,
                AfterCallStateTracker.resolveOutcomeFromCallState(true, false, false));
        assertEquals(
                AfterCallStateTracker.OUTCOME_COMPLETED,
                AfterCallStateTracker.resolveOutcomeFromCallState(true, false, true));
        assertEquals(
                AfterCallStateTracker.OUTCOME_UNANSWERED,
                AfterCallStateTracker.resolveOutcomeFromCallState(false, false, false));
        assertEquals(
                AfterCallStateTracker.OUTCOME_COMPLETED,
                AfterCallStateTracker.resolveOutcomeFromCallState(false, true, false));
    }
}
