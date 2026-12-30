package it.skynow.app.astronomy;

import io.github.cosinekitty.astronomy.Aberration;
import io.github.cosinekitty.astronomy.Astronomy;
import io.github.cosinekitty.astronomy.Body;
import io.github.cosinekitty.astronomy.ElongationInfo;
import io.github.cosinekitty.astronomy.IlluminationInfo;
import io.github.cosinekitty.astronomy.Equatorial;
import io.github.cosinekitty.astronomy.EquatorEpoch;
import io.github.cosinekitty.astronomy.Observer;
import io.github.cosinekitty.astronomy.Refraction;
import io.github.cosinekitty.astronomy.Time;
import io.github.cosinekitty.astronomy.Topocentric;
import io.github.cosinekitty.astronomy.Vector;
import io.github.cosinekitty.astronomy.Visibility;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Conjunctions, lunar occultations, oppositions, greatest elongations and meteor showers of the next twelve months that can be
 * observed from a place, each with the best moment to look. Positions come from Astronomy Engine.
 */
public final class SkyEvents {
    public static final int DAYS = 365;
    /** Conjunctions wider than this, as seen from the place, are not listed. */
    static final double MAXIMUM_SEPARATION = 5;
    /** Only conjunctions at least this close are worth an alert. */
    private static final double ALERT_SEPARATION = 3;
    /** The geocentric limit is wider: from the ground the Moon is shifted by up to a degree, and moves on. */
    private static final double GEOCENTRIC_SEPARATION = 8;
    private static final double LOWEST_ALTITUDE = 5;
    private static final double CLEAR_ALTITUDE = 10;
    private static final double GOOD_ALTITUDE = 20;
    private static final double COMFORTABLE_ALTITUDE = 25;
    /** Degrees of separation that one degree of height below the comfortable altitude is worth. */
    private static final double LOW_PENALTY = .06;
    private static final long DAY = 86_400;
    /** Moments are multiples of this since the epoch, so recalculating an event gives the same times. */
    private static final long STEP = 600;
    /** General precession in longitude, degrees per year: shower longitudes refer to the J2000 equinox. */
    private static final double PRECESSION = 50.29 / 3600;

    private static final Body[] PLANETS = {Body.Mercury, Body.Venus, Body.Mars, Body.Jupiter, Body.Saturn};
    private static final Body[] OUTER_PLANETS = {Body.Mars, Body.Jupiter, Body.Saturn, Body.Uranus, Body.Neptune};
    private static final Body[] INNER_PLANETS = {Body.Mercury, Body.Venus};

    private static final String[] OCCULTED = {"Mercury", "Venus", "Mars", "Jupiter", "Saturn", "Uranus", "Neptune",
            "Aldebaran", "Regulus", "Spica", "Antares"};
    private static final double MOON_RADIUS_AU = 1737.4 / SkyPosition.AU_KM;

    public enum Kind { CONJUNCTION, OCCULTATION, OPPOSITION, ELONGATION, BRIGHTNESS, QUADRATURE_EAST, QUADRATURE_WEST, SHOWER }

    /** The first-magnitude stars that the Moon can cover, with their J2000 positions in degrees. */
    enum Star {
        Aldebaran(68.980, 16.509), Regulus(152.093, 11.967), Spica(201.298, -11.161), Antares(247.352, -26.432);

        final double rightAscension, declination;

        Star(double rightAscension, double declination) {
            this.rightAscension = rightAscension;
            this.declination = declination;
        }
    }

    public enum Rating { GOOD, FAIR, POOR }

    /**
     * Main showers of the IMO Meteor Shower Calendar 2027, table 5: solar longitude of the maximum (J2000),
     * radiant at the maximum and zenithal hourly rate.
     */
    public enum Shower {
        QUADRANTIDS(283.15, 230, 49, 80),
        LYRIDS(32.32, 271, 34, 18),
        ETA_AQUARIIDS(45.5, 338, -1, 50),
        DELTA_AQUARIIDS(128, 340, -16, 25),
        PERSEIDS(140, 48, 58, 110),
        DRACONIDS(195.4, 263, 56, 5),
        ORIONIDS(208, 95, 16, 20),
        SOUTHERN_TAURIDS(223, 52, 15, 7),
        NORTHERN_TAURIDS(230, 58, 22, 5),
        LEONIDS(235.27, 152, 22, 15),
        GEMINIDS(262.2, 112, 33, 150),
        URSIDS(270.7, 217, 76, 10);

