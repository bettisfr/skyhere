package it.skynow.app.astronomy;

import android.content.Context;
import io.github.cosinekitty.astronomy.Aberration;
import io.github.cosinekitty.astronomy.Astronomy;
import io.github.cosinekitty.astronomy.Body;
import io.github.cosinekitty.astronomy.EquatorEpoch;
import io.github.cosinekitty.astronomy.Equatorial;
import io.github.cosinekitty.astronomy.Observer;
import io.github.cosinekitty.astronomy.Refraction;
import io.github.cosinekitty.astronomy.Time;
import io.github.cosinekitty.astronomy.Topocentric;
import io.github.cosinekitty.astronomy.Vector;
import java.util.ArrayList;
import java.util.List;
import java.util.function.LongFunction;

/** How an eclipse or a transit looks from a place at each second while it is above the horizon. */
public final class EclipseSimulation {
    /**
     * How far the eclipse has gone; in an eclipse of the Sun only {@code PARTIAL} and the two central ones occur.
     * In a transit the planet is on the Sun's edge when {@code PARTIAL}, wholly in front of it when {@code ANNULAR}.
     */
    public enum Phase { NONE, PENUMBRAL, PARTIAL, TOTAL, ANNULAR }

    /** A moment the eclipse changes: {@code from} the phase before {@code to} the one after; both null at the maximum. */
    public record Moment(long time, Phase from, Phase to) {}

    /**
     * The sky around the eclipsed disk. Positions and sizes are in radii of that disk, to the right and up as seen
     * by the observer.
     *
     * @param x        centre of the Moon or the planet in front of the Sun, or of Earth's shadow over the Moon
     * @param radius   radius of the Moon, of the planet or of the umbra
     * @param penumbra radius of the penumbra, 0 in an eclipse of the Sun
     * @param covered  percentage of the disk covered by the Moon or by the umbra
     * @param degrees  radius of the eclipsed disk in the sky
     */
    public record Frame(long time, double x, double y, double radius, double penumbra, double covered,
                        double altitude, double azimuth, double degrees) {
        double distance() {
            return Math.hypot(x, y);
        }

        public Phase phase() {
            if (distance() <= Math.abs(radius - 1)) return radius >= 1 ? Phase.TOTAL : Phase.ANNULAR;
            if (distance() < radius + 1) return Phase.PARTIAL;
            return distance() < penumbra + 1 ? Phase.PENUMBRAL : Phase.NONE;
        }
    }

    private static final double EARTH_RADIUS_KM = 6378.137, SUN_RADIUS_KM = 695700, MOON_RADIUS_KM = 1737.4,
            MERCURY_RADIUS_KM = 2439.7, VENUS_RADIUS_KM = 6051.8;
    /** How far the contacts of a transit seen from a place can be from those for the centre of Earth, in seconds. */
    private static final int TRANSIT_PARALLAX = 1500;
    private static final int STEP = 10;

    public final boolean lunar;
    /** The body in front of the Sun in a transit, else null. */
    public final String planet;
    public final long start, maximum, end;
    /** The start, the changes of phase, the maximum and the end, in order. */
    public final List<Moment> moments = new ArrayList<>();
    private final LongFunction<Frame> frames;

    private EclipseSimulation(EclipseCatalog.Event event, LongFunction<Frame> frames) {
        this(event.lunar, null, event.start.getEpochSecond(), event.maximum.getEpochSecond(), event.end.getEpochSecond(), frames);
    }

    private EclipseSimulation(boolean lunar, String planet, long start, long maximum, long end, LongFunction<Frame> frames) {
        this.frames = frames;
        this.lunar = lunar;
        this.planet = planet;
        this.start = start;
        this.maximum = maximum;
        this.end = end;
        Phase before = during(Math.min(start + STEP, end));
        moments.add(new Moment(start, Phase.NONE, before));
        for (long time = start + STEP; time < end - STEP; ) {
            long next = Math.min(time + STEP, end - STEP);
            Phase after = during(next);
            if (after != before) moments.add(new Moment(change(time, next, before), before, after));
            before = after;
            time = next;
        }
        moments.add(new Moment(end, before, Phase.NONE));
        int index = 1;
        while (index < moments.size() - 1 && moments.get(index).time < maximum) index++;
        if (maximum > start && maximum < end) moments.add(index, new Moment(maximum, null, null));
    }

    /** The eclipse from a place, or null when its data is missing. Reads the catalog, so call it off the main thread. */
    public static EclipseSimulation of(Context context, EclipseCatalog.Event event, double latitude, double longitude)
            throws Exception {
        if (event.lunar) return lunar(event, latitude, longitude);
        SolarEclipses.Elements elements = SolarEclipses.catalog(context).get(event.catalogDate());
        return elements == null ? null : solar(event, elements, latitude, longitude);
    }

