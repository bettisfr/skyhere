package it.skynow.app.weather;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.json.JSONObject;

/**
 * How well something in the sky should be seen, from the forecast cloud cover at that moment.
 *
 * @param level     clouds and the event's own conditions together
 * @param clouds    forecast cloud cover in percent
 * @param uncertain whether the moment is too far ahead for a reliable cloud forecast
 */
public record SkyOutlook(Level level, int clouds, boolean uncertain) {
    /** From best to worst. */
    public enum Level { GREAT, GOOD, FAIR, CLOUDY }

    private static final Duration RELIABLE = Duration.ofDays(5);

    /**
     * @param forecast the forecast of the place, or null
     * @param best     the best level the event can have under a clear sky, for its height, the Moon or its faintness
     * @return null when the forecast does not cover {@code when}
     */
    public static SkyOutlook at(JSONObject forecast, Instant when, Level best, Instant now) {
        double clouds = cloudCover(forecast, when);
        if (Double.isNaN(clouds)) return null;
        SkyOutlook sky = of(clouds, when.isAfter(now.plus(RELIABLE)));
        return sky.level.compareTo(best) > 0 ? sky : new SkyOutlook(best, sky.clouds, sky.uncertain);
    }

    /** The outlook for a cloud cover in percent, whatever there is to see. */
    public static SkyOutlook of(double clouds, boolean uncertain) {
        Level sky = clouds <= 15 ? Level.GREAT : clouds <= 35 ? Level.GOOD : clouds <= 65 ? Level.FAIR : Level.CLOUDY;
        return new SkyOutlook(sky, (int) Math.round(clouds), uncertain);
    }

    /** Cloud cover between the two nearest hours, or NaN. */
    public static double cloudCover(JSONObject forecast, Instant when) {
        JSONObject hourly = forecast == null ? null : forecast.optJSONObject("hourly");
        if (hourly == null || hourly.optJSONArray("time") == null) return Double.NaN;
        // The forecast writes every hour with the offset in force when it was issued, also after a clock change.
        ZoneOffset offset = ZoneOffset.ofTotalSeconds(forecast.optInt("utc_offset_seconds"));
        int length = ForecastSeries.length(hourly);
        if (length == 0) return Double.NaN;
        long first = LocalDateTime.parse(ForecastSeries.text(hourly, "time", 0)).toEpochSecond(offset);
        double hours = (when.getEpochSecond() - first) / 3600.0;
        int before = (int) Math.floor(hours);
        if (before < 0 || before >= length) return Double.NaN;
        double from = ForecastSeries.value(hourly, "cloud_cover", before);
        double to = before + 1 < length ? ForecastSeries.value(hourly, "cloud_cover", before + 1) : from;
        return from + (to - from) * (hours - before);
    }
}