        final double solarLongitude, rightAscension, declination;
        public final int hourlyRate;

        Shower(double solarLongitude, double rightAscension, double declination, int hourlyRate) {
            this.solarLongitude = solarLongitude;
            this.rightAscension = rightAscension;
            this.declination = declination;
            this.hourlyRate = hourlyRate;
        }
    }

    /**
     * An observable event.
     *
     * @param subject   the bodies, as in {@code Moon,Jupiter}, {@code Moon,Spica} or {@code Mars}, or the
     *                  {@link Shower} name
     * @param exact     the astronomical instant, which may fall in daylight
     * @param start     when the event can first be seen in that night; in an occultation, the disappearance
     * @param best      the best moment to look
     * @param end       when it can no longer be seen in that night; in an occultation, the reappearance
     * @param azimuth   direction at the best moment, of the planet or of the radiant
     * @param altitude  height at the best moment, of the lowest body or of the radiant
     * @param value     separation in degrees, magnitude, degrees from the Sun or hourly rate, by kind;
     *                  for an occultation, the Sun's height at the best moment
     * @param moonPhase the Moon's phase at the best moment, 0 to 1 from one new moon to the next
     */
    public record Event(Kind kind, String subject, Instant exact, Instant start, Instant best, Instant end,
                        double azimuth, double altitude, double value, double moonPhase, Rating rating) {
        public String[] bodies() {
            return subject.split(",");
        }

        public boolean worthAlert() {
            return switch (kind) {
                case CONJUNCTION -> value <= ALERT_SEPARATION;
                case SHOWER -> rating != Rating.POOR;
                default -> true;
            };
        }
    }

    private record Moment(long time, double azimuth, double altitude, double value, double score) {}

    private record Night(Moment best, long start, long end) {}

    /** What is seen at a moment; null when it is too low. A lower score is a better view. */
    private interface View {
        Moment at(long second);
    }

    private record CacheKey(long day, double latitude, double longitude) {}

    private static CacheKey cachedKey;
    private static List<Event> cached;

    private final Observer observer;
    private final long first;
    private final List<Event> events = new ArrayList<>();

    private SkyEvents(long first, double latitude, double longitude) {
        this.first = first;
        observer = new Observer(latitude, longitude, 0);
    }

    /** The events not over at {@code now}, by best moment. Takes a while; run it off the main thread. */
    public static List<Event> upcoming(double latitude, double longitude, Instant now) {
        return period(latitude, longitude, now, true);
    }

    /** One year of events, with an exclusive upper bound on the best viewing moment. */
    public static List<Event> period(double latitude, double longitude, Instant from, boolean includeOngoing) {
        Instant until = from.plusSeconds(DAYS * DAY);
        List<Event> result = new ArrayList<>();
        for (Event event : year(Math.floorDiv(from.getEpochSecond(), DAY), latitude, longitude)) {
            if (event.end.isAfter(from) && (includeOngoing || !event.best.isBefore(from))
                    && event.best.isBefore(until)) result.add(event);
        }
        return result;
    }

    private static synchronized List<Event> year(long day, double latitude, double longitude) {
        CacheKey key = new CacheKey(day, latitude, longitude);
        if (key.equals(cachedKey)) return cached;
        // Two days on either side account for viewing windows crossing a period boundary.
        SkyEvents search = new SkyEvents((day - 2) * DAY, latitude, longitude);
        search.occultations();
        search.conjunctions();
        search.oppositions();
        search.elongations();
        search.brightnessPeaks();
        search.quadratures();
        search.showers();
        search.events.sort(Comparator.comparing(Event::best));
        cached = search.events;
        cachedKey = key;
        return cached;
    }

