package it.skynow.app.dashboard;

import android.app.Activity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import it.skynow.app.R;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.SkyViews;
import it.skynow.app.weather.DailyWeather;
import it.skynow.app.weather.ForecastData;
import it.skynow.app.weather.ForecastDay;
import it.skynow.app.weather.ForecastSeries;
import it.skynow.app.weather.WeatherCodes;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import org.json.JSONObject;

/** The page of one forecast day: the day picker, its weather, hours and conditions. */
final class DayDetails {
    private final Activity activity;
    private final SkyViews views;
    private final WeatherTab.Host host;
    private final ForecastSections sections;
    private final ForecastData forecast;
    private final double longitude;

    DayDetails(Activity activity, SkyViews views, WeatherTab.Host host, ForecastSections sections, ForecastData forecast,
               double longitude) {
        this.activity = activity;
        this.views = views;
        this.host = host;
        this.sections = sections;
        this.forecast = forecast;
        this.longitude = longitude;
    }

    private Formats formats() {
        return host.formats();
    }

    private static int length(JSONObject series) { return ForecastSeries.length(series); }
    private static String at(JSONObject series, String key, int index) { return ForecastSeries.text(series, key, index); }

    void attach(LinearLayout page, int day) {
        JSONObject hourly = forecast.hourly();
        JSONObject daily = forecast.daily();
        DailyWeather[] summaries = sections.summaries();
        LinearLayout dates = views.carousel(page);
        View selectedChip = null;
        for (int index = 0; index < summaries.length; index++) {
            final int selected = index;
            String key = index == 0 ? activity.getString(R.string.today) : LocalDate.parse(at(daily, "time", index)).format(DateTimeFormatter.ofPattern("EEE", formats().appLocale()));
            DailyWeather summary = summaries[index];
            int chipWeather = summary.code;
            String chipRange = sections.range(index);
            TextView chip = (TextView) activity.getLayoutInflater().inflate(R.layout.weather_day_chip, dates, false);
            views.setLabelText(chip, key + "\n" + WeatherCodes.symbol(chipWeather, summary.night) + "\n" + chipRange);
            chip.setOnClickListener(v -> host.showDay(selected));
            chip.setContentDescription(key + ", " + sections.description(chipWeather) + ", " + chipRange);
            chip.setSelected(index == day);
            int chipWidth = Math.max(views.dp(74), views.textWidth(chip, chipRange) + views.dp(22));
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(chipWidth, -2);
            if (index > 0) size.leftMargin = views.dp(8);
            dates.addView(chip, size);
            if (index == day) selectedChip = chip;
        }
        View active = selectedChip;
        HorizontalScrollView strip = (HorizontalScrollView) dates.getParent();
        if (active != null) strip.post(() -> strip.scrollTo(active.getLeft() - (strip.getWidth() - active.getWidth()) / 2, 0));
        DailyWeather summary = summaries[day];
        int weather = summary.code;
        sections.title(sections.date(day));
        String temperatureRange = sections.range(day);
        View header = sections.inflate(R.layout.weather_day_header);
        TextView dailyTemperature = header.findViewById(R.id.day_headline);
        views.setLabelText(dailyTemperature, temperatureRange + "  " + WeatherCodes.symbol(weather, summary.night));
        dailyTemperature.setContentDescription(temperatureRange);
        ((TextView) header.findViewById(R.id.day_condition)).setText(sections.description(weather));
        if (summary.eventTime != null) {
            TextView note = header.findViewById(R.id.day_note);
            note.setText(weatherNote(summary));
            note.setVisibility(View.VISIBLE);
        }
        page.addView(header);
        String date = at(daily, "time", day);
        int start = 0;
        while (start < length(hourly) && !at(hourly, "time", start).startsWith(date)) start++;
        int end = start;
        while (end < length(hourly) && at(hourly, "time", end).startsWith(date)) end++;
        if (day == 0) start = sections.todayHour();
        sections.hourlyForecast(start, end, day == 0);
        sections.title(activity.getString(R.string.daily_conditions));
        // The day's average wind, like the humidity beside it; the hourly details show the highest.
        new ConditionTiles(activity, views, formats(), page, sections::openHourlyDetails).addDaily(
                DailyWeather.hourlySummary(hourly, "wind_speed_10m", date, false),
                forecast.day(day).windDirection(), forecast.day(day).humidity(), forecast.day(day).uv(),
                dailySunTimes(daily, day));
        sections.hourlyDetails(day, start, end, day == 0);
    }

    private LinearLayout dailySunTimes(JSONObject daily, int index) {
        LinearLayout tile = (LinearLayout) sections.inflate(R.layout.weather_sun_times);
        ForecastDay selected = forecast.day(index);
        long seconds = selected.daylightSeconds();
        boolean polar = SunMoonSection.isPolarDaylight(seconds);
        if (polar) {
            TextView status = tile.findViewById(R.id.sun_status);
            status.setText(SunMoonSection.polarDaylightLabel(seconds));
            status.setVisibility(View.VISIBLE);
        }
        ((TextView) tile.findViewById(R.id.sun_rise)).setText(polar ? "—" : formats().clock(at(daily, "sunrise", index)));
        ((TextView) tile.findViewById(R.id.sun_noon)).setText(SunMoonSection.solarNoon(daily, index, longitude,
                forecast.zone(), formats()));
        ((TextView) tile.findViewById(R.id.sun_set)).setText(polar ? "—" : formats().clock(at(daily, "sunset", index)));
        return tile;
    }

    private String weatherNote(DailyWeather summary) {
        return activity.getString(R.string.forecast_weather_event, sections.description(summary.eventCode), formats().clock(summary.eventTime));
    }
}
