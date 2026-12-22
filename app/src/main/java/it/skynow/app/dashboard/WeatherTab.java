package it.skynow.app.dashboard;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import it.skynow.app.R;
import it.skynow.app.maps.RadarActivity;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.TimeOffsets;
import it.skynow.app.ui.SignalColors;
import it.skynow.app.ui.SkyViews;
import it.skynow.app.weather.AirQualityBand;
import it.skynow.app.weather.DailyWeather;
import it.skynow.app.weather.ForecastSeries;
import it.skynow.app.weather.WeatherCodes;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import org.json.JSONObject;
import it.skynow.app.weather.ForecastData;
import it.skynow.app.weather.ForecastDay;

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
    private int day = -1;
    private double latitude;
    private double longitude;

    private final WeatherWarnings warnings;
    private View hourlyDetails;

    public WeatherTab(Activity activity, SkyViews views, Host host) {
        this.activity = activity;
        this.views = views;
        this.host = host;
        warnings = new WeatherWarnings(activity, views, host);
    }

    private Formats formats() {
        return host.formats();
    }

    private static int length(JSONObject series) { return ForecastSeries.length(series); }
    private static String at(JSONObject series, String key, int index) { return ForecastSeries.text(series, key, index); }
    private static double value(JSONObject series, String key, int index) { return ForecastSeries.value(series, key, index); }

    private String description(int code) {
        return WeatherCodes.description(activity, code);
    }

    /** Inflates {@code layout} with the page's layout parameters, without adding it. */
    private View inflate(int layout) {
        return activity.getLayoutInflater().inflate(layout, page, false);
    }

    private TextView title(String text) {
        TextView title = views.sectionTitle(text);
        page.addView(title);
        return title;
    }

    /**
     * Builds the dashboard ({@code day} < 0) or the details of forecast day {@code day}
     * at the end of {@code page}.
     */
    public void attach(LinearLayout page, JSONObject data, int day, double latitude, double longitude) {
        this.page = page;
        hourlyDetails = null;
        this.forecast = new ForecastData(data);
        this.day = day;
        this.latitude = latitude;
        this.longitude = longitude;
        JSONObject current = forecast.current();
        JSONObject hourly = forecast.hourly();
        JSONObject daily = forecast.daily();
        ConditionTiles tiles = new ConditionTiles(activity, views, formats(), page, this::openHourlyDetails);
        int todayHour = currentHour(current, hourly);
        String today = at(daily, "time", 0);
        double rainRemaining = DailyWeather.remainingMaximum(hourly, "precipitation_probability", todayHour, today);
        int forecastDays = Math.min(MAX_DAYS, length(daily));
        DailyWeather[] summaries = new DailyWeather[forecastDays];
        for (int index = 0; index < forecastDays; index++) {
            String date = at(daily, "time", index);
            double dailyCode = forecast.day(index).weatherCode();
            int fallback = index == 0 ? current.optInt("weather_code") : (int) dailyCode;
            summaries[index] = DailyWeather.summarize(hourly, index == 0 ? todayHour : 0, date, fallback);
        }
        if (day < 0) {
            String locationNotice = host.locationNotice();
            if (locationNotice != null) page.addView(views.styled(R.style.SkyText_Caption_Muted, locationNotice));
            Instant cachedForecastAt = host.cachedForecastAt();
            if (cachedForecastAt != null) {
                ZoneId zone = forecast.zone();
                ZonedDateTime updated = cachedForecastAt.atZone(zone);
                String timestamp = updated.format(formats().shortDate(true)) + " · " + updated.format(formats().clockFormat());
                views.addSpaced(page, views.styled(R.style.SkyText_Caption_Muted, activity.getString(R.string.cached_forecast, timestamp)), 4);
            }
            title(activity.getString(R.string.now));
            localTime = views.styled(R.style.SkyText_Body, "");
            localTime.setTypeface(localTime.getTypeface(), android.graphics.Typeface.BOLD);
            localZone = forecast.zone();
            page.addView(localTime);
            updateLocalTime(Instant.now());
            View now = inflate(R.layout.weather_now);
            TextView temperature = now.findViewById(R.id.now_temperature);
            double currentTemperature = current.optDouble("temperature_2m");
            temperature.setText(formats().decimalNow ? formats().tempDecimal(currentTemperature)
                    : formats().temp(currentTemperature));
            views.setLabelText(now.findViewById(R.id.now_icon),
                    WeatherCodes.symbol(current.optInt("weather_code"), current.optInt("is_day") == 0));
            TextView condition = now.findViewById(R.id.now_condition);
            condition.setText(description(current.optInt("weather_code")));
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
            forecast(hourly, todayHour, todayHour + 24, true);
            title(activity.getString(R.string.forecast_10_days));
            for (int index = 0; index < forecastDays; index++) {
                final int selected = index;
                DailyWeather dayWeather = summaries[index];
                int weather = dayWeather.code;
                LinearLayout tile = (LinearLayout) inflate(R.layout.weather_day_row);
                ((TextView) tile.findViewById(R.id.day_date)).setText(date(daily, index));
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
                dayIcon.setContentDescription(description(weather));
                dayIcon.setLayoutParams(new LinearLayout.LayoutParams(
                        Math.max(views.dp(38), dayIcon.getLineHeight() + views.dp(6)), -2));
                TextView temperatures = tile.findViewById(R.id.day_temperatures);
                temperatures.setText(range(daily, index));
                temperatures.setLayoutParams(new LinearLayout.LayoutParams(Math.max(views.dp(formats().temperatureUnit == 0 ? 70 : 83),
                        views.textWidth(temperatures, range(daily, index)) + views.dp(6)), -2));
                tile.setOnClickListener(v -> host.showDay(selected));
                page.addView(tile);
            }
            title(activity.getString(R.string.current_conditions));
            tiles.addCurrent(current.optDouble("wind_speed_10m"), current.optDouble("wind_direction_10m"),
                    current.optDouble("relative_humidity_2m"), value(hourly, "dew_point_2m", todayHour),
                    value(hourly, "uv_index", todayHour),
                    current.optDouble("surface_pressure"), current.optDouble("visibility"),
                    current.optDouble("freezing_level_height"), forecast.elevation());
            airQuality();
            details(hourly, daily, 0, todayHour, todayHour + 24, true);
        } else {
            LinearLayout dates = views.carousel(page);
            View selectedChip = null;
            for (int index = 0; index < forecastDays; index++) {
                final int selected = index;
                String key = index == 0 ? activity.getString(R.string.today) : LocalDate.parse(at(daily, "time", index)).format(DateTimeFormatter.ofPattern("EEE", formats().appLocale()));
                DailyWeather summary = summaries[index];
                int chipWeather = summary.code;
                String chipRange = range(daily, index);
                TextView chip = (TextView) activity.getLayoutInflater().inflate(R.layout.weather_day_chip, dates, false);
                views.setLabelText(chip, key + "\n" + WeatherCodes.symbol(chipWeather, summary.night) + "\n" + chipRange);
                chip.setOnClickListener(v -> host.showDay(selected));
                chip.setContentDescription(key + ", " + description(chipWeather) + ", " + chipRange);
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
            title(date(daily, day));
            String temperatureRange = range(daily, day);
            View header = inflate(R.layout.weather_day_header);
            TextView dailyTemperature = header.findViewById(R.id.day_headline);
            views.setLabelText(dailyTemperature, temperatureRange + "  " + WeatherCodes.symbol(weather, summary.night));
            dailyTemperature.setContentDescription(temperatureRange);
            ((TextView) header.findViewById(R.id.day_condition)).setText(description(weather));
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
            if (day == 0) start = todayHour;
            forecast(hourly, start, end, day == 0);
            title(activity.getString(R.string.daily_conditions));
            // The day's average wind, like the humidity beside it; the hourly details show the highest.
            tiles.addDaily(DailyWeather.hourlySummary(hourly, "wind_speed_10m", date, false),
                    forecast.day(day).windDirection(), forecast.day(day).humidity(), forecast.day(day).uv(),
                    dailySunTimes(daily, day));
            details(hourly, daily, day, start, end, day == 0);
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

    private void forecast(JSONObject hourly, int start, int end, boolean now) {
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

    public void refreshWarnings() {
        warnings.refresh();
    }

    public void renderWarnings(Instant now) {
        warnings.render(now);
    }

    private void details(JSONObject hourly, JSONObject daily, int index, int start, int end, boolean now) {
        addWeatherMaps();
        title(activity.getString(R.string.hourly_details));
        hourlyDetails = new HourlyDetails(activity, views, formats())
                .create(page, hourly, daily, index, start, end, now, forecast.elevation());
        page.addView(hourlyDetails);
    }

    /** Shows the chart of button {@code buttonId} of the hourly details and scrolls to it. */
    private void openHourlyDetails(int buttonId) {
        View box = hourlyDetails;
        if (box == null || !box.isAttachedToWindow()) return;
        box.findViewById(buttonId).performClick();
        box.post(() -> {
            if (!box.isAttachedToWindow()) return;
            android.graphics.Rect target = new android.graphics.Rect(0, 0, box.getWidth(), box.getHeight());
            box.requestRectangleOnScreen(target, false);
        });
    }

    private void airQuality() {
        new AirQualityCard(activity, views, formats(), () -> host.openMap(RadarActivity.Layer.AIR_QUALITY))
                .attach(page, latitude, longitude);
    }

    private LinearLayout dailySunTimes(JSONObject daily, int index) {
        LinearLayout tile = (LinearLayout) activity.getLayoutInflater().inflate(R.layout.weather_sun_times, page, false);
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
        return activity.getString(R.string.forecast_weather_event, description(summary.eventCode), formats().clock(summary.eventTime));
    }

    private int currentHour(JSONObject current, JSONObject hourly) {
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

    private String date(JSONObject daily, int index) {
        if (index == 0) return activity.getString(R.string.today);
        return LocalDate.parse(at(daily, "time", index)).format(DateTimeFormatter.ofPattern(formats().italian() ? "EEEE d MMM" : "EEEE, MMM d", formats().appLocale()));
    }

    private String range(JSONObject daily, int index) {
        return formats().temp(forecast.day(index).temperatureMax()) + "/" + formats().temp(forecast.day(index).temperatureMin());
    }

    private String rainChance(JSONObject data, String key, int index) {
        double chance = value(data, key, index);
        return chance > 0 ? formats().number(chance, "%.0f") + "%" : "";
    }
}
