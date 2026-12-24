package it.skynow.app.dashboard;

import android.app.Activity;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import it.skynow.app.R;
import it.skynow.app.maps.RadarActivity;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.TimeOffsets;
import it.skynow.app.ui.SkyViews;
import it.skynow.app.weather.DailyWeather;
import it.skynow.app.weather.ForecastSeries;
import it.skynow.app.weather.WeatherCodes;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import org.json.JSONObject;
import it.skynow.app.weather.ForecastData;

/** The Weather dashboard tab: current conditions, warnings, hourly and 10-day forecasts, and a day's details. */
public final class WeatherTab {
    /** Days shown in the forecast list and the day picker. */
    public static final int MAX_DAYS = 10;

    /** State the tab reads from the activity. */
    public interface Host {
        Formats formats();
        /** Whether the forecast location is in Italy. */
        boolean inItaly();
        /** Administrative region of the forecast location, or empty while unknown. */
        String selectedRegion();
        double selectedLatitude();
        double selectedLongitude();
        /** A note about how the location was chosen, or null. */
        String locationNotice();
        /** When the shown forecast was cached, or null for a fresh one. */
        Instant cachedForecastAt();
        void openMap(RadarActivity.Layer layer);
        /** Opens the details of forecast day {@code index}. */
        void showDay(int index);
        /** The phone's position, or NaN while unknown. */
        double deviceLatitude();
        double deviceLongitude();
    }

    private final Activity activity;
    private final SkyViews views;
    private final Host host;
    private TextView localTime;
    private ZoneId localZone;

    // The forecast the tab was last attached with.
    private LinearLayout page;
    private ForecastData forecast;
    private double latitude;
    private double longitude;

    private final WeatherWarnings warnings;
    private final ConditionDetails details;

    public WeatherTab(Activity activity, SkyViews views, Host host) {
        this.activity = activity;
        this.views = views;
        this.host = host;
        warnings = new WeatherWarnings(activity, views, host);
        details = new ConditionDetails(activity, views, host::formats);
    }

    private Formats formats() {
        return host.formats();
    }

    private static String at(JSONObject series, String key, int index) { return ForecastSeries.text(series, key, index); }
    private static double value(JSONObject series, String key, int index) { return ForecastSeries.value(series, key, index); }

    /**
     * Builds the dashboard ({@code day} < 0) or the details of forecast day {@code day}
     * at the end of {@code page}.
     */
    public void attach(LinearLayout page, JSONObject data, int day, double latitude, double longitude) {
        this.page = page;
        this.forecast = new ForecastData(data);
        this.latitude = latitude;
        this.longitude = longitude;
        ForecastSections sections = new ForecastSections(activity, views, host, page, forecast);
        if (day < 0) attachDashboard(sections);
        else new DayDetails(activity, views, host, sections, forecast, longitude).attach(page, day);
    }

