package it.skynow.app.astronomy;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

public final class SkyPosition {
    private static final double EPOCH_SECONDS = Instant.parse("1999-12-31T00:00:00Z").getEpochSecond();
    public static final double AU_KM = 149597870.7;
    private static final double EARTH_RADIUS_AU = 6378.137 / AU_KM;
    public final double azimuth;
    public final double zenith;
    public final double distanceAu;

    private SkyPosition(double azimuth, double zenith, double distanceAu) {
        this.azimuth = azimuth;
        this.zenith = zenith;
        this.distanceAu = distanceAu;
    }

    /**
     * The one rule for rise and set in the app: the Sun and the Moon are up while their upper edge is seen above
     * the horizon, which is when their center is above this many degrees (34' of refraction and 16' of radius).
     * Planets and stars are points: they are up while their {@link #apparentElevation() apparent elevation} is
     * not negative.
     */
    static final double RISE_SET = -.833;

    /** Whether the Sun or the Moon is up, by {@link #RISE_SET}. */
    public boolean up() {
        return 90 - zenith >= RISE_SET;
    }

    /** Degrees above the horizon as seen through the atmosphere: the one elevation the app shows. */
    public double apparentElevation() {
        return apparentElevation(90 - zenith);
    }

    // Low-precision orbital elements and lunar perturbations from Paul Schlyter.
    // https://www.stjarnhimlen.se/comp/ppcomp.html
    public static SkyPosition at(Instant now, double latitude, double longitude, boolean moon) {
        double days = daysSinceEpoch(now);
        double sunAnomaly = Math.toRadians(normalize(356.0470 + 0.9856002585 * days));
        double sunPerihelion = Math.toRadians(282.9404 + 4.70935e-5 * days);
        double sunMeanLongitude = sunAnomaly + sunPerihelion;
        double eclipticLongitude;
        double eclipticLatitude = 0;
        double distance;
        if (moon) {
            double node = Math.toRadians(normalize(125.1228 - 0.0529538083 * days));
            double inclination = Math.toRadians(5.1454);
            double periapsis = Math.toRadians(normalize(318.0634 + 0.1643573223 * days));
            double anomaly = Math.toRadians(normalize(115.3654 + 13.0649929509 * days));
            double eccentricity = 0.054900;
            double eccentric = eccentricAnomaly(anomaly, eccentricity);
            double orbitalX = Math.cos(eccentric) - eccentricity;
            double orbitalY = Math.sqrt(1 - eccentricity * eccentricity) * Math.sin(eccentric);
            double argument = Math.atan2(orbitalY, orbitalX) + periapsis;
            double argumentOfLatitude = anomaly + periapsis;
            double elongation = argumentOfLatitude + node - sunMeanLongitude;
            double evection = anomaly - 2 * elongation;
            eclipticLongitude = node + Math.atan2(Math.sin(argument) * Math.cos(inclination), Math.cos(argument))
                    + Math.toRadians(-1.274 * Math.sin(evection) + 0.658 * Math.sin(2 * elongation)
                    - 0.186 * Math.sin(sunAnomaly));
            eclipticLatitude = Math.asin(Math.sin(argument) * Math.sin(inclination))
                    + Math.toRadians(-0.173 * Math.sin(argumentOfLatitude - 2 * elongation)
                    - 0.055 * Math.sin(anomaly - argumentOfLatitude - 2 * elongation)
                    - 0.046 * Math.sin(anomaly + argumentOfLatitude - 2 * elongation));
            distance = EARTH_RADIUS_AU * (60.2666 * Math.hypot(orbitalX, orbitalY)
                    - 0.58 * Math.cos(evection) - 0.46 * Math.cos(2 * elongation));
        } else {
            double eccentricity = solarEccentricity(days);
            double eccentric = eccentricAnomaly(sunAnomaly, eccentricity);
            eclipticLongitude = solarLongitude(eccentric, eccentricity, sunPerihelion);
            distance = 1 - eccentricity * Math.cos(eccentric);
        }

        double x = distance * Math.cos(eclipticLongitude) * Math.cos(eclipticLatitude);
        double y = distance * Math.sin(eclipticLongitude) * Math.cos(eclipticLatitude);
        double z = distance * Math.sin(eclipticLatitude);
        return fromEcliptic(x, y, z, days, sunMeanLongitude, latitude, longitude, moon ? EARTH_RADIUS_AU : 0);
    }

