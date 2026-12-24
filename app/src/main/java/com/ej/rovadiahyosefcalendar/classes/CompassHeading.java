package com.ej.rovadiahyosefcalendar.classes;

import android.content.Context;
import android.hardware.GeomagneticField;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import java.util.LinkedList;

/**
 * Where the phone points, in degrees clockwise from true north. For the Jerusalem direction map and the siddur's compass.
 * Listens to the sensors between {@link #start()} and {@link #stop()}.
 */
public class CompassHeading implements SensorEventListener {

    public interface Listener {
        /** @param degrees clockwise from true north, 0 to 360 */
        void onHeadingChanged(float degrees);

        /** Only called when the compass's accuracy gets low, or better again. */
        void onAccuracyChanged(boolean isLow);
    }

    private final Context context;
    private final Listener listener;
    private final SensorManager sensorManager;
    private final Sensor rotationVector;
    private final Sensor accelerometer;
    private final Sensor magnetometer;
    private final float declination;
    private final float[] accelerometerReading = new float[3];
    private final float[] magnetometerReading = new float[3];
    private final float[] rotationMatrix = new float[9];
    private final float[] screenRotationMatrix = new float[9];
    private final LinkedList<Double> m_window = new LinkedList<>();
    private boolean isAccuracyLow = false;

    /**
     * @param context   the activity, for the way its screen is turned
     * @param latitude  with the longitude, for how far true north is from magnetic north there. Both 0 if not known: no correction
     */
    public CompassHeading(@NonNull Context context, double latitude, double longitude, @NonNull Listener listener) {
        this.context = context;
        this.listener = listener;
        sensorManager = (SensorManager) context.getSystemService(Context.SENSOR_SERVICE);
        rotationVector = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        magnetometer = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD);
        declination = latitude == 0.0 && longitude == 0.0 ? 0f
                : new GeomagneticField((float) latitude, (float) longitude, 0f, System.currentTimeMillis()).getDeclination();
    }

    /** Whether this device has the sensors for a compass. */
    public boolean isAvailable() {
        return rotationVector != null || (accelerometer != null && magnetometer != null);
    }

    public void start() {
        m_window.clear();// not averaged with where the phone pointed before
        // The fused rotation vector stays steady when the phone is tilted; the raw sensors are only a fallback
        if (rotationVector != null) {
            sensorManager.registerListener(this, rotationVector, SensorManager.SENSOR_DELAY_GAME);
        } else if (accelerometer != null) {
            sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_UI);
        }
        if (magnetometer != null) {// also registered with the rotation vector, for its calibration (accuracy) updates
            sensorManager.registerListener(this, magnetometer, SensorManager.SENSOR_DELAY_UI);
        }
    }

    public void stop() {
        sensorManager.unregisterListener(this);
    }

    private float filtrate(Double value) {//Credit to Rafael Sheink
        m_window.add(value);
        if (m_window.size() > (rotationVector != null ? 10 : 50)) {// about 0.2 s of the already smoothed rotation vector (50 a second), or 1.7 s of the noisier raw sensors
            m_window.remove();
        }

        double sumx = 0.0;
        double sumy = 0.0;
        Object[] arr = m_window.toArray();
        for (Object anArr : arr) {
            if (anArr instanceof Double) {
                sumx += Math.cos((Double) anArr / 360 * (2 * Math.PI));
                sumy += Math.sin((Double) anArr / 360 * (2 * Math.PI));
            }
        }

        double avgx = sumx / m_window.size();
        double avgy = sumy / m_window.size();

        double temp = Math.atan2(avgy, avgx) / (2 * Math.PI) * 360;
        if (temp == 0.0) {
            return 0.0f;
        }

        if (temp > 0) {
            return (float) temp;
        } else {
            return (((float) temp) + 360) % 360;
        }
    }

    /**
     * The magnetic heading (degrees clockwise from north, -180 to 180) the phone points to, from a screen-to-world rotation
     * matrix (east, north, up). That is where the top of the screen points, flattened onto the ground. When the phone is held
     * up that is mostly sky, so it uses the direction the back of the phone faces instead; the two agree in between.
     */
    public static double headingDegrees(float[] screenToWorld) {
        double east = screenToWorld[1];
        double north = screenToWorld[4];
        if (Math.hypot(east, north) < 0.5) {
            east = -screenToWorld[2];
            north = -screenToWorld[5];
        }
        return Math.toDegrees(Math.atan2(east, north));
    }

    /** Turns {@link #rotationMatrix} (phone to world) into the heading, and tells the listener. */
    private void updateOrientation() {
        // Measure in the screen's frame, so the heading is still right when the phone is turned sideways
        int axisX, axisY;
        switch (ContextCompat.getDisplayOrDefault(context).getRotation()) {
            case Surface.ROTATION_90 -> { axisX = SensorManager.AXIS_Y; axisY = SensorManager.AXIS_MINUS_X; }
            case Surface.ROTATION_180 -> { axisX = SensorManager.AXIS_MINUS_X; axisY = SensorManager.AXIS_MINUS_Y; }
            case Surface.ROTATION_270 -> { axisX = SensorManager.AXIS_MINUS_Y; axisY = SensorManager.AXIS_X; }
            default -> { axisX = SensorManager.AXIS_X; axisY = SensorManager.AXIS_Y; }
        }
        SensorManager.remapCoordinateSystem(rotationMatrix, axisX, axisY, screenRotationMatrix);
        listener.onHeadingChanged((filtrate(headingDegrees(screenRotationMatrix)) + declination + 360) % 360);
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event == null) {
            return;
        }
        int type = event.sensor.getType();
        if (type == Sensor.TYPE_ROTATION_VECTOR) {
            SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values);
            updateOrientation();
        } else if (rotationVector == null) {
            if (type == Sensor.TYPE_ACCELEROMETER) {
                System.arraycopy(event.values, 0, accelerometerReading, 0, accelerometerReading.length);
            } else if (type == Sensor.TYPE_MAGNETIC_FIELD) {
                System.arraycopy(event.values, 0, magnetometerReading, 0, magnetometerReading.length);
            }
            if (SensorManager.getRotationMatrix(rotationMatrix, null, accelerometerReading, magnetometerReading)) {
                updateOrientation();
            }
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
        int type = sensor.getType();
        if (type != Sensor.TYPE_MAGNETIC_FIELD && type != Sensor.TYPE_ROTATION_VECTOR) {
            return;// only the compass's accuracy matters for the direction
        }
        boolean isLow = accuracy == SensorManager.SENSOR_STATUS_UNRELIABLE || accuracy == SensorManager.SENSOR_STATUS_ACCURACY_LOW;
        if (isLow == isAccuracyLow) {
            return;// only speak up when it gets worse, or better again
        }
        isAccuracyLow = isLow;
        listener.onAccuracyChanged(isLow);
    }
}
