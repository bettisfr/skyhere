package it.skynow.app.weather;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.json.JSONObject;

/** A provider day with missing numeric observations represented by NaN and missing events by null. */
public record ForecastDay(LocalDate date, LocalDateTime sunrise, LocalDateTime sunset,
        LocalDateTime moonrise, LocalDateTime moonset, double moonPhase, double weatherCode,
        double temperatureMax, double temperatureMin, double precipitationProbability,
        double windDirection, double humidity, double uv) {
    public static ForecastDay read(JSONObject series, int index) {
        return new ForecastDay(LocalDate.parse(ForecastSeries.text(series, "time", index)),
                event(series, "sunrise", index), event(series, "sunset", index),
                event(series, "moonrise", index), event(series, "moonset", index),
                ForecastSeries.value(series, "moon_phase", index), ForecastSeries.value(series, "weather_code", index),
                ForecastSeries.value(series, "temperature_2m_max", index), ForecastSeries.value(series, "temperature_2m_min", index),
                ForecastSeries.value(series, "precipitation_probability_max", index),
                ForecastSeries.value(series, "wind_direction_10m_dominant", index),
                ForecastSeries.value(series, "relative_humidity_2m_mean", index), ForecastSeries.value(series, "uv_index_max", index));
    }
    private static LocalDateTime event(JSONObject series, String key, int index) {
        String value = series.optJSONArray(key) == null ? "" : series.optJSONArray(key).optString(index);
        return value.length() < 16 ? null : LocalDateTime.parse(value);
    }
    /** May be used with an events-only series that has no date or weather columns. */
    public static long daylightSeconds(JSONObject series, int index) {
        return daylightSeconds(event(series, "sunrise", index), event(series, "sunset", index));
    }
    private static long daylightSeconds(LocalDateTime rise, LocalDateTime set) {
        return rise == null || set == null ? -1 : Duration.between(rise, set).getSeconds();
    }
    public long daylightSeconds() {
        return daylightSeconds(sunrise, sunset);
    }
    public boolean polarDaylight() { long seconds = daylightSeconds(); return seconds == 0 || seconds == 86400; }
}
