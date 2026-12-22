package it.skynow.app.astronomy;

import io.github.cosinekitty.astronomy.Observer;
import io.github.cosinekitty.astronomy.Time;
import io.github.cosinekitty.astronomy.Topocentric;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Where an event moves in the sky of a place while it can be seen, for the sky chart. */
public final class SkyEventPath {
    private static final int SAMPLES = 180;

    private final Observer observer;
    private final SkyTarget target;
    /** The path from the first to the last moment in sight. */
    public final List<SkyTrajectory.Point> points = new ArrayList<>();
    public final SkyTrajectory.Point start, best, end;
    /** The path of the other body of a conjunction or occultation, or of the Moon in a shower; otherwise empty. */
    public final List<SkyTrajectory.Point> companionPoints = new ArrayList<>();
    /** The other body at the best moment, or null. */
    public final SkyTrajectory.Point companion;
    /** Names of the target and of the other body, null without one. */
    public final String body, companionBody;

    private SkyEventPath(String target, String other, Instant from, Instant peak, Instant to,
                         double latitude, double longitude) {
        observer = new Observer(latitude, longitude, 0);
        this.target = SkyTarget.of(target);
        body = target;
        companionBody = other;
        long first = from.getEpochSecond();
        long last = to.getEpochSecond();
        for (int i = 0; i <= SAMPLES; i++) points.add(at(first + (last - first) * i / SAMPLES));
        start = points.get(0);
        best = at(peak.getEpochSecond());
        end = points.get(SAMPLES);
        SkyTarget second = other == null ? null : SkyTarget.of(other);
        companion = second == null ? null : position(second, best.time);
        if (second != null) for (SkyTrajectory.Point point : points) companionPoints.add(position(second, point.time));
    }

    public static SkyEventPath of(SkyEvents.Event event, double latitude, double longitude) {
        String[] bodies = event.bodies();
        // The event's direction is that of the last body: the planet, in a conjunction with the Moon.
        // Moonlight decides how many meteors are seen, so a shower is shown with the Moon.
        String other = bodies.length > 1 ? bodies[0] : event.kind() == SkyEvents.Kind.SHOWER ? "Moon" : null;
        return new SkyEventPath(bodies[bodies.length - 1], other, event.start(),
                event.best(), event.end(), latitude, longitude);
    }

    /** The path of the Moon or the Sun during an eclipse or a transit. */
    public static SkyEventPath of(boolean moon, Instant start, Instant best, Instant end, double latitude, double longitude) {
        return new SkyEventPath(moon ? "Moon" : "Sun", null, start, best, end, latitude, longitude);
    }

    /** The position at {@code second}, or null while the event cannot be seen. */
    public SkyTrajectory.Point during(long second) {
        return second < start.time || second > end.time ? null : at(second);
    }

    private SkyTrajectory.Point at(long second) {
        SkyTrajectory.Point point = position(target, second);
        // An eclipse or occultation can start or end below the horizon.
        return point.elevation >= 0 ? point : new SkyTrajectory.Point(second, point.azimuth, 0);
    }

    private SkyTrajectory.Point position(SkyTarget body, long second) {
        Topocentric position = body.horizon(Time.fromMillisecondsSince1970(second * 1000), observer);
        return new SkyTrajectory.Point(second, position.getAzimuth(), position.getAltitude());
    }
}
