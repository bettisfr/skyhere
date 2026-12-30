package it.skynow.app.astronomy;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.function.LongFunction;
import java.util.function.Predicate;

public final class SkyTrajectory {
    private static final int STEP_SECONDS = 120;
    private static final int HORIZON_SEARCH_STEPS = 26 * 60 * 60 / STEP_SECONDS;
    /** The Moon returns to the same azimuth about every 24 h 50 min. */
    static final long LUNAR_DAY_SECONDS = 89_400;

    public static class Point {
        public final long time;
        public final double azimuth, elevation;
        final boolean plotted;

        public Point(long time, double azimuth, double elevation) {
            this(time, azimuth, elevation, elevation >= 0);
        }

        private Point(long time, double azimuth, double elevation, boolean plotted) {
            this.time = time;
            this.azimuth = azimuth;
            this.elevation = elevation;
            this.plotted = plotted;
        }
    }

    public final List<Point> points;
    public final Point rise, peak, set, now;
    public final boolean continuous;

    private SkyTrajectory(List<Point> points, Point rise, Point peak, Point set, Point now, boolean continuous) {
        this.points = points;
        this.rise = rise;
        this.peak = peak;
        this.set = set;
        this.now = now;
        this.continuous = continuous;
    }

    /** The planet's path today while the Sun is down, or the Sun's path when {@code planet} is null. */
    public static SkyTrajectory today(Instant now, ZoneId zone, double latitude, double longitude,
                                      Planets.Body planet) {
        return today(now, zone, latitude, longitude, planet, null, null);
    }

    /** The Sun's path today between the given sunrise and sunset; when they are null, between the computed ones. */
    public static SkyTrajectory sunToday(Instant now, ZoneId zone, double latitude, double longitude,
                                         Instant sunrise, Instant sunset) {
        return today(now, zone, latitude, longitude, null, sunrise, sunset);
    }

    private static SkyTrajectory today(Instant now, ZoneId zone, double latitude, double longitude,
                                       Planets.Body planet, Instant sunrise, Instant sunset) {
        LongFunction<Point> sample = planet == null ? time -> sunAt(time, latitude, longitude, sunrise, sunset)
                : time -> positionAt(time, latitude, longitude, false, planet);
        LocalDate date = now.atZone(zone).toLocalDate();
        long start = date.atStartOfDay(zone).toEpochSecond();
        long end = date.plusDays(1).atStartOfDay(zone).toEpochSecond() - 1;
        Point current = sample.apply(now.getEpochSecond());
        Point rise = null;
        Point set = null;
        boolean nightOnly = planet != null;
        if (planet != null && current.elevation >= 0) {
            rise = findHorizon(sample, current, -STEP_SECONDS);
            set = findHorizon(sample, current, STEP_SECONDS);
            if (rise != null) start = rise.time;
            if (set != null) end = set.time;
        }

        Predicate<Point> visible = point -> point.elevation >= 0 && (!nightOnly
                || !SkyPosition.at(Instant.ofEpochSecond(point.time), latitude, longitude, false).up());
        List<Point> points = new ArrayList<>();
        Point previous = rise == null ? sample.apply(start) : rise;
        boolean previousVisible = visible.test(previous);
        Point firstVisible = previousVisible ? previous : null;
        Point lastVisible = firstVisible;
        Point peak = firstVisible;
        int segments = previousVisible ? 1 : 0;
        points.add(rendered(previous, previousVisible));
        while (previous.time < end) {
            long time = Math.min(end, previous.time + STEP_SECONDS);
            Point next = set != null && time == set.time ? set : sample.apply(time);
            boolean nextVisible = visible.test(next);
            if (previousVisible != nextVisible) {
                Point crossing = boundary(sample, visible, previous, next, previousVisible);
                points.add(crossing);
                if (peak == null || crossing.elevation > peak.elevation) peak = crossing;
                if (nextVisible) {
                    if (firstVisible == null) firstVisible = crossing;
                    segments++;
                    if (!nightOnly) rise = crossing;
                } else {
                    lastVisible = crossing;
                    if (!nightOnly) set = crossing;
                }
            }
            points.add(rendered(next, nextVisible));
            if (nextVisible) {
                lastVisible = next;
                if (peak == null || next.elevation > peak.elevation) peak = next;
            }
            previous = next;
            previousVisible = nextVisible;
        }
        if (peak != null) {
            long peakTime = peak.time;
            for (long t = Math.max(start, peakTime - 119); t <= Math.min(end, peakTime + 119); t += 5) {
                Point candidate = sample.apply(t);
                if (candidate.elevation > peak.elevation && visible.test(candidate)) peak = candidate;
            }
        }
        return new SkyTrajectory(points, nightOnly ? firstVisible : rise, peak, nightOnly ? lastVisible : set,
                visible.test(current) ? current : null, segments == 1);
    }