    static double daysSinceEpoch(Instant time) {
        return (time.getEpochSecond() - EPOCH_SECONDS) / 86400;
    }

    private static double solarEccentricity(double days) {
        return 0.016709 - 1.151e-9 * days;
    }

    private static double solarLongitude(double eccentric, double eccentricity, double perihelion) {
        return Math.atan2(Math.sqrt(1 - eccentricity * eccentricity) * Math.sin(eccentric),
                Math.cos(eccentric) - eccentricity) + perihelion;
    }

    /**
     * The altitude an observer sees: the geometric altitude raised by atmospheric refraction, about half a
     * degree at the horizon (Sæmundsson's formula, standard pressure and temperature). Below about -2° the
     * body cannot be seen and the geometric altitude is returned.
     */
    public static double apparentElevation(double geometric) {
        if (geometric < -1.9) return geometric;
        double refractionMinutes = 1.02 / Math.tan(Math.toRadians(geometric + 10.3 / (geometric + 5.11)));
        return geometric + refractionMinutes / 60;
    }

    public static long daylightSeconds(LocalDate date, ZoneId zone, double latitude) {
        double declination = solarDeclinationRadians(date.atTime(12, 0).atZone(zone).toInstant());
        double lat = Math.toRadians(latitude);
        double cosine = (Math.cos(Math.toRadians(90 - RISE_SET)) - Math.sin(lat) * Math.sin(declination))
                / (Math.cos(lat) * Math.cos(declination));
        return Math.round(86_400 * Math.acos(Math.max(-1, Math.min(1, cosine))) / Math.PI);
    }

    /**
     * The tilt of Earth's axis at {@code time}, in degrees: the Sun's declination swings between minus and plus
     * this over the year.
     */
    public static double obliquityDegrees(java.time.Instant time) {
        return meanObliquity(time.getEpochSecond() / 86_400.0 + 2_440_587.5 - 2_451_545.0);
    }

    private static double meanObliquity(double days) {
        return 23.4393 - 3.563e-7 * days;
    }

    public static double solarDeclinationDegrees(Instant time) {
        return Math.toDegrees(solarDeclinationRadians(time));
    }

    private static double solarDeclinationRadians(Instant time) {
        double days = daysSinceEpoch(time);
        double anomaly = Math.toRadians(normalize(356.0470 + 0.9856002585 * days));
        double perihelion = Math.toRadians(282.9404 + 4.70935e-5 * days);
        double eccentricity = solarEccentricity(days);
        double longitude = solarLongitude(eccentricAnomaly(anomaly, eccentricity), eccentricity, perihelion);
        return Math.asin(Math.sin(Math.toRadians(meanObliquity(days))) * Math.sin(longitude));
    }

    /**
     * Where the Sun is overhead at {@code time}: latitude and longitude in degrees, east positive. NOAA's
     * solar calculator formulas, good to a few hundredths of a degree.
     */
    public static double[] subsolarPoint(Instant time) {
        double century = (time.toEpochMilli() / 86_400_000.0 + 2440587.5 - 2451545) / 36525;
        double meanLongitude = Math.toRadians(normalize(280.46646 + century * (36000.76983 + century * 0.0003032)));
        double anomaly = Math.toRadians(357.52911 + century * (35999.05029 - 0.0001537 * century));
        double eccentricity = 0.016708634 - century * (0.000042037 + 0.0000001267 * century);
        double center = Math.sin(anomaly) * (1.914602 - century * (0.004817 + 0.000014 * century))
                + Math.sin(2 * anomaly) * (0.019993 - 0.000101 * century) + Math.sin(3 * anomaly) * 0.000289;
        double node = Math.toRadians(125.04 - 1934.136 * century);
        double apparentLongitude = Math.toRadians(Math.toDegrees(meanLongitude) + center - 0.00569 - 0.00478 * Math.sin(node));
        double obliquity = Math.toRadians(23 + (26 + (21.448 - century * (46.815 + century * (0.00059 - century * 0.001813))) / 60) / 60
                + 0.00256 * Math.cos(node));
        double declination = Math.asin(Math.sin(obliquity) * Math.sin(apparentLongitude));
        double y = Math.pow(Math.tan(obliquity / 2), 2);
        double equationMinutes = 4 * Math.toDegrees(y * Math.sin(2 * meanLongitude) - 2 * eccentricity * Math.sin(anomaly)
                + 4 * eccentricity * y * Math.sin(anomaly) * Math.cos(2 * meanLongitude)
                - 0.5 * y * y * Math.sin(4 * meanLongitude) - 1.25 * eccentricity * eccentricity * Math.sin(2 * anomaly));
        double utcMinutes = Math.floorMod(time.toEpochMilli(), 86_400_000L) / 60_000.0;
        double longitude = (720 - utcMinutes - equationMinutes) / 4;
        longitude = ((longitude + 180) % 360 + 360) % 360 - 180;
        return new double[]{Math.toDegrees(declination), longitude};
    }

