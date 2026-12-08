package com.example.iphonecontacts.call;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.ContactsContract;
import android.telecom.Call;
import android.telecom.CallAudioState;
import android.telecom.InCallService;
import android.telecom.VideoProfile;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.iphonecontacts.util.PermissionHelper;
import com.example.iphonecontacts.util.PhoneFormatUtils;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Central Telecom call state holder bridging {@link PhoneInCallService} and
 * {@link com.example.iphonecontacts.ui.call.InCallActivity}.
 */
public final class CallManager {

    public interface CallListener {
        void onCallChanged(@Nullable Call call, int state);
        void onCallerInfoResolved(@NonNull String displayName, @NonNull String label, @Nullable String photoUri);
        void onAudioStateChanged(boolean isMuted, boolean isSpeakerOn);
    }

    private static final CallManager INSTANCE = new CallManager();

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService lookupExecutor = Executors.newSingleThreadExecutor();

    @Nullable
    private Context appContext;
    @Nullable
    private PhoneInCallService service;
    @Nullable
    private Call currentCall;
    @Nullable
    private CallListener listener;

    private String callerName = "";
    private String callerLabel = "mobile";
    @Nullable
    private String callerPhotoUri = null;
    private boolean muted = false;
    private boolean speakerOn = false;
    private boolean incomingCall = false;
    private boolean flashStoppedForCurrentCall = false;

    private final Call.Callback callCallback = new Call.Callback() {
        @Override
        public void onStateChanged(Call call, int state) {
            if (call == currentCall) {
                if (state == Call.STATE_RINGING) {
                    incomingCall = true;
                }
                if (state != Call.STATE_RINGING) {
                    flashStoppedForCurrentCall = true;
                    if (service != null) {
                        service.cancelIncomingNotification();
                    }
                }
                syncFlashForState(state);
                notifyCallChanged(call, state);
            }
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
                if (service != null) {
                    resolveCallerInfo(service.getApplicationContext(), call);
                }
            }
        }
    };

    private CallManager() {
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
            listener.onCallerInfoResolved(callerName, callerLabel, callerPhotoUri);
            listener.onAudioStateChanged(muted, speakerOn);
        }
    }

    public void onCallAdded(@NonNull Context context, @NonNull Call call) {
        this.appContext = context.getApplicationContext();
        if (currentCall != null && currentCall != call) {
            currentCall.unregisterCallback(callCallback);
            FlashCallController.getInstance().stopFlashing();
        }
        currentCall = call;
        incomingCall = resolveIsIncoming(call);
        flashStoppedForCurrentCall = call.getState() != Call.STATE_RINGING;
        call.registerCallback(callCallback);
        syncFlashForState(call.getState());
        resolveCallerInfo(this.appContext, call);
        notifyCallChanged(call, call.getState());
    }

    public void onCallRemoved(@NonNull Call call) {
        call.unregisterCallback(callCallback);
        if (currentCall == call) {
            currentCall = null;
            incomingCall = false;
            flashStoppedForCurrentCall = true;
            FlashCallController.getInstance().stopFlashing();
            notifyCallChanged(null, Call.STATE_DISCONNECTED);
        }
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

    public void rejectCall() {
        flashStoppedForCurrentCall = true;
        FlashCallController.getInstance().stopFlashing();
        if (currentCall == null) {
            return;
        }
        if (currentCall.getState() == Call.STATE_RINGING) {
            currentCall.reject(false, null);
        } else {
            currentCall.disconnect();
        }
    }

    public void rejectWithMessage(@NonNull String message) {
        flashStoppedForCurrentCall = true;
        FlashCallController.getInstance().stopFlashing();
        if (currentCall == null) {
            return;
        }
        if (currentCall.getState() == Call.STATE_RINGING) {
            currentCall.reject(true, message);
        } else {
            currentCall.disconnect();
        }
    }

    public void disconnectCall() {
        flashStoppedForCurrentCall = true;
        FlashCallController.getInstance().stopFlashing();
        if (currentCall != null) {
            if (currentCall.getState() == Call.STATE_RINGING) {
                currentCall.reject(false, null);
            } else {
                currentCall.disconnect();
            }
        }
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

    private void syncFlashForState(int state) {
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
        });
    }

    private void resolveCallerInfo(@NonNull Context appContext, @NonNull Call call) {
        Call.Details details = call.getDetails();
        Uri handle = details != null ? details.getHandle() : null;
        String rawNumber = handle != null ? handle.getSchemeSpecificPart() : "";
        String cnapName = details != null ? details.getCallerDisplayName() : "";

        String formatted = PhoneFormatUtils.formatPhoneDisplay(rawNumber);
        callerName = !TextUtils.isEmpty(cnapName)
                ? cnapName
                : (!TextUtils.isEmpty(formatted) ? formatted : "Unknown");
        callerLabel = "mobile";
        callerPhotoUri = null;
        postCallerInfo();

        if (TextUtils.isEmpty(rawNumber) || !PermissionHelper.hasReadContacts(appContext)) {
            return;
        }

        lookupExecutor.execute(() -> {
            String resolvedName = callerName;
            String resolvedLabel = callerLabel;
            String resolvedPhoto = null;
            Uri lookupUri = Uri.withAppendedPath(
                    ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                    Uri.encode(rawNumber));
            String[] projection = {
                    ContactsContract.PhoneLookup.DISPLAY_NAME,
                    ContactsContract.PhoneLookup.TYPE,
                    ContactsContract.PhoneLookup.LABEL,
                    ContactsContract.PhoneLookup.PHOTO_URI
            };
            try (Cursor cursor = appContext.getContentResolver().query(
                    lookupUri, projection, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    String name = cursor.getString(0);
                    int type = cursor.getInt(1);
                    String customLabel = cursor.getString(2);
                    resolvedPhoto = cursor.getString(3);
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

            callerName = resolvedName;
            callerLabel = resolvedLabel;
            callerPhotoUri = resolvedPhoto;
            postCallerInfo();
        });
    }

    private void postCallerInfo() {
        mainHandler.post(() -> {
            if (listener != null) {
                listener.onCallerInfoResolved(callerName, callerLabel, callerPhotoUri);
            }
        });
    }
}
