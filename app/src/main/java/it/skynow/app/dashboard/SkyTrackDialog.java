package it.skynow.app.dashboard;

import android.app.Activity;
import android.app.Dialog;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import android.widget.ScrollView;
import it.skynow.app.R;
import it.skynow.app.SkyTheme;
import it.skynow.app.astronomy.IssPasses;
import it.skynow.app.astronomy.SkyEventPath;
import it.skynow.app.astronomy.AimedSky;
import it.skynow.app.astronomy.NightSky;
import it.skynow.app.astronomy.SkyTrack;
import it.skynow.app.astronomy.SkyTrajectory;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.SkyViews;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

/**
 * Full-screen sky track of the Sun, Moon, a planet, an ISS pass or an upcoming event, with the live position and a
 * compass that follows where the phone's rear camera points.
 */
final class SkyTrackDialog {
    private final Activity activity;
    private final SkyViews views;
    private final AstronomyTab.Host host;
    private final AstronomyWidgets widgets;
    private final Runnable refreshVisibility;
    private boolean resumed;

    private double magneticDeclination = Double.NaN;
    private TextView skyTrackDirection;
    private TextView skyTrackCoordinates;
    private java.util.function.LongFunction<SkyTrajectory.Point> trackedCelestialPosition;
    private SkyTrack aimedSkyTrack;
    /** The chart that shows where the phone points: the sky track, or the whole sky of the night. */
    private AimedSky aimed;
    private LiveIssBadge trackedIss;
    private boolean phoneOrientationActive;
    private long lastPhoneReadingNanos;
    private final float[] phoneRotation = new float[9];