    public static double rotationSpeedKmh(double latitude) {
        double lat = Math.toRadians(latitude);
        // Distance from the rotation axis on the WGS 84 reference ellipsoid.
        double sin = Math.sin(lat);
        double radiusKm = 6378.137 * Math.cos(lat) / Math.sqrt(1 - 0.00669438 * sin * sin);
        double radiansPerSecond = 7.292115e-5;
        return radiusKm * radiansPerSecond * 3600;
    }

    static SkyPosition fromEcliptic(double x, double y, double z, double days, double sunMeanLongitude,
            double latitude, double longitude, double observerRadius) {
        double obliquity = Math.toRadians(meanObliquity(days));
        double equatorialY = y * Math.cos(obliquity) - z * Math.sin(obliquity);
        double equatorialZ = y * Math.sin(obliquity) + z * Math.cos(obliquity);
        double sidereal = sunMeanLongitude + Math.toRadians(180 + 360 * (days - Math.floor(days)) + longitude);
        double meridian = x * Math.cos(sidereal) + equatorialY * Math.sin(sidereal);
        double lat = Math.toRadians(latitude);
        double east = -x * Math.sin(sidereal) + equatorialY * Math.cos(sidereal);
        double north = equatorialZ * Math.cos(lat) - meridian * Math.sin(lat);
        double up = meridian * Math.cos(lat) + equatorialZ * Math.sin(lat);
        up -= observerRadius;
        double horizontal = Math.hypot(east, north);
        return new SkyPosition(normalize(Math.toDegrees(Math.atan2(east, north))),
                Math.toDegrees(Math.atan2(horizontal, up)), Math.hypot(horizontal, up));
    }

    static double eccentricAnomaly(double mean, double eccentricity) {
        double eccentric = mean;
        for (int i = 0; i < 3; i++) {
            eccentric -= (eccentric - eccentricity * Math.sin(eccentric) - mean)
                    / (1 - eccentricity * Math.cos(eccentric));
        }
        return eccentric;
    }

    public static double maximumSolarElevation(LocalDate date, ZoneId zone, double latitude, double longitude) {
        long start = date.atStartOfDay(zone).toEpochSecond();
        long end = date.plusDays(1).atStartOfDay(zone).toEpochSecond() - 1;
        double minimumZenith = at(Instant.ofEpochSecond(start), latitude, longitude, false).zenith;
        // Each six-hour interval is short enough to isolate the daily extrema.
        for (long left = start; left < end; left += 21600) {
            long low = left;
            long high = Math.min(left + 21600, end);
            minimumZenith = Math.min(minimumZenith, at(Instant.ofEpochSecond(high), latitude, longitude, false).zenith);
            while (high - low > 2) {
                long third = (high - low) / 3;
                long first = low + third;
                long second = high - third;
                double firstAngle = at(Instant.ofEpochSecond(first), latitude, longitude, false).zenith;
                double secondAngle = at(Instant.ofEpochSecond(second), latitude, longitude, false).zenith;
                if (firstAngle > secondAngle) low = first;
                else high = second;
            }
            minimumZenith = Math.min(minimumZenith,
                    at(Instant.ofEpochSecond((low + high) / 2), latitude, longitude, false).zenith);
        }
        return apparentElevation(90 - minimumZenith);
    }

    private static double normalize(double degrees) {
        return degrees - 360 * Math.floor(degrees / 360);
    }
}
