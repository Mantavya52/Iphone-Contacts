package com.example.iphonecontacts.call;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;

import androidx.annotation.NonNull;

/**
 * Listens to the accelerometer while an incoming call is ringing and silences the ringer
 * when the phone is flipped face down.
 */
public final class FlipToSilenceController implements SensorEventListener {

    private static final FlipToSilenceController INSTANCE = new FlipToSilenceController();
    private static final float FACE_DOWN_Z = -7.0f;
    private static final float FACE_UP_Z = 3.0f;

    private SensorManager sensorManager;
    private boolean listening = false;
    /** Only trigger on an actual flip: the phone must have been seen not face down first. */
    private boolean sawNotFaceDown = false;
    private Runnable onFlip;

    private FlipToSilenceController() {
    }

    @NonNull
    public static FlipToSilenceController getInstance() {
        return INSTANCE;
    }

    public synchronized void start(@NonNull Context context, @NonNull Runnable onFlip) {
        if (listening) {
            return;
        }
        SensorManager manager = (SensorManager) context.getApplicationContext()
                .getSystemService(Context.SENSOR_SERVICE);
        if (manager == null) {
            return;
        }
        Sensor accel = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (accel == null) {
            return;
        }
        this.sensorManager = manager;
        this.onFlip = onFlip;
        this.sawNotFaceDown = false;
        listening = manager.registerListener(this, accel, SensorManager.SENSOR_DELAY_NORMAL);
    }

    public synchronized void stop() {
        if (sensorManager != null) {
            sensorManager.unregisterListener(this);
        }
        listening = false;
        sensorManager = null;
        onFlip = null;
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        float z = event.values[2];
        Runnable action = null;
        synchronized (this) {
            if (!listening) {
                return;
            }
            if (z > FACE_UP_Z || (z > FACE_DOWN_Z && z < 0)) {
                sawNotFaceDown = true;
            }
            if (z < FACE_DOWN_Z && sawNotFaceDown) {
                action = onFlip;
            }
        }
        if (action != null) {
            stop();
            action.run();
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }
}
