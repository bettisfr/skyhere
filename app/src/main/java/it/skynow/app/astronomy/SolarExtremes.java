package it.skynow.app.astronomy;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;

/** Earliest and latest civil-clock sunrises and sunsets in a local calendar year. */
public final class SolarExtremes {
    private static final long STEP_SECONDS = 600;
    private static final double SUNRISE_ZENITH = 90.833;
    private static final Map<Key, Events> CACHE = new LinkedHashMap<>();

    private SolarExtremes() {}

    private record Key(int year, ZoneId zone, double latitude, double longitude) {}

    public record Events(Instant earliestSunrise, Instant latestSunrise, Instant earliestSunset, Instant latestSunset) {}

    public static synchronized Events annual(int year, ZoneId zone, double latitude, double longitude) {
        Key key = new Key(year, zone, latitude, longitude);
        Events result = CACHE.get(key);
        if (result != null) return result;
        result = calculate(year, zone, latitude, longitude);
        if (CACHE.size() >= 4) CACHE.remove(CACHE.keySet().iterator().next());
        CACHE.put(key, result);
        return result;
    }

    private static Events calculate(int year, ZoneId zone, double latitude, double longitude) {
        long start = LocalDate.of(year, 1, 1).atStartOfDay(zone).toEpochSecond();
        long end = LocalDate.of(year + 1, 1, 1).atStartOfDay(zone).toEpochSecond();
        Instant earliestRise = null, latestRise = null, earliestSet = null, latestSet = null;
        double previous = altitude(start, latitude, longitude);
        for (long left = start; left < end; ) {
            long right = Math.min(left + STEP_SECONDS, end);
            double following = altitude(right, latitude, longitude);
            if ((previous >= 0) != (following >= 0)) {
                boolean rising = following >= 0;
                Instant event = crossing(left, right, rising, latitude, longitude);
                if (event.getEpochSecond() < end) {
                    if (rising) {
                        if (earliestRise == null || clock(event, zone) < clock(earliestRise, zone)) earliestRise = event;
                        if (latestRise == null || clock(event, zone) > clock(latestRise, zone)) latestRise = event;
                    } else {
                        if (earliestSet == null || clock(event, zone) < clock(earliestSet, zone)) earliestSet = event;
                        if (latestSet == null || clock(event, zone) > clock(latestSet, zone)) latestSet = event;
                    }
                }
            }
            left = right;
            previous = following;
        }
        return new Events(earliestRise, latestRise, earliestSet, latestSet);
    }

    private static int clock(Instant time, ZoneId zone) {
        return time.atZone(zone).toLocalTime().toSecondOfDay();
    }

    private static double altitude(long second, double latitude, double longitude) {
        return SUNRISE_ZENITH - SkyPosition.at(Instant.ofEpochSecond(second), latitude, longitude, false).zenith;
    }

    private static Instant crossing(long low, long high, boolean rising, double latitude, double longitude) {
        while (high - low > 1) {
            long middle = (low + high) / 2;
            if ((altitude(middle, latitude, longitude) >= 0) == rising) high = middle;
            else low = middle;
        }
        return Instant.ofEpochSecond(high);
    }
}
