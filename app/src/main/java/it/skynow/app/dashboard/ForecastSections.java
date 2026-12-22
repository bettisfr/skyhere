package it.skynow.app.dashboard;

import android.app.Activity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import it.skynow.app.R;
import it.skynow.app.maps.RadarActivity;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.SkyViews;
import it.skynow.app.weather.DailyWeather;
import it.skynow.app.weather.ForecastData;
import it.skynow.app.weather.ForecastSeries;
import it.skynow.app.weather.WeatherCodes;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import org.json.JSONObject;

/** The parts of a forecast page that the Weather dashboard and a day's details share, added at the end of a page. */
final class ForecastSections {
    private final Activity activity;
    private final SkyViews views;
    private final WeatherTab.Host host;
    private final LinearLayout page;
    private final ForecastData forecast;
    private View hourlyDetails;

    ForecastSections(Activity activity, SkyViews views, WeatherTab.Host host, LinearLayout page, ForecastData forecast) {
        this.activity = activity;
        this.views = views;
        this.host = host;
        this.page = page;
        this.forecast = forecast;
    }

    private Formats formats() {
        return host.formats();
    }

    private static int length(JSONObject series) { return ForecastSeries.length(series); }
    private static String at(JSONObject series, String key, int index) { return ForecastSeries.text(series, key, index); }
    private static double value(JSONObject series, String key, int index) { return ForecastSeries.value(series, key, index); }

    String description(int code) {
        return WeatherCodes.description(activity, code);
    }

    /** Inflates {@code layout} with the page's layout parameters, without adding it. */
    View inflate(int layout) {
        return activity.getLayoutInflater().inflate(layout, page, false);
    }

    TextView title(String text) {
        TextView title = views.sectionTitle(text);
        page.addView(title);
        return title;
    }

    /** The hourly row of the present hour. */
    int todayHour() {
        JSONObject current = forecast.current();
        JSONObject hourly = forecast.hourly();
        LocalDateTime localHour = LocalDateTime.now(forecast.zone())
                .truncatedTo(ChronoUnit.HOURS);
        String time = current.optString("time");
        String today = at(forecast.daily(), "time", 0);
        if (localHour.toLocalDate().toString().equals(today)) {
            String hour = localHour.format(DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH", Locale.US));
            for (int i = 0; i < length(hourly); i++) {
                if (at(hourly, "time", i).startsWith(hour)) return i;
            }
        }
        if (time.length() < 13) return 0;
        for (int i = 0; i < length(hourly); i++) if (at(hourly, "time", i).startsWith(time.substring(0, 13))) return i;
        return 0;
    }

    /** The date of forecast day {@code index} as a heading. */
    String date(int index) {
        if (index == 0) return activity.getString(R.string.today);
        return LocalDate.parse(at(forecast.daily(), "time", index)).format(DateTimeFormatter.ofPattern(formats().italian() ? "EEEE d MMM" : "EEEE, MMM d", formats().appLocale()));
    }

    /** Highest and lowest temperature of forecast day {@code index}. */
    String range(int index) {
        return formats().temp(forecast.day(index).temperatureMax()) + "/" + formats().temp(forecast.day(index).temperatureMin());
    }

    private String rainChance(JSONObject data, String key, int index) {
        double chance = value(data, key, index);
        return chance > 0 ? formats().number(chance, "%.0f") + "%" : "";
    }

    /** The weather that stands for each forecast day; today's counts only the hours left. */
    DailyWeather[] summaries() {
        JSONObject daily = forecast.daily();
        DailyWeather[] summaries = new DailyWeather[Math.min(WeatherTab.MAX_DAYS, length(daily))];
        int todayHour = todayHour();
        for (int index = 0; index < summaries.length; index++) {
            int fallback = index == 0 ? forecast.current().optInt("weather_code") : (int) forecast.day(index).weatherCode();
            summaries[index] = DailyWeather.summarize(forecast.hourly(), index == 0 ? todayHour : 0,
                    at(daily, "time", index), fallback);
        }
        return summaries;
    }

    /** Adds the strip of hours from {@code start} to {@code end}; {@code now} when the first is the present one. */
    void hourlyForecast(int start, int end, boolean now) {
        JSONObject hourly = forecast.hourly();
        title(activity.getString(R.string.hourly_forecast));
        LinearLayout box = views.card();
        LinearLayout hours = views.carousel(box);
        int hourWidth = -1;
        for (int i = start; i < Math.min(end, length(hourly)); i++) {
            View cell = activity.getLayoutInflater().inflate(R.layout.weather_hour, hours, false);
            TextView timeLabel = cell.findViewById(R.id.hour_time);
            timeLabel.setText(now && i == start ? activity.getString(R.string.now) : formats().clock(at(hourly, "time", i)));
            if (hourWidth < 0) {
                hourWidth = Math.max(views.dp(67), views.textWidth(timeLabel, formats().clock24 ? "23:00" : "12:00 PM") + views.dp(12));
            }
            ((TextView) cell.findViewById(R.id.hour_temperature)).setText(formats().temp(value(hourly, "temperature_2m", i)));
            ((TextView) cell.findViewById(R.id.hour_chance)).setText(rainChance(hourly, "precipitation_probability", i));
            int code = (int) value(hourly, "weather_code", i);
            TextView weather = cell.findViewById(R.id.hour_weather);
            views.setLabelText(weather, WeatherCodes.symbol(code, value(hourly, "is_day", i) == 0));
            weather.setContentDescription(description(code));
            hours.addView(cell, new LinearLayout.LayoutParams(hourWidth, -2));
        }
        page.addView(box);
    }

    /** Adds the map links and the hourly charts of forecast day {@code index}. */
    void hourlyDetails(int index, int start, int end, boolean now) {
        addWeatherMaps();
        title(activity.getString(R.string.hourly_details));
        hourlyDetails = new HourlyDetails(activity, views, formats())
                .create(page, forecast.hourly(), forecast.daily(), index, start, end, now, forecast.elevation());
        page.addView(hourlyDetails);
    }

    /** Shows the chart of button {@code buttonId} of the hourly details and scrolls to it. */
    void openHourlyDetails(int buttonId) {
        View box = hourlyDetails;
        if (box == null || !box.isAttachedToWindow()) return;
        box.findViewById(buttonId).performClick();
        box.post(() -> {
            if (!box.isAttachedToWindow()) return;
            android.graphics.Rect target = new android.graphics.Rect(0, 0, box.getWidth(), box.getHeight());
            box.requestRectangleOnScreen(target, false);
        });
    }

    private void addWeatherMaps() {
        title(activity.getString(R.string.weather_maps));
        View section = inflate(R.layout.weather_maps);
        section.findViewById(R.id.weather_radar).setOnClickListener(v ->
                host.openMap(host.inItaly() ? RadarActivity.Layer.RADAR : RadarActivity.Layer.RAINVIEWER));
        section.findViewById(R.id.weather_satellite).setOnClickListener(v -> host.openMap(RadarActivity.Layer.SATELLITE));
        section.findViewById(R.id.weather_webcams).setOnClickListener(v ->
                host.openMap(RadarActivity.Layer.WEBCAMS));
        page.addView(section);
    }
}
