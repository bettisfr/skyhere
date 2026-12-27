package it.skynow.app.dashboard;

import android.app.Activity;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import it.skynow.app.R;
import it.skynow.app.astronomy.SkyPosition;
import it.skynow.app.ui.CompassView;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.TimeOffsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.function.Supplier;
import org.json.JSONArray;
import org.json.JSONObject;

/** The Tools tab: clocks around the world, where it is day and night, a compass and the mountains in sight. */
public final class ToolsTab {
    public interface Host {
        /** Places saved in the place picker, as the geocoder returned them. */
        JSONArray savedPlaces();
        /** Whether the chosen place is where the phone is. */
        boolean usingCurrentLocation();
        void openDayNightMap();
        void openTimeZoneMap();
        void openDistanceMap();
        /** Shows the mountains in sight from the chosen place. */
        void openMountains();
        /** Searches a place and saves it, adding its clock. */
        void addClockPlace();
        /** Removes a saved place, and so its clock. */
        void removeSavedPlace(JSONObject place);
    }

    private final Activity activity;
    private final Host host;
    private final Supplier<Formats> formats;
    private LinearLayout clocks;
    private TextView subsolar;
    private CompassView compass;
    private TextView heading;
    private TextView bodies;
    private String place;
    private long placeId;
    private ZoneId placeZone;
    private double latitude;
    private double longitude;
    private double declination = Double.NaN;
    private boolean resumed;
    private boolean listening;
    private long lastReadingNanos;
    private final float[] rotation = new float[9];
    private final float[] orientation = new float[3];