    private static Time time(long second) {
        return Time.fromMillisecondsSince1970(second * 1000);
    }

    private static long second(Time time) {
        return Math.floorDiv(time.toMillisecondsSince1970(), 1000L);
    }

    private long last() {
        return first + (DAYS + 4) * DAY;
    }

    private void conjunctions() {
        Body[] bodies = new Body[PLANETS.length + 1];
        bodies[0] = Body.Moon;
        System.arraycopy(PLANETS, 0, bodies, 1, PLANETS.length);
        int samples = DAYS + 6;
        Vector[][] positions = new Vector[bodies.length][samples];
        for (int day = 0; day < samples; day++) {
            Time time = time(first + (day - 1) * DAY);
            for (int body = 0; body < bodies.length; body++) {
                positions[body][day] = Astronomy.geoVector(bodies[body], time, Aberration.Corrected);
            }
        }
        for (int a = 0; a < bodies.length; a++) {
            for (int b = a + 1; b < bodies.length; b++) {
                double before = positions[a][0].angleWith(positions[b][0]);
                double current = positions[a][1].angleWith(positions[b][1]);
                for (int day = 1; day < samples - 1; day++) {
                    double after = positions[a][day + 1].angleWith(positions[b][day + 1]);
                    if (current <= before && current < after) {
                        conjunction(bodies[a], bodies[b], first + (day - 2) * DAY, first + day * DAY);
                    }
                    before = current;
                    current = after;
                }
            }
        }
    }

    private static double separation(Body a, Body b, long second) {
        Time time = time(second);
        return Astronomy.geoVector(a, time, Aberration.Corrected)
                .angleWith(Astronomy.geoVector(b, time, Aberration.Corrected));
    }

    private void conjunction(Body a, Body b, long low, long high) {
        while (high - low > 60) {
            long third = (high - low) / 3;
            if (separation(a, b, low + third) < separation(a, b, high - third)) high -= third;
            else low += third;
        }
        long exact = (low + high) / 2;
        if (separation(a, b, exact) > GEOCENTRIC_SEPARATION) return;
        Night night = night(exact, -6, second -> {
            Time time = time(second);
            Equatorial one = position(a, time);
            Equatorial two = position(b, time);
            Topocentric first = horizon(one, time);
            Topocentric other = horizon(two, time);
            double altitude = Math.min(first.getAltitude(), other.getAltitude());
            double separation = one.getVec().angleWith(two.getVec());
            // A slightly wider pair high in the sky is a better sight than the closest one near the horizon.
            double score = separation + LOW_PENALTY * Math.max(0, COMFORTABLE_ALTITUDE - altitude);
            return moment(second, other.getAzimuth(), altitude, separation, score);
        });
        if (night == null || night.best.value > MAXIMUM_SEPARATION) return;
        String subject = a.name() + "," + b.name();
        // The same meeting is already listed when the Moon covers the planet.
        for (Event event : events) {
            if (event.kind == Kind.OCCULTATION && event.subject.equals(subject)
                    && Math.abs(event.exact.getEpochSecond() - exact) < DAY / 2) return;
        }
        add(Kind.CONJUNCTION, subject, exact, night, night.best.value, rating(night.best.altitude));
    }

    private void occultations() {
        SkyTarget moon = SkyTarget.of("Moon");
        int samples = DAYS + 6;
        Vector[] moons = new Vector[samples];
        for (int day = 0; day < samples; day++) moons[day] = moon.geocentric(time(first + (day - 1) * DAY));
        for (String name : OCCULTED) {
            SkyTarget target = SkyTarget.of(name);
            double before = 180;
            double current = 180;
            for (int day = 0; day < samples; day++) {
                double after = moons[day].angleWith(target.geocentric(time(first + (day - 1) * DAY)));
                // The Moon moves by up to 15 degrees between the samples around the closest approach.
                if (current <= before && current < after && current < 9) occultation(name, moon, target, first + (day - 2) * DAY);
                before = current;
                current = after;
            }
        }
    }

