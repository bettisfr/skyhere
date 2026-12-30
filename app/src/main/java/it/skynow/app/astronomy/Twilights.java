package it.skynow.app.astronomy;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/** When the Sun crosses the horizon and the end of each twilight on one day. */
public final class Twilights {
    /** Degrees of the Sun's center at sunrise and sunset, and at the end of civil, nautical and astronomical twilight. */
    public static final double[] LIMITS = {SkyPosition.RISE_SET, -6, -12, -18};
    private static final int HALF_DAY = 43_200;

    /** By {@link #LIMITS}; null where the Sun stays above or below all morning or evening. */
    public final Instant[] morning = new Instant[LIMITS.length], evening = new Instant[LIMITS.length];

    public Twilights(LocalDate date, ZoneId zone, double latitude, double longitude) {
        long noon = date.atTime(SkyPath.solarNoon(date, longitude, zone)).atZone(zone).toEpochSecond();
        for (int i = 0; i < LIMITS.length; i++) {
            morning[i] = crossing(noon - HALF_DAY, noon, LIMITS[i], latitude, longitude);
            evening[i] = crossing(noon + HALF_DAY, noon, LIMITS[i], latitude, longitude);
        }
    }

    /** Degrees of the Sun's center above the horizon, without refraction. */
    static double elevation(long second, double latitude, double longitude) {
        return 90 - SkyPosition.at(Instant.ofEpochSecond(second), latitude, longitude, false).zenith;
    }

    private static Instant crossing(long low, long high, double limit, double latitude, double longitude) {
        if (elevation(low, latitude, longitude) >= limit || elevation(high, latitude, longitude) < limit) return null;
        while (Math.abs(high - low) > 1) {
            long middle = (low + high) / 2;
            if (elevation(middle, latitude, longitude) >= limit) high = middle;
            else low = middle;
        }
        return Instant.ofEpochSecond(high);
    }
}
