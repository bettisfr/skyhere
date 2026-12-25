package it.skynow.app.astronomy;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The Moon or a planet during a night: its path, and where it stands at the moment last asked for. */
public final class NightObject {
    private static final int STEP = 300;

    /** Name as in {@link SkyEventText#body}. */
    public final String body;
    /** Null for the Moon. */
    public final Planets.Body planet;
    final List<SkyTrajectory.Point> path = new ArrayList<>();
    private final List<Tonight.Span> spans;
    private final double latitude, longitude;
    private Tonight.Span current, next;
    private SkyTrajectory.Point now, highest;

    private NightObject(Planets.Body planet, List<Tonight.Span> spans, Tonight tonight) {
        this.planet = planet;
        this.spans = spans;
        latitude = tonight.latitude;
        longitude = tonight.longitude;
        body = planet == null ? "Moon" : planet.name().charAt(0) + planet.name().substring(1).toLowerCase(Locale.ROOT);
        for (long at = tonight.night.start(); at < tonight.night.end(); at += STEP) path.add(position(at));
        path.add(position(tonight.night.end()));
    }

    /** @param moon when the Moon is up during the night */
    public static List<NightObject> of(Tonight tonight, List<Tonight.Span> moon) {
        List<NightObject> objects = new ArrayList<>();
        if (!moon.isEmpty()) objects.add(new NightObject(null, moon, tonight));
        tonight.planets.forEach((planet, spans) -> objects.add(new NightObject(planet, spans, tonight)));
        return objects;
    }

    public void moveTo(long second) {
        current = null;
        next = null;
        for (Tonight.Span span : spans) {
            if (span.start() <= second && second < span.end()) current = span;
            else if (span.start() > second && next == null) next = span;
        }
        now = position(second);
        highest = now;
        if (current == null) return;
        for (SkyTrajectory.Point point : path) {
            if (point.time > second && point.time <= current.end() && point.elevation > highest.elevation) highest = point;
        }
    }

    public SkyTrajectory.Point position(long second) {
        return SkyTrajectory.positionAt(second, latitude, longitude, planet == null, planet);
    }

    /** While it can be seen; null at other times. */
    public Tonight.Span current() { return current; }

    /** The next time it can be seen in this night, or null. */
    public Tonight.Span next() { return next; }

    public SkyTrajectory.Point now() { return now; }

    /** The highest point it still has to reach, or null when it is already going down. */
    public SkyTrajectory.Point climbsTo() {
        return highest.time > now.time + 2 * STEP ? highest : null;
    }

    public boolean nakedEye() {
        return planet == null || TonightChart.nakedEye(planet);
    }
}