    private void attachDashboard(ForecastSections sections) {
        JSONObject current = forecast.current();
        JSONObject hourly = forecast.hourly();
        JSONObject daily = forecast.daily();
        int todayHour = sections.todayHour();
        ForecastData shown = forecast;
        double rainRemaining = DailyWeather.remainingMaximum(hourly, "precipitation_probability", todayHour,
                at(daily, "time", 0));
        ConditionTiles tiles = new ConditionTiles(activity, views, formats(), page);
        String locationNotice = host.locationNotice();
        if (locationNotice != null) page.addView(views.styled(R.style.SkyText_Caption_Muted, locationNotice));
        Instant cachedForecastAt = host.cachedForecastAt();
        if (cachedForecastAt != null) {
            ZoneId zone = forecast.zone();
            ZonedDateTime updated = cachedForecastAt.atZone(zone);
            String timestamp = updated.format(formats().shortDate(true)) + " · " + updated.format(formats().clockFormat());
            views.addSpaced(page, views.styled(R.style.SkyText_Caption_Muted, activity.getString(R.string.cached_forecast, timestamp)), 4);
        }
        sections.title(activity.getString(R.string.now));
        localTime = views.styled(R.style.SkyText_Body, "");
        localTime.setTypeface(localTime.getTypeface(), Typeface.BOLD);
        localZone = forecast.zone();
        page.addView(localTime);
        updateLocalTime(Instant.now());
        View now = sections.inflate(R.layout.weather_now);
        TextView temperature = now.findViewById(R.id.now_temperature);
        double currentTemperature = current.optDouble("temperature_2m");
        temperature.setText(formats().decimalNow ? formats().tempDecimal(currentTemperature)
                : formats().temp(currentTemperature));
        views.setLabelText(now.findViewById(R.id.now_icon),
                WeatherCodes.symbol(current.optInt("weather_code"), current.optInt("is_day") == 0));
        TextView condition = now.findViewById(R.id.now_condition);
        condition.setText(sections.description(current.optInt("weather_code")));
        TextView feelsLike = now.findViewById(R.id.now_feels_like);
        feelsLike.setText(activity.getString(R.string.feels_like_value, formats().temp(current.optDouble("apparent_temperature"))));
        ((TextView) now.findViewById(R.id.now_extremes)).setText(activity.getString(R.string.high_low,
                formats().temp(forecast.day(0).temperatureMax()), formats().temp(forecast.day(0).temperatureMin())));
        if (views.largeText()) {
            // Large text: the description goes under the temperature, aligned to the start.
            LinearLayout summary = now.findViewById(R.id.now_summary);
            ((ViewGroup) summary.getParent()).removeView(summary);
            summary.setGravity(Gravity.START);
            summary.setPadding(0, views.dp(4), 0, views.dp(6));
            condition.setGravity(Gravity.START);
            feelsLike.setGravity(Gravity.START);
            ((LinearLayout) now).addView(summary, 1, new LinearLayout.LayoutParams(-1, -2));
        }
        page.addView(now);
        warnings.attach(page, Instant.now());
        sections.hourlyForecast(todayHour, todayHour + 24, true);
        sections.title(activity.getString(R.string.forecast_10_days));
        attachDays(sections, rainRemaining);
        sections.title(activity.getString(R.string.current_conditions));
        tiles.addCurrent(current.optDouble("wind_speed_10m"), current.optDouble("wind_direction_10m"),
                current.optDouble("relative_humidity_2m"), value(hourly, "dew_point_2m", todayHour),
                value(hourly, "uv_index", todayHour),
                current.optDouble("surface_pressure"), current.optDouble("visibility"),
                current.optDouble("freezing_level_height"), forecast.elevation(),
                tile -> details.open(tile, shown, todayHour));
        airQuality();
        sections.hourlyDetails(0, todayHour, todayHour + 24, true);
    }

    /** Adds a row for each forecast day; {@code rainRemaining} is today's highest chance of rain from now on. */
    private void attachDays(ForecastSections sections, double rainRemaining) {
        DailyWeather[] summaries = sections.summaries();
        for (int index = 0; index < summaries.length; index++) {
            final int selected = index;
            DailyWeather dayWeather = summaries[index];
            int weather = dayWeather.code;
            LinearLayout tile = (LinearLayout) sections.inflate(R.layout.weather_day_row);
            ((TextView) tile.findViewById(R.id.day_date)).setText(sections.date(index));
            LinearLayout values = tile.findViewById(R.id.day_values);
            boolean roomy = views.largeText();
            if (roomy) {
                // Large text: the values go on a second line under the date.
                tile.setOrientation(LinearLayout.VERTICAL);
                tile.getChildAt(0).setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
                values.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
                values.setPadding(0, views.dp(5), 0, 0);
            }
            double probability = index == 0 ? rainRemaining : forecast.day(index).precipitationProbability();
            double displayedProbability = Math.floor(Math.min(probability, 100) / 10) * 10;
            TextView chance = tile.findViewById(R.id.day_chance);
            chance.setText(displayedProbability > 0 ? formats().percent(displayedProbability) : "");
            if (roomy) chance.setGravity(Gravity.START);
            int chanceWidth = Math.max(views.dp(40), Math.max(views.textWidth(chance, formats().percent(100)),
                    views.textWidth(chance, chance.getText().toString())) + views.dp(4));
            chance.setLayoutParams(new LinearLayout.LayoutParams(chanceWidth, -2, roomy ? 1 : 0));
            TextView dayIcon = tile.findViewById(R.id.day_weather);
            views.setLabelText(dayIcon, WeatherCodes.symbol(weather, dayWeather.night));
            dayIcon.setContentDescription(sections.description(weather));
            dayIcon.setLayoutParams(new LinearLayout.LayoutParams(
                    Math.max(views.dp(38), dayIcon.getLineHeight() + views.dp(6)), -2));
            TextView temperatures = tile.findViewById(R.id.day_temperatures);
            temperatures.setText(sections.range(index));
            temperatures.setLayoutParams(new LinearLayout.LayoutParams(Math.max(views.dp(formats().temperatureUnit == 0 ? 70 : 83),
                    views.textWidth(temperatures, sections.range(index)) + views.dp(6)), -2));
            tile.setOnClickListener(v -> host.showDay(selected));
            page.addView(tile);
        }
    }