    /** How far the target is outside the Moon's edge as seen from the place, in degrees; negative when covered. */
    private double outsideMoon(SkyTarget moon, SkyTarget target, long second) {
        Time time = time(second);
        Equatorial disk = moon.position(time, observer);
        return disk.getVec().angleWith(target.position(time, observer).getVec())
                - Math.toDegrees(Math.asin(MOON_RADIUS_AU / disk.getDist()));
    }

    private void occultation(String name, SkyTarget moon, SkyTarget target, long around) {
        long nearest = around;
        double smallest = Double.MAX_VALUE;
        for (long second = around - DAY; second <= around + DAY; second += STEP) {
            double outside = outsideMoon(moon, target, second);
            if (outside < smallest) {
                smallest = outside;
                nearest = second;
            }
        }
        // The Moon moves by a third of its radius in ten minutes: a grazing one may show up only between samples.
        if (smallest > .1) return;
        long low = nearest - STEP;
        long high = nearest + STEP;
        while (high - low > 4) {
            long third = (high - low) / 3;
            if (outsideMoon(moon, target, low + third) < outsideMoon(moon, target, high - third)) high -= third;
            else low += third;
        }
        long middle = (low + high) / 2;
        if (outsideMoon(moon, target, middle) >= 0) return;
        long disappears = edge(moon, target, middle, -1);
        long reappears = edge(moon, target, middle, 1);
        Night night = null;
        double sun = 0;
        for (long second : new long[]{disappears, reappears}) {
            sun = sunAltitude(second);
            // Only Venus is bright enough to be found beside the Moon in daylight, with binoculars.
            double limit = switch (name) {
                case "Venus" -> 90;
                case "Uranus", "Neptune" -> -12;
                default -> -6;
            };
            if (sun >= limit) continue;
            Topocentric position = target.horizon(time(second), observer);
            Moment moment = moment(second, position.getAzimuth(), position.getAltitude(), 0, 0);
            if (moment == null) continue;
            night = new Night(moment, disappears, reappears);
            break;
        }
        if (night == null) return;
        Rating rating = rating(night.best.altitude);
        if (sun > -6) rating = Rating.POOR;
        else if (rating == Rating.GOOD && (name.equals("Uranus") || name.equals("Neptune"))) rating = Rating.FAIR;
        add(Kind.OCCULTATION, "Moon," + name, middle, night, sun, rating);
    }

    private long edge(SkyTarget moon, SkyTarget target, long covered, int direction) {
        long uncovered = covered;
        do uncovered += direction * STEP; while (outsideMoon(moon, target, uncovered) < 0);
        while (Math.abs(uncovered - covered) > 1) {
            long half = (covered + uncovered) / 2;
            if (outsideMoon(moon, target, half) < 0) covered = half;
            else uncovered = half;
        }
        return uncovered;
    }

    private double sunAltitude(long second) {
        return 90 - SkyPosition.at(Instant.ofEpochSecond(second), observer.getLatitude(), observer.getLongitude(),
                false).zenith;
    }

    private void oppositions() {
        for (Body planet : OUTER_PLANETS) {
            Time from = time(first);
            while (second(from) < last()) {
                Time opposition = Astronomy.searchRelativeLongitude(planet, 0, from);
                long exact = second(opposition);
                if (exact > last()) break;
                from = opposition.addDays(1);
                Night night = night(exact, -6, highest(planet));
                if (night == null) continue;
                double magnitude = Astronomy.illumination(planet, opposition).getMag();
                add(Kind.OPPOSITION, planet.name(), exact, night, magnitude, rating(night.best.altitude));
            }
        }
    }

    private void elongations() {
        for (Body planet : INNER_PLANETS) {
            Time from = time(first);
            while (second(from) < last()) {
                ElongationInfo greatest = Astronomy.searchMaxElongation(planet, from);
                from = greatest.getTime().addDays(1);
                long exact = second(greatest.getTime());
                if (exact > last()) break;
                Night night = night(exact, -6, highest(planet));
                if (night == null) continue;
                add(Kind.ELONGATION, planet.name(), exact, night, greatest.getElongation(), rating(night.best.altitude));
            }
        }
    }

