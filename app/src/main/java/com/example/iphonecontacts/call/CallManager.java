package com.example.iphonecontacts.call;

import android.content.Context;
import android.database.Cursor;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.ContactsContract;
import android.telecom.Call;
import android.telecom.CallAudioState;
import android.telecom.DisconnectCause;
import android.telecom.InCallService;
import android.telecom.PhoneAccount;
import android.telecom.PhoneAccountHandle;
import android.telecom.TelecomManager;
import android.telecom.VideoProfile;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.iphonecontacts.data.repository.BlockedNumbersRepository;
import com.example.iphonecontacts.util.ButtonStyleHelper;
import com.example.iphonecontacts.util.PermissionHelper;
import com.example.iphonecontacts.util.PhoneFormatUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Central Telecom call state holder bridging {@link PhoneInCallService} and
 * {@link com.example.iphonecontacts.ui.call.InCallActivity}.
 */
public final class CallManager {

    public interface CallListener {
        void onCallChanged(@Nullable Call call, int state);
        void onCallerInfoResolved(
                @NonNull String displayName,
                @NonNull String label,
                @Nullable String photoUri,
                @NonNull String phoneNumber,
                @NonNull String simLabel);
        void onAudioStateChanged(boolean isMuted, boolean isSpeakerOn);
        default void onMultiCallChanged() {
        }
    }

    private static final CallManager INSTANCE = new CallManager();

    public static final class AfterCallSummary {
        @NonNull
        public final String phoneNumber;
        @NonNull
        public final String callerName;
        @Nullable
        public final String photoUri;
        public final long contactId;
        public final long durationSeconds;
        public final long timestampMillis;
        @NonNull
        public final String outcome;

        AfterCallSummary(
                @NonNull String phoneNumber,
                @NonNull String callerName,
                @Nullable String photoUri,
                long contactId,
                long durationSeconds,
                long timestampMillis,
                @NonNull String outcome) {
            this.phoneNumber = phoneNumber;
            this.callerName = callerName;
            this.photoUri = photoUri;
            this.contactId = contactId;
            this.durationSeconds = durationSeconds;
            this.timestampMillis = timestampMillis;
            this.outcome = outcome;
        }
    }

    private static final class CachedCaller {
        final long contactId;
        final String name;
        final String label;
        @Nullable
        final String photoUri;

        CachedCaller(long contactId, @NonNull String name, @NonNull String label, @Nullable String photoUri) {
            this.contactId = contactId;
            this.name = name;
            this.label = label;
            this.photoUri = photoUri;
        }
    }

    public static final class NotificationSnapshot {
        @NonNull
        public final OngoingCallNotificationState.Mode mode;
        @Nullable
        public final Call call;
        @NonNull
        public final String displayName;
        public final int state;
        public final long connectTimeMs;

        NotificationSnapshot(
                @NonNull OngoingCallNotificationState.Mode mode,
                @Nullable Call call,
                @NonNull String displayName,
                int state,
                long connectTimeMs) {
            this.mode = mode;
            this.call = call;
            this.displayName = displayName;
            this.state = state;
            this.connectTimeMs = connectTimeMs;
        }
    }

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService lookupExecutor = Executors.newSingleThreadExecutor();
    private final Map<String, CachedCaller> callerCache = new ConcurrentHashMap<>();
    private final Map<Call, Long> callConnectTimes = new ConcurrentHashMap<>();
    private final Map<Call, Boolean> callWasConnectedMap = new ConcurrentHashMap<>();
    private final List<Call> allCalls = new CopyOnWriteArrayList<>();
    private final List<Runnable> callStateObservers = new CopyOnWriteArrayList<>();

    @Nullable
    private Context appContext;
    @Nullable
    private PhoneInCallService service;
    @Nullable
    private Call currentCall;
    @Nullable
    private Call resolvedCall;
    @NonNull
    private String resolvedRawNumber = "";
    private boolean hasResolvedLookup = false;
    @Nullable
    private CallListener listener;

    private long callerContactId = -1L;
    private String callerName = "";
    private String callerLabel = "mobile";
    @Nullable
    private String callerPhotoUri = null;
    private String callerPhoneNumber = "";
    private String callerSimLabel = "";
    private boolean muted = false;
    private boolean speakerOn = false;
    private boolean incomingCall = false;
    private boolean flashStoppedForCurrentCall = false;
    private boolean currentCallWasConnected = false;
    private boolean currentCallRejectedLocally = false;
    private long currentCallConnectTimeMs = 0L;
    private long currentCallStartTimeMs = 0L;
    @Nullable
    private Call lastAfterCallDispatchedCall = null;
    @Nullable
    private AfterCallSummary pendingAfterCallSummary = null;

