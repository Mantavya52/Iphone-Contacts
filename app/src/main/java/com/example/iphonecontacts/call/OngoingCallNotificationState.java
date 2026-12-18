package com.example.iphonecontacts.call;

import android.telecom.Call;

import androidx.annotation.NonNull;

import java.util.List;

/**
 * Pure decision helper for multi-call primary selection and ongoing/incoming notification state.
 */
public final class OngoingCallNotificationState {

    public enum Mode {
        NONE,
        INCOMING,
        ONGOING
    }

    public static final class CallSnapshot {
        public final int index;
        public final int state;
        public final boolean topLevel;

        public CallSnapshot(int index, int state, boolean topLevel) {
            this.index = index;
            this.state = state;
            this.topLevel = topLevel;
        }
    }

    public static final class Decision {
        @NonNull
        public final Mode mode;
        public final int callIndex;

        public Decision(@NonNull Mode mode, int callIndex) {
            this.mode = mode;
            this.callIndex = callIndex;
        }
    }

    private OngoingCallNotificationState() {
    }

    public static boolean isOngoingCallState(int state) {
        return state == Call.STATE_ACTIVE
                || state == Call.STATE_DIALING
                || state == Call.STATE_CONNECTING
                || state == Call.STATE_HOLDING
                || state == Call.STATE_SELECT_PHONE_ACCOUNT
                || state == Call.STATE_PULLING_CALL;
    }

    public static boolean isLiveCallState(int state) {
        return state == Call.STATE_RINGING || isOngoingCallState(state);
    }

    /**
     * Picks the best remaining live call index, optionally excluding a disconnecting/removed call.
     * Priority: top-level ringing -> top-level active -> top-level other ongoing ->
     * non-top-level ringing -> non-top-level active -> non-top-level other ongoing.
     */
    public static int pickPrimaryIndex(@NonNull List<CallSnapshot> snapshots, int excludedIndex) {
        int topRinging = -1;
        int topActive = -1;
        int topOtherOngoing = -1;
        int childRinging = -1;
        int childActive = -1;
        int childOtherOngoing = -1;

        for (CallSnapshot snap : snapshots) {
            if (snap.index == excludedIndex || !isLiveCallState(snap.state)) {
                continue;
            }
            if (snap.topLevel) {
                if (snap.state == Call.STATE_RINGING && topRinging == -1) {
                    topRinging = snap.index;
                } else if (snap.state == Call.STATE_ACTIVE && topActive == -1) {
                    topActive = snap.index;
                } else if (isOngoingCallState(snap.state) && topOtherOngoing == -1) {
                    topOtherOngoing = snap.index;
                }
            } else {
                if (snap.state == Call.STATE_RINGING && childRinging == -1) {
                    childRinging = snap.index;
                } else if (snap.state == Call.STATE_ACTIVE && childActive == -1) {
                    childActive = snap.index;
                } else if (isOngoingCallState(snap.state) && childOtherOngoing == -1) {
                    childOtherOngoing = snap.index;
                }
            }
        }

        if (topRinging != -1) return topRinging;
        if (topActive != -1) return topActive;
        if (topOtherOngoing != -1) return topOtherOngoing;
        if (childRinging != -1) return childRinging;
        if (childActive != -1) return childActive;
        return childOtherOngoing;
    }

    /**
     * Resolves whether the notification panel should display an incoming call card,
     * an ongoing call card, or be dismissed.
     */
    @NonNull
    public static Decision resolveNotificationDecision(
            @NonNull List<CallSnapshot> snapshots,
            int preferredIndex) {
        int primaryIndex = pickPrimaryIndex(snapshots, -1);
        if (primaryIndex == -1) {
            return new Decision(Mode.NONE, -1);
        }

        CallSnapshot primary = findByIndex(snapshots, primaryIndex);
        if (primary != null && primary.state == Call.STATE_RINGING) {
            return new Decision(Mode.INCOMING, primaryIndex);
        }

        CallSnapshot preferred = findByIndex(snapshots, preferredIndex);
        if (preferred != null && isOngoingCallState(preferred.state)) {
            return new Decision(Mode.ONGOING, preferredIndex);
        }

        if (primary != null && isOngoingCallState(primary.state)) {
            return new Decision(Mode.ONGOING, primaryIndex);
        }

        return new Decision(Mode.NONE, -1);
    }

    private static CallSnapshot findByIndex(@NonNull List<CallSnapshot> snapshots, int targetIndex) {
        if (targetIndex < 0) {
            return null;
        }
        for (CallSnapshot snap : snapshots) {
            if (snap.index == targetIndex) {
                return snap;
            }
        }
        return null;
    }
}
