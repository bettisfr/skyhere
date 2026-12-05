package it.skynow.app.dashboard;

import it.skynow.app.net.Background;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import it.skynow.app.R;
import it.skynow.app.dashboard.AstronomyTab;
import it.skynow.app.maps.RadarActivity;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.SignalColors;
import it.skynow.app.ui.GaugeTile;
import it.skynow.app.ui.SkyViews;
import it.skynow.app.weather.AirQualityBand;
import it.skynow.app.weather.DailyWeather;
import it.skynow.app.weather.ForecastSeries;
import it.skynow.app.weather.MeteoAlarm;
import it.skynow.app.weather.OpenMeteo;
import it.skynow.app.weather.WarningTitles;
import it.skynow.app.weather.WeatherCodes;
import it.skynow.app.weather.views.AqiGauge;
import it.skynow.app.weather.views.FreezingLevelGauge;
import it.skynow.app.weather.views.HourlyLineChart;
import it.skynow.app.weather.views.HumidityGauge;
import it.skynow.app.weather.views.PressureGauge;
import it.skynow.app.weather.views.UvGauge;
import it.skynow.app.weather.views.WindIndicator;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import org.json.JSONObject;

/** The Weather dashboard tab: current conditions, warnings, hourly and 10-day forecasts, and a day's details. */
public final class WeatherTab {
    /** Days shown in the forecast list and the day picker. */
    public static final int MAX_DAYS = 10;
    private static final int METRIC_GAP_DP = 10;

    /** State the tab reads from the activity. */
    public interface Host {
        Formats formats();
        /** Whether the forecast location is in Italy. */
        boolean inItaly();
        /** Administrative region of the forecast location, or empty while unknown. */
        String selectedRegion();
        /** A note about how the location was chosen, or null. */
        String locationNotice();
        /** When the shown forecast was cached, or null for a fresh one. */
        Instant cachedForecastAt();
        void openMap(RadarActivity.Layer layer);
        /** Opens the details of forecast day {@code index}. */
        void showDay(int index);
    }

    private final Activity activity;
    private final SkyViews views;
    private final Host host;
    private final Handler main = new Handler(Looper.getMainLooper());

    // The forecast the tab was last attached with.
    private LinearLayout page;
    private JSONObject data;
    private int day = -1;
    private double latitude;
    private double longitude;

    private LinearLayout regionalWarnings;
    private List<MeteoAlarm.Warning> warnings = List.of();
    private long warningsAttempt;
    private boolean warningsLoading;
    private Instant nextWarningChange;
    private View forecastMaps;
    private Button airQualityMapButton;
    private View hourlyDetails;
    private static final int PRECIPITATION = 0, WIND = 1, HUMIDITY = 2, TEMPERATURE = 3,
            UV = 4, PRESSURE = 5, VISIBILITY = 6, FREEZING = 7;

    private static final int DETAIL_CHART_HEIGHT_DP = 180;

