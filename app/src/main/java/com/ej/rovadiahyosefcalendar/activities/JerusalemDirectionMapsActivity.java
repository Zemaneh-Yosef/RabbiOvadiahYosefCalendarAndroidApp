package com.ej.rovadiahyosefcalendar.activities;

import static android.hardware.SensorManager.SENSOR_STATUS_UNRELIABLE;
import static com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity.SHARED_PREF;
import static com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity.sLatitude;
import static com.ej.rovadiahyosefcalendar.activities.MainFragmentManagerActivity.sLongitude;

import android.annotation.SuppressLint;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.hardware.GeomagneticField;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;
import android.view.HapticFeedbackConstants;
import android.view.Surface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.appcompat.widget.TooltipCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.OneShotPreDrawListener;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.ej.rovadiahyosefcalendar.R;
import com.ej.rovadiahyosefcalendar.databinding.ActivityJerusalemDirectionMapsBinding;
import com.google.android.gms.maps.CameraUpdate;
import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.OnMapReadyCallback;
import com.google.android.gms.maps.Projection;
import com.google.android.gms.maps.SupportMapFragment;
import com.google.android.gms.maps.model.BitmapDescriptor;
import com.google.android.gms.maps.model.BitmapDescriptorFactory;
import com.google.android.gms.maps.model.CameraPosition;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.LatLngBounds;
import com.google.android.gms.maps.model.MapColorScheme;
import com.google.android.gms.maps.model.Marker;
import com.google.android.gms.maps.model.MarkerOptions;
import com.google.android.gms.maps.model.Polyline;
import com.google.android.gms.maps.model.PolylineOptions;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.maps.android.SphericalUtil;
import com.kosherjava.zmanim.util.GeoLocation;

import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;

import uk.co.deanwild.materialshowcaseview.MaterialShowcaseSequence;
import uk.co.deanwild.materialshowcaseview.MaterialShowcaseView;
import uk.co.deanwild.materialshowcaseview.target.Target;

public class JerusalemDirectionMapsActivity extends AppCompatActivity implements OnMapReadyCallback, SensorEventListener {

    private static final String PREF_SHOW_WALKTHROUGH = "showJerusalemDirectionWalkthrough";
    private static final String PREF_COMPASS_VIEW = "jerusalemDirectionCompassView";