    /**
     * A local minimum of apparent magnitude is a maximum of apparent brightness. Only for the inner planets:
     * the outer ones are brightest at opposition, within two days and a hundredth of a magnitude.
     */
    private void brightnessPeaks() {
        for (Body planet : INNER_PLANETS) {
            double previous = magnitude(planet, first - DAY);
            double current = magnitude(planet, first);
            for (long day = first; day <= last(); day += DAY) {
                double next = magnitude(planet, day + DAY);
                if (current < previous && current <= next) {
                    long low = day - DAY;
                    long high = day + DAY;
                    while (high - low > 2) {
                        long third = (high - low) / 3;
                        if (magnitude(planet, low + third) < magnitude(planet, high - third)) high -= third;
                        else low += third;
                    }
                    long exact = (low + high) / 2;
                    if (Astronomy.elongation(planet, time(exact)).getElongation() >= 10) {
                        Night night = night(exact, -6, highest(planet));
                        if (night != null) add(Kind.BRIGHTNESS, planet.name(), exact, night, magnitude(planet, exact),
                                rating(night.best.altitude));
                    }
                }
                previous = current;
                current = next;
            }
        }
    }

    private static double magnitude(Body planet, long second) {
        return apparentMagnitude(planet, time(second));
    }

    static double apparentMagnitude(Body planet, Time time) {
        IlluminationInfo illumination = Astronomy.illumination(planet, time);
        if (planet != Body.Mercury) return illumination.getMag();
        // Mallama and Hilton (2018), equation 2, also used by JPL Horizons.
        // The newer phase function removes spurious local maxima in the older Mercury model.
        double phase = illumination.getPhaseAngle();
        double distance = Astronomy.geoVector(planet, time, Aberration.Corrected).length();
        double phaseMagnitude = -0.613 + phase * (0.063280 + phase * (-0.0016336 + phase * (3.3644e-5
                + phase * (-3.4265e-7 + phase * (1.6893e-9 - phase * 3.0334e-12)))));
        return phaseMagnitude + 5 * Math.log10(illumination.getHelioDist() * distance);
    }

    private void quadratures() {
        for (Body planet : OUTER_PLANETS) {
            long previous = first;
            boolean beyond = Astronomy.elongation(planet, time(previous)).getElongation() >= 90;
            for (long day = first + DAY; day <= last(); day += DAY) {
                boolean nextBeyond = Astronomy.elongation(planet, time(day)).getElongation() >= 90;
                if (beyond != nextBeyond) {
                    long low = previous;
                    long high = day;
                    while (high - low > 1) {
                        long middle = (low + high) / 2;
                        if ((Astronomy.elongation(planet, time(middle)).getElongation() >= 90) == beyond) low = middle;
                        else high = middle;
                    }
                    ElongationInfo elongation = Astronomy.elongation(planet, time(high));
                    Kind kind = elongation.getVisibility() == Visibility.Evening
                            ? Kind.QUADRATURE_EAST : Kind.QUADRATURE_WEST;
                    Night night = night(high, -6, highest(planet));
                    if (night != null) add(kind, planet.name(), high, night, elongation.getElongation(),
                            rating(night.best.altitude));
                }
                previous = day;
                beyond = nextBeyond;
            }
        }
    }