    public WeatherTab(Activity activity, SkyViews views, Host host) {
        this.activity = activity;
        this.views = views;
        this.host = host;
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

    private void openItalianMap(RadarActivity.Layer layer) {
        if (host.inItaly()) host.openMap(layer);
    }

    /**
     * Builds the dashboard ({@code day} < 0) or the details of forecast day {@code day}
     * at the end of {@code page}.
     */
    public void attach(LinearLayout page, JSONObject data, int day, double latitude, double longitude) {
        this.page = page;
        hourlyDetails = null;
        this.data = data;
        this.day = day;
        this.latitude = latitude;
        this.longitude = longitude;
        JSONObject current = data.optJSONObject("current");
        JSONObject hourly = data.optJSONObject("hourly");
        JSONObject daily = data.optJSONObject("daily");
        int todayHour = currentHour(current, hourly);
        String today = at(daily, "time", 0);
        double rainRemaining = DailyWeather.remainingMaximum(hourly, "precipitation_probability", todayHour, today);
        int forecastDays = Math.min(MAX_DAYS, length(daily));
        DailyWeather[] summaries = new DailyWeather[forecastDays];
        for (int index = 0; index < forecastDays; index++) {
            String date = at(daily, "time", index);
            double dailyCode = value(daily, "weather_code", index);
            int fallback = index == 0 ? current.optInt("weather_code") : (int) dailyCode;
            summaries[index] = DailyWeather.summarize(hourly, index == 0 ? todayHour : 0, date, fallback);
        }
        if (day < 0) {
            String locationNotice = host.locationNotice();
            if (locationNotice != null) page.addView(views.styled(R.style.SkyText_Caption_Muted, locationNotice));
            Instant cachedForecastAt = host.cachedForecastAt();
            if (cachedForecastAt != null) {
                ZoneId zone = ZoneId.of(data.optString("timezone", "UTC"));
                ZonedDateTime updated = cachedForecastAt.atZone(zone);
                String timestamp = updated.format(formats().shortDate(true)) + " · " + updated.format(formats().clockFormat());
                views.addSpaced(page, views.styled(R.style.SkyText_Caption_Muted, activity.getString(R.string.cached_forecast, timestamp)), 4);
            }
            title(activity.getString(R.string.now));
            View now = inflate(R.layout.weather_now);
            TextView temperature = now.findViewById(R.id.now_temperature);
            temperature.setText(formats().tempDecimal(current.optDouble("temperature_2m")));
            views.setLabelText(now.findViewById(R.id.now_icon),
                    WeatherCodes.symbol(current.optInt("weather_code"), current.optInt("is_day") == 0));
            TextView condition = now.findViewById(R.id.now_condition);
            condition.setText(description(current.optInt("weather_code")));
            TextView feelsLike = now.findViewById(R.id.now_feels_like);
            feelsLike.setText(activity.getString(R.string.feels_like_value, formats().temp(current.optDouble("apparent_temperature"))));
            ((TextView) now.findViewById(R.id.now_extremes)).setText(activity.getString(R.string.high_low,
                    formats().temp(value(daily, "temperature_2m_max", 0)), formats().temp(value(daily, "temperature_2m_min", 0))));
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
            regionalWarnings = views.column();
            page.addView(regionalWarnings);
            renderWarnings(Instant.now());
            refreshWarnings();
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
                double probability = index == 0 ? rainRemaining : value(daily, "precipitation_probability_max", index);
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
            metrics(current.optDouble("wind_speed_10m"), current.optDouble("wind_direction_10m"),
                    current.optDouble("relative_humidity_2m"), value(hourly, "dew_point_2m", todayHour),
                    value(hourly, "uv_index", todayHour),
                    current.optDouble("surface_pressure"), current.optDouble("visibility"),
                    current.optDouble("freezing_level_height"));
            airQuality();
            updateItalianMaps();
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
            addMetricGrid(windTile(activity.getString(R.string.max_wind), value(daily, "wind_speed_10m_max", day),
                            value(daily, "wind_direction_10m_dominant", day)),
                    humidityTile(activity.getString(R.string.average_humidity), value(daily, "relative_humidity_2m_mean", day), Double.NaN),
                    uvTile(activity.getString(R.string.max_uv), value(daily, "uv_index_max", day)), dailySunTimes(daily, day));
            details(hourly, daily, day, start, end, day == 0);
        }
    }

    /** Forgets the views of a page that is being replaced. */
    public void detach() {
        regionalWarnings = null;
        forecastMaps = null;
        airQualityMapButton = null;
    }

    /** Shows the Italian radar, satellite and air quality maps only for Italian locations. */
    public void updateItalianMaps() {
        int visibility = host.inItaly() ? View.VISIBLE : View.GONE;
        if (forecastMaps != null) forecastMaps.setVisibility(visibility);
        if (airQualityMapButton != null) airQualityMapButton.setVisibility(visibility);
    }

    /** Minute update: expire or start warnings and reload the feed when due. */
    public void tick(Instant now) {
        if (nextWarningChange != null && !now.isBefore(nextWarningChange)) renderWarnings(now);
        refreshWarnings();
    }

    /** Lets a manual refresh reload the warnings immediately. */
    public void resetRefreshThrottles() {
        warningsAttempt = 0;
    }

    private void forecast(JSONObject hourly, int start, int end, boolean now) {
        if (day < 0) {
            View heading = inflate(R.layout.weather_hourly_heading);
            heading.findViewById(R.id.hourly_radar).setOnClickListener(v -> openItalianMap(RadarActivity.Layer.RADAR));
            heading.findViewById(R.id.hourly_satellite).setOnClickListener(v -> openItalianMap(RadarActivity.Layer.SATELLITE));
            forecastMaps = heading.findViewById(R.id.hourly_maps);
            page.addView(heading);
        } else {
            title(activity.getString(R.string.hourly_forecast));
        }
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
        long elapsed = SystemClock.elapsedRealtime();
        if (!host.inItaly() || host.selectedRegion().isEmpty() || warningsLoading
                || (warningsAttempt != 0 && elapsed - warningsAttempt < 15 * 60 * 1000L)) return;
        warningsAttempt = elapsed;
        warningsLoading = true;
        CompletableFuture.supplyAsync(() -> {
            try {
                return MeteoAlarm.warnings();
            } catch (Exception error) {
                android.util.Log.w("MeteoAlarm", "Warning feed unavailable", error);
                return null;
            }
        }, Background.IO).thenAccept(result -> main.post(() -> {
            if (activity.isDestroyed()) return;
            warningsLoading = false;
            warnings = result == null ? List.of() : result;
            renderWarnings(Instant.now());
        }));
    }


    public void renderWarnings(Instant now) {
        nextWarningChange = null;
        if (regionalWarnings == null) return;
        regionalWarnings.removeAllViews();
        if (!host.inItaly() || host.selectedRegion().isEmpty()) return;
        String region = MeteoAlarm.regionKey(host.selectedRegion());
        DateTimeFormatter validity = DateTimeFormatter.ofPattern("EEE d MMM, " + (formats().clock24 ? "HH:mm" : "h:mm a"), formats().appLocale())
                .withZone(ZoneId.of("Europe/Rome"));
        for (MeteoAlarm.Warning warning : warnings) {
            if (!MeteoAlarm.regionKey(warning.area).equals(region) || !now.isBefore(warning.expires)) continue;
            boolean active = !now.isBefore(warning.start);
            Instant change = active ? warning.expires : warning.start;
            if (nextWarningChange == null || change.isBefore(nextWarningChange)) {
                nextWarningChange = change;
            }
            LinearLayout banner = (LinearLayout) activity.getLayoutInflater().inflate(R.layout.weather_warning, regionalWarnings, false);
            String event = warning.event.toLowerCase(Locale.ROOT);
            int color = event.startsWith("red ") ? SignalColors.RED
                    : event.startsWith("orange ") ? SignalColors.ORANGE : SignalColors.YELLOW;
            banner.setBackground(views.background(SignalColors.tint(color), 12));
            ((TextView) banner.findViewById(R.id.warning_title)).setText(WarningTitles.title(activity, warning.event));
            if (active) {
                LinearLayout.LayoutParams badgeSize = new LinearLayout.LayoutParams(-2, -2);
                badgeSize.setMarginStart(views.dp(8));
                ((LinearLayout) banner.findViewById(R.id.warning_title_row)).addView(views.nowBadge(), badgeSize);
            }
            ((TextView) banner.findViewById(R.id.warning_details)).setText(activity.getString(R.string.regional_warning_validity,
                    warning.area, validity.format(warning.start), validity.format(warning.expires)));
            banner.setOnClickListener(v -> activity.startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse(warning.url()))));
            regionalWarnings.addView(banner);
        }
    }


    private void details(JSONObject hourly, JSONObject daily, int index, int start, int end, boolean now) {
        title(activity.getString(R.string.hourly_details));
        View box = inflate(R.layout.weather_details);
        LinearLayout summary = box.findViewById(R.id.details_summary);
        LinearLayout body = box.findViewById(R.id.details_body);
        TextView[] buttons = {box.findViewById(R.id.details_precipitation), box.findViewById(R.id.details_wind),
                box.findViewById(R.id.details_humidity), box.findViewById(R.id.details_temperature),
                box.findViewById(R.id.details_uv), box.findViewById(R.id.details_pressure),
                box.findViewById(R.id.details_visibility), box.findViewById(R.id.details_freezing)};
        if (views.largeText()) {
            LinearLayout card = (LinearLayout) box;
            LinearLayout firstRow = box.findViewById(R.id.details_tabs);
            LinearLayout secondRow = box.findViewById(R.id.details_tabs_lower);
            firstRow.removeAllViews();
            secondRow.removeAllViews();
            card.removeView(firstRow);
            card.removeView(secondRow);
            for (int i = 0; i < buttons.length; i += 2) {
                LinearLayout row = views.row();
                if (i > 0) row.setPadding(0, views.dp(4), 0, 0);
                for (int j = 0; j < 2; j++) {
                    LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(0, -2, 1);
                    if (j == 1) size.setMarginStart(views.dp(4));
                    row.addView(buttons[i + j], size);
                }
                card.addView(row, i / 2);
            }
        }
        java.util.function.IntConsumer select = tab -> {
            for (int i = 0; i < buttons.length; i++) buttons[i].setSelected(i == tab);
            summary.removeAllViews();
            body.removeAllViews();
            String date = at(daily, "time", index);
            if (tab == PRECIPITATION) {
                detailSummary(summary, activity.getString(R.string.daily_total), formats().number(value(daily, "precipitation_sum", index), "%.1f") + " mm");
            } else if (tab == WIND) {
                detailSummary(summary, activity.getString(R.string.daily_high), formats().windSpeed(value(daily, "wind_speed_10m_max", index), true));
                detailSummary(summary, activity.getString(R.string.daily_average), formats().windSpeed(DailyWeather.hourlySummary(hourly, "wind_speed_10m", date, false), true));
            } else if (tab == HUMIDITY) {
                detailSummary(summary, activity.getString(R.string.daily_high), formats().percent(DailyWeather.hourlySummary(hourly, "relative_humidity_2m", date, true)));
                detailSummary(summary, activity.getString(R.string.daily_average), formats().percent(value(daily, "relative_humidity_2m_mean", index)));
            } else if (tab == TEMPERATURE) {
                detailSummary(summary, activity.getString(R.string.daily_high), formats().temp(value(daily, "temperature_2m_max", index)));
                detailSummary(summary, activity.getString(R.string.daily_low), formats().temp(value(daily, "temperature_2m_min", index)));
            }
            hourlyPlot(summary, body, hourly, start, Math.min(end, length(hourly)), now && tab <= TEMPERATURE, tab);
            summary.setVisibility(summary.getChildCount() == 0 ? View.GONE : View.VISIBLE);
        };
        for (int i = 0; i < buttons.length; i++) {
            final int tab = i;
            buttons[i].setOnClickListener(v -> select.accept(tab));
        }
        select.accept(PRECIPITATION);
        hourlyDetails = box;
        page.addView(box);
    }

    private void linkHourlyDetails(View tile, int buttonId) {
        tile.setOnClickListener(v -> {
            View box = hourlyDetails;
            if (box == null || !box.isAttachedToWindow()) return;
            box.findViewById(buttonId).performClick();
            box.post(() -> {
                if (!box.isAttachedToWindow()) return;
                android.graphics.Rect target = new android.graphics.Rect(0, 0, box.getWidth(), box.getHeight());
                box.requestRectangleOnScreen(target, false);
            });
        });
    }


    private void detailSummary(LinearLayout parent, String heading, String value) {
        View summary = activity.getLayoutInflater().inflate(R.layout.weather_detail_summary, parent, false);
        ((TextView) summary.findViewById(R.id.summary_heading)).setText(heading);
        ((TextView) summary.findViewById(R.id.summary_value)).setText(value);
        parent.addView(summary);
    }


    private void hourlyPlot(LinearLayout summary, LinearLayout body, JSONObject hourly, int start, int end, boolean now, int tab) {
        boolean precipitation = tab == PRECIPITATION;
        boolean wind = tab == WIND;
        boolean humidity = tab == HUMIDITY;
        double terrain = tab == FREEZING ? data.optDouble("elevation") : Double.NaN;
        boolean snowLine = false;
        boolean clearSkyUv = false;
        for (int i = start; i < end; i++) {
            if (tab == FREEZING) snowLine |= Double.isFinite(snowLevelInPrecipitation(hourly, i));
            if (tab == UV) clearSkyUv |= Double.isFinite(value(hourly, "uv_index_clear_sky", i));
        }
        boolean secondary = precipitation || wind || tab == TEMPERATURE || Double.isFinite(terrain)
                || snowLine || clearSkyUv;
        LinearLayout chart = views.column();
        int topGap = views.dp(8);
        // Two lines with large text, plus room for descenders such as the "gg" of "pioggia".
        int legendHeight = Math.max(views.dp(19), views.styled(R.style.SkyText_Micro_Muted, "").getLineHeight()
                * (views.largeText() ? 2 : 1) + views.dp(4));
        int legendGap = views.dp(5);
        TextView axisLabel = views.styled(R.style.SkyText_Micro_Muted, "");
        int timeHeight = Math.max(views.dp(20), axisLabel.getLineHeight() + views.dp(5));
        int directionHeight = views.dp(25);
        chart.setPadding(0, topGap, 0, 0);
        int chartHeight = views.dp(DETAIL_CHART_HEIGHT_DP) + (views.largeText() ? views.dp(32) : 0);
        body.addView(chart, new LinearLayout.LayoutParams(-1, chartHeight));
        String firstName = activity.getString(new int[]{R.string.amount, R.string.wind_speed, R.string.humidity,
                R.string.temperature, R.string.uv_index, R.string.pressure, R.string.weather_visibility,
                R.string.weather_freezing_level}[tab]);
        String secondName = secondary ? activity.getString(precipitation ? R.string.rain_chance
                : wind ? R.string.gusts : tab == FREEZING ? (snowLine ? R.string.weather_snow_level : R.string.weather_terrain)
                : tab == UV ? R.string.weather_uv_clear_sky : R.string.feels_like) : "";
        LinearLayout legend = views.row();
        TextView firstLegend = views.label((precipitation ? "■ " : "● ") + firstName, 11, activity.getColor(R.color.sky_accent));
        if (views.largeText()) legend.addView(firstLegend, new LinearLayout.LayoutParams(0, -2, 1));
        else legend.addView(firstLegend);
        if (secondary) {
            TextView secondKey = views.label("┄ " + secondName, 11, activity.getColor(R.color.sky_chart_secondary));
            secondKey.setPadding(views.dp(12), 0, 0, 0);
            if (views.largeText()) legend.addView(secondKey, new LinearLayout.LayoutParams(0, -2, 1));
            else legend.addView(secondKey);
        }
        String unit = new String[]{"mm", formats().windUnitLabel(), "%", Formats.TEMPERATURE_UNITS[formats().temperatureUnit], "",
                formats().pressureUnitLabel(), "km", activity.getString(R.string.location_elevation, "").trim()}[tab];
        TextView units = views.styled(R.style.SkyText_Micro_Muted, precipitation ? "mm / %" : unit);
        units.setGravity(Gravity.END);
        legend.addView(units, views.largeText() ? new LinearLayout.LayoutParams(-2, -2)
                : new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams legendSize = new LinearLayout.LayoutParams(-1, legendHeight);
        legendSize.bottomMargin = legendGap;
        chart.addView(legend, legendSize);

        String firstKey = new String[]{"precipitation", "wind_speed_10m", "relative_humidity_2m", "temperature_2m",
                "uv_index", "surface_pressure", "visibility", "freezing_level_height"}[tab];
        String secondField = precipitation ? "precipitation_probability" : wind ? "wind_gusts_10m"
                : tab == UV ? "uv_index_clear_sky" : "apparent_temperature";
        int count = Math.max(0, end - start);
        double[] first = new double[count];
        double[] second = new double[secondary ? count : 0];
        double low = Double.POSITIVE_INFINITY;
        double high = Double.NEGATIVE_INFINITY;
        double clearSkyHigh = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < count; i++) {
            double a = value(hourly, firstKey, start + i);
            first[i] = switch (tab) {
                case WIND -> formats().displayWind(a);
                case TEMPERATURE -> formats().displayTemperature(a);
                case PRESSURE -> formats().displayPressure(a);
                case VISIBILITY -> a / 1000;
                default -> a;
            };
            if (Double.isFinite(first[i])) {
                low = Math.min(low, first[i]);
                high = Math.max(high, first[i]);
            }
            if (secondary) {
                double b = value(hourly, secondField, start + i);
                second[i] = wind ? formats().displayWind(b) : tab == TEMPERATURE ? formats().displayTemperature(b)
                        : tab == FREEZING ? (snowLine ? snowLevelInPrecipitation(hourly, start + i) : terrain) : b;
                if (clearSkyUv && Double.isFinite(second[i])) clearSkyHigh = Math.max(clearSkyHigh, second[i]);
            }
        }
        int decimals = tab == PRESSURE && formats().pressureUnit == 2 ? 2
                : precipitation || tab == VISIBILITY || tab == UV || (wind && formats().windUnit == 2) ? 1 : 0;
        if (tab > TEMPERATURE && !Double.isFinite(high)) {
            chart.addView(views.styled(R.style.SkyText_Body_Muted, activity.getString(R.string.unavailable)));
            return;
        }
        if (tab > TEMPERATURE) {
            detailSummary(summary, activity.getString(R.string.weather_hourly_high), detailRangeValue(high, unit, decimals));
            if (clearSkyUv) {
                detailSummary(summary, activity.getString(R.string.weather_uv_clear_sky_max), detailRangeValue(clearSkyHigh, unit, decimals));
            } else {
                detailSummary(summary, activity.getString(R.string.weather_hourly_low), detailRangeValue(low, unit, decimals));
            }
        }

        int scaleWidth = Math.max(views.dp(24), views.textWidth(axisLabel,
                tab == FREEZING || tab == PRESSURE ? "−6000" : "100.0") + views.dp(5));
        int screenWidth = views.dp(activity.getResources().getConfiguration().screenWidthDp);
        int minimumHourWidth = views.textWidth(axisLabel, formats().clock24 ? "23:00" : "12 PM") + views.dp(7);
        if (now) minimumHourWidth = Math.max(minimumHourWidth, views.textWidth(axisLabel, activity.getString(R.string.now)) + views.dp(4));
        int hourWidth = Math.max(Math.max(views.dp(32), minimumHourWidth),
                (screenWidth - 2 * (views.dp(16) + views.dp(13)) - scaleWidth * (precipitation ? 2 : 1)) / 8);
        int plotHeight = chartHeight - topGap - legendHeight - legendGap - timeHeight - directionHeight;
        HourlyLineChart plot = new HourlyLineChart(activity, first, second, hourWidth, precipitation, humidity, wind,
                decimals, tab == PRESSURE);
        LinearLayout plotRow = views.row();
        plotRow.setGravity(Gravity.TOP);
        chart.addView(plotRow, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout.LayoutParams leftScale = new LinearLayout.LayoutParams(scaleWidth, plotHeight);
        leftScale.topMargin = directionHeight;
        plotRow.addView(plot.scale(false), leftScale);
        HorizontalScrollView viewport = new HorizontalScrollView(activity);
        viewport.setHorizontalScrollBarEnabled(false);
        plotRow.addView(viewport, new LinearLayout.LayoutParams(0, -1, 1));
        if (precipitation) {
            LinearLayout.LayoutParams rightScale = new LinearLayout.LayoutParams(scaleWidth, plotHeight);
            rightScale.topMargin = directionHeight;
            plotRow.addView(plot.scale(true), rightScale);
        }
        LinearLayout series = views.column();
        viewport.addView(series);
        if (wind) {
            LinearLayout directions = views.row();
            for (int i = 0; i < count; i++) {
                FrameLayout cell = new FrameLayout(activity);
                cell.addView(new WindIndicator(activity, value(hourly, "wind_direction_10m", start + i)),
                        new FrameLayout.LayoutParams(views.dp(22), directionHeight, Gravity.CENTER));
                directions.addView(cell, new LinearLayout.LayoutParams(hourWidth, directionHeight));
            }
            series.addView(directions);
        } else {
            series.setPadding(0, directionHeight, 0, 0);
        }
        series.addView(plot, new LinearLayout.LayoutParams(hourWidth * count, plotHeight));
        LinearLayout hours = views.row();
        series.addView(hours);
        for (int i = 0; i < count; i++) {
            int index = start + i;
            String hour = index == start && now ? activity.getString(R.string.now) : Formats.formatTime(Formats.localTime(at(hourly, "time", index)), formats().hourClockFormat());
            LinearLayout cell = views.column();
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            TextView time = views.styled(R.style.SkyText_Micro_Muted, hour);
            time.setGravity(Gravity.CENTER);
            String description = hour + ", " + lineReading(firstName, first[i], unit);
            if (secondary) description += ", " + lineReading(secondName, second[i], precipitation ? "%" : unit);
            time.setContentDescription(description);
            cell.addView(time, new LinearLayout.LayoutParams(-1, timeHeight));
            hours.addView(cell, new LinearLayout.LayoutParams(hourWidth, -2));
        }
    }

    private static double snowLevelInPrecipitation(JSONObject hourly, int hour) {
        return value(hourly, "precipitation", hour) > 0 ? value(hourly, "snowfall_height", hour) : Double.NaN;
    }

    private String detailRangeValue(double value, String unit, int decimals) {
        String reading = formats().number(value, "%,." + decimals + "f");
        return unit.isEmpty() ? reading : reading + " " + unit;
    }


    private String lineReading(String name, double value, String unit) {
        return Double.isFinite(value) ? activity.getString(R.string.chart_reading, name, formats().number(value, "%.1f"), unit)
                : activity.getString(R.string.chart_reading_missing, name);
    }


    private void airQuality() {
        GaugeTile air = new GaugeTile(activity, activity.getString(R.string.air_quality))
                .reading("—").detail(activity.getString(R.string.air_quality_loading));
        LinearLayout tile = air.root;
        airQualityMapButton = views.mapButton(R.string.aurora_map_short, () -> openItalianMap(RadarActivity.Layer.AIR_QUALITY));
        airQualityMapButton.setContentDescription(activity.getString(R.string.air_quality_map));
        air.heading.addView(airQualityMapButton, new LinearLayout.LayoutParams(-2, -2));

        AqiGauge gauge = new AqiGauge(activity, Double.NaN);
        View readingColumn = (View) air.reading.getParent();
        readingColumn.setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
        readingColumn.setMinimumWidth(views.dp(56));
        LinearLayout.LayoutParams scaleSize = new LinearLayout.LayoutParams(0, views.dp(32), 1);
        scaleSize.setMarginStart(views.dp(8));
        air.content.addView(gauge, scaleSize);
        TextView reading = air.reading;
        TextView detail = air.detail;
        LinearLayout content = air.content;

        LinearLayout pollutants = views.column();
        pollutants.setVisibility(View.GONE);
        tile.addView(pollutants, new LinearLayout.LayoutParams(-1, -2));
        views.addSpaced(page, tile, 9);
        double lat = latitude;
        double lon = longitude;
        CompletableFuture.supplyAsync(() -> {
            try {
                return OpenMeteo.airQuality(lat, lon);
            } catch (Exception unavailable) {
                android.util.Log.w("SkyHere", "Air quality unavailable", unavailable);
                return null;
            }
        }, Background.IO).thenAccept(result -> main.post(() -> {
            if (activity.isDestroyed() || !tile.isAttachedToWindow()) return;
            double aqi = result == null ? Double.NaN : result.optDouble("european_aqi");
            if (!Double.isFinite(aqi)) {
                detail.setText(R.string.air_quality_unavailable);
                return;
            }
            long index = Math.round(aqi);
            AirQualityBand band = AirQualityBand.forIndex(index);
            reading.setText(String.valueOf(index));
            detail.setText(band.label);
            gauge.setIndex(aqi);
            content.setContentDescription(activity.getString(R.string.air_quality_index, index, activity.getString(band.label)));
            addAirQualityPollutants(pollutants, result);
            pollutants.setVisibility(View.VISIBLE);
        }));
    }

    private void addAirQualityPollutants(LinearLayout grid, JSONObject result) {
        View divider = new View(activity);
        divider.setBackgroundColor(activity.getColor(R.color.sky_grid));
        LinearLayout.LayoutParams dividerSize = new LinearLayout.LayoutParams(-1, Math.max(1, views.dp(1) / 2));
        dividerSize.topMargin = views.dp(10);
        dividerSize.bottomMargin = views.dp(10);
        grid.addView(divider, dividerSize);
        String[] fields = {"pm2_5", "pm10", "ozone", "nitrogen_dioxide", "sulphur_dioxide"};
        String[] symbols = {activity.getString(R.string.air_quality_pm25), "PM10", "O₃", "NO₂", "SO₂"};
        int[] names = {R.string.air_quality_pm25, R.string.air_quality_pm10, R.string.air_quality_ozone,
                R.string.air_quality_nitrogen_dioxide, R.string.air_quality_sulphur_dioxide};
        String unit = activity.getString(R.string.air_quality_unit);
        int columns = views.largeText() ? 2 : 3;
        for (int start = 0; start < fields.length; start += columns) {
            LinearLayout line = views.row();
            line.setGravity(Gravity.TOP);
            int end = Math.min(start + columns, fields.length);
            for (int i = start; i < end; i++) {
                LinearLayout cell = views.column();
                cell.addView(views.styled(R.style.SkyText_Footnote_Muted, symbols[i]));
                double concentration = result.optDouble(fields[i]);
                String value = formats().number(concentration, "%.1f");
                android.text.SpannableString valueWithUnit = new android.text.SpannableString(
                        Double.isFinite(concentration) ? value + "\u00a0" + unit : value);
                if (valueWithUnit.length() > value.length()) {
                    valueWithUnit.setSpan(new android.text.style.RelativeSizeSpan(0.73f),
                            value.length(), valueWithUnit.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    valueWithUnit.setSpan(new android.text.style.ForegroundColorSpan(views.muted),
                            value.length(), valueWithUnit.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                LinearLayout readingRow = views.row();
                AirQualityBand band = AirQualityBand.forConcentration(fields[i], concentration);
                String description = lineReading(activity.getString(names[i]), concentration, unit);
                if (band != null) {
                    View dot = new View(activity);
                    dot.setBackground(views.background(band.color, 4));
                    LinearLayout.LayoutParams dotSize = new LinearLayout.LayoutParams(views.dp(8), views.dp(8));
                    dotSize.setMarginEnd(views.dp(6));
                    readingRow.addView(dot, dotSize);
                    description += " · " + activity.getString(band.label);
                }
                TextView reading = views.styled(R.style.SkyText_Callout, "");
                reading.setText(valueWithUnit);
                readingRow.addView(reading);
                LinearLayout.LayoutParams readingSize = new LinearLayout.LayoutParams(-2, -2);
                readingSize.topMargin = views.dp(3);
                cell.addView(readingRow, readingSize);
                cell.setContentDescription(description);
                cell.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
                for (int child = 0; child < cell.getChildCount(); child++) {
                    cell.getChildAt(child).setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
                }
                LinearLayout.LayoutParams cellSize = new LinearLayout.LayoutParams(0, -2, 1);
                if (i - start < columns - 1) cellSize.setMarginEnd(views.dp(4));
                line.addView(cell, cellSize);
            }
            for (int i = end - start; i < columns; i++) {
                line.addView(new View(activity), new LinearLayout.LayoutParams(0, 0, 1));
            }
            LinearLayout.LayoutParams lineSize = new LinearLayout.LayoutParams(-1, -2);
            if (start > 0) lineSize.topMargin = views.dp(10);
            grid.addView(line, lineSize);
        }
    }


    private void metrics(double wind, double direction, double humidity, double dewPoint, double uv, double pressure,
                         double visibility, double freezingLevel) {
        String pressureValue = formats().pressureReading(pressure);
        android.text.SpannableString pressureWithUnit = new android.text.SpannableString(
                // A plain space lets the unit move whole to the next line with large text, instead of splitting "hPa".
                pressureValue + " " + formats().pressureUnitLabel());
        pressureWithUnit.setSpan(new android.text.style.RelativeSizeSpan(13f / 25),
                pressureValue.length(), pressureWithUnit.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        double elevation = data.optDouble("elevation");
        String altitude = Double.isFinite(elevation) ? activity.getString(R.string.location_elevation, formats().number(elevation, "%,.0f")) : null;
        LinearLayout pressureTile = gaugeTile(activity.getString(R.string.pressure), pressureWithUnit,
                altitude, new PressureGauge(activity, pressure, formats()::pressureReading), 60);
        GaugeTile visibilityTile = new GaugeTile(activity, activity.getString(R.string.weather_visibility))
                .reading(Double.isFinite(visibility) ? activity.getString(R.string.weather_visibility_km,
                        formats().number(visibility / 1000, "%.1f")) : "—");
        if (Double.isFinite(visibility)) {
            visibilityTile.detail(activity.getString(visibilityLabel(visibility)));
        }
        Integer visibilityColor = Double.isFinite(visibility) && visibility < 2000 ? SignalColors.ORANGE : null;
        addMetricIcon(visibilityTile, R.drawable.ic_weather_visibility, visibilityColor);
        GaugeTile freezingTile = new GaugeTile(activity, activity.getString(R.string.weather_freezing_level)).reading("—");
        if (Double.isFinite(freezingLevel)) {
            String height = formats().number(freezingLevel, "%,.0f");
            android.text.SpannableString reading = new android.text.SpannableString(
                    activity.getString(R.string.location_elevation, height));
            reading.setSpan(new android.text.style.RelativeSizeSpan(13f / 25), height.length(), reading.length(),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            freezingTile.reading(reading);
            freezingTile.detail(activity.getString(freezingLevelLabel(Math.round(freezingLevel))));
        }
        freezingTile.gauge(new FreezingLevelGauge(activity, freezingLevel), views.dp(38), views.dp(58));
        LinearLayout windTile = windTile(activity.getString(R.string.wind), wind, direction);
        LinearLayout humidityTile = humidityTile(activity.getString(R.string.humidity), humidity, dewPoint);
        LinearLayout uvTile = uvTile(activity.getString(R.string.uv_index), uv);
        linkHourlyDetails(windTile, R.id.details_wind);
        linkHourlyDetails(humidityTile, R.id.details_humidity);
        linkHourlyDetails(uvTile, R.id.details_uv);
        linkHourlyDetails(pressureTile, R.id.details_pressure);
        linkHourlyDetails(visibilityTile.root, R.id.details_visibility);
        linkHourlyDetails(freezingTile.root, R.id.details_freezing);
        addMetricGrid(windTile, humidityTile, uvTile, pressureTile, visibilityTile.root, freezingTile.root);
    }

    private static int visibilityLabel(double metres) {
        if (metres < 1000) return R.string.weather_visibility_very_poor;
        if (metres < 4000) return R.string.weather_visibility_poor;
        if (metres < 10000) return R.string.weather_visibility_moderate;
        if (metres < 20000) return R.string.weather_visibility_good;
        if (metres <= 40000) return R.string.weather_visibility_very_good;
        return R.string.weather_visibility_excellent;
    }

    private static int freezingLevelLabel(long metres) {
        if (metres < 0) return R.string.weather_freezing_below_sea;
        if (metres == 0) return R.string.weather_freezing_at_sea;
        if (metres < 1000) return R.string.weather_freezing_low;
        if (metres < 2000) return R.string.weather_freezing_mid;
        if (metres < 4000) return R.string.weather_freezing_high;
        return R.string.weather_freezing_very_high;
    }

    private void addMetricIcon(GaugeTile tile, int icon, Integer color) {
        ImageView image = new ImageView(activity);
        image.setImageResource(icon);
        if (color != null) image.setColorFilter(color);
        image.setScaleType(ImageView.ScaleType.CENTER);
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        tile.gauge(image, views.dp(38), views.dp(58));
    }


    private LinearLayout windTile(String title, double speed, double direction) {
        GaugeTile wind = new GaugeTile(activity, title).reading(formats().windSpeed(speed, true));
        wind.reading.setTextAppearance(R.style.SkyText_Reading_Small);
        wind.detail.setPadding(0, 0, 0, 0);
        if (Double.isFinite(direction)) {
            String[] compass = formats().italian() ? new String[]{"N", "NE", "E", "SE", "S", "SO", "O", "NO"}
                    : new String[]{"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
            int index = Math.floorMod((int) Math.round(direction / 45), compass.length);
            int bearing = Math.floorMod((int) Math.round(direction), 360);
            wind.detail(activity.getString(R.string.from_bearing, compass[index], bearing));
        }
        int force = Double.isFinite(speed) ? WindIndicator.beaufortForce(speed) : -1;
        if (force >= 0) {
            String name = activity.getResources().getStringArray(R.array.wind_beaufort_names)[force];
            TextView caption = views.styled(R.style.SkyText_Caption_Muted,
                    activity.getString(R.string.wind_beaufort_caption, name, force));
            views.addSpaced(wind.root, caption, 4);
        }
        int gaugeSize = views.dp(58);
        return wind.gauge(new WindIndicator(activity, direction, speed), gaugeSize, gaugeSize).root;
    }


    private LinearLayout humidityTile(String title, double humidity, double dewPoint) {
        String detail = Double.isFinite(dewPoint) ? activity.getString(R.string.dew_point, formats().temp(dewPoint)) : null;
        return gaugeTile(title, formats().percent(humidity), detail, new HumidityGauge(activity, humidity), 38);
    }


    private LinearLayout uvTile(String title, double index) {
        String level = null;
        if (Double.isFinite(index)) {
            int rounded = (int) Math.round(index);
            if (rounded >= 11) level = activity.getString(R.string.uv_extreme);
            else if (rounded >= 8) level = activity.getString(R.string.uv_very_high);
            else if (rounded >= 6) level = activity.getString(R.string.uv_high);
            else if (rounded >= 3) level = activity.getString(R.string.uv_moderate);
            else level = activity.getString(R.string.uv_low);
        }
        return gaugeTile(title, formats().number(index, "%.1f"), level, new UvGauge(activity, index), 38);
    }


    private LinearLayout gaugeTile(String title, CharSequence value, String detail, View gauge, int gaugeWidth) {
        return new GaugeTile(activity, title).reading(value).detail(detail)
                .gauge(gauge, views.dp(gaugeWidth), views.dp(58)).root;
    }


    private LinearLayout metric(String title, String value) {
        LinearLayout tile = views.card();
        tile.addView(views.styled(R.style.SkyText_Body_Muted, title));
        TextView reading = views.label(value, 20, views.ink);
        reading.setPadding(0, views.dp(8), 0, 0);
        tile.addView(reading);
        return tile;
    }


    private void addMetricGrid(View... cards) {
        int tileWidth = gridTileWidth();
        int widthSpec = View.MeasureSpec.makeMeasureSpec(tileWidth, View.MeasureSpec.EXACTLY);
        int heightSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        int height = views.dp(100);
        for (View card : cards) {
            card.measure(widthSpec, heightSpec);
            height = Math.max(height, card.getMeasuredHeight());
        }
        for (View card : cards) card.setMinimumHeight(height);
        for (int i = 0; i < cards.length; i += 2) addMetricRow(cards[i], cards[i + 1]);
    }


    /** Width of a tile in the two-column conditions grid, or of the page when tiles are stacked. */
    private int gridTileWidth() {
        int width = views.dp(activity.getResources().getConfiguration().screenWidthDp)
                - page.getPaddingLeft() - page.getPaddingRight();
        return Math.max(1, views.stackedCards() ? width : (width - views.dp(METRIC_GAP_DP)) / 2);
    }

    private void addMetricRow(View first, View second) {
        if (views.stackedCards()) {
            views.addSpaced(page, first, 9);
            views.addSpaced(page, second, 9);
            return;
        }
        LinearLayout tiles = views.row();
        tiles.setGravity(Gravity.TOP);
        tiles.addView(first, new LinearLayout.LayoutParams(0, -1, 1));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, 1);
        params.leftMargin = views.dp(METRIC_GAP_DP);
        tiles.addView(second, params);
        views.addSpaced(page, tiles, 9);
    }

    private LinearLayout dailySunTimes(JSONObject daily, int index) {
        LinearLayout tile = (LinearLayout) activity.getLayoutInflater().inflate(R.layout.weather_sun_times, page, false);
        long seconds = AstronomyTab.daylightSeconds(daily, index);
        boolean polar = AstronomyTab.isPolarDaylight(seconds);
        if (polar) {
            TextView status = tile.findViewById(R.id.sun_status);
            status.setText(AstronomyTab.polarDaylightLabel(seconds));
            status.setVisibility(View.VISIBLE);
        }
        ((TextView) tile.findViewById(R.id.sun_rise)).setText(polar ? "—" : formats().clock(at(daily, "sunrise", index)));
        ((TextView) tile.findViewById(R.id.sun_noon)).setText(AstronomyTab.solarNoon(daily, index, longitude,
                ZoneId.of(data.optString("timezone", "UTC")), formats()));
        ((TextView) tile.findViewById(R.id.sun_set)).setText(polar ? "—" : formats().clock(at(daily, "sunset", index)));
        return tile;
    }


    private String weatherNote(DailyWeather summary) {
        return activity.getString(R.string.forecast_weather_event, description(summary.eventCode), formats().clock(summary.eventTime));
    }


    private int currentHour(JSONObject current, JSONObject hourly) {
        LocalDateTime localHour = LocalDateTime.now(ZoneId.of(data.optString("timezone", "UTC")))
                .truncatedTo(ChronoUnit.HOURS);
        String time = current.optString("time");
        String today = at(data.optJSONObject("daily"), "time", 0);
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
        return formats().temp(value(daily, "temperature_2m_max", index)) + "/" + formats().temp(value(daily, "temperature_2m_min", index));
    }


    private String rainChance(JSONObject data, String key, int index) {
        double chance = value(data, key, index);
        return chance > 0 ? formats().number(chance, "%.0f") + "%" : "";
    }
}
