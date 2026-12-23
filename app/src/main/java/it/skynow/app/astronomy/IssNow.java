package it.skynow.app.astronomy;

import android.content.Context;
import java.io.IOException;
import java.time.Instant;
import sgp4.SGP4;
import sgp4.TLE;

/** Where the International Space Station is at a moment, and the path it draws over the ground. */
public final class IssNow {
    private static final double EARTH_RADIUS_KM = 6378.137, FLATTENING = 1 / 298.257223563;
    /** About one orbit. */
    private static final int TRACK_SECONDS = 93 * 60, TRACK_STEP = 60;

    /** Degrees, north and east positive. */
    public final double latitude, longitude;
    public final double heightKm, speedKmPerSecond;
    public final boolean sunlit;
    /** Degrees along the orbit from the point nearest the Sun, in the direction of motion. */
    final double orbitAngle;
    /** Half the arc of the orbit in Earth's shadow, in degrees; 0 when it never enters it. */
    final double shadowHalfArc;
    final double radiusRatio;
    /** Latitude and longitude every minute, from an orbit ago to an orbit ahead. */
    final double[][] track;
    final Instant time;

    private IssNow(TLE orbit, Instant now) throws IOException {
        time = now;
        double[][] state = state(orbit, now.toEpochMilli());
        double[] r = state[0], v = state[1];
        double[] ground = ground(r, now.toEpochMilli());
        latitude = ground[0];
        longitude = ground[1];
        heightKm = ground[2];
        speedKmPerSecond = Math.sqrt(dot(v, v));
        double range = Math.sqrt(dot(r, r));
        radiusRatio = range / EARTH_RADIUS_KM;

        double[] overhead = SkyPosition.subsolarPoint(now);
        double sunAngle = Math.toRadians(overhead[1]) + sidereal(now.toEpochMilli()), declination = Math.toRadians(overhead[0]);
        double[] sun = {Math.cos(declination) * Math.cos(sunAngle), Math.cos(declination) * Math.sin(sunAngle), Math.sin(declination)};
        double[] normal = unit(cross(r, v));
        double tilt = dot(sun, normal);
        double[] noon = unit(new double[]{sun[0] - tilt * normal[0], sun[1] - tilt * normal[1], sun[2] - tilt * normal[2]});
        orbitAngle = Math.toDegrees(Math.atan2(dot(r, cross(normal, noon)), dot(r, noon)));
        double edge = Math.sqrt(1 - 1 / (radiusRatio * radiusRatio)) / Math.sqrt(1 - tilt * tilt);
        shadowHalfArc = edge >= 1 ? 0 : Math.toDegrees(Math.acos(edge));
        sunlit = 180 - Math.abs(orbitAngle) > shadowHalfArc;

        track = new double[2 * TRACK_SECONDS / TRACK_STEP + 1][];
        for (int i = 0; i < track.length; i++) {
            long at = now.toEpochMilli() + (i * TRACK_STEP - TRACK_SECONDS) * 1000L;
            track[i] = ground(state(orbit, at)[0], at);
        }
    }

    /** Downloads the orbital elements when the saved ones are old: call it off the main thread. */
    public static IssNow at(Context context, Instant now) throws IOException {
        return new IssNow(IssOrbitalElements.get(context, now), now);
    }

    /** Kilometres along the ground to a place. */
    public double groundDistanceKm(double latitude, double longitude) {
        double a = Math.toRadians(latitude), b = Math.toRadians(this.latitude);
        double cosine = Math.sin(a) * Math.sin(b) + Math.cos(a) * Math.cos(b) * Math.cos(Math.toRadians(longitude - this.longitude));
        return 6371 * Math.acos(Math.max(-1, Math.min(1, cosine)));
    }

    private static double[][] state(TLE orbit, long millis) throws IOException {
        double[][] state = orbit.getRV((millis - orbit.getEpoch().getTime()) / 60000.0);
        if (orbit.getSgp4Error() != 0) throw new IOException("Could not propagate ISS orbit");
        return state;
    }

    private static double sidereal(long millis) {
        return SGP4.gstime(2440587.5 + millis / 86_400_000.0);
    }

    /** Geodetic latitude and longitude in degrees, and height in km. */
    private static double[] ground(double[] r, long millis) {
        double longitude = Math.toDegrees(Math.IEEEremainder(Math.atan2(r[1], r[0]) - sidereal(millis), 2 * Math.PI));
        double across = Math.hypot(r[0], r[1]), squared = FLATTENING * (2 - FLATTENING);
        double latitude = Math.atan2(r[2], across), radius = EARTH_RADIUS_KM;
        for (int i = 0; i < 5; i++) {
            radius = EARTH_RADIUS_KM / Math.sqrt(1 - squared * Math.pow(Math.sin(latitude), 2));
            latitude = Math.atan2(r[2] + radius * squared * Math.sin(latitude), across);
        }
        return new double[]{Math.toDegrees(latitude), longitude, across / Math.cos(latitude) - radius};
    }

    private static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static double[] unit(double[] a) {
        double length = Math.sqrt(dot(a, a));
        return new double[]{a[0] / length, a[1] / length, a[2] / length};
    }
}