    private final SensorEventListener phoneOrientation = new SensorEventListener() {
        @Override public void onSensorChanged(SensorEvent event) {
            if (skyTrackDirection == null) return;
            SensorManager.getRotationMatrixFromVector(phoneRotation, event.values);
            // The rear camera points along the negative device Z axis.
            double east = -phoneRotation[2];
            double north = -phoneRotation[5];
            double horizontal = Math.hypot(east, north);
            double altitudeAngle = Math.toDegrees(Math.atan2(-phoneRotation[8], horizontal));
            // Lying flat, the camera faces no direction: the top of the phone tells where it would point once raised.
            boolean flat = altitudeAngle < -75;
            double heading = Math.toDegrees(flat ? Math.atan2(phoneRotation[1], phoneRotation[4]) : Math.atan2(east, north));
            boolean trueNorth = Double.isFinite(magneticDeclination);
            if (trueNorth) heading += magneticDeclination;
            boolean unreliable = event.accuracy == SensorManager.SENSOR_STATUS_UNRELIABLE;
            if (aimed != null) {
                boolean aligned = trueNorth && !unreliable;
                aimed.setAim(aligned ? heading : Double.NaN, aligned ? altitudeAngle : Double.NaN);
            }
            if (lastPhoneReadingNanos != 0 && event.timestamp - lastPhoneReadingNanos < 100_000_000L) return;
            lastPhoneReadingNanos = event.timestamp;
            long elevation = Math.round(altitudeAngle);
            long azimuth = Math.floorMod(Math.round(heading), 360);
            boolean lowAccuracy = unreliable || event.accuracy == SensorManager.SENSOR_STATUS_ACCURACY_LOW;
            String direction = unreliable || elevation == 90 ? "—" : azimuth + "° " + widgets.compassDirection(azimuth);
            String reading = activity.getString(trueNorth ? R.string.phone_direction_reading : R.string.phone_direction_magnetic,
                    direction, elevation);
            if (lowAccuracy) reading += "\n" + activity.getString(R.string.phone_compass_low_accuracy);
            setPhoneReading(skyTrackDirection, reading);
        }

        @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}
    };

    SkyTrackDialog(Activity activity, SkyViews views, AstronomyTab.Host host, AstronomyWidgets widgets,
                   Runnable refreshVisibility) {
        this.activity = activity;
        this.views = views;
        this.host = host;
        this.widgets = widgets;
        this.refreshVisibility = refreshVisibility;
    }

    private Formats formats() {
        return host.formats();
    }

    void onResume() {
        resumed = true;
        startPhoneOrientation();
    }

    void onPause() {
        resumed = false;
        stopPhoneOrientation();
    }

    void setMagneticDeclination(double degrees) {
        magneticDeclination = degrees;
    }

    /** Follows an ISS pass in the open dialog; {@code live} shows while the pass is under way. */
    void trackIss(IssPasses.Pass pass, TextView live) {
        trackedIss = new LiveIssBadge(pass, live);
    }

    /** Follows a body's position in the open dialog; {@code position} returns null when it is not shown. */
    void trackCelestial(java.util.function.LongFunction<SkyTrajectory.Point> position) {
        trackedCelestialPosition = position;
    }

    /**
     * Moves the live marker of the open dialog to its position at {@code second}.
     * Returns the milliseconds until the next update is due, or {@link Long#MAX_VALUE}.
     */
    long updateLive(long millis, long second) {
        long delay = Long.MAX_VALUE;
        if (trackedIss != null && aimedSkyTrack != null) {
            delay = Math.min(delay, trackedIss.update(millis, second));
            SkyTrajectory.Point position = trackedIss.pass.positionAt(second);
            updateSkyTrackPosition(position);
            if (position != null) delay = Math.min(delay, 1000L - Math.floorMod(millis, 1000L));
        } else if (trackedCelestialPosition != null && aimedSkyTrack != null) {
            updateSkyTrackPosition(trackedCelestialPosition.apply(second));
            delay = Math.min(delay, 60_000L - Math.floorMod(millis, 60_000L));
        }
        return delay;
    }

    private void startPhoneOrientation() {
        if (!resumed || skyTrackDirection == null || phoneOrientationActive) return;
        SensorManager manager = activity.getSystemService(SensorManager.class);
        Sensor sensor = manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        if (sensor == null) sensor = manager.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR);
        phoneOrientationActive = sensor != null
                && manager.registerListener(phoneOrientation, sensor, SensorManager.SENSOR_DELAY_GAME, 0);
        if (!phoneOrientationActive) skyTrackDirection.setText(R.string.phone_direction_unavailable);
    }

    private void stopPhoneOrientation() {
        if (phoneOrientationActive) activity.getSystemService(SensorManager.class).unregisterListener(phoneOrientation);
        phoneOrientationActive = false;
        lastPhoneReadingNanos = 0;
    }

    private void setPhoneReading(TextView direction, String reading) {
        if (direction != null && !reading.contentEquals(direction.getText())) direction.setText(reading);
    }

    private void updateSkyTrackPosition(SkyTrajectory.Point position) {
        boolean above = position != null && position.elevation >= 0;
        aimedSkyTrack.setCurrentPosition(above ? position : null);
        skyTrackCoordinates.setVisibility(above ? View.VISIBLE : View.GONE);
        if (above) {
            skyTrackCoordinates.setText(activity.getString(R.string.sky_track_now) + " · "
                    + widgets.skyCoordinatesText(position.azimuth, position.elevation));
        }
    }

    void showSkyTrack(String title, String period, double magnitude, int magnitudeFill,
                              java.util.function.Consumer<LinearLayout> content) {
        showPage(title, period, magnitude, magnitudeFill, content);
        startPhoneOrientation();
    }

    /** A full page in the style of the sky tracks, without a chart that follows the phone. */
    void showPage(String title, String period, java.util.function.Consumer<LinearLayout> content) {
        showPage(title, period, Double.NaN, 0, panel -> {
            panel.addView(new View(activity), new LinearLayout.LayoutParams(-1, views.dp(10)));
            content.accept(panel);
        });
    }

    /** Adds a heading, its explanation and the drawing they are about, {@code height} dp tall. */
    void addDrawing(LinearLayout panel, String title, CharSequence text, View drawing, int height) {
        views.addSpaced(panel, views.styled(R.style.SkyText_Heading, title), 6);
        views.addSpaced(panel, views.styled(R.style.SkyText_Caption, text), 10);
        // The text above says what the drawing shows.
        drawing.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        drawing.setBackground(views.background(activity.getColor(R.color.sky_subtle), 12));
        drawing.setClipToOutline(true);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, views.dp(height));
        size.bottomMargin = views.dp(20);
        panel.addView(drawing, size);
    }

    /** Adds a heading and a paragraph. */
    void addText(LinearLayout panel, String title, CharSequence text) {
        views.addSpaced(panel, views.styled(R.style.SkyText_Heading, title), 6);
        views.addSpaced(panel, views.styled(R.style.SkyText_Caption, text), 20);
    }

    private void showPage(String title, String period, double magnitude, int magnitudeFill,
                          java.util.function.Consumer<LinearLayout> content) {
        Dialog dialog = new Dialog(activity, R.style.SkyHereTheme);
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        View screen = activity.getLayoutInflater().inflate(R.layout.sky_track_page, null);
        View header = screen.findViewById(R.id.track_header);
        ((TextView) header.findViewById(R.id.header_title)).setText(title);
        View back = header.findViewById(R.id.header_back);
        back.setContentDescription(activity.getString(R.string.sky_track_back));
        back.setOnClickListener(v -> dialog.dismiss());
        ((TextView) screen.findViewById(R.id.track_period)).setText(period);
        if (Double.isFinite(magnitude)) {
            TextView badge = screen.findViewById(R.id.track_magnitude);
            widgets.setMagnitudeBadge(badge, magnitude, magnitudeFill);
            badge.setVisibility(View.VISIBLE);
        }
        content.accept(screen.findViewById(R.id.track_panel));
        dialog.setContentView(screen);
        dialog.setOnDismissListener(ignored -> {
            aimedSkyTrack = null;
            aimed = null;
            skyTrackCoordinates = null;
            trackedCelestialPosition = null;
            trackedIss = null;
            refreshVisibility.run();
            skyTrackDirection = null;
            stopPhoneOrientation();
        });

        android.view.Window window = dialog.getWindow();
        window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        dialog.show();
        window.setLayout(-1, -1);
        SkyTheme.applySystemBars(window, activity, views.surfaceColor);
    }

    /** The sky chart of a daily track or an ISS pass; {@code body} is what moves along it. */
    void addSkyTrack(LinearLayout panel, List<? extends SkyTrajectory.Point> points, SkyTrajectory.Point start,
                             SkyTrajectory.Point peak, SkyTrajectory.Point end, SkyTrajectory.Point now,
                             SkyTrajectory.Point brightest, String body) {
        addSkyChart(panel, points, start, peak, end, now, brightest, body);
        addSkyTrackLegendItem(panel, activity.getString(R.string.sky_track_now), activity.getColor(SkyTrack.NOW_COLOR_RES), 10);
    }

    /**
     * The sky chart of an event: its path while in sight and the best moment. For a conjunction or a shower
     * {@code bodies} names the companion, drawn with its own path, and the main target; otherwise it is null.
     */
    void addEventTrack(LinearLayout panel, SkyEventPath path, String[] bodies, ZoneId zone, LocalDate date) {
        SkyTrajectory.Point now = path.during(Instant.now().getEpochSecond());
        addSkyChart(panel, path.points, path.start, path.best, path.end, now, null, path.body);
        aimedSkyTrack.setCompanion(path.companionPoints, path.companion, path.companionBody);
        // Most events are days away: explain the live marker only when it is on the chart.
        if (now != null) {
            addSkyTrackLegendItem(panel, activity.getString(R.string.sky_track_now), activity.getColor(SkyTrack.NOW_COLOR_RES), 10);
        }
        addSkyTrackPoint(panel, R.string.iss_track_start, path.start, activity.getColor(SkyTrack.START_COLOR_RES), zone, date);
        if (bodies == null) {
            addSkyTrackPoint(panel, R.string.event_track_best, path.best, activity.getColor(SkyTrack.MAX_COLOR_RES), zone, date);
        } else {
            addBodyAtBest(panel, bodies[1], path.best, activity.getColor(SkyTrack.MAX_COLOR_RES), zone, date);
            addBodyAtBest(panel, bodies[0], path.companion, activity.getColor(SkyTrack.COMPANION_COLOR_RES), zone, date);
        }
        addSkyTrackPoint(panel, R.string.iss_track_end, path.end, activity.getColor(SkyTrack.END_COLOR_RES), zone, date);
    }

    private void addBodyAtBest(LinearLayout panel, String name, SkyTrajectory.Point point, int color, ZoneId zone,
                               LocalDate date) {
        addSkyTrackLegendItem(panel, activity.getString(R.string.event_track_body, name, skyTrackTime(point, zone, date),
                point.elevation < 0 ? activity.getString(R.string.planet_below_horizon)
                        : widgets.issBearing(point.azimuth) + " · " + Math.round(point.elevation) + "°"), color, 8);
    }

    private void addSkyChart(LinearLayout panel, List<? extends SkyTrajectory.Point> points, SkyTrajectory.Point start,
                             SkyTrajectory.Point peak, SkyTrajectory.Point end, SkyTrajectory.Point now,
                             SkyTrajectory.Point brightest, String body) {
        String[] cardinal = {widgets.compassDirection(0), widgets.compassDirection(90), widgets.compassDirection(180), widgets.compassDirection(270)};
        activity.getLayoutInflater().inflate(R.layout.sky_track_details, panel, true);
        skyTrackCoordinates = panel.findViewById(R.id.track_now);
        aimedSkyTrack = new SkyTrack(activity, points, start, peak, end, now, brightest, cardinal, body);
        aimed = aimedSkyTrack;
        placeChart(panel, aimedSkyTrack);
    }

    /** The chart of the whole sky, which the caller keeps up to date. */
    void addNightSky(LinearLayout panel, NightSky sky) {
        activity.getLayoutInflater().inflate(R.layout.sky_track_details, panel, true);
        aimed = sky;
        placeChart(panel, sky);
    }

    private void placeChart(LinearLayout panel, View chart) {
        int chartSize = Math.min(380, activity.getResources().getConfiguration().screenWidthDp - 52);
        ((android.widget.FrameLayout) panel.findViewById(R.id.track_chart)).addView(chart,
                new android.widget.FrameLayout.LayoutParams(-1, views.dp(chartSize)));
        skyTrackDirection = panel.findViewById(R.id.track_phone);
    }

    void addSkyTrackPoint(LinearLayout panel, int title, SkyTrajectory.Point point, int color,
                                  ZoneId zone, LocalDate date) {
        if (point == null) return;
        String time = skyTrackTime(point, zone, date);
        String position = point.elevation >= 0 ? widgets.issBearing(point.azimuth) + " · " + Math.round(point.elevation) + "°"
                : activity.getString(R.string.planet_below_horizon);
        String details = activity.getString(title) + " · " + time + " · " + position;
        addSkyTrackLegendItem(panel, details, color, 8);
    }

    private void addSkyTrackLegendItem(LinearLayout panel, String details, int color, int diameter) {
        View item = activity.getLayoutInflater().inflate(R.layout.sky_track_legend, panel, false);
        View marker = item.findViewById(R.id.legend_marker);
        marker.setBackground(views.background(color, diameter / 2));
        marker.getLayoutParams().width = views.dp(diameter);
        marker.getLayoutParams().height = views.dp(diameter);
        ((TextView) item.findViewById(R.id.legend_text)).setText(details);
        panel.addView(item);
    }

    String skyTrackTime(SkyTrajectory.Point point, ZoneId zone, LocalDate date) {
        ZonedDateTime localTime = Instant.ofEpochSecond(point.time).atZone(zone);
        String time = localTime.format(formats().clockFormat());
        return localTime.toLocalDate().equals(date) ? time : localTime.format(formats().shortDate(false)) + " " + time;
    }

    TextView issVisibilityBadge() {
        TextView badge = views.observingBadge(activity.getString(R.string.astronomy_visible_now));
        badge.setVisibility(View.GONE);
        return badge;
    }

    static final class LiveIssBadge extends AstronomyTab.VisibilityBadge {
        final IssPasses.Pass pass;

        LiveIssBadge(IssPasses.Pass pass, TextView badge) {
            super(pass.rise.time, pass.set.time, badge, null);
            this.pass = pass;
        }
    }
}