    private final SensorEventListener sensorListener = new SensorEventListener() {
        @Override public void onSensorChanged(SensorEvent event) {
            if (compass == null) return;
            SensorManager.getRotationMatrixFromVector(rotation, event.values);
            SensorManager.getOrientation(rotation, orientation);
            double degrees = Math.toDegrees(orientation[0]);
            boolean trueNorth = Double.isFinite(declination);
            if (trueNorth) degrees += declination;
            degrees = Math.floorMod(Math.round(degrees * 10), 3600) / 10.0;
            // How far the top edge of the phone points above the horizon.
            long elevation = Math.round(Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, rotation[7])))));
            compass.setHeading(degrees);
            // The world's up direction in the phone's frame: its x and y parts tilt the bubble.
            compass.setLevel(Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, rotation[6])))),
                    Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, rotation[7])))));
            if (lastReadingNanos != 0 && event.timestamp - lastReadingNanos < 150_000_000L) return;
            lastReadingNanos = event.timestamp;
            long rounded = Math.floorMod(Math.round(degrees), 360);
            android.text.SpannableStringBuilder text = new android.text.SpannableStringBuilder();
            emphasize(text, activity.getString(trueNorth ? R.string.compass_heading : R.string.compass_magnetic,
                    String.valueOf(rounded), direction(rounded)), String.valueOf(rounded) + "°");
            text.append("  ·  ");
            emphasize(text, activity.getString(R.string.compass_elevation, String.valueOf(elevation)),
                    elevation + "°");
            boolean lowAccuracy = event.accuracy == SensorManager.SENSOR_STATUS_UNRELIABLE
                    || event.accuracy == SensorManager.SENSOR_STATUS_ACCURACY_LOW;
            if (lowAccuracy) text.append("\n").append(activity.getString(R.string.compass_calibrate));
            heading.setText(text);
        }

        @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}
    };

    public ToolsTab(Activity activity, Host host, Supplier<Formats> formats) {
        this.activity = activity;
        this.host = host;
        this.formats = formats;
    }

    public void attach(LinearLayout page, String place, long placeId, ZoneId zone, double latitude, double longitude,
                       double phoneDeclination) {
        activity.getLayoutInflater().inflate(R.layout.tools_tab, page, true);
        this.place = place;
        this.placeId = placeId;
        placeZone = zone;
        this.latitude = latitude;
        this.longitude = longitude;
        clocks = page.findViewById(R.id.tools_clocks);
        subsolar = page.findViewById(R.id.tools_subsolar);
        compass = page.findViewById(R.id.tools_compass);
        heading = page.findViewById(R.id.tools_heading);
        bodies = page.findViewById(R.id.tools_bodies);
        compass.setCardinals(activity.getResources().getStringArray(R.array.cardinal_points));
        page.findViewById(R.id.tools_day_night_open).setOnClickListener(v -> host.openDayNightMap());
        page.findViewById(R.id.tools_time_zones_open).setOnClickListener(v -> host.openTimeZoneMap());
        page.findViewById(R.id.tools_clock_add).setOnClickListener(v -> host.addClockPlace());
        page.findViewById(R.id.tools_mountains_open).setOnClickListener(v -> host.openMountains());
        page.findViewById(R.id.tools_distance_open).setOnClickListener(v -> host.openDistanceMap());
        declination = phoneDeclination;
        tick(Instant.now());
        startCompass();
    }

    public void detach() {
        stopCompass();
        clocks = null;
        subsolar = null;
        compass = null;
        heading = null;
        bodies = null;
    }

    public void onResume() {
        resumed = true;
        startCompass();
    }

    public void onPause() {
        resumed = false;
        stopCompass();
    }

    /** Refreshes the clocks, the Sun's overhead point and the Sun and Moon on the compass; called each minute. */
    public void tick(Instant now) {
        if (clocks == null) return;
        showClocks(now);
        double[] point = SkyPosition.subsolarPoint(now);
        // The antipode of the subsolar point, where it is solar midnight.
        double nadirLongitude = point[1] > 0 ? point[1] - 180 : point[1] + 180;
        subsolar.setText(activity.getString(R.string.day_night_subsolar, latitude(point[0]), longitude(point[1]),
                latitude(-point[0]), longitude(nadirLongitude)));
        SkyPosition sun = SkyPosition.at(now, latitude, longitude, false);
        SkyPosition moon = SkyPosition.at(now, latitude, longitude, true);
        boolean sunUp = SkyPosition.apparentElevation(90 - sun.zenith) > -0.83;
        boolean moonUp = SkyPosition.apparentElevation(90 - moon.zenith) > 0;
        compass.setBodies(sun.azimuth, sunUp, moon.azimuth, moonUp);
        bodies.setText(activity.getString(R.string.compass_bodies,
                bearing(sun.azimuth, SkyPosition.apparentElevation(90 - sun.zenith)),
                bearing(moon.azimuth, SkyPosition.apparentElevation(90 - moon.zenith))));
    }

    private void showClocks(Instant now) {
        clocks.removeAllViews();
        ZoneId phone = ZoneId.systemDefault();
        View chosen = clock(now, place, placeZone, phone);
        boolean current = host.usingCurrentLocation();
        TextView chosenZone = chosen.findViewById(R.id.clock_zone);
        chosenZone.setText(activity.getString(current ? R.string.current_location : R.string.clock_selected_place)
                + " · " + chosenZone.getText());
        if (current) {
            TextView chosenName = chosen.findViewById(R.id.clock_name);
            chosenName.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_current_location, 0, 0, 0);
            chosenName.setCompoundDrawablePadding(Math.round(6 * activity.getResources().getDisplayMetrics().density));
            chosenName.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(activity.getColor(R.color.sky_accent)));
        }
        if (!phone.getRules().getOffset(now).equals(placeZone.getRules().getOffset(now))) {
            clock(now, activity.getString(R.string.clock_here), phone, phone);
        }
        clock(now, activity.getString(R.string.clock_utc), ZoneId.of("UTC"), phone);
        JSONArray saved = host.savedPlaces();
        for (int i = 0; i < saved.length(); i++) {
            JSONObject item = saved.optJSONObject(i);
            if (item == null || item.optString("timezone").isEmpty() || isPlaceShown(item)) continue;
            try {
                View row = clock(now, item.optString("name"), ZoneId.of(item.optString("timezone")), phone);
                // A long press removes the place, here and from the saved places.
                row.setOnLongClickListener(v -> {
                    new android.app.AlertDialog.Builder(activity)
                            .setMessage(activity.getString(R.string.clock_remove_place, item.optString("name")))
                            .setPositiveButton(R.string.remove, (dialog, which) -> {
                                host.removeSavedPlace(item);
                                tick(Instant.now());
                            })
                            .setNegativeButton(android.R.string.cancel, null)
                            .show();
                    return true;
                });
            } catch (java.time.DateTimeException unknownZone) {
                // A zone this phone does not know: leave the place out.
            }
        }
        // Earliest time first; rows at the same time keep their order, the chosen place first.
        java.util.List<View> rows = new java.util.ArrayList<>();
        for (int i = 0; i < clocks.getChildCount(); i++) rows.add(clocks.getChildAt(i));
        rows.sort(java.util.Comparator.comparingInt(row -> (Integer) row.getTag()));
        clocks.removeAllViews();
        for (View row : rows) clocks.addView(row);
    }

    /** Whether a saved place is the one already at the top: the same geocoder ID, or nearby when an ID is unavailable. */
    private boolean isPlaceShown(JSONObject item) {
        long savedId = item.optLong("id");
        if (placeId != 0 && savedId != 0) return placeId == savedId;
        double savedLatitude = item.optDouble("latitude");
        double savedLongitude = item.optDouble("longitude");
        if (!Double.isFinite(savedLatitude) || !Double.isFinite(savedLongitude)) return false;
        float[] meters = new float[1];
        android.location.Location.distanceBetween(latitude, longitude, savedLatitude, savedLongitude, meters);
        return meters[0] < 5000;
    }

    private View clock(Instant now, String name, ZoneId zone, ZoneId phone) {
        View row = activity.getLayoutInflater().inflate(R.layout.tools_clock_row, clocks, false);
        ZonedDateTime there = now.atZone(zone);
        int offset = there.getOffset().getTotalSeconds();
        int difference = offset - phone.getRules().getOffset(now).getTotalSeconds();
        row.setTag(offset);
        ((TextView) row.findViewById(R.id.clock_name)).setText(name);
        String zoneName = zone.getId().equals("UTC") ? "UTC" : TimeOffsets.utc(offset) + " · " + zone.getId().replace('_', ' ');
        ((TextView) row.findViewById(R.id.clock_zone)).setText(zoneName);
        ((TextView) row.findViewById(R.id.clock_time)).setText(there.format(formats.get().clockFormat()));
        String change = difference == 0 ? activity.getString(R.string.clock_same_time) : TimeOffsets.difference(difference);
        LocalDate phoneDate = now.atZone(phone).toLocalDate();
        if (there.toLocalDate().isAfter(phoneDate)) change += " · " + activity.getString(R.string.clock_next_day);
        if (there.toLocalDate().isBefore(phoneDate)) change += " · " + activity.getString(R.string.clock_previous_day);
        TextView differenceView = row.findViewById(R.id.clock_difference);
        differenceView.setText(change);
        if (difference != 0) differenceView.setTextColor(activity.getColor(R.color.sky_accent));
        clocks.addView(row);
        return row;
    }

    /** "210° SSW at 12°": direction and height above the horizon, negative below it. */
    private String bearing(double azimuth, double elevation) {
        long degrees = Math.floorMod(Math.round(azimuth), 360);
        long height = Math.round(elevation);
        return activity.getString(R.string.compass_body, String.valueOf(degrees), direction(degrees),
                (height < 0 ? "−" : "") + Math.abs(height));
    }

    /** Appends a reading with its number in large bold accent type. */
    private void emphasize(android.text.SpannableStringBuilder text, String reading, String number) {
        int start = text.length();
        text.append(reading);
        int at = reading.indexOf(number);
        if (at < 0) return;
        int from = start + at;
        int to = from + number.length();
        int flags = android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE;
        text.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), from, to, flags);
        text.setSpan(new android.text.style.RelativeSizeSpan(1.5f), from, to, flags);
        text.setSpan(new android.text.style.ForegroundColorSpan(activity.getColor(R.color.sky_accent)), from, to, flags);
    }

    private String direction(double azimuth) {
        String[] directions = activity.getResources().getStringArray(R.array.compass_points);
        return directions[(int) Math.round(azimuth / 22.5) % directions.length];
    }

    private String latitude(double degrees) {
        String[] cardinals = activity.getResources().getStringArray(R.array.cardinal_points);
        return formats.get().number(Math.abs(degrees), "%.1f") + "° " + (degrees >= 0 ? cardinals[0] : cardinals[2]);
    }

    private String longitude(double degrees) {
        String[] cardinals = activity.getResources().getStringArray(R.array.cardinal_points);
        return formats.get().number(Math.abs(degrees), "%.1f") + "° " + (degrees >= 0 ? cardinals[1] : cardinals[3]);
    }

    private void startCompass() {
        if (!resumed || compass == null || listening) return;
        SensorManager manager = activity.getSystemService(SensorManager.class);
        Sensor sensor = manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        if (sensor == null) sensor = manager.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR);
        listening = sensor != null && manager.registerListener(sensorListener, sensor, SensorManager.SENSOR_DELAY_UI);
        if (!listening) heading.setText(R.string.compass_unavailable);
    }

    private void stopCompass() {
        if (listening) activity.getSystemService(SensorManager.class).unregisterListener(sensorListener);
        listening = false;
        lastReadingNanos = 0;
    }
}
