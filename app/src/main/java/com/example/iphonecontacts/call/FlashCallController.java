package com.example.iphonecontacts.call;

import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.iphonecontacts.util.ButtonStyleHelper;

/**
 * Thread-safe singleton controller that blinks the device camera flashlight via
 * {@link CameraManager#setTorchMode(String, boolean)} while an incoming call is ringing
 * and unanswered.
 *
 * <p>All torch IPC calls are serialized on a single dedicated background {@link HandlerThread}
 * to avoid blocking the main thread, prevent duplicate blinking loops, and guarantee the
 * flashlight is turned OFF on call answer, rejection, disconnect, error, or service teardown.
 */
public final class FlashCallController {

    /** Blink half-period (300ms ON / 300ms OFF) to avoid excessive camera binder traffic. */
    private static final long BLINK_INTERVAL_MS = 300L;
    /** Secondary delayed torch-OFF safeguard for OEM HALs that drop back-to-back torch commands. */
    private static final long STOP_RECHECK_DELAY_MS = 120L;
    /** Post-stop verification window catching async HAL torch-ON callbacks after stopFlashing(). */
    private static final long POST_STOP_GUARD_WINDOW_MS = 1000L;

    private static final FlashCallController INSTANCE = new FlashCallController();

    private final Object lock = new Object();

    @Nullable
    private HandlerThread flashThread;
    @Nullable
    private Handler flashHandler;

    @Nullable
    private CameraManager activeCameraManager;
    @Nullable
    private String activeCameraId;
    @Nullable
    private CameraManager lastCameraManager;
    @Nullable
    private String lastCameraId;

    private boolean torchCallbackRegistered = false;
    private boolean isFlashing = false;
    private boolean isTorchOn = false;
    private long generation = 0L;
    private long enforceTorchOffUntilMs = 0L;

    private final CameraManager.TorchCallback torchCallback = new CameraManager.TorchCallback() {
        @Override
        public void onTorchModeUnavailable(@NonNull String cameraId) {
            boolean shouldStop;
            synchronized (lock) {
                shouldStop = isFlashing && cameraId.equals(activeCameraId);
            }
            if (shouldStop) {
                // Another application claimed the camera or the torch became unavailable.
                stopFlashing();
            }
        }

        @Override
        public void onTorchModeChanged(@NonNull String cameraId, boolean enabled) {
            final CameraManager cm;
            final Handler handler;
            synchronized (lock) {
                if (isFlashing || !enabled) {
                    return;
                }
                if (!cameraId.equals(lastCameraId) || lastCameraManager == null) {
                    return;
                }
                if (SystemClock.elapsedRealtime() > enforceTorchOffUntilMs) {
                    return;
                }
                cm = lastCameraManager;
                handler = flashHandler;
            }
            // A late HAL torch-ON commit landed after stopFlashing(); force it back OFF.
            if (handler != null) {
                handler.postAtFrontOfQueue(() -> turnOffSafely(cm, cameraId));
            } else {
                turnOffSafely(cm, cameraId);
            }
        }
    };

    private final Runnable blinkRunnable = new Runnable() {
        @Override
        public void run() {
            final CameraManager cm;
            final String cameraId;
            final long runGeneration;
            final boolean nextTorchState;
            final Handler handler;

            synchronized (lock) {
                if (!isFlashing || activeCameraManager == null || activeCameraId == null) {
                    return;
                }
                cm = activeCameraManager;
                cameraId = activeCameraId;
                runGeneration = generation;
                nextTorchState = !isTorchOn;
                handler = flashHandler;
            }

            try {
                cm.setTorchMode(cameraId, nextTorchState);
            } catch (CameraAccessException | SecurityException | IllegalArgumentException
                    | IllegalStateException e) {
                handleTorchError(cm, cameraId, runGeneration);
                return;
            }

            boolean scheduleNext = false;
            synchronized (lock) {
                if (isFlashing && generation == runGeneration && handler != null) {
                    isTorchOn = nextTorchState;
                    scheduleNext = true;
                }
            }

            if (scheduleNext) {
                handler.postDelayed(this, BLINK_INTERVAL_MS);
            } else {
                // Stopped concurrently while setTorchMode(true) was executing; ensure OFF.
                turnOffSafely(cm, cameraId);
            }
        }
    };

    private final Runnable cleanupPostStopRunnable = new Runnable() {
        @Override
        public void run() {
            final CameraManager cm;
            final boolean unregister;
            synchronized (lock) {
                if (isFlashing) {
                    return;
                }
                enforceTorchOffUntilMs = 0L;
                cm = lastCameraManager;
                unregister = torchCallbackRegistered;
                torchCallbackRegistered = false;
                lastCameraManager = null;
                lastCameraId = null;
            }
            if (cm != null && unregister) {
                try {
                    cm.unregisterTorchCallback(torchCallback);
                } catch (RuntimeException ignored) {
                }
            }
        }
    };

    private FlashCallController() {
    }

    @NonNull
    public static FlashCallController getInstance() {
        return INSTANCE;
    }