    static EclipseSimulation solar(EclipseCatalog.Event event, SolarEclipses.Elements elements,
                                   double latitude, double longitude) {
        Observer observer = new Observer(latitude, longitude, 0);
        return new EclipseSimulation(event, second -> {
            SolarEclipses.View view = elements.view(second, latitude, longitude);
            Time time = Time.fromMillisecondsSince1970(second * 1000);
            Equatorial sun = Astronomy.equator(Body.Sun, time, observer, EquatorEpoch.OfDate, Aberration.Corrected);
            Topocentric position = Astronomy.horizon(time, observer, sun.getRa(), sun.getDec(), Refraction.Normal);
            return new Frame(second, view.right(), view.up(), view.moon(), 0, view.coverage(), position.getAltitude(),
                    position.getAzimuth(), angle(SUN_RADIUS_KM, sun.getDist()));
        });
    }

    static EclipseSimulation lunar(EclipseCatalog.Event event, double latitude, double longitude) {
        Observer observer = new Observer(latitude, longitude, 0);
        return new EclipseSimulation(event, second -> {
            Time time = Time.fromMillisecondsSince1970(second * 1000);
            // The engine expects Earth's rotation to slow down more than the catalog does, by minutes in this
            // century: the shadow is placed with the catalog's correction, so that both give the same times.
            double ahead = (time.getTt() - time.getUt()) * 86400 - SolarEclipses.DELTA_T;
            Time uniform = Time.fromMillisecondsSince1970(Math.round((second - ahead) * 1000));
            Vector moon = ofDate(Body.Moon, uniform);
            Vector sun = ofDate(Body.Sun, uniform);
            double size = angle(MOON_RADIUS_KM, moon.length());
            double parallax = angle(EARTH_RADIUS_KM, moon.length());
            double sunParallax = angle(EARTH_RADIUS_KM, sun.length());
            double sunSize = angle(SUN_RADIUS_KM, sun.length());
            // The atmosphere makes the shadow about 1% larger (Danjon's rule, as in NASA's catalog).
            double umbra = 1.01 * parallax + sunParallax - sunSize;
            double penumbra = 1.01 * parallax + sunParallax + sunSize;

            Equatorial centre = moon.toEquatorial();
            double ra = Math.toRadians(centre.getRa() * 15);
            double dec = Math.toRadians(centre.getDec());
            // The shadow points away from the Sun: its offset from the Moon, to the east and to the north.
            double x = -sun.getX() / sun.length(), y = -sun.getY() / sun.length(), z = -sun.getZ() / sun.length();
            double east = Math.toDegrees(-Math.sin(ra) * x + Math.cos(ra) * y);
            double north = Math.toDegrees(-Math.sin(dec) * (Math.cos(ra) * x + Math.sin(ra) * y) + Math.cos(dec) * z);
            // The parallactic angle turns the celestial north towards the observer's zenith.
            double hour = Math.toRadians(Astronomy.siderealTime(time) * 15 + longitude) - ra;
            double phi = Math.toRadians(latitude);
            double tilt = Math.atan2(Math.sin(hour) * Math.cos(phi),
                    Math.sin(phi) * Math.cos(dec) - Math.cos(phi) * Math.sin(dec) * Math.cos(hour));
            double right = -(east * Math.cos(tilt) - north * Math.sin(tilt)) / size;
            double up = (east * Math.sin(tilt) + north * Math.cos(tilt)) / size;

            Equatorial seen = Astronomy.equator(Body.Moon, time, observer, EquatorEpoch.OfDate, Aberration.Corrected);
            Topocentric position = Astronomy.horizon(time, observer, seen.getRa(), seen.getDec(), Refraction.Normal);
            return new Frame(second, right, up, umbra / size, penumbra / size,
                    EclipseCatalog.diskCoverage(1, umbra / size, Math.hypot(right, up)),
                    position.getAltitude(), position.getAzimuth(), size);
        });
    }

