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

        /** Only called when the direction shown is likely wrong ({@code isLow}), or right again after that. */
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
    private int magnetometerAccuracy = SensorManager.SENSOR_STATUS_ACCURACY_HIGH;// until it says otherwise
    private final DirectionCheck directionCheck = new DirectionCheck();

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
        directionCheck.restart();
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
     * up that is mostly sky, so it uses the direction the back of the phone faces instead. It goes from one to the other gradually:
     * they differ when the phone also leans to a side, and the heading would jump.
     */
    public static double headingDegrees(float[] screenToWorld) {
        double upright = Math.max(0, Math.min(1, (0.7 - Math.hypot(screenToWorld[1], screenToWorld[4])) / 0.4));// 0 flat to 1 held up
        double east = (1 - upright) * screenToWorld[1] - upright * screenToWorld[2];
        double north = (1 - upright) * screenToWorld[4] - upright * screenToWorld[5];
        return Math.toDegrees(Math.atan2(east, north));
    }

    /**
     * For a needle that turns to a new heading the short way around: the heading (which can go below 0 or above 360) nearest to
     * {@code current}. It starts from where the needle is, not from the heading before, so no error can add up and spin it.
     */
    public static float turnTo(float current, float degrees) {
        return current + ((degrees - current) % 360f + 540f) % 360f - 180f;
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
        double heading = headingDegrees(screenRotationMatrix);
        if (Double.isNaN(heading)) {// a bad reading would stay in the average
            return;
        }
        listener.onHeadingChanged((filtrate(heading) + declination + 360) % 360);
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event == null) {
            return;
        }
        int type = event.sensor.getType();
        if (type == Sensor.TYPE_MAGNETIC_FIELD) {
            magnetometerAccuracy = event.accuracy;
        }
        if (type == Sensor.TYPE_ROTATION_VECTOR) {
            SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values);
            updateOrientation();
            checkDirection(event.values.length > 4 ? event.values[4] : -1, event.timestamp);
        } else if (rotationVector == null) {
            if (type == Sensor.TYPE_ACCELEROMETER) {
                System.arraycopy(event.values, 0, accelerometerReading, 0, accelerometerReading.length);
            } else if (type == Sensor.TYPE_MAGNETIC_FIELD) {
                System.arraycopy(event.values, 0, magnetometerReading, 0, magnetometerReading.length);
            }
            if (SensorManager.getRotationMatrix(rotationMatrix, null, accelerometerReading, magnetometerReading)) {
                updateOrientation();
                checkDirection(-1, event.timestamp);
            }
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
        // read from each magnetometer event instead: Android doesn't always call this for the first accuracy
    }

    private void checkDirection(float errorRadians, long nanos) {
        if (directionCheck.update(isDirectionOff(errorRadians, magnetometerAccuracy), nanos)) {
            listener.onAccuracyChanged(directionCheck.isOff);
        }
    }

    /**
     * Whether the heading is likely wrong. Low accuracy alone doesn't mean that: phones report it until they are moved around, while
     * the heading is fine.
     *
     * @param errorRadians the rotation vector's own estimate of how far off its heading is; 0 or less if the phone doesn't give one
     */
    static boolean isDirectionOff(float errorRadians, int magnetometerAccuracy) {
        if (errorRadians > 0) {
            return Math.toDegrees(errorRadians) > 35 && magnetometerAccuracy <= SensorManager.SENSOR_STATUS_ACCURACY_LOW;
        }
        return magnetometerAccuracy <= SensorManager.SENSOR_STATUS_UNRELIABLE;
    }

    /** Waits until the direction has been wrong (or right again) for 2 seconds: the first readings are often bad for a moment. */
    static final class DirectionCheck {

        private static final long STEADY_NANOS = 2_000_000_000L;
        boolean isOff = false;
        private boolean isChanging = false;
        private long changingSince;

        void restart() {
            isChanging = false;
        }

        /** @return true if {@link #isOff} changed */
        boolean update(boolean isOffNow, long nanos) {
            if (isOffNow == isOff) {
                isChanging = false;
            } else if (!isChanging) {
                isChanging = true;
                changingSince = nanos;
            } else if (nanos - changingSince >= STEADY_NANOS) {
                isChanging = false;
                isOff = isOffNow;
                return true;
            }
            return false;
        }
    }
}
