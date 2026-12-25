package it.skynow.app.astronomy;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * The day and the night at one place, kept until either is over: they take too long to work out
 * each time the page is opened.
 */
public final class SkyToday {
    private static SkyToday last;

    public final SkyDay day;
    /** Null when the Sun does not set. */
    public final Tonight tonight;
    private final Instant from;
    private final LocalDate date;
    private final ZoneId zone;

    private SkyToday(Instant now, ZoneId zone, double latitude, double longitude) {
        from = now;
        date = now.atZone(zone).toLocalDate();
        this.zone = zone;
        day = new SkyDay(date, zone, latitude, longitude);
        tonight = Tonight.at(now, zone, latitude, longitude);
    }

    /** From any thread; waits when another one is already working it out. */
    public static synchronized SkyToday at(Instant now, ZoneId zone, double latitude, double longitude) {
        if (last == null || !last.holds(now, zone, latitude, longitude)) last = new SkyToday(now, zone, latitude, longitude);
        return last;
    }

    private boolean holds(Instant now, ZoneId zone, double latitude, double longitude) {
        return day.latitude == latitude && day.longitude == longitude && this.zone.equals(zone)
                && !now.isBefore(from) && now.atZone(zone).toLocalDate().equals(date)
                && (tonight == null || now.getEpochSecond() < tonight.night.end());
    }
}
