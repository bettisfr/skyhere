package it.skynow.app.weather;

import it.skynow.app.net.Background;
import it.skynow.app.net.HttpText;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.IOException;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.FutureTask;
import java.net.URLEncoder;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

public final class OpenMeteo {
    public static final int UPCOMING_ASTRONOMY_DAYS = 16;
    private static final int FORECAST_DAYS = 16;
    private static final String ASTRONOMY = "sunrise,sunset,moonrise,moonset,moon_phase";
    private static final java.util.List<String> ASTRONOMY_FIELDS = java.util.Arrays.asList(ASTRONOMY.split(","));
    private static final String CURRENT = "temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,wind_speed_10m,wind_direction_10m,surface_pressure,is_day,visibility,freezing_level_height";
    private static final String HOURLY = "temperature_2m,apparent_temperature,weather_code,precipitation,precipitation_probability,wind_speed_10m,wind_gusts_10m,wind_direction_10m,relative_humidity_2m,dew_point_2m,uv_index,uv_index_clear_sky,is_day,cloud_cover,surface_pressure,visibility,freezing_level_height,snowfall_height";
    private static final String DAILY = "weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset,moonrise,moonset,moon_phase,uv_index_max,precipitation_sum,precipitation_probability_max,wind_speed_10m_max,wind_direction_10m_dominant,relative_humidity_2m_mean";
    private static final DateTimeFormatter WEATHER_TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm", java.util.Locale.ROOT);

    public static JSONObject forecast(double latitude, double longitude) throws Exception {
        // The regional model covers Italy and surrounding land, and only provides three days.
        boolean nearItaly = latitude >= 35.4 && latitude <= 47.2 && longitude >= 6.5 && longitude <= 19.0;
        FutureTask<JSONObject> best = request(latitude, longitude, "best_match", FORECAST_DAYS);
        FutureTask<JSONObject> ecmwf = request(latitude, longitude, "ecmwf_ifs", FORECAST_DAYS);
        FutureTask<JSONObject> regional = nearItaly
                ? request(latitude, longitude, "italia_meteo_arpae_icon_2i", 3)
                : null;
        JSONObject bestMatch, global, local;
        try {
            bestMatch = best.get();
            global = ecmwf.get();
            local = regional == null ? null : regional.get();
        } finally {
            best.cancel(true);
            ecmwf.cancel(true);
            if (regional != null) regional.cancel(true);
        }
        if (bestMatch == null && global == null) throw new IOException("Open-Meteo forecast unavailable");
        JSONObject forecast = bestMatch != null ? bestMatch : global;
        if (global != null && bestMatch != null) {
            String firstExtendedDay = forecast.getJSONObject("daily").getJSONArray("time").optString(3);
            if (!firstExtendedDay.isEmpty()) {
                overlay(forecast.getJSONObject("hourly"), global.optJSONObject("hourly"), firstExtendedDay);
                overlay(forecast.getJSONObject("daily"), global.optJSONObject("daily"), firstExtendedDay);
            }
        }
        if (local != null) {
            JSONObject current = local.optJSONObject("current");
            if (current != null && !current.isNull("temperature_2m") && !current.isNull("weather_code")) {
                JSONObject fallback = forecast.getJSONObject("current");
                if (current.optString("time").equals(fallback.optString("time"))) {
                    for (String field : new String[]{"visibility", "freezing_level_height"}) {
                        if (current.isNull(field) && !fallback.isNull(field)) current.put(field, fallback.get(field));
                    }
                }
                forecast.put("current", current);
            }
            overlay(forecast.getJSONObject("hourly"), local.optJSONObject("hourly"), "");
            overlay(forecast.getJSONObject("daily"), local.optJSONObject("daily"), "");
        }
        return forecast;
    }

    private static FutureTask<JSONObject> request(double latitude, double longitude, String model, int days) {
        FutureTask<JSONObject> task = new FutureTask<>(() -> {
            try {
                JSONObject forecast = read("https://api.open-meteo.com/v1/forecast?latitude=" + latitude
                        + "&longitude=" + longitude + "&timezone=auto&timeformat=unixtime&forecast_days=" + days
                        + "&models=" + model + "&current=" + CURRENT + "&hourly=" + HOURLY + "&daily=" + DAILY);
                if (forecast.has("current") && forecast.has("hourly") && forecast.has("daily")) {
                    formatForecastTimes(forecast);
                    return forecast;
                }
            } catch (Exception error) {
                android.util.Log.w("MeteoLocale", "Forecast model unavailable: " + model, error);
            }
            return null;
        });
        Background.IO.execute(task);
        return task;
    }

    private static void formatForecastTimes(JSONObject forecast) throws org.json.JSONException {
        // Match the API's ISO date/hour boundaries while retaining event seconds.
        ZoneOffset offset = ZoneOffset.ofTotalSeconds(forecast.getInt("utc_offset_seconds"));
        JSONObject current = forecast.getJSONObject("current");
        current.put("time", Instant.ofEpochSecond(current.getLong("time")).atOffset(offset).format(WEATHER_TIME));
        formatTimes(forecast.getJSONObject("hourly").getJSONArray("time"), offset, WEATHER_TIME);
        formatDailyTimes(forecast.getJSONObject("daily"), offset, offset);
    }