    private final Call.Callback callCallback = new Call.Callback() {
        @Override
        public void onStateChanged(Call call, int state) {
            if (state == Call.STATE_DISCONNECTED) {
                playCallEndBeep();
            }
            if (state == Call.STATE_ACTIVE) {
                callWasConnectedMap.put(call, Boolean.TRUE);
                long recorded = recordConnectTimeForCall(call);
                if (call == currentCall) {
                    currentCallWasConnected = true;
                    if (recorded > 0L) {
                        currentCallConnectTimeMs = recorded;
                    }
                }
            }
            if (call == currentCall) {
                if (state == Call.STATE_RINGING) {
                    incomingCall = true;
                }
                if (state != Call.STATE_RINGING) {
                    flashStoppedForCurrentCall = true;
                }
                if (state == Call.STATE_DISCONNECTED) {
                    Call next = pickPrimaryRemainingCallExcluding(call);
                    if (next != null) {
                        switchToPrimaryCallInternal(next);
                    } else {
                        prepareAndMaybeDispatchAfterCall(call);
                        syncFlashForState(state);
                        notifyCallChanged(call, state);
                    }
                } else {
                    syncFlashForState(state);
                    notifyCallChanged(call, state);
                }
            } else if (state == Call.STATE_ACTIVE && currentCall != null
                    && (currentCall.getState() == Call.STATE_HOLDING
                    || currentCall.getState() == Call.STATE_DISCONNECTED)) {
                switchToPrimaryCallInternal(call);
            }
            if (!hasRingingCall()) {
                IncomingRingtonePlayer.getInstance().stop();
            }
            syncNotificationIfServiceAttached();
            notifyMultiCallChanged();
        }

        @Override
        public void onDetailsChanged(Call call, Call.Details details) {
            if (call == currentCall) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && details != null) {
                    int direction = details.getCallDirection();
                    if (direction == Call.Details.DIRECTION_INCOMING) {
                        incomingCall = true;
                    } else if (direction == Call.Details.DIRECTION_OUTGOING) {
                        incomingCall = false;
                    }
                }
                syncFlashForState(call.getState());
                if (appContext != null) {
                    resolveCallerInfo(appContext, call);
                }
            }
            syncNotificationIfServiceAttached();
            notifyMultiCallChanged();
        }

        @Override
        public void onChildrenChanged(Call call, List<Call> children) {
            if (call == currentCall && appContext != null) {
                resolvedCall = null;
                hasResolvedLookup = false;
                resolveCallerInfo(appContext, call);
            }
            syncNotificationIfServiceAttached();
            notifyMultiCallChanged();
        }

        @Override
        public void onConferenceableCallsChanged(Call call, List<Call> conferenceableCalls) {
            notifyMultiCallChanged();
        }
    };

    private CallManager() {
    }

    /** Fixed call-end beep; intentionally not user-configurable. */
    private void playCallEndBeep() {
        try {
            final ToneGenerator tg = new ToneGenerator(AudioManager.STREAM_VOICE_CALL, 80);
            tg.startTone(ToneGenerator.TONE_PROP_BEEP, 200);
            mainHandler.postDelayed(tg::release, 500);
        } catch (Exception ignored) {
        }
    }

    @NonNull
    public static CallManager getInstance() {
        return INSTANCE;
    }

    public void attachService(@NonNull PhoneInCallService service) {
        this.service = service;
        this.appContext = service.getApplicationContext();
    }

    public void detachService(@NonNull PhoneInCallService service) {
        if (this.service == service) {
            this.service = null;
            flashStoppedForCurrentCall = true;
            // Ensure flashlight never remains ON if PhoneInCallService stops unexpectedly.
            FlashCallController.getInstance().stopFlashing();
        }
    }

    public void setListener(@Nullable CallListener listener) {
        this.listener = listener;
        if (listener != null) {
            int state = currentCall != null ? currentCall.getState() : Call.STATE_DISCONNECTED;
            listener.onCallChanged(currentCall, state);
            listener.onCallerInfoResolved(
                    callerName,
                    callerLabel,
                    callerPhotoUri,
                    callerPhoneNumber,
                    callerSimLabel);
            listener.onAudioStateChanged(muted, speakerOn);
        }
    }

    public void addCallStateObserver(@NonNull Runnable observer) {
        callStateObservers.add(observer);
    }

    public void removeCallStateObserver(@NonNull Runnable observer) {
        callStateObservers.remove(observer);
    }

    private void notifyCallStateObservers() {
        for (Runnable observer : callStateObservers) {
            observer.run();
        }
    }

    public boolean onCallAdded(@NonNull Context context, @NonNull Call call) {
        this.appContext = context.getApplicationContext();
        if (resolveIsIncoming(call) && call.getState() == Call.STATE_RINGING) {
            Uri handle = call.getDetails() != null ? call.getDetails().getHandle() : null;
            String incomingNumber = handle != null ? handle.getSchemeSpecificPart() : "";
            if (!TextUtils.isEmpty(incomingNumber)
                    && BlockedNumbersRepository.getInstance(this.appContext).isNumberBlocked(incomingNumber)) {
                try {
                    call.reject(false, null);
                } catch (Exception ignored) {
                }
                return false;
            }
        }
        boolean alreadyTracked = allCalls.contains(call);
        if (!alreadyTracked) {
            allCalls.add(call);
            call.registerCallback(callCallback);
        }
        if (currentCall != null && currentCall != call) {
            FlashCallController.getInstance().stopFlashing();
        }
        if (currentCall != call) {
            resolvedCall = null;
            resolvedRawNumber = "";
            hasResolvedLookup = false;
            resetAfterCallTrackingForCall(call);
        }
        currentCall = call;
        incomingCall = resolveIsIncoming(call);
        if (call.getState() == Call.STATE_ACTIVE) {
            currentCallWasConnected = true;
            callWasConnectedMap.put(call, Boolean.TRUE);
            long recorded = recordConnectTimeForCall(call);
            if (recorded > 0L) {
                currentCallConnectTimeMs = recorded;
            }
        }
        flashStoppedForCurrentCall = call.getState() != Call.STATE_RINGING;
        syncFlashForState(call.getState());
        resolveCallerInfo(this.appContext, call);
        syncNotificationIfServiceAttached();
        notifyCallChanged(call, call.getState());
        notifyMultiCallChanged();
        return true;
    }

    public void onCallRemoved(@NonNull Call call) {
        if (!allCalls.contains(call)) {
            return;
        }
        call.unregisterCallback(callCallback);
        allCalls.remove(call);
        if (allCalls.isEmpty()) {
            if (currentCall == call) {
                prepareAndMaybeDispatchAfterCall(call);
            }
            callConnectTimes.remove(call);
            callWasConnectedMap.remove(call);
            currentCall = null;
            incomingCall = false;
            flashStoppedForCurrentCall = true;
            FlashCallController.getInstance().stopFlashing();
            IncomingRingtonePlayer.getInstance().stop();
            syncNotificationIfServiceAttached();
            notifyCallChanged(null, Call.STATE_DISCONNECTED);
            notifyMultiCallChanged();
            return;
        }
        callConnectTimes.remove(call);
        callWasConnectedMap.remove(call);
        if (currentCall == call) {
            Call next = pickPrimaryRemainingCallExcluding(null);
            if (next != null) {
                switchToPrimaryCallInternal(next);
            } else {
                prepareAndMaybeDispatchAfterCall(call);
                currentCall = null;
                incomingCall = false;
                flashStoppedForCurrentCall = true;
                FlashCallController.getInstance().stopFlashing();
                notifyCallChanged(null, Call.STATE_DISCONNECTED);
            }
        }
        if (!hasRingingCall()) {
            IncomingRingtonePlayer.getInstance().stop();
        }
        syncNotificationIfServiceAttached();
        notifyMultiCallChanged();
    }

    private void switchToPrimaryCallInternal(@NonNull Call next) {
        currentCall = next;
        resolvedCall = null;
        resolvedRawNumber = "";
        hasResolvedLookup = false;
        resetAfterCallTrackingForCall(next);
        incomingCall = resolveIsIncoming(next);
        flashStoppedForCurrentCall = next.getState() != Call.STATE_RINGING;
        if (appContext != null) {
            resolveCallerInfo(appContext, next);
        }
        syncFlashForState(next.getState());
        notifyCallChanged(next, next.getState());
    }

    @Nullable
    private Call pickPrimaryRemainingCallExcluding(@Nullable Call excluded) {
        List<OngoingCallNotificationState.CallSnapshot> snapshots = buildCallSnapshots();
        int excludedIdx = excluded != null ? allCalls.indexOf(excluded) : -1;
        int pickedIdx = OngoingCallNotificationState.pickPrimaryIndex(snapshots, excludedIdx);
        if (pickedIdx >= 0 && pickedIdx < allCalls.size()) {
            return allCalls.get(pickedIdx);
        }
        return null;
    }

    @NonNull
    private List<OngoingCallNotificationState.CallSnapshot> buildCallSnapshots() {
        List<OngoingCallNotificationState.CallSnapshot> snapshots = new ArrayList<>(allCalls.size());
        for (int i = 0; i < allCalls.size(); i++) {
            Call c = allCalls.get(i);
            snapshots.add(new OngoingCallNotificationState.CallSnapshot(
                    i,
                    c.getState(),
                    c.getParent() == null));
        }
        return snapshots;
    }

    public boolean isIncomingCall() {
        return incomingCall;
    }

    private boolean resolveIsIncoming(@NonNull Call call) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && call.getDetails() != null) {
            int direction = call.getDetails().getCallDirection();
            if (direction == Call.Details.DIRECTION_INCOMING) {
                return true;
            }
            if (direction == Call.Details.DIRECTION_OUTGOING) {
                return false;
            }
        }
        return call.getState() == Call.STATE_RINGING;
    }

    public void onCallAudioStateChanged(@Nullable CallAudioState audioState) {
        if (audioState == null) {
            return;
        }
        muted = audioState.isMuted();
        speakerOn = (audioState.getRoute() & CallAudioState.ROUTE_SPEAKER) != 0;
        mainHandler.post(() -> {
            if (listener != null) {
                listener.onAudioStateChanged(muted, speakerOn);
            }
        });
    }

    @Nullable
    public Call getCurrentCall() {
        return currentCall;
    }

    @NonNull
    public String getCallerName() {
        return callerName;
    }

    @NonNull
    public String getCallerLabel() {
        return callerLabel;
    }

    @Nullable
    public String getCallerPhotoUri() {
        return callerPhotoUri;
    }

    @NonNull
    public String getCallerPhoneNumber() {
        return callerPhoneNumber;
    }

    @NonNull
    public String getCallerSimLabel() {
        return callerSimLabel;
    }

    public boolean isMuted() {
        return muted;
    }

    public boolean isSpeakerOn() {
        return speakerOn;
    }

    public void answerCall() {
        flashStoppedForCurrentCall = true;
        FlashCallController.getInstance().stopFlashing();
        if (currentCall != null) {
            currentCall.answer(VideoProfile.STATE_AUDIO_ONLY);
        }
    }

    public void answerRingingCall() {
        flashStoppedForCurrentCall = true;
        FlashCallController.getInstance().stopFlashing();
        if (currentCall != null && currentCall.getState() == Call.STATE_RINGING) {
            currentCall.answer(VideoProfile.STATE_AUDIO_ONLY);
            return;
        }
        for (Call call : allCalls) {
            if (call.getState() == Call.STATE_RINGING) {
                call.answer(VideoProfile.STATE_AUDIO_ONLY);
                return;
            }
        }
    }

    public void rejectCall() {
        flashStoppedForCurrentCall = true;
        FlashCallController.getInstance().stopFlashing();
        if (currentCall == null) {
            return;
        }
        if (currentCall.getState() == Call.STATE_RINGING) {
            currentCallRejectedLocally = true;
            currentCall.reject(false, null);
        } else {
            currentCall.disconnect();
        }
    }

    public void rejectRingingCall() {
        flashStoppedForCurrentCall = true;
        FlashCallController.getInstance().stopFlashing();
        if (currentCall != null && currentCall.getState() == Call.STATE_RINGING) {
            currentCallRejectedLocally = true;
            currentCall.reject(false, null);
            return;
        }
        for (Call call : allCalls) {
            if (call.getState() == Call.STATE_RINGING) {
                call.reject(false, null);
                return;
            }
        }
    }

    public void rejectWithMessage(@NonNull String message) {
        silenceLocalRinger();
        final Call targetCall = currentCall;
        if (targetCall == null) {
            return;
        }
        if (targetCall.getState() == Call.STATE_RINGING) {
            currentCallRejectedLocally = true;
            String trimmed = message.trim();
            try {
                targetCall.reject(!TextUtils.isEmpty(trimmed), TextUtils.isEmpty(trimmed) ? null : trimmed);
            } catch (Exception ignored) {
                try {
                    targetCall.reject(false, null);
                } catch (Exception ignoredInner) {
                }
            }
            // Fallback: some Telecom/OEM implementations fail to terminate a ringing call after
            // reject(true, message); ensure the call ends like Google/iOS Phone apps.
            mainHandler.postDelayed(() -> {
                if (targetCall.getState() == Call.STATE_RINGING) {
                    try {
                        targetCall.reject(false, null);
                    } catch (Exception ignored) {
                        try {
                            targetCall.disconnect();
                        } catch (Exception ignoredInner) {
                        }
                    }
                }
            }, 600L);
        } else {
            targetCall.disconnect();
        }
    }

    public void disconnectCall() {
        flashStoppedForCurrentCall = true;
        FlashCallController.getInstance().stopFlashing();
        if (currentCall != null) {
            if (currentCall.getState() == Call.STATE_RINGING) {
                currentCallRejectedLocally = true;
                currentCall.reject(false, null);
            } else {
                currentCall.disconnect();
            }
        }
    }

    public boolean hasRingingCall() {
        if (currentCall != null && currentCall.getState() == Call.STATE_RINGING) {
            return true;
        }
        for (Call call : allCalls) {
            if (call.getState() == Call.STATE_RINGING) {
                return true;
            }
        }
        return false;
    }

    public boolean hasAnyLiveCall() {
        for (Call call : allCalls) {
            if (OngoingCallNotificationState.isLiveCallState(call.getState())) {
                return true;
            }
        }
        return currentCall != null && OngoingCallNotificationState.isLiveCallState(currentCall.getState());
    }

    private boolean hasOngoingCall() {
        if (currentCall != null && isOngoingState(currentCall.getState())) {
            return true;
        }
        for (Call call : allCalls) {
            if (isOngoingState(call.getState())) {
                return true;
            }
        }
        return false;
    }

    private static boolean isOngoingState(int state) {
        return OngoingCallNotificationState.isOngoingCallState(state);
    }

    private long recordConnectTimeForCall(@NonNull Call call) {
        long detailsConnect = call.getDetails() != null ? call.getDetails().getConnectTimeMillis() : 0L;
        if (detailsConnect > 0L) {
            callConnectTimes.put(call, detailsConnect);
            return detailsConnect;
        }
        Long existing = callConnectTimes.get(call);
        if (existing != null && existing > 0L) {
            return existing;
        }
        long now = System.currentTimeMillis();
        callConnectTimes.put(call, now);
        return now;
    }

    public long getEffectiveConnectTimeMillis(@Nullable Call call) {
        if (call == null) {
            return 0L;
        }
        long detailsConnect = call.getDetails() != null ? call.getDetails().getConnectTimeMillis() : 0L;
        if (detailsConnect > 0L) {
            return detailsConnect;
        }
        Long recorded = callConnectTimes.get(call);
        if (recorded != null && recorded > 0L) {
            return recorded;
        }
        return call == currentCall ? currentCallConnectTimeMs : 0L;
    }

    @NonNull
    public NotificationSnapshot getNotificationSnapshot(@NonNull Context context) {
        List<OngoingCallNotificationState.CallSnapshot> snapshots = buildCallSnapshots();
        int preferredIndex = currentCall != null ? allCalls.indexOf(currentCall) : -1;
        OngoingCallNotificationState.Decision decision =
                OngoingCallNotificationState.resolveNotificationDecision(snapshots, preferredIndex);
        if (decision.mode == OngoingCallNotificationState.Mode.NONE
                || decision.callIndex < 0
                || decision.callIndex >= allCalls.size()) {
            return new NotificationSnapshot(
                    OngoingCallNotificationState.Mode.NONE,
                    null,
                    "",
                    Call.STATE_DISCONNECTED,
                    0L);
        }
        Call target = allCalls.get(decision.callIndex);
        String name;
        if (target == currentCall && !TextUtils.isEmpty(callerName)) {
            name = callerName;
        } else {
            name = resolveDisplayTitleForCall(context, target);
        }
        if (TextUtils.isEmpty(name)) {
            name = context.getString(com.example.iphonecontacts.R.string.unknown);
        }
        long connectTime = getEffectiveConnectTimeMillis(target);
        return new NotificationSnapshot(
                decision.mode,
                target,
                name,
                target.getState(),
                connectTime);
    }

    private void syncNotificationIfServiceAttached() {
        PhoneInCallService activeService = service;
        if (activeService == null) {
            return;
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            activeService.syncCallNotification();
        } else {
            mainHandler.post(() -> {
                if (service != null) {
                    service.syncCallNotification();
                }
            });
        }
    }

    /**
     * Silences the incoming ringtone, vibration, and flash without rejecting the call.
     */
    public void silenceRinger() {
        if (!hasRingingCall()) {
            return;
        }
        if (appContext != null) {
            try {
                TelecomManager telecom =
                        (TelecomManager) appContext.getSystemService(Context.TELECOM_SERVICE);
                if (telecom != null) {
                    telecom.silenceRinger();
                }
            } catch (Exception ignored) {
            }
        }
        silenceLocalRinger();
    }

    /**
     * Stops local ringtone, vibration, and flash when Telecom notifies the service to silence.
     */
    public void onSystemSilenceRinger() {
        silenceLocalRinger();
    }

    /**
     * Handles screen-off (power button press) during calls: incoming ringing calls are only
     * silenced without rejecting; ongoing calls are ended only when enabled in settings.
     */
    public void onScreenOff(@NonNull Context context) {
        if (hasRingingCall()) {
            silenceRinger();
            return;
        }
        if (hasOngoingCall() && ButtonStyleHelper.isPowerButtonEndsCallEnabled(context)) {
            disconnectCall();
        }
    }

    private void silenceLocalRinger() {
        IncomingRingtonePlayer.getInstance().stop();
        flashStoppedForCurrentCall = true;
        FlashCallController.getInstance().stopFlashing();
        FlipToSilenceController.getInstance().stop();
    }

    public void toggleMute() {
        if (service != null) {
            service.setMuted(!muted);
        }
    }

    public void toggleSpeaker() {
        if (service != null) {
            service.setAudioRoute(
                    speakerOn ? CallAudioState.ROUTE_WIRED_OR_EARPIECE : CallAudioState.ROUTE_SPEAKER);
        }
    }

    public void toggleHold() {
        if (currentCall == null) {
            return;
        }
        if (currentCall.getState() == Call.STATE_HOLDING) {
            currentCall.unhold();
        } else if (currentCall.getState() == Call.STATE_ACTIVE) {
            currentCall.hold();
        }
    }

    public void playDtmf(char digit) {
        if (currentCall != null) {
            currentCall.playDtmfTone(digit);
        }
    }

    public void stopDtmf() {
        if (currentCall != null) {
            currentCall.stopDtmfTone();
        }
    }

    @NonNull
    public List<Call> getCalls() {
        return new ArrayList<>(allCalls);
    }

    @NonNull
    public List<Call> getTopLevelCalls() {
        List<Call> topLevel = new ArrayList<>();
        for (Call call : allCalls) {
            if (call.getParent() == null) {
                topLevel.add(call);
            }
        }
        return topLevel;
    }

    @NonNull
    public List<Call> getConferenceChildren(@Nullable Call call) {
        if (call == null) {
            return Collections.emptyList();
        }
        List<Call> children = call.getChildren();
        return children != null ? new ArrayList<>(children) : Collections.emptyList();
    }

    public boolean isConferenceCall(@Nullable Call call) {
        if (call == null) {
            return false;
        }
        Call.Details details = call.getDetails();
        boolean hasConfProp = details != null
                && details.hasProperty(Call.Details.PROPERTY_CONFERENCE);
        return hasConfProp || !getConferenceChildren(call).isEmpty();
    }

    public boolean canHoldCurrentCall() {
        if (currentCall == null) {
            return false;
        }
        Call.Details details = currentCall.getDetails();
        if (details == null) {
            return true;
        }
        return details.can(Call.Details.CAPABILITY_HOLD)
                || currentCall.getState() == Call.STATE_HOLDING;
    }

    public boolean canMergeCalls() {
        if (currentCall != null) {
            List<Call> conf = currentCall.getConferenceableCalls();
            if (conf != null && !conf.isEmpty()) {
                return true;
            }
            Call.Details details = currentCall.getDetails();
            if (details != null && details.can(Call.Details.CAPABILITY_MERGE_CONFERENCE)) {
                return true;
            }
        }
        for (Call call : allCalls) {
            List<Call> conf = call.getConferenceableCalls();
            if (conf != null && !conf.isEmpty()) {
                return true;
            }
        }
        return false;
    }

    public boolean mergeCalls() {
        if (currentCall != null) {
            List<Call> conf = currentCall.getConferenceableCalls();
            if (conf != null && !conf.isEmpty()) {
                currentCall.conference(conf.get(0));
                return true;
            }
            Call.Details details = currentCall.getDetails();
            if (details != null && details.can(Call.Details.CAPABILITY_MERGE_CONFERENCE)) {
                currentCall.mergeConference();
                return true;
            }
        }
        for (Call call : allCalls) {
            List<Call> conf = call.getConferenceableCalls();
            if (conf != null && !conf.isEmpty()) {
                call.conference(conf.get(0));
                return true;
            }
        }
        return false;
    }

    public void switchToCall(@NonNull Call targetCall) {
        if (targetCall.getState() == Call.STATE_HOLDING) {
            targetCall.unhold();
        }
        currentCall = targetCall;
        resolvedCall = null;
        resolvedRawNumber = "";
        hasResolvedLookup = false;
        resetAfterCallTrackingForCall(targetCall);
        incomingCall = resolveIsIncoming(targetCall);
        if (appContext != null) {
            resolveCallerInfo(appContext, targetCall);
        }
        syncNotificationIfServiceAttached();
        notifyCallChanged(targetCall, targetCall.getState());
        notifyMultiCallChanged();
    }

    public boolean canSplitFromConference(@NonNull Call childCall) {
        Call.Details details = childCall.getDetails();
        return details != null && details.can(Call.Details.CAPABILITY_SEPARATE_FROM_CONFERENCE);
    }

    public void splitFromConference(@NonNull Call childCall) {
        if (canSplitFromConference(childCall)) {
            childCall.splitFromConference();
        }
    }

    public void disconnectSpecificCall(@NonNull Call call) {
        if (call.getState() == Call.STATE_RINGING) {
            call.reject(false, null);
        } else {
            call.disconnect();
        }
    }

    @NonNull
    public String resolveDisplayTitleForCall(@NonNull Context context, @NonNull Call call) {
        if (isConferenceCall(call)) {
            return context.getString(com.example.iphonecontacts.R.string.in_call_state_conference);
        }
        Call.Details details = call.getDetails();
        Uri handle = details != null ? details.getHandle() : null;
        String rawNumber = handle != null && handle.getSchemeSpecificPart() != null
                ? handle.getSchemeSpecificPart()
                : "";
        if (!TextUtils.isEmpty(rawNumber)) {
            CachedCaller cached = callerCache.get(rawNumber);
            if (cached != null && !TextUtils.isEmpty(cached.name)) {
                return cached.name;
            }
        }
        String cnapName = details != null && details.getCallerDisplayName() != null
                ? details.getCallerDisplayName()
                : "";
        if (!TextUtils.isEmpty(cnapName)) {
            return cnapName;
        }
        String formatted = PhoneFormatUtils.formatPhoneDisplay(rawNumber);
        return !TextUtils.isEmpty(formatted) ? formatted : "Unknown";
    }

    private void syncFlipForState(int state) {
        if (state == Call.STATE_RINGING && incomingCall && !flashStoppedForCurrentCall
                && appContext != null
                && ButtonStyleHelper.isFlipToSilenceEnabled(appContext)) {
            FlipToSilenceController.getInstance().start(appContext, this::silenceRinger);
        } else {
            FlipToSilenceController.getInstance().stop();
        }
    }

    private void syncFlashForState(int state) {
        syncFlipForState(state);
        if (state == Call.STATE_RINGING && incomingCall && !flashStoppedForCurrentCall && appContext != null) {
            FlashCallController.getInstance().startFlashing(appContext);
        } else {
            if (state != Call.STATE_RINGING) {
                flashStoppedForCurrentCall = true;
            }
            FlashCallController.getInstance().stopFlashing();
        }
    }

    private void notifyCallChanged(@Nullable Call call, int state) {
        mainHandler.post(() -> {
            if (listener != null) {
                listener.onCallChanged(call, state);
            }
            notifyCallStateObservers();
        });
    }

    private void notifyMultiCallChanged() {
        mainHandler.post(() -> {
            if (listener != null) {
                listener.onMultiCallChanged();
            }
        });
    }

    private void resolveCallerInfo(@NonNull Context appContext, @NonNull Call call) {
        if (isConferenceCall(call)) {
            resolvedCall = call;
            resolvedRawNumber = "";
            hasResolvedLookup = true;
            callerContactId = -1L;
            callerName = appContext.getString(com.example.iphonecontacts.R.string.in_call_state_conference);
            callerLabel = "";
            callerPhotoUri = null;
            callerPhoneNumber = "";
            callerSimLabel = resolveSimLabel(appContext, call.getDetails());
            postCallerInfo();
            return;
        }
        Call.Details details = call.getDetails();
        Uri handle = details != null ? details.getHandle() : null;
        String rawNumber = handle != null && handle.getSchemeSpecificPart() != null
                ? handle.getSchemeSpecificPart()
                : "";
        String cnapName = details != null && details.getCallerDisplayName() != null
                ? details.getCallerDisplayName()
                : "";

        String formatted = PhoneFormatUtils.formatPhoneDisplay(rawNumber);
        String resolvedSim = resolveSimLabel(appContext, details);
        boolean sameCallAndNumber = (call == resolvedCall) && TextUtils.equals(rawNumber, resolvedRawNumber);

        if (sameCallAndNumber) {
            if (!TextUtils.isEmpty(resolvedSim)) {
                callerSimLabel = resolvedSim;
            }
            if (!TextUtils.isEmpty(formatted) && TextUtils.isEmpty(callerPhoneNumber)) {
                callerPhoneNumber = formatted;
            }
            if (hasResolvedLookup) {
                return;
            }
        } else {
            resolvedCall = call;
            resolvedRawNumber = rawNumber;
            hasResolvedLookup = false;

            CachedCaller cached = !TextUtils.isEmpty(rawNumber) ? callerCache.get(rawNumber) : null;
            if (cached != null) {
                callerContactId = cached.contactId;
                callerName = cached.name;
                callerLabel = cached.label;
                callerPhotoUri = cached.photoUri;
            } else {
                callerContactId = -1L;
                callerName = !TextUtils.isEmpty(cnapName)
                        ? cnapName
                        : (!TextUtils.isEmpty(formatted) ? formatted : "Unknown");
                callerLabel = "mobile";
                callerPhotoUri = null;
            }
            callerPhoneNumber = !TextUtils.isEmpty(formatted) ? formatted : "";
            callerSimLabel = resolvedSim;
            postCallerInfo();
        }

        if (TextUtils.isEmpty(rawNumber) || !PermissionHelper.hasReadContacts(appContext)) {
            hasResolvedLookup = true;
            return;
        }

        final String fallbackName = !TextUtils.isEmpty(cnapName)
                ? cnapName
                : (!TextUtils.isEmpty(formatted) ? formatted : "Unknown");
        lookupExecutor.execute(() -> {
            long resolvedContactId = -1L;
            String resolvedName = fallbackName;
            String resolvedLabel = "mobile";
            String resolvedPhoto = null;
            Uri lookupUri = Uri.withAppendedPath(
                    ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                    Uri.encode(rawNumber));
            String[] projection = {
                    ContactsContract.PhoneLookup._ID,
                    ContactsContract.PhoneLookup.DISPLAY_NAME,
                    ContactsContract.PhoneLookup.TYPE,
                    ContactsContract.PhoneLookup.LABEL,
                    ContactsContract.PhoneLookup.PHOTO_URI
            };
            try (Cursor cursor = appContext.getContentResolver().query(
                    lookupUri, projection, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    resolvedContactId = cursor.getLong(0);
                    String name = cursor.getString(1);
                    int type = cursor.getInt(2);
                    String customLabel = cursor.getString(3);
                    resolvedPhoto = cursor.getString(4);
                    if (!TextUtils.isEmpty(name)) {
                        resolvedName = name;
                    }
                    CharSequence typeLabel = ContactsContract.CommonDataKinds.Phone.getTypeLabel(
                            appContext.getResources(), type, customLabel);
                    if (!TextUtils.isEmpty(typeLabel)) {
                        resolvedLabel = typeLabel.toString().toLowerCase();
                    }
                }
            } catch (Exception ignored) {
            }

            callerCache.put(rawNumber, new CachedCaller(resolvedContactId, resolvedName, resolvedLabel, resolvedPhoto));
            if (call != currentCall) {
                return;
            }
            hasResolvedLookup = true;
            callerContactId = resolvedContactId;
            callerName = resolvedName;
            callerLabel = resolvedLabel;
            callerPhotoUri = resolvedPhoto;
            postCallerInfo();
        });
    }

    @NonNull
    private String resolveSimLabel(@NonNull Context context, @Nullable Call.Details details) {
        if (details == null) {
            return "";
        }
        PhoneAccountHandle accountHandle = details.getAccountHandle();
        if (accountHandle == null) {
            return "";
        }
        try {
            TelecomManager tm = context.getSystemService(TelecomManager.class);
            if (tm != null) {
                PhoneAccount account = tm.getPhoneAccount(accountHandle);
                if (account != null) {
                    if (!TextUtils.isEmpty(account.getLabel())) {
                        return account.getLabel().toString();
                    }
                    if (!TextUtils.isEmpty(account.getShortDescription())) {
                        return account.getShortDescription().toString();
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    @Nullable
    public AfterCallSummary consumePendingAfterCallSummary() {
        AfterCallSummary summary = pendingAfterCallSummary;
        pendingAfterCallSummary = null;
        return summary;
    }

    private void resetAfterCallTrackingForCall(@NonNull Call call) {
        Boolean wasConn = callWasConnectedMap.get(call);
        currentCallWasConnected = (wasConn != null && wasConn) || call.getState() == Call.STATE_ACTIVE;
        currentCallRejectedLocally = false;
        long recordedConnect = getEffectiveConnectTimeMillis(call);
        currentCallConnectTimeMs = recordedConnect > 0L ? recordedConnect : 0L;
        long creationMs = call.getDetails() != null ? call.getDetails().getCreationTimeMillis() : 0L;
        currentCallStartTimeMs = creationMs > 0L ? creationMs : System.currentTimeMillis();
        if (lastAfterCallDispatchedCall == call) {
            lastAfterCallDispatchedCall = null;
        }
    }

    private void prepareAndMaybeDispatchAfterCall(@NonNull Call call) {
        if (lastAfterCallDispatchedCall == call) {
            return;
        }
        lastAfterCallDispatchedCall = call;

        Context ctx = appContext;
        if (ctx == null || !com.example.iphonecontacts.util.ButtonStyleHelper.isAfterCallEnabled(ctx)) {
            return;
        }
        if (isConferenceCall(call)) {
            return;
        }

        Call.Details details = call.getDetails();
        Uri handle = details != null ? details.getHandle() : null;
        String rawNumber = handle != null && handle.getSchemeSpecificPart() != null
                ? handle.getSchemeSpecificPart().trim()
                : resolvedRawNumber;
        if (TextUtils.isEmpty(rawNumber)) {
            rawNumber = callerPhoneNumber;
        }
        if (!TextUtils.isEmpty(rawNumber)
                && BlockedNumbersRepository.getInstance(ctx).isNumberBlocked(rawNumber)) {
            return;
        }

        long nowMs = System.currentTimeMillis();
        long detailsConnect = details != null ? details.getConnectTimeMillis() : 0L;
        long effectiveConnect = detailsConnect > 0L ? detailsConnect : currentCallConnectTimeMs;
        boolean wasConnected = currentCallWasConnected || effectiveConnect > 0L;
        long durationSeconds = (wasConnected && effectiveConnect > 0L)
                ? Math.max(0L, (nowMs - effectiveConnect) / 1000L)
                : 0L;

        DisconnectCause cause = details != null ? details.getDisconnectCause() : null;
        String outcome;
        if (wasConnected) {
            outcome = AfterCallStateTracker.OUTCOME_COMPLETED;
        } else if (cause != null && cause.getCode() == DisconnectCause.MISSED) {
            outcome = AfterCallStateTracker.OUTCOME_MISSED;
        } else if (cause != null && cause.getCode() == DisconnectCause.REJECTED) {
            outcome = AfterCallStateTracker.OUTCOME_COMPLETED;
        } else {
            outcome = AfterCallStateTracker.resolveOutcomeFromCallState(
                    incomingCall, false, currentCallRejectedLocally);
        }

        String displayName = !TextUtils.isEmpty(callerName)
                ? callerName
                : (!TextUtils.isEmpty(rawNumber) ? PhoneFormatUtils.formatPhoneDisplay(rawNumber) : "");
        long callTimestamp = currentCallStartTimeMs > 0L ? currentCallStartTimeMs : nowMs;

        AfterCallStateTracker.markHandledByInCall(ctx, rawNumber, nowMs);

        AfterCallSummary summary = new AfterCallSummary(
                rawNumber,
                displayName,
                callerPhotoUri,
                callerContactId,
                durationSeconds,
                callTimestamp,
                outcome);

        if (listener != null) {
            pendingAfterCallSummary = summary;
        } else {
            pendingAfterCallSummary = null;
            AfterCallLauncher.launchAfterCall(
                    ctx,
                    summary.phoneNumber,
                    summary.callerName,
                    summary.photoUri,
                    summary.contactId,
                    summary.durationSeconds,
                    summary.timestampMillis,
                    summary.outcome);
        }
    }

    private void postCallerInfo() {
        mainHandler.post(() -> {
            if (listener != null) {
                listener.onCallerInfoResolved(
                        callerName,
                        callerLabel,
                        callerPhotoUri,
                        callerPhoneNumber,
                        callerSimLabel);
            }
            notifyCallStateObservers();
            syncNotificationIfServiceAttached();
        });
    }
}