    private void showers() {
        for (Shower shower : Shower.values()) {
            double years = (first / (double) DAY - 10_957.5) / 365.25;
            double target = (shower.solarLongitude + years * PRECESSION) % 360;
            long from = first;
            while (from < last()) {
                double now = Astronomy.sunPosition(time(from)).getElon();
                // The Sun moves by about a degree a day; search a few days around the estimate.
                double days = ((target - now) % 360 + 360) % 360 / 360 * 365.25;
                Time peak = Astronomy.searchSunLongitude(target, time(from).addDays(days - 4), 8);
                if (peak == null) break;
                long exact = second(peak);
                if (exact > last()) break;
                from = Math.max(from, exact) + 2 * DAY;
                if (exact < first) continue;
                SkyTarget point = SkyTarget.of(shower.name());
                Night night = night(exact, -12, second -> {
                    Topocentric radiant = point.horizon(time(second), observer);
                    return moment(second, radiant.getAzimuth(), radiant.getAltitude(), 0, -radiant.getAltitude());
                });
                if (night == null) continue;
                Time best = time(night.best.time);
                boolean moonUp = SkyPosition.at(Instant.ofEpochSecond(night.best.time), observer.getLatitude(),
                        observer.getLongitude(), true).up();
                double moonlight = moonUp ? MoonPhaseView.illumination(Astronomy.moonPhase(best) / 360) : 0;
                double expected = expectedRate(shower.hourlyRate, night.best.altitude, moonlight);
                add(Kind.SHOWER, shower.name(), exact, night, shower.hourlyRate,
                        expected >= 40 ? Rating.GOOD : expected >= 8 ? Rating.FAIR : Rating.POOR);
            }
        }
    }

    /** A rough hourly rate: the radiant's height dilutes the zenithal rate, and moonlight hides faint meteors. */
    static double expectedRate(int hourlyRate, double altitude, double moonlight) {
        return hourlyRate * Math.sin(Math.toRadians(altitude)) * (1 - .8 * moonlight);
    }

    private static Rating rating(double altitude) {
        return altitude >= GOOD_ALTITUDE ? Rating.GOOD : altitude >= CLEAR_ALTITUDE ? Rating.FAIR : Rating.POOR;
    }

    private View highest(Body body) {
        return second -> {
            Time time = time(second);
            Topocentric position = horizon(position(body, time), time);
            return moment(second, position.getAzimuth(), position.getAltitude(), 0, -position.getAltitude());
        };
    }

    private Equatorial position(Body body, Time time) {
        return Astronomy.equator(body, time, observer, EquatorEpoch.OfDate, Aberration.Corrected);
    }

    private Topocentric horizon(Equatorial position, Time time) {
        return Astronomy.horizon(time, observer, position.getRa(), position.getDec(), Refraction.Normal);
    }

    private static Moment moment(long time, double azimuth, double altitude, double value, double score) {
        return altitude < LOWEST_ALTITUDE ? null : new Moment(time, azimuth, altitude, value, score);
    }

    /**
     * The best view within half a day of {@code exact} with the Sun below {@code sunLimit}, and how long the
     * event stays in sight around it. A view clear of the horizon is preferred. Null when it cannot be seen.
     */
    private Night night(long exact, double sunLimit, View view) {
        long start = Math.floorDiv(exact - DAY / 2, STEP) * STEP;
        int count = (int) (DAY / STEP) + 1;
        Moment[] moments = new Moment[count];
        int best = -1;
        for (int i = 0; i < count; i++) {
            long second = start + i * STEP;
            if (sunAltitude(second) >= sunLimit) continue;
            moments[i] = view.at(second);
            if (moments[i] != null && (best < 0 || better(moments[i], moments[best]))) best = i;
        }
        if (best < 0) return null;
        int from = best;
        int to = best;
        while (from > 0 && moments[from - 1] != null) from--;
        while (to < count - 1 && moments[to + 1] != null) to++;
        return new Night(moments[best], moments[from].time, moments[to].time + STEP);
    }

    private static boolean better(Moment one, Moment other) {
        boolean clear = one.altitude >= CLEAR_ALTITUDE;
        if (clear != (other.altitude >= CLEAR_ALTITUDE)) return clear;
        return one.score < other.score;
    }

    private void add(Kind kind, String subject, long exact, Night night, double value, Rating rating) {
        if (exact < first || exact > last()) return;
        events.add(new Event(kind, subject, Instant.ofEpochSecond(exact), Instant.ofEpochSecond(night.start),
                Instant.ofEpochSecond(night.best.time), Instant.ofEpochSecond(night.end), night.best.azimuth,
                night.best.altitude, value, Astronomy.moonPhase(time(night.best.time)) / 360, rating));
    }
}