    /** The transit from a place, with the contacts as seen there rather than from the centre of Earth. */
    public static EclipseSimulation transit(TransitCatalog.Event event, double latitude, double longitude) {
        Observer observer = new Observer(latitude, longitude, 0);
        Body body = event.transit.planet.equals("Mercury") ? Body.Mercury : Body.Venus;
        double kilometers = body == Body.Mercury ? MERCURY_RADIUS_KM : VENUS_RADIUS_KM;
        double[] correction = transitCorrection(event.transit, body);
        LongFunction<Frame> frames = second -> {
            Time time = Time.fromMillisecondsSince1970(second * 1000);
            Equatorial sun = Astronomy.equator(Body.Sun, time, observer, EquatorEpoch.OfDate, Aberration.Corrected);
            Equatorial planet = Astronomy.equator(body, time, observer, EquatorEpoch.OfDate, Aberration.Corrected);
            Topocentric from = Astronomy.horizon(time, observer, sun.getRa(), sun.getDec(), Refraction.None);
            Topocentric to = Astronomy.horizon(time, observer, planet.getRa() + correction[0],
                    planet.getDec() + correction[1], Refraction.None);
            double size = angle(SUN_RADIUS_KM, sun.getDist());
            double turn = Math.toRadians(to.getAzimuth() - from.getAzimuth());
            double low = Math.toRadians(from.getAltitude()), high = Math.toRadians(to.getAltitude());
            double right = Math.toDegrees(Math.cos(high) * Math.sin(turn)) / size;
            double up = Math.toDegrees(Math.sin(high) * Math.cos(low) - Math.cos(high) * Math.sin(low) * Math.cos(turn)) / size;
            double radius = angle(kilometers, planet.getDist()) / size;
            Topocentric position = Astronomy.horizon(time, observer, sun.getRa(), sun.getDec(), Refraction.Normal);
            return new Frame(second, right, up, radius, 0, EclipseCatalog.diskCoverage(1, radius, Math.hypot(right, up)),
                    position.getAltitude(), position.getAzimuth(), size);
        };
        long low = event.transit.start.getEpochSecond() - TRANSIT_PARALLAX;
        long high = event.transit.end.getEpochSecond() + TRANSIT_PARALLAX;
        while (high - low > 2) {
            long third = (high - low) / 3;
            if (frames.apply(low + third).distance() < frames.apply(high - third).distance()) high -= Math.max(1, third);
            else low += Math.max(1, third);
        }
        long closest = (low + high) / 2;
        long start = event.visibleStart.getEpochSecond(), end = event.visibleEnd.getEpochSecond();
        // Contacts below the horizon do not count: there the Sun rises or sets during the transit.
        long first = contact(frames, event.transit.start.getEpochSecond() - TRANSIT_PARALLAX, closest);
        long last = contact(frames, event.transit.end.getEpochSecond() + TRANSIT_PARALLAX, closest);
        start = event.visibleStart.equals(event.transit.start) ? first : Math.max(first, start);
        end = event.visibleEnd.equals(event.transit.end) ? last : Math.min(last, end);
        // The planet can miss the Sun from here, or have left it by sunrise.
        if (end - start < 3 * STEP) return null;
        return new EclipseSimulation(false, event.transit.planet, start, Math.max(start, Math.min(end, closest)), end, frames);
    }

    /**
     * What to add to the right ascension, in hours, and to the declination of the planet. The engine is some seconds
     * of arc off, which moves the contacts by minutes; the catalog has the exact place at the greatest transit.
     */
    private static double[] transitCorrection(TransitCatalog.Transit transit, Body body) {
        Time time = Time.fromMillisecondsSince1970(transit.greatest.toEpochMilli());
        Vector sunPosition = ofDate(Body.Sun, time);
        Equatorial sun = sunPosition.toEquatorial();
        Equatorial planet = ofDate(body, time).toEquatorial();
        double size = angle(SUN_RADIUS_KM, sunPosition.length());
        double parallel = 15 * Math.cos(Math.toRadians(sun.getDec()));
        // The catalog counts to the west and to the south.
        TransitCatalog.DiskPosition exact = transit.diskPosition(transit.greatest, transit.greatest);
        double east = Math.IEEEremainder(planet.getRa() - sun.getRa(), 24) * parallel;
        return new double[]{(-exact.x * size - east) / parallel, -exact.y * size - (planet.getDec() - sun.getDec())};
    }

    /** The first second, coming from {@code outside}, when the planet touches the Sun. */
    private static long contact(LongFunction<Frame> frames, long outside, long inside) {
        while (Math.abs(inside - outside) > 1) {
            long middle = (outside + inside) / 2;
            if (frames.apply(middle).phase() == Phase.NONE) outside = middle;
            else inside = middle;
        }
        return inside;
    }

    private static Vector ofDate(Body body, Time time) {
        return Astronomy.rotationEqjEqd(time).rotate(Astronomy.geoVector(body, time, Aberration.Corrected));
    }

    /** Apparent radius in degrees of a body {@code distance} astronomical units away. */
    private static double angle(double kilometers, double distance) {
        return Math.toDegrees(Math.asin(kilometers / (distance * Astronomy.KM_PER_AU)));
    }

    public Frame at(long second) {
        return frames.apply(Math.max(start, Math.min(end, second)));
    }

    /** Whether the disks just touch at {@code second}, rather than the eclipse being cut by the horizon. */
    public boolean touches(long second) {
        Frame frame = at(second);
        if (planet != null) return frame.distance() > 1 + frame.radius() - .002;
        return frame.distance() > Math.max(frame.radius(), frame.penumbra()) + .93;
    }

    /** The phase between start and end, whose times can differ by some seconds from where the disks touch here. */
    private Phase during(long second) {
        Phase phase = at(second).phase();
        return phase != Phase.NONE ? phase : lunar ? Phase.PENUMBRAL : Phase.PARTIAL;
    }

    /** The first second after {@code low} that is no longer in {@code phase}. */
    private long change(long low, long high, Phase phase) {
        while (high - low > 1) {
            long middle = (low + high) / 2;
            if (during(middle) == phase) low = middle;
            else high = middle;
        }
        return high;
    }
}
