package it.skynow.app.terrain;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.hardware.GeomagneticField;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import it.skynow.app.R;
import it.skynow.app.SkyTheme;
import java.util.List;
import java.util.Locale;

/** The mountains in sight from a place, in the direction the phone points. */
public final class MountainsActivity extends Activity {
    private static final int LISTED = 6;
    private static final long LIST_INTERVAL_MS = 250;

    private double latitude, longitude;
    private float declination;
    private HorizonData data;
    private HorizonView view;
    private TextView status, direction, hint;
    private View retry, content;
    private LinearLayout list;
    private boolean compass;
    private boolean lowAccuracy;
    private boolean loaded;
    private double smoothEast, smoothNorth;
    private boolean listDue;
    private final float[] rotation = new float[9];

    private final SensorEventListener sensor = new SensorEventListener() {
        @Override public void onSensorChanged(SensorEvent event) {
            SensorManager.getRotationMatrixFromVector(rotation, event.values);
            // The back of the phone looks at the mountain; lying flat, its top edge points there.
            double east = -rotation[2], north = -rotation[5];
            boolean flat = Math.toDegrees(Math.atan2(-rotation[8], Math.hypot(east, north))) < -60;
            double angle = flat ? Math.atan2(rotation[1], rotation[4]) : Math.atan2(east, north);
            boolean started = smoothEast != 0 || smoothNorth != 0;
            double weight = started ? .15 : 1;
            smoothEast += (Math.sin(angle) - smoothEast) * weight;
            smoothNorth += (Math.cos(angle) - smoothNorth) * weight;
            lowAccuracy = event.accuracy == SensorManager.SENSOR_STATUS_UNRELIABLE
                    || event.accuracy == SensorManager.SENSOR_STATUS_ACCURACY_LOW;
            view.setHeading(Math.toDegrees(Math.atan2(smoothEast, smoothNorth)) + declination);
        }

        @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}
    };

    public static Intent intent(Context context, String place, double latitude, double longitude) {
        return new Intent(context, MountainsActivity.class).putExtra("place", place)
                .putExtra("latitude", latitude).putExtra("longitude", longitude);
    }

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(SkyTheme.withPreference(base));
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        SkyTheme.applySystemBars(this);
        setContentView(R.layout.activity_mountains);
        View header = findViewById(R.id.mountains_header);
        ((TextView) header.findViewById(R.id.header_title)).setText(R.string.mountains);
        View back = header.findViewById(R.id.header_back);
        back.setContentDescription(getString(R.string.settings_back));
        back.setOnClickListener(v -> finish());
        latitude = getIntent().getDoubleExtra("latitude", 0);
        longitude = getIntent().getDoubleExtra("longitude", 0);
        declination = new GeomagneticField((float) latitude, (float) longitude, 0, System.currentTimeMillis()).getDeclination();
        view = findViewById(R.id.mountains_view);
        status = findViewById(R.id.mountains_status);
        direction = findViewById(R.id.mountains_direction);
        hint = findViewById(R.id.mountains_hint);
        retry = findViewById(R.id.mountains_retry);
        content = findViewById(R.id.mountains_content);
        list = findViewById(R.id.mountains_list);
        view.setClipToOutline(true);
        retry.setOnClickListener(v -> load());
        hint.setOnClickListener(v -> view.clearCorrection());
        findViewById(R.id.mountains_peakfinder).setOnClickListener(v -> openPeakFinder());
        load();
    }

    private void load() {
        loaded = false;
        retry.setVisibility(View.GONE);
        status.setText(R.string.mountains_loading);
        data = new HorizonData(this);
        data.load(latitude, longitude, percent -> runOnUiThread(() -> {
            if (!loaded && retry.getVisibility() != View.VISIBLE) {
                status.setText(getString(percent < 100 ? R.string.mountains_loading_percent : R.string.mountains_computing, percent));
            }
        })).whenComplete((scene, error) -> runOnUiThread(() -> {
            if (isDestroyed()) return;
            if (error != null) {
                android.util.Log.w("SkyHere", "Mountains unavailable", error);
                status.setText(R.string.mountains_unavailable);
                retry.setVisibility(View.VISIBLE);
            } else {
                show(scene);
            }
        }));
    }

    private void show(HorizonData.Scene scene) {
        loaded = true;
        status.setText(getString(R.string.mountains_from, getIntent().getStringExtra("place"), view.metres(scene.horizon().ground)));
        if (scene.unnamed()) {
            status.append("\n" + getString(R.string.mountains_unnamed));
            retry.setVisibility(View.VISIBLE);
        }
        content.setVisibility(View.VISIBLE);
        view.setScene(scene, this::updateSoon);
        update();
    }

    /** The compass changes many times a second; text can follow more calmly. */
    private void updateSoon() {
        if (listDue) return;
        listDue = true;
        view.postDelayed(() -> {
            listDue = false;
            update();
        }, LIST_INTERVAL_MS);
    }

    private void update() {
        double aim = view.aim();
        String[] points = getResources().getStringArray(R.array.compass_points);
        long degrees = Math.floorMod(Math.round(aim), 360);
        set(direction, getString(R.string.compass_heading, String.valueOf(degrees), points[(int) Math.round(degrees / 22.5) % points.length]));
        long correction = Math.round(view.correction());
        boolean corrected = compass && correction != 0;
        String aligned = compass ? view.aligned() : null;
        String advice = !compass ? getString(R.string.mountains_no_compass)
                : aligned != null ? getString(R.string.mountains_aligned, aligned, String.valueOf(Math.abs(correction)))
                : corrected ? getString(R.string.mountains_corrected, String.valueOf(Math.abs(correction)))
                : getString(R.string.mountains_drag);
        if (compass && lowAccuracy) advice += "\n" + getString(R.string.compass_calibrate);
        set(hint, advice);
        boolean undo = corrected || aligned != null;
        hint.setClickable(undo);
        hint.setTextColor(getColor(undo ? R.color.sky_accent : R.color.sky_muted));

        List<Horizon.Sight> sights = view.inView(LISTED);
        Horizon.Sight nearest = null;
        for (Horizon.Sight sight : sights) {
            if (nearest == null || Math.abs(Horizon.turn(sight.azimuth() - aim)) < Math.abs(Horizon.turn(nearest.azimuth() - aim))) nearest = sight;
        }
        while (list.getChildCount() < sights.size()) getLayoutInflater().inflate(R.layout.mountain_row, list, true);
        for (int i = 0; i < list.getChildCount(); i++) {
            View row = list.getChildAt(i);
            row.setVisibility(i < sights.size() ? View.VISIBLE : View.GONE);
            if (i >= sights.size()) continue;
            Horizon.Sight sight = sights.get(i);
            row.setSelected(sight == nearest);
            if (row.getTag() == sight) continue;
            row.setTag(sight);
            ((TextView) row.findViewById(R.id.mountain_name)).setText(sight.name());
            ((TextView) row.findViewById(R.id.mountain_details)).setText(getString(R.string.mountains_details,
                    view.metres(sight.height()), String.valueOf(Math.floorMod(Math.round(sight.azimuth()), 360))));
            ((TextView) row.findViewById(R.id.mountain_distance)).setText(view.kilometres(sight.distance()));
            row.setOnClickListener(v -> openMap(sight));
        }
        findViewById(R.id.mountains_none).setVisibility(sights.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private static void set(TextView text, String value) {
        if (!value.contentEquals(text.getText())) text.setText(value);
    }

    private void openMap(Horizon.Sight sight) {
        String place = sight.latitude() + "," + sight.longitude();
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:" + place + "?q=" + place + "(" + Uri.encode(sight.name()) + ")")));
        } catch (ActivityNotFoundException none) {
            android.widget.Toast.makeText(this, R.string.unavailable, android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    /** The same view in the PeakFinder app or, without it, on its site. */
    private void openPeakFinder() {
        String query = String.format(Locale.ROOT, "?lat=%.5f&lng=%.5f&azi=%.0f&name=", latitude, longitude, view.aim())
                + Uri.encode(getIntent().getStringExtra("place"));
        for (String address : new String[]{"peakfinder://", "https://www.peakfinder.com/"}) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(address + query)));
                return;
            } catch (ActivityNotFoundException none) {
                // The next one.
            }
        }
        android.widget.Toast.makeText(this, R.string.unavailable, android.widget.Toast.LENGTH_SHORT).show();
    }

    @Override protected void onResume() {
        super.onResume();
        SensorManager manager = getSystemService(SensorManager.class);
        Sensor source = manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        if (source == null) source = manager.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR);
        compass = source != null && manager.registerListener(sensor, source, SensorManager.SENSOR_DELAY_GAME);
    }

    @Override protected void onPause() {
        getSystemService(SensorManager.class).unregisterListener(sensor);
        super.onPause();
    }

    @Override protected void onDestroy() {
        data.cancel();
        super.onDestroy();
    }
}