    private SensorManager sensorManager;
    private Sensor rotationVector;
    private Sensor accelerometer;
    private Sensor magnetometer;
    private final float[] accelerometerReading = new float[3];
    private final float[] magnetometerReading = new float[3];
    private final float[] rotationMatrix = new float[9];
    private final float[] screenRotationMatrix = new float[9];
    private final LinkedList<Double> m_window = new LinkedList<>();
    private float smoothedAzimuthDegrees = 0.0f;
    private float declination;
    private Marker triMarker;
    private Marker deviceDot;// where the phone's GPS says it is, which can differ from the location chosen in the app
    private LocationManager locationManager;
    private final LocationListener deviceLocationListener = this::showDeviceLocation;
    private final LatLng jer = new LatLng(31.778015, 35.235413);
    private LatLng currentLocation;
    private double jerusalemBearing;
    private boolean isTriGreen = false;
    private boolean isCompassAccuracyLow = false;
    private boolean isCompassView;// the map turns with the phone, with the user near the bottom; otherwise north stays up
    private boolean isZooming = false;// by the zoom buttons
    private final List<MaterialShowcaseView> walkthroughSteps = new ArrayList<>();
    private ActivityJerusalemDirectionMapsBinding binding;
    private GoogleMap map;
    private int shownTurnDegrees = Integer.MIN_VALUE;// what the instruction bar says now, so it is only redrawn when that changes
    private boolean walkthroughChecked = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        double latitude = sLatitude;
        double longitude = sLongitude;
        if (latitude == 0.0 && longitude == 0.0) {// the static location is gone if Android closed the app in the background
            SharedPreferences sharedPreferences = getSharedPreferences(SHARED_PREF, MODE_PRIVATE);
            latitude = Double.longBitsToDouble(sharedPreferences.getLong("Lat", 0));
            longitude = Double.longBitsToDouble(sharedPreferences.getLong("Long", 0));
        }
        if (latitude == 0.0 && longitude == 0.0) {
            Toast.makeText(this, R.string.no_location_has_been_set, Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        currentLocation = new LatLng(latitude, longitude);
        // Specifically use the Rhumb Line method as instructed by Rav Elbaz as Rabbi Ovadia would always pray eastward when traveling
        jerusalemBearing = new GeoLocation("", latitude, longitude, null)// the time zone does not matter
                .getRhumbLineBearing(new GeoLocation("", jer.latitude, jer.longitude, null));

        EdgeToEdge.enable(this);

        binding = ActivityJerusalemDirectionMapsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        MaterialToolbar materialToolbar = findViewById(R.id.topAppBar);
        materialToolbar.setNavigationIcon(AppCompatResources.getDrawable(this, R.drawable.baseline_arrow_back_24));
        materialToolbar.setNavigationOnClickListener(v -> finish());
        materialToolbar.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == R.id.help) {
                new MaterialAlertDialogBuilder(this)
                        .setTitle(getString(R.string.help))
                        .setPositiveButton(R.string.ok, (dialog, which) -> dialog.dismiss())
                        .setNeutralButton(R.string.show_me_how, (dialog, which) -> showWalkthrough())
                        .setMessage(R.string.jer_dir_help_text)
                        .show();
                return true;
            } else if (item.getItemId() == android.R.id.home) {
                getOnBackPressedDispatcher().onBackPressed();
            }
            return false;
        });

        isCompassView = getSharedPreferences(SHARED_PREF, MODE_PRIVATE).getBoolean(PREF_COMPASS_VIEW, false);
        updateViewButton();
        binding.northButton.setOnClickListener(v -> {
            isCompassView = !isCompassView;
            getSharedPreferences(SHARED_PREF, MODE_PRIVATE).edit().putBoolean(PREF_COMPASS_VIEW, isCompassView).apply();
            updateViewButton();
            showMapView();
        });

        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        rotationVector = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        magnetometer = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD);
        if (rotationVector == null && (accelerometer == null || magnetometer == null)) {
            Snackbar.make(findViewById(R.id.map), R.string.no_sensor_found, Snackbar.LENGTH_INDEFINITE).setAnchorView(binding.jerDirInstruction).show();
        }
        declination = new GeomagneticField((float) currentLocation.latitude, (float) currentLocation.longitude, 0f, System.currentTimeMillis()).getDeclination();

        // Obtain the SupportMapFragment and get notified when the map is ready to be used.
        SupportMapFragment mapFragment = (SupportMapFragment) getSupportFragmentManager().findFragmentById(R.id.map);
        if (mapFragment != null) {
            mapFragment.getMapAsync(this);
        }

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.map), (v, windowInsets) -> {
            Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) v.getLayoutParams();
            mlp.leftMargin = insets.left;
            mlp.rightMargin = insets.right;
            v.setLayoutParams(mlp);
            return windowInsets;// not consumed: before Android 11 that would also keep them from the instruction bar below
        });
        int barPadding = binding.jerDirInstruction.getPaddingTop();
        ViewCompat.setOnApplyWindowInsetsListener(binding.jerDirInstruction, (v, windowInsets) -> {
            Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(barPadding + insets.left, barPadding, barPadding + insets.right, barPadding + insets.bottom);
            return windowInsets;
        });

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                finish();
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        // The fused rotation vector stays steady when the phone is tilted; the raw sensors are only a fallback
        if (rotationVector != null) {
            sensorManager.registerListener(this, rotationVector, SensorManager.SENSOR_DELAY_GAME);
        } else if (accelerometer != null) {
            sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_UI);
        }
        startDeviceLocation();
        if (magnetometer != null) {// also registered with the rotation vector, for its calibration (accuracy) updates
            sensorManager.registerListener(this, magnetometer, SensorManager.SENSOR_DELAY_UI);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        sensorManager.unregisterListener(this);
        if (locationManager != null) {
            locationManager.removeUpdates(deviceLocationListener);
        }
    }

    /**
     * Manipulates the map once available.
     * This callback is triggered when the map is ready to be used.
     * If Google Play services is not installed on the device, the user will be prompted to install
     * it inside the SupportMapFragment. This method will only be triggered once the user has
     * installed Google Play services and returned to the app.
     */
    @SuppressLint("PotentialBehaviorOverride")
    @Override
    public void onMapReady(@NonNull GoogleMap googleMap) {
        map = googleMap;
        googleMap.setMapColorScheme(MapColorScheme.FOLLOW_SYSTEM);

        googleMap.setMapType(GoogleMap.MAP_TYPE_NORMAL);

        googleMap.getUiSettings().setCompassEnabled(false);
        googleMap.getUiSettings().setAllGesturesEnabled(false);
        googleMap.getUiSettings().setMapToolbarEnabled(false);
        googleMap.getUiSettings().setMyLocationButtonEnabled(false);
        googleMap.getUiSettings().setZoomControlsEnabled(true);

        googleMap.moveCamera(CameraUpdateFactory.newLatLng(jer));

        Marker markerJerusalem = googleMap.addMarker(
                new MarkerOptions().flat(false)
                        .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_GREEN))
                        .position(jer)
                        .title(getString(R.string.holy_of_holies))
                        .draggable(false)
        );

        if (markerJerusalem != null) {
            markerJerusalem.showInfoWindow();
        }

        googleMap.setOnMapClickListener(
                latLng -> {
                    if (markerJerusalem != null) {
                        markerJerusalem.showInfoWindow();
                    }
                }
        );

        googleMap.setOnMarkerClickListener(marker -> {
            if (markerJerusalem != null) {
                markerJerusalem.showInfoWindow();
            }
            return true;
        });

        Polyline polyline = googleMap.addPolyline(new PolylineOptions().width(10f).color(MaterialColors.getColor(this, R.attr.colorPrimary, Color.BLUE)));
        ArrayList<LatLng> points = new ArrayList<>();
        points.add(currentLocation);
        points.add(jer);
        polyline.setPoints(points);
        //polyline.setGeodesic(true);// If we want to add the Great Circle method

        triMarker = googleMap.addMarker(
                new MarkerOptions().flat(false)
                        .position(new LatLng(0.0, 0.0))
                        .icon(BitmapDescriptorFactory.fromResource(isTriGreen ? R.drawable.trigreen : R.drawable.tri))
                        .draggable(false));

        // Our own small dot instead of Google's "my location" one, which hides the triangle and draws a second compass beam
        startDeviceLocation();

        if (triMarker != null) {
            triMarker.setPosition(currentLocation);
        }

        showMapView();

        googleMap.setOnCameraMoveStartedListener(reason -> isZooming = reason == GoogleMap.OnCameraMoveStartedListener.REASON_API_ANIMATION);
        googleMap.setOnCameraIdleListener(() -> {
            if (isZooming) {// the zoom buttons zoom around the middle of the map, so move back to the current location
                isZooming = false;
                googleMap.moveCamera(CameraUpdateFactory.newLatLng(currentLocation));
            }
            updateJerusalemEdgeLabel();
            if (!walkthroughChecked) {// once the map has settled, so the arrow and the line are where the walkthrough points
                walkthroughChecked = true;
                SharedPreferences sharedPreferences = getSharedPreferences(SHARED_PREF, MODE_PRIVATE);
                if (sharedPreferences.getBoolean(PREF_SHOW_WALKTHROUGH, true)) {
                    sharedPreferences.edit().putBoolean(PREF_SHOW_WALKTHROUGH, false).apply();
                    showWalkthrough();
                }
            }
        });
        googleMap.setOnCameraMoveListener(this::updateJerusalemEdgeLabel);
    }

    /** Places the camera for the chosen view: north up, or turned the way the phone points with the user near the bottom. */
    private void showMapView() {
        if (map == null) {
            return;// onMapReady calls this again
        }
        if (binding.map.getHeight() == 0) {// the map can be ready before the screen is laid out
            OneShotPreDrawListener.add(binding.map, this::showMapView);
            return;
        }
        isZooming = false;
        int height = getResources().getDisplayMetrics().heightPixels;
        int width = getResources().getDisplayMetrics().widthPixels;
        map.setPadding(width / 10, height / 10, width / 10, height / 10);

        LatLngBounds bounds;
        if (SphericalUtil.computeDistanceBetween(currentLocation, jer) > 9500000.0 / 2) {// too far to show both
            bounds = new LatLngBounds(SphericalUtil.computeOffset(currentLocation, 9500000.0 / 100, 225.0),
                    SphericalUtil.computeOffset(currentLocation, 9500000.0 / 100, 45.0));
        } else {
            bounds = new LatLngBounds(currentLocation, currentLocation).including(jer);
        }
        CameraUpdate northUp = CameraUpdateFactory.newLatLngBounds(bounds, 0);
        if (isCompassView) {
            map.moveCamera(northUp);// for its zoom
            // The camera's target is shown in the middle of what the padding leaves: a strip a fifth of the way up, tall enough for the zoom buttons
            int mapHeight = binding.map.getHeight();
            int strip = Math.round(100 * getResources().getDisplayMetrics().density);
            int bottom = Math.max(0, mapHeight / 5 - strip / 2);
            map.setPadding(width / 10, Math.max(0, mapHeight - bottom - strip), width / 10, bottom);
            map.moveCamera(CameraUpdateFactory.newCameraPosition(
                    new CameraPosition(currentLocation, map.getCameraPosition().zoom, 0, smoothedAzimuthDegrees)));
        } else {
            map.animateCamera(northUp);
        }
        showHeading();
    }

    /** Turns the triangle the way the phone points or, in the compass view, turns the map and the north button around it. */
    private void showHeading() {
        if (map == null || triMarker == null) {
            return;
        }
        triMarker.setRotation(isCompassView ? 0 : smoothedAzimuthDegrees);
        CameraPosition camera = map.getCameraPosition();
        if (isCompassView && !isZooming && !isWalkthroughShowing()// turning the map would stop the zoom, or move what the walkthrough points to
                && Math.abs(turnDegrees(camera.bearing, smoothedAzimuthDegrees)) >= 0.3) {// not for every tremor of the hand
            camera = new CameraPosition(currentLocation, camera.zoom, 0, smoothedAzimuthDegrees);
            map.moveCamera(CameraUpdateFactory.newCameraPosition(camera));
        }
        binding.northButton.setRotation(isCompassView ? -camera.bearing : 0);
    }

    /** Says what the north button does now. */
    private void updateViewButton() {
        String text = getString(isCompassView ? R.string.jer_dir_switch_to_north_up : R.string.jer_dir_switch_to_compass);
        binding.northButton.setContentDescription(text);
        TooltipCompat.setTooltipText(binding.northButton, text);
    }

    /** Shows the phone's own location as a small dot, if the app may read it. Nothing is shown without the permission. */
    @SuppressLint("MissingPermission")// getProviders only returns the providers we have permission for
    private void startDeviceLocation() {
        if (map == null) {
            return;// onMapReady calls this again
        }
        locationManager = getSystemService(LocationManager.class);
        for (String provider : locationManager.getProviders(true)) {
            if (provider.equals(LocationManager.PASSIVE_PROVIDER)) {
                continue;
            }
            Location lastKnown = locationManager.getLastKnownLocation(provider);
            if (lastKnown != null && deviceDot == null) {
                showDeviceLocation(lastKnown);
            }
            locationManager.requestLocationUpdates(provider, 5000, 5, deviceLocationListener, Looper.getMainLooper());
        }
    }

    private void showDeviceLocation(@NonNull Location location) {
        if (map == null) {
            return;
        }
        LatLng position = new LatLng(location.getLatitude(), location.getLongitude());
        if (deviceDot == null) {
            deviceDot = map.addMarker(new MarkerOptions()
                    .position(position)
                    .icon(deviceDotIcon())
                    .anchor(0.5f, 0.5f)
                    .flat(true)
                    .zIndex(1));// above the triangle, so it still shows when both are in the same place
        } else {
            deviceDot.setPosition(position);
        }
    }

    private BitmapDescriptor deviceDotIcon() {
        int size = Math.round(12 * getResources().getDisplayMetrics().density);
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.WHITE);
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint);
        paint.setColor(0xFF4285F4);// the blue of Google's own location dot
        canvas.drawCircle(size / 2f, size / 2f, size / 2f - size / 6f, paint);
        return BitmapDescriptorFactory.fromBitmap(bitmap);
    }

    /**
     * When the Kodesh HaKodashim is off the screen (it usually is, since the map shows the area around the user), writes its name
     * along the line, just above it and close to where it leaves the screen, so it is clear what the line points to.
     */
    private void updateJerusalemEdgeLabel() {
        View mapView = binding.map;
        TextView label = binding.jerusalemEdgeLabel;
        if (map == null || mapView.getWidth() == 0) {
            return;
        }
        Projection projection = map.getProjection();
        Point you = projection.toScreenLocation(currentLocation);
        Point jerusalem = projection.toScreenLocation(jer);
        float margin = 8 * getResources().getDisplayMetrics().density;
        float minX = margin, maxX = mapView.getWidth() - margin;
        float minY = margin, maxY = mapView.getHeight() - margin;
        if (jerusalem.x >= minX && jerusalem.x <= maxX && jerusalem.y >= minY && jerusalem.y <= maxY) {
            label.setVisibility(View.GONE);// it is on the screen, with its own marker
            return;
        }
        float dx = jerusalem.x - you.x, dy = jerusalem.y - you.y;
        float length = (float) Math.hypot(dx, dy);
        if (length == 0) {
            return;
        }
        // How far along the line (0 = you, 1 = Jerusalem) it reaches the edge
        float t = 1;
        if (dx > 0) t = Math.min(t, (maxX - you.x) / dx);
        if (dx < 0) t = Math.min(t, (minX - you.x) / dx);
        if (dy > 0) t = Math.min(t, (maxY - you.y) / dy);
        if (dy < 0) t = Math.min(t, (minY - you.y) / dy);
        t = Math.max(t, 0);
        float ux = dx / length, uy = dy / length;
        // The label's middle: back from the edge by half its width, then up off the line by half its height
        float back = label.getWidth() / 2f;
        float up = label.getHeight() / 2f;
        float angle = (float) Math.toDegrees(Math.atan2(dy, dx));
        // Turned around to keep the text upright, so the arrow goes on its left. Facing Jerusalem in the compass view, the line
        // goes straight up: there it only turns around well past that, or it would keep jumping from side to side
        int slack = !isCompassView ? 0 : Boolean.TRUE.equals(label.getTag()) ? -15 : 15;
        boolean flipped = Math.abs(angle) > 90 + slack;
        float nx = flipped ? -uy : uy, ny = flipped ? ux : -ux;// at right angles to the line, on the side above the text
        float x = you.x + t * dx - ux * back + nx * up;
        float y = you.y + t * dy - uy * back + ny * up;
        label.setRotation(flipped ? angle + 180 : angle);
        if (!Boolean.valueOf(flipped).equals(label.getTag())) {
            label.setTag(flipped);
            Drawable arrow = AppCompatResources.getDrawable(this, flipped ? R.drawable.baseline_arrow_back_24 : R.drawable.baseline_arrow_forward_24);
            if (arrow != null) {
                int size = Math.round(16 * getResources().getDisplayMetrics().density);
                arrow.setBounds(0, 0, size, size);
                arrow.setAutoMirrored(false);// it points along the line, whatever the language
            }
            label.setCompoundDrawables(flipped ? arrow : null, null, flipped ? null : arrow, null);
            label.post(this::updateJerusalemEdgeLabel);// its width changed
        }
        label.setX(mapView.getLeft() + x - label.getWidth() / 2f);
        label.setY(mapView.getTop() + y - label.getHeight() / 2f);
        if (label.getVisibility() != View.VISIBLE) {
            label.setVisibility(View.VISIBLE);
            label.post(this::updateJerusalemEdgeLabel);// again once it is measured, to place it by its size
        }
    }

    /** Five steps: the triangle, the line, the instruction bar, the north button, and calibrating the compass. Shown once on the first visit, and again from the help dialog. */
    private void showWalkthrough() {
        if (map == null || isFinishing()) {
            return;
        }
        walkthroughSteps.clear();
        int radius = (int) (48 * getResources().getDisplayMetrics().density);
        MaterialShowcaseSequence sequence = new MaterialShowcaseSequence(this);// no ShowcaseConfig: it would make every step a circle
        sequence.addSequenceItem(walkthroughStep(mapTarget(currentLocation, radius), R.string.showcase_jer_arrow, R.string.next));
        sequence.addSequenceItem(walkthroughStep(binding.jerusalemEdgeLabel.getVisibility() == View.VISIBLE
                        ? viewTarget(binding.jerusalemEdgeLabel)
                        : mapTarget(jer, radius),
                R.string.showcase_jer_line, R.string.next));
        sequence.addSequenceItem(walkthroughStep(viewTarget(binding.jerDirInstruction), R.string.showcase_jer_bar, R.string.next));
        sequence.addSequenceItem(walkthroughStep(viewTarget(binding.northButton), R.string.showcase_jer_view, R.string.next));
        sequence.addSequenceItem(walkthroughStep(mapTarget(currentLocation, radius), R.string.showcase_jer_calibrate, R.string.got_it));
        sequence.start();
    }

    private MaterialShowcaseView walkthroughStep(Target target, int text, int dismissText) {
        MaterialShowcaseView.Builder builder = new MaterialShowcaseView.Builder(this)
                .setTarget(binding.jerDirInstruction)// replaced below; the builder needs a view
                .setContentText(getString(text))
                .setDismissText(getString(dismissText))
                .setMaskColour(0xE6000000)
                .setDelay(200);
        if (text == R.string.showcase_jer_bar || text == R.string.showcase_jer_line) {// a strip across the screen
            builder.withRectangleShape(true);
        } else {
            builder.withCircleShape();
        }
        MaterialShowcaseView step = builder.build();
        step.setTarget(target);
        walkthroughSteps.add(step);
        return step;
    }

    private boolean isWalkthroughShowing() {
        for (MaterialShowcaseView step : walkthroughSteps) {
            if (step.isAttachedToWindow()) {
                return true;
            }
        }
        return false;
    }

    /** A view where it shows on the screen, turned or not (the library's ViewTarget misses one that is turned). */
    private static Target viewTarget(View view) {
        return new Target() {
            @Override
            public Point getPoint() {
                Rect bounds = getBounds();
                return new Point(bounds.centerX(), bounds.centerY());
            }

            @Override
            public Rect getBounds() {
                Rect bounds = new Rect();
                view.getGlobalVisibleRect(bounds);
                return bounds;
            }
        };
    }

    /** A circle around a place on the map, in window coordinates. */
    private Target mapTarget(LatLng latLng, int radius) {
        return new Target() {
            @Override
            public Point getPoint() {
                Point onMap = map.getProjection().toScreenLocation(latLng);
                int[] mapInWindow = new int[2];
                binding.map.getLocationInWindow(mapInWindow);
                return new Point(mapInWindow[0] + onMap.x, mapInWindow[1] + onMap.y);
            }

            @Override
            public Rect getBounds() {
                Point center = getPoint();
                return new Rect(center.x - radius, center.y - radius, center.x + radius, center.y + radius);
            }
        };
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
    static double headingDegrees(float[] screenToWorld) {
        double east = screenToWorld[1];
        double north = screenToWorld[4];
        if (Math.hypot(east, north) < 0.5) {
            east = -screenToWorld[2];
            north = -screenToWorld[5];
        }
        return Math.toDegrees(Math.atan2(east, north));
    }

    /** Turns {@link #rotationMatrix} (phone to world) into the compass heading the arrow shows. */
    private void updateOrientation() {
        // Measure in the screen's frame, so the heading is still right when the phone is turned sideways
        int axisX, axisY;
        switch (ContextCompat.getDisplayOrDefault(this).getRotation()) {
            case Surface.ROTATION_90 -> { axisX = SensorManager.AXIS_Y; axisY = SensorManager.AXIS_MINUS_X; }
            case Surface.ROTATION_180 -> { axisX = SensorManager.AXIS_MINUS_X; axisY = SensorManager.AXIS_MINUS_Y; }
            case Surface.ROTATION_270 -> { axisX = SensorManager.AXIS_MINUS_Y; axisY = SensorManager.AXIS_X; }
            default -> { axisX = SensorManager.AXIS_X; axisY = SensorManager.AXIS_Y; }
        }
        SensorManager.remapCoordinateSystem(rotationMatrix, axisX, axisY, screenRotationMatrix);
        smoothedAzimuthDegrees = (filtrate(headingDegrees(screenRotationMatrix)) + declination + 360) % 360;

        showHeading();
        updateDirection();
    }

    /** How many degrees to turn to face Jerusalem: positive is to the right (clockwise), negative to the left, -180 to 180. */
    static double turnDegrees(double headingDegrees, double jerusalemBearingDegrees) {
        return ((jerusalemBearingDegrees - headingDegrees) % 360 + 540) % 360 - 180;
    }

    /** Turns the arrow green and updates the instruction bar, from how far the phone is from facing Jerusalem. */
    private void updateDirection() {
        double turn = turnDegrees(smoothedAzimuthDegrees, jerusalemBearing);
        boolean isFacing = Math.abs(turn) <= 10.0;

        if (isFacing != isTriGreen) {
            isTriGreen = isFacing;
            if (triMarker != null) {
                triMarker.setIcon(BitmapDescriptorFactory.fromResource(isFacing ? R.drawable.trigreen : R.drawable.tri));
            }
            TextView bar = binding.jerDirInstruction;
            bar.setBackgroundColor(isFacing ? getColor(R.color.green) : MaterialColors.getColor(bar, R.attr.colorSurfaceContainerHigh));
            bar.setTextColor(isFacing ? getColor(R.color.black) : MaterialColors.getColor(bar, R.attr.colorOnSurface));
            if (isFacing) {
                bar.performHapticFeedback(Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                        ? HapticFeedbackConstants.CONFIRM : HapticFeedbackConstants.VIRTUAL_KEY);
            }
        }

        int shown = isFacing ? 0 : (int) Math.round(turn);
        if (shown != shownTurnDegrees) {
            shownTurnDegrees = shown;
            binding.jerDirInstruction.setText(isFacing
                    ? getString(R.string.jer_dir_facing)
                    : getString(shown > 0 ? R.string.jer_dir_turn_right : R.string.jer_dir_turn_left, Math.abs(shown)));
        }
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
        boolean isLow = accuracy == SENSOR_STATUS_UNRELIABLE || accuracy == SensorManager.SENSOR_STATUS_ACCURACY_LOW;
        if (isLow == isCompassAccuracyLow) {
            return;// only speak up when it gets worse, or better again
        }
        isCompassAccuracyLow = isLow;
        if (isLow) {
            Snackbar.make(this.findViewById(R.id.map), R.string.sensor_accuracy_is_low_please_move_the_device_in_a_figure_eight_movement_to_increase_the_accuracy, Snackbar.LENGTH_LONG)
                    .setAnchorView(binding.jerDirInstruction)// above the instruction bar, not over it
                    .setBackgroundTint(MaterialColors.getColor(this, R.attr.colorError, Color.RED))
                    .setTextColor(MaterialColors.getColor(this, R.attr.colorOnError, Color.WHITE))
                    .show();
        } else {
            Snackbar.make(this.findViewById(R.id.map), R.string.sensor_accuracy_is_okay, Snackbar.LENGTH_LONG)
                    .setAnchorView(binding.jerDirInstruction)
                    .setBackgroundTint(getColor(R.color.green))
                    .setTextColor(getColor(R.color.black))
                    .show();
        }
    }
}