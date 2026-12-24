package it.skynow.app.astronomy;

import io.github.cosinekitty.astronomy.ApsisInfo;
import io.github.cosinekitty.astronomy.Astronomy;
import io.github.cosinekitty.astronomy.Time;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Full moons near perigee, by Fred Espenak's criterion: at the full moon, the Moon has covered at least
 * 90% of the way from the apogee to the perigee of that orbit.
 */
public final class Supermoon {
    private static final double AU_KM = 149_597_870.7;
    private static final double CLOSENESS = .9;

    private Supermoon() {}

    /** Whether there was a supermoon on {@code date} or the day before, in {@code zone}. */
    public static boolean isShownOn(LocalDate date, ZoneId zone) {
        Time full = Astronomy.searchMoonPhase(180, time(date.minusDays(1).atStartOfDay(zone).toInstant()), 2);
        return full != null && instant(full).isBefore(date.plusDays(1).atStartOfDay(zone).toInstant())
                && isSupermoon(full);
    }

    /** The supermoon of the perigee at {@code perigee}, or null when its full moon is too far away in time. */
    public static Instant near(Instant perigee) {
        Time full = Astronomy.searchMoonPhase(180, time(perigee).addDays(-7), 14);
        return full != null && isSupermoon(full) ? instant(full) : null;
    }

    static boolean isSupermoon(Time full) {
        // The perigee and the apogee on either side of the full moon.
        ApsisInfo before = Astronomy.searchLunarApsis(full.addDays(-20));
        ApsisInfo after = Astronomy.nextLunarApsis(before);
        while (after.getTime().getUt() < full.getUt()) {
            before = after;
            after = Astronomy.nextLunarApsis(after);
        }
        double nearest = Math.min(before.getDistanceKm(), after.getDistanceKm());
        double farthest = Math.max(before.getDistanceKm(), after.getDistanceKm());
        double distance = Astronomy.eclipticGeoMoon(full).getDist() * AU_KM;
        return farthest - distance >= CLOSENESS * (farthest - nearest);
    }

    private static Time time(Instant instant) {
        return Time.fromMillisecondsSince1970(instant.toEpochMilli());
    }

    private static Instant instant(Time time) {
        return Instant.ofEpochMilli(time.toMillisecondsSince1970());
    }
}