    /** Forgets the views of a page that is being replaced. */
    public void detach() {
        warnings.detach();
        localTime = null;
    }

    /** Minute update: expire or start warnings and reload the feed when due. */
    public void tick(Instant now) {
        warnings.tick(now);
        updateLocalTime(now);
    }

    /**
     * When the place's offset from UTC differs from the phone's: its clock, time zone and the difference.
     * Then how far away it is, unless it is where the phone is.
     */
    private void updateLocalTime(Instant now) {
        if (localTime == null) return;
        int place = localZone.getRules().getOffset(now).getTotalSeconds();
        int difference = place - ZoneId.systemDefault().getRules().getOffset(now).getTotalSeconds();
        long kilometers = -1;
        double phoneLatitude = host.deviceLatitude();
        double phoneLongitude = host.deviceLongitude();
        if (Double.isFinite(phoneLatitude) && Double.isFinite(phoneLongitude)) {
            float[] meters = new float[1];
            android.location.Location.distanceBetween(phoneLatitude, phoneLongitude, latitude, longitude, meters);
            kilometers = Math.round(meters[0] / 1000);
        }
        android.text.SpannableStringBuilder line = new android.text.SpannableStringBuilder();
        if (difference != 0) {
            java.time.ZonedDateTime there = now.atZone(localZone);
            java.time.LocalDate phoneDate = now.atZone(ZoneId.systemDefault()).toLocalDate();
            // Say so when it is already tomorrow or still yesterday there.
            String day = there.toLocalDate().isAfter(phoneDate) ? activity.getString(R.string.clock_next_day)
                    : there.toLocalDate().isBefore(phoneDate) ? activity.getString(R.string.clock_previous_day) : null;
            String clock = there.format(formats().clockFormat());
            line.append(activity.getString(R.string.local_time, clock, TimeOffsets.utc(place)));
            if (day != null) {
                int end = line.toString().indexOf(clock) + clock.length();
                String note = " (" + day + ")";
                line.insert(end, note);
                line.setSpan(new android.text.style.ForegroundColorSpan(views.accent), end, end + note.length(),
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            line.append(" · ");
            int highlight = line.length();
            line.append(TimeOffsets.difference(difference));
            line.setSpan(new android.text.style.ForegroundColorSpan(views.accent), highlight, line.length(),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        // The distance alone in the same time zone; nothing for the phone's own place.
        if (kilometers >= 1) {
            if (line.length() > 0) line.append(" · ");
            line.append(activity.getString(R.string.distance_away, String.format(formats().appLocale(), "%,d", kilometers)));
        }
        localTime.setVisibility(line.length() > 0 ? View.VISIBLE : View.GONE);
        localTime.setText(line);
    }

    /** Lets a manual refresh reload the warnings immediately. */
    public void resetRefreshThrottles() {
        warnings.resetRefreshThrottle();
    }

    public void refreshWarnings() {
        warnings.refresh();
    }

    public void renderWarnings(Instant now) {
        warnings.render(now);
    }

    private void airQuality() {
        new AirQualityCard(activity, views, formats(), () -> host.openMap(RadarActivity.Layer.AIR_QUALITY), details::openAirQuality)
                .attach(page, latitude, longitude);
    }
}