    public static SkyTrajectory lunarPass(Instant now, ZoneId zone, double latitude, double longitude,
                                          Instant moonrise, Instant moonset) {
        LongFunction<Point> sample = second -> positionAt(second, latitude, longitude, true, null);
        Point current = sample.apply(now.getEpochSecond());
        Point rise = moonrise == null ? null : atHorizon(sample.apply(moonrise.getEpochSecond()));
        Point set = moonset == null ? null : atHorizon(sample.apply(moonset.getEpochSecond()));
        if (current.elevation >= 0) {
            if (rise == null) rise = findHorizon(sample, current, -STEP_SECONDS);
            if (set == null) set = findHorizon(sample, current, STEP_SECONDS);
        }
        LocalDate date = now.atZone(zone).toLocalDate();
        long start = rise == null ? date.atStartOfDay(zone).toEpochSecond() : rise.time;
        long end = set == null ? date.plusDays(1).atStartOfDay(zone).toEpochSecond() - 1 : set.time;
        boolean bounded = rise != null && set != null;
        if (end - start > LUNAR_DAY_SECONDS) {
            // Near the poles the Moon can stay up for days. Draw one lunar day around now instead of
            // every circuit until it sets, and do not label the cut ends as rise or set.
            long windowStart = Math.max(start,
                    Math.min(now.getEpochSecond() - LUNAR_DAY_SECONDS / 2, end - LUNAR_DAY_SECONDS));
            long windowEnd = windowStart + LUNAR_DAY_SECONDS;
            if (windowStart > start) rise = null;
            if (windowEnd < end) set = null;
            start = windowStart;
            end = windowEnd;
        }
        long step = Math.max(STEP_SECONDS, (end - start) / 480);
        List<Point> points = new ArrayList<>();
        Point peak = null;
        for (long time = start; ; time = Math.min(end, time + step)) {
            Point point = time == start && rise != null ? rise
                    : time == end && set != null ? set : sample.apply(time);
            if (bounded && point.elevation < 0) point = atHorizon(point);
            points.add(point);
            if (point.elevation >= 0 && (peak == null || point.elevation > peak.elevation)) peak = point;
            if (time == end) break;
        }
        return new SkyTrajectory(points, rise, peak, set, current.elevation >= 0 ? current : atHorizon(current), true);
    }

    /** The Sun, which is up from the given sunrise to the given sunset, even if they differ a little from the app's own. */
    private static Point sunAt(long second, double latitude, double longitude, Instant sunrise, Instant sunset) {
        Point sun = positionAt(second, latitude, longitude, false, null);
        if (sunrise == null || sunset == null) return sun;
        if (second >= sunrise.getEpochSecond() && second <= sunset.getEpochSecond()) return sun.elevation >= 0 ? sun : atHorizon(sun);
        return sun.elevation < 0 ? sun : new Point(second, sun.azimuth, -.01);
    }

    private static Point atHorizon(Point point) {
        return new Point(point.time, point.azimuth, 0);
    }

    /** The apparent position. The Sun and the Moon stay on the horizon while only their upper part is above it. */
    public static Point positionAt(long second, double latitude, double longitude,
                                   boolean moon, Planets.Body planet) {
        Instant time = Instant.ofEpochSecond(second);
        if (planet != null) {
            Planets.Reading reading = Planets.at(planet, time, latitude, longitude);
            return new Point(second, reading.azimuth, reading.elevation);
        }
        SkyPosition position = SkyPosition.at(time, latitude, longitude, moon);
        return new Point(second, position.azimuth,
                position.up() ? Math.max(0, position.apparentElevation()) : position.apparentElevation());
    }

    private static Point rendered(Point point, boolean visible) {
        return visible == point.plotted ? point : new Point(point.time, point.azimuth, point.elevation, visible);
    }

    private static Point boundary(LongFunction<Point> sample, Predicate<Point> visible,
                                  Point low, Point high, boolean lowVisible) {
        while (high.time - low.time > 1) {
            Point mid = sample.apply((low.time + high.time) / 2);
            if (visible.test(mid) == lowVisible) low = mid;
            else high = mid;
        }
        return lowVisible ? low : high;
    }

    private static Point findHorizon(LongFunction<Point> sample, Point current, int step) {
        Point above = current;
        for (int i = 0; i < HORIZON_SEARCH_STEPS; i++) {
            Point next = sample.apply(above.time + step);
            if (next.elevation < 0) {
                Predicate<Point> aboveHorizon = p -> p.elevation >= 0;
                return step < 0 ? boundary(sample, aboveHorizon, next, above, false)
                        : boundary(sample, aboveHorizon, above, next, true);
            }
            above = next;
        }
        return null;
    }

}
