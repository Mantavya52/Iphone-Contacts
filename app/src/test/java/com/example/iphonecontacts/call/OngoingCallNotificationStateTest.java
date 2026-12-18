package com.example.iphonecontacts.call;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.telecom.Call;

import com.example.iphonecontacts.call.OngoingCallNotificationState.CallSnapshot;
import com.example.iphonecontacts.call.OngoingCallNotificationState.Decision;
import com.example.iphonecontacts.call.OngoingCallNotificationState.Mode;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

/**
 * Unit tests for {@link OngoingCallNotificationState} covering single-call and multi-call
 * transitions including when an added second caller declines.
 */
public class OngoingCallNotificationStateTest {

    @Test
    public void singleIncomingCall_resolvesIncomingModeUntilAnswered() {
        Decision ringing = OngoingCallNotificationState.resolveNotificationDecision(
                Collections.singletonList(new CallSnapshot(0, Call.STATE_RINGING, true)),
                0);
        assertEquals(Mode.INCOMING, ringing.mode);
        assertEquals(0, ringing.callIndex);

        Decision answered = OngoingCallNotificationState.resolveNotificationDecision(
                Collections.singletonList(new CallSnapshot(0, Call.STATE_ACTIVE, true)),
                0);
        assertEquals(Mode.ONGOING, answered.mode);
        assertEquals(0, answered.callIndex);
    }

    @Test
    public void singleOutgoingCall_resolvesOngoingModeFromDialingThroughActive() {
        Decision dialing = OngoingCallNotificationState.resolveNotificationDecision(
                Collections.singletonList(new CallSnapshot(0, Call.STATE_DIALING, true)),
                0);
        assertEquals(Mode.ONGOING, dialing.mode);
        assertEquals(0, dialing.callIndex);

        Decision active = OngoingCallNotificationState.resolveNotificationDecision(
                Collections.singletonList(new CallSnapshot(0, Call.STATE_ACTIVE, true)),
                0);
        assertEquals(Mode.ONGOING, active.mode);
        assertEquals(0, active.callIndex);
    }

    @Test
    public void addedCallDeclined_originalHeldCallRemainsOngoingAndSelected() {
        // Call 0 (original) is put on hold while Call 1 (added) is dialing.
        Decision dialingSecond = OngoingCallNotificationState.resolveNotificationDecision(
                Arrays.asList(
                        new CallSnapshot(0, Call.STATE_HOLDING, true),
                        new CallSnapshot(1, Call.STATE_DIALING, true)),
                1);
        assertEquals(Mode.ONGOING, dialingSecond.mode);
        assertEquals(1, dialingSecond.callIndex);

        // Call 1 declines -> transitions to STATE_DISCONNECTED before onCallRemoved.
        int fallbackPrimary = OngoingCallNotificationState.pickPrimaryIndex(
                Arrays.asList(
                        new CallSnapshot(0, Call.STATE_HOLDING, true),
                        new CallSnapshot(1, Call.STATE_DISCONNECTED, true)),
                1);
        assertEquals(0, fallbackPrimary);

        Decision whileSecondDisconnecting = OngoingCallNotificationState.resolveNotificationDecision(
                Arrays.asList(
                        new CallSnapshot(0, Call.STATE_HOLDING, true),
                        new CallSnapshot(1, Call.STATE_DISCONNECTED, true)),
                1);
        assertEquals(Mode.ONGOING, whileSecondDisconnecting.mode);
        assertEquals(0, whileSecondDisconnecting.callIndex);

        // After Call 1 is removed and Call 0 resumes active, ongoing card stays visible for Call 0.
        Decision afterSecondRemoved = OngoingCallNotificationState.resolveNotificationDecision(
                Collections.singletonList(new CallSnapshot(0, Call.STATE_ACTIVE, true)),
                0);
        assertEquals(Mode.ONGOING, afterSecondRemoved.mode);
        assertEquals(0, afterSecondRemoved.callIndex);
    }

    @Test
    public void callWaitingDeclined_originalActiveCallRemainsOngoing() {
        Decision incomingWaiting = OngoingCallNotificationState.resolveNotificationDecision(
                Arrays.asList(
                        new CallSnapshot(0, Call.STATE_ACTIVE, true),
                        new CallSnapshot(1, Call.STATE_RINGING, true)),
                1);
        assertEquals(Mode.INCOMING, incomingWaiting.mode);
        assertEquals(1, incomingWaiting.callIndex);

        Decision waitingDeclined = OngoingCallNotificationState.resolveNotificationDecision(
                Arrays.asList(
                        new CallSnapshot(0, Call.STATE_ACTIVE, true),
                        new CallSnapshot(1, Call.STATE_DISCONNECTED, true)),
                1);
        assertEquals(Mode.ONGOING, waitingDeclined.mode);
        assertEquals(0, waitingDeclined.callIndex);
    }

    @Test
    public void conferenceWithAddedCallDeclined_prefersTopLevelConferenceCall() {
        // Call 0 and 1 are children of conference Call 2; Call 3 is added and declines.
        int picked = OngoingCallNotificationState.pickPrimaryIndex(
                Arrays.asList(
                        new CallSnapshot(0, Call.STATE_ACTIVE, false),
                        new CallSnapshot(1, Call.STATE_ACTIVE, false),
                        new CallSnapshot(2, Call.STATE_HOLDING, true),
                        new CallSnapshot(3, Call.STATE_DISCONNECTED, true)),
                3);
        assertEquals(2, picked);

        Decision decision = OngoingCallNotificationState.resolveNotificationDecision(
                Arrays.asList(
                        new CallSnapshot(0, Call.STATE_ACTIVE, false),
                        new CallSnapshot(1, Call.STATE_ACTIVE, false),
                        new CallSnapshot(2, Call.STATE_HOLDING, true),
                        new CallSnapshot(3, Call.STATE_DISCONNECTED, true)),
                3);
        assertEquals(Mode.ONGOING, decision.mode);
        assertEquals(2, decision.callIndex);
    }

    @Test
    public void allCallsDisconnectedOrEmpty_resolvesNoneMode() {
        Decision disconnected = OngoingCallNotificationState.resolveNotificationDecision(
                Collections.singletonList(new CallSnapshot(0, Call.STATE_DISCONNECTED, true)),
                0);
        assertEquals(Mode.NONE, disconnected.mode);
        assertEquals(-1, disconnected.callIndex);

        Decision empty = OngoingCallNotificationState.resolveNotificationDecision(
                Collections.emptyList(),
                -1);
        assertEquals(Mode.NONE, empty.mode);
        assertEquals(-1, empty.callIndex);

        assertFalse(OngoingCallNotificationState.isLiveCallState(Call.STATE_DISCONNECTED));
        assertFalse(OngoingCallNotificationState.isLiveCallState(Call.STATE_DISCONNECTING));
        assertTrue(OngoingCallNotificationState.isLiveCallState(Call.STATE_HOLDING));
    }
}
