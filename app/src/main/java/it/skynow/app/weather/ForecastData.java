package it.skynow.app.weather;

import java.time.ZoneId;
import java.util.Map;
import java.util.HashMap;
import org.json.JSONObject;

/** Typed metadata shared by weather and astronomy, alongside the provider's series. */
public final class ForecastData {
    private final JSONObject source;
    private final Map<Integer, ForecastDay> days = new HashMap<>();
    public ForecastData(JSONObject source) { this.source = source; }
    public ForecastDay day(int index) {
        return days.computeIfAbsent(index, i -> ForecastDay.read(daily(), i));
    }
    public ZoneId zone() { return ZoneId.of(source.optString("timezone", "UTC")); }
    public double elevation() { return source.optDouble("elevation"); }
    public JSONObject daily() { return source.optJSONObject("daily"); }
    public JSONObject hourly() { return source.optJSONObject("hourly"); }
    public JSONObject current() { return source.optJSONObject("current"); }
}