    /**
     * Starts blinking the device flashlight if flash alerts are active for the current ringer mode
     * (either Flash on Call is enabled, or Flash in Silent Mode Only is enabled while the device
     * is in silent/vibrate mode) and the device exposes usable flash hardware. Safe against
     * duplicate calls while already blinking.
     */
    public void startFlashing(@NonNull Context context) {
        Context appContext = context.getApplicationContext();
        if (!ButtonStyleHelper.shouldFlashOnCall(appContext)) {
            return;
        }
        if (!hasFlashHardware(appContext)) {
            return;
        }

        CameraManager manager = appContext.getSystemService(CameraManager.class);
        if (manager == null) {
            return;
        }

        synchronized (lock) {
            if (isFlashing) {
                return;
            }

            String cameraId = findFlashCameraId(manager);
            if (cameraId == null) {
                return;
            }

            Handler handler = ensureFlashHandlerLocked();
            handler.removeCallbacksAndMessages(null);

            if (torchCallbackRegistered && lastCameraManager != null && lastCameraManager != manager) {
                try {
                    lastCameraManager.unregisterTorchCallback(torchCallback);
                } catch (RuntimeException ignored) {
                }
                torchCallbackRegistered = false;
            }

            generation++;
            isFlashing = true;
            isTorchOn = false;
            enforceTorchOffUntilMs = 0L;
            activeCameraManager = manager;
            activeCameraId = cameraId;
            lastCameraManager = manager;
            lastCameraId = cameraId;

            if (!torchCallbackRegistered) {
                try {
                    manager.registerTorchCallback(torchCallback, handler);
                    torchCallbackRegistered = true;
                } catch (RuntimeException ignored) {
                    torchCallbackRegistered = false;
                }
            }

            handler.post(blinkRunnable);
        }
    }

    /**
     * Immediately stops any active flashlight blinking loop and guarantees the torch is
     * switched OFF (including delayed/callback verification against camera HAL races).
     */
    public void stopFlashing() {
        final CameraManager cm;
        final String cameraId;
        final Handler handler;
        final boolean hadSessionOrGuard;
        final long stopGeneration;

        synchronized (lock) {
            generation++;
            stopGeneration = generation;
            hadSessionOrGuard = isFlashing || activeCameraId != null || lastCameraId != null;
            isFlashing = false;
            isTorchOn = false;

            cm = activeCameraManager != null ? activeCameraManager : lastCameraManager;
            cameraId = activeCameraId != null ? activeCameraId : lastCameraId;

            activeCameraManager = null;
            activeCameraId = null;
            handler = flashHandler;
            if (handler != null) {
                handler.removeCallbacksAndMessages(null);
            }

            if (hadSessionOrGuard && cm != null && cameraId != null) {
                lastCameraManager = cm;
                lastCameraId = cameraId;
                enforceTorchOffUntilMs = SystemClock.elapsedRealtime() + POST_STOP_GUARD_WINDOW_MS;
                if (handler != null) {
                    handler.postAtFrontOfQueue(() -> turnOffIfStillStopped(cm, cameraId, stopGeneration));
                    handler.postDelayed(
                            () -> turnOffIfStillStopped(cm, cameraId, stopGeneration),
                            STOP_RECHECK_DELAY_MS);
                    handler.postDelayed(cleanupPostStopRunnable, POST_STOP_GUARD_WINDOW_MS);
                }
            } else {
                enforceTorchOffUntilMs = 0L;
            }
        }

        if (hadSessionOrGuard && cm != null && cameraId != null && handler == null) {
            turnOffSafely(cm, cameraId);
            cleanupPostStopRunnable.run();
        }
    }

    private void turnOffIfStillStopped(
            @NonNull CameraManager cm,
            @NonNull String cameraId,
            long stopGeneration) {
        synchronized (lock) {
            if (isFlashing || generation != stopGeneration) {
                return;
            }
        }
        turnOffSafely(cm, cameraId);
    }

    private void handleTorchError(
            @NonNull CameraManager cm,
            @NonNull String cameraId,
            long errorGeneration) {
        boolean shouldStop;
        synchronized (lock) {
            shouldStop = isFlashing && generation == errorGeneration;
        }
        if (shouldStop) {
            stopFlashing();
        } else {
            turnOffSafely(cm, cameraId);
        }
    }

    private void turnOffSafely(@NonNull CameraManager cm, @NonNull String cameraId) {
        try {
            cm.setTorchMode(cameraId, false);
        } catch (CameraAccessException | SecurityException | IllegalArgumentException
                | IllegalStateException ignored) {
        }
    }

    private boolean hasFlashHardware(@NonNull Context appContext) {
        PackageManager pm = appContext.getPackageManager();
        return pm != null && pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH);
    }

    @Nullable
    private String findFlashCameraId(@NonNull CameraManager manager) {
        String fallbackFlashId = null;
        try {
            String[] cameraIds = manager.getCameraIdList();
            for (String id : cameraIds) {
                CameraCharacteristics characteristics = manager.getCameraCharacteristics(id);
                Boolean flashAvailable = characteristics.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (!Boolean.TRUE.equals(flashAvailable)) {
                    continue;
                }
                Integer lensFacing = characteristics.get(CameraCharacteristics.LENS_FACING);
                if (lensFacing != null && lensFacing == CameraCharacteristics.LENS_FACING_BACK) {
                    return id;
                }
                if (fallbackFlashId == null) {
                    fallbackFlashId = id;
                }
            }
        } catch (CameraAccessException | SecurityException | IllegalArgumentException
                | IllegalStateException ignored) {
            return null;
        }
        return fallbackFlashId;
    }

    @NonNull
    private Handler ensureFlashHandlerLocked() {
        if (flashThread == null || !flashThread.isAlive()) {
            flashThread = new HandlerThread("FlashCallThread", Process.THREAD_PRIORITY_BACKGROUND);
            flashThread.start();
            flashHandler = new Handler(flashThread.getLooper());
        } else if (flashHandler == null) {
            flashHandler = new Handler(flashThread.getLooper());
        }
        return flashHandler;
    }
}