    public static JSONObject astronomyDays(double latitude, double longitude, LocalDate start, LocalDate end) throws Exception {
        JSONObject response = read("https://seasonal-api.open-meteo.com/v1/seasonal?latitude=" + latitude
                + "&longitude=" + longitude + "&timezone=auto&timeformat=unixtime&start_date=" + start
                + "&end_date=" + end + "&daily=" + ASTRONOMY);
        JSONObject daily = response.getJSONObject("daily");
        ZoneOffset dateOffset = ZoneOffset.ofTotalSeconds(response.getInt("utc_offset_seconds"));
        formatDailyTimes(daily, dateOffset, ZoneId.of(response.getString("timezone")));
        return daily;
    }

    private static void formatDailyTimes(JSONObject daily, ZoneOffset offset, ZoneId eventZone) throws org.json.JSONException {
        formatTimes(daily.getJSONArray("time"), offset, DateTimeFormatter.ISO_LOCAL_DATE);
        for (String event : new String[]{"sunrise", "sunset", "moonrise", "moonset"}) {
            JSONArray times = daily.optJSONArray(event);
            if (times != null) formatTimes(times, eventZone, DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        }
    }

    private static void formatTimes(JSONArray times, ZoneId zone, DateTimeFormatter format) throws org.json.JSONException {
        for (int i = 0; i < times.length(); i++) {
            if (times.isNull(i)) continue;
            times.put(i, Instant.ofEpochSecond(times.getLong(i)).atZone(zone).format(format));
        }
    }

    private static void overlay(JSONObject target, JSONObject source, String from) throws org.json.JSONException {
        if (source == null) return;
        JSONArray sourceTimes = source.getJSONArray("time");
        JSONArray targetTimes = target.getJSONArray("time");
        Map<String, Integer> positions = new HashMap<>();
        for (int i = 0; i < targetTimes.length(); i++) positions.put(targetTimes.getString(i), i);
        Iterator<String> keys = source.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            // The weather models can snap the same location to different grid points.
            if (key.equals("time") || ASTRONOMY_FIELDS.contains(key)) continue;
            JSONArray sourceValues = source.optJSONArray(key);
            JSONArray targetValues = target.optJSONArray(key);
            if (sourceValues == null || targetValues == null) continue;
            for (int i = 0; i < sourceTimes.length(); i++) {
                String time = sourceTimes.getString(i);
                Integer targetIndex = positions.get(time);
                if (targetIndex != null && time.compareTo(from) >= 0 && !sourceValues.isNull(i)) {
                    targetValues.put(targetIndex, sourceValues.get(i));
                }
            }
        }
    }

    public static JSONObject search(String query, String language) throws Exception {
        return read("https://geocoding-api.open-meteo.com/v1/search?count=12&language=" + language + "&name="
                + URLEncoder.encode(query, "UTF-8"));
    }

    public static ZoneId timeZone(double latitude, double longitude) throws Exception {
        JSONObject result = read("https://api.open-meteo.com/v1/forecast?latitude=" + latitude + "&longitude=" + longitude
                + "&timezone=auto&forecast_days=1&daily=sunrise");
        return ZoneId.of(result.getString("timezone"));
    }

    /** Current temperature, weather code and day flag for several places at once, in their order. */
    public static JSONArray currentWeather(double[] latitudes, double[] longitudes) throws Exception {
        StringBuilder lat = new StringBuilder();
        StringBuilder lon = new StringBuilder();
        for (int i = 0; i < latitudes.length; i++) {
            if (i > 0) {
                lat.append(',');
                lon.append(',');
            }
            lat.append(latitudes[i]);
            lon.append(longitudes[i]);
        }
        String body = HttpText.read("https://api.open-meteo.com/v1/forecast?latitude=" + lat + "&longitude=" + lon
                + "&current=temperature_2m,weather_code,is_day&timezone=auto");
        // One place comes back as an object, several as an array.
        JSONArray places = body.trim().startsWith("[") ? new JSONArray(body) : new JSONArray().put(new JSONObject(body));
        JSONArray current = new JSONArray();
        for (int i = 0; i < places.length(); i++) current.put(places.getJSONObject(i).optJSONObject("current"));
        return current;
    }

    private static final String AIR_QUALITY = "https://air-quality-api.open-meteo.com/v1/air-quality?";

    private static final String[] AIR_QUALITY_FIELDS =
            {"european_aqi", "pm2_5", "pm10", "ozone", "nitrogen_dioxide", "sulphur_dioxide", "dust"};

    /** The current air quality, or null when the service has no reading for the place. */
    public static JSONObject airQuality(double latitude, double longitude) throws Exception {
        String query = AIR_QUALITY + "latitude=" + latitude + "&longitude=" + longitude
                + "&current=" + String.join(",", AIR_QUALITY_FIELDS);
        try {
            JSONObject current = read(query).optJSONObject("current");
            if (hasUsableAirQualityIndex(current)) return current;
        } catch (Exception unavailable) {
            android.util.Log.w("SkyHere", "Default air quality model unavailable", unavailable);
        }
        JSONObject global = read(query + "&domains=cams_global").optJSONObject("current");
        return hasUsableAirQualityIndex(global) ? global : null;
    }

    private static boolean hasUsableAirQualityIndex(JSONObject current) {
        if (current == null) return false;
        double index = current.optDouble("european_aqi");
        return Double.isFinite(index) && index >= 0 && hasAirQualityReading(current);
    }

    /**
     * False when every value is zero: the service sends zeros while its model run is missing, and real air,
     * ozone in particular, is never that clean.
     */
    static boolean hasAirQualityReading(JSONObject current) {
        for (String field : AIR_QUALITY_FIELDS) {
            double value = current.optDouble(field);
            if (Double.isFinite(value) && value != 0) return true;
        }
        return false;
    }

    private static JSONObject read(String address) throws Exception {
        return new JSONObject(HttpText.read(address));
    }
}
