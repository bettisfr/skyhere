package it.skynow.app.dashboard;

import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import it.skynow.app.R;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.SkyViews;
import it.skynow.app.weather.DailyWeather;
import it.skynow.app.weather.ForecastSeries;
import it.skynow.app.weather.views.HourlyLineChart;
import it.skynow.app.weather.views.WindIndicator;
import org.json.JSONObject;

final class HourlyDetails {
    private static final int PRECIPITATION = 0, WIND = 1, HUMIDITY = 2, TEMPERATURE = 3,
            UV = 4, PRESSURE = 5, VISIBILITY = 6, FREEZING = 7;

    private final Activity activity;
    private final SkyViews views;
    private final Formats formats;

    HourlyDetails(Activity activity, SkyViews views, Formats formats) {
        this.activity = activity;
        this.views = views;
        this.formats = formats;
    }

    private static String at(JSONObject series, String key, int index) { return ForecastSeries.text(series, key, index); }
    private static double value(JSONObject series, String key, int index) { return ForecastSeries.value(series, key, index); }

    View create(LinearLayout page, JSONObject hourly, JSONObject daily, int index, int start, int end, boolean now, double elevation) {
        View box = activity.getLayoutInflater().inflate(R.layout.weather_details, page, false);
        TextView chartTitle = box.findViewById(R.id.details_title);
        LinearLayout summary = box.findViewById(R.id.details_summary);
        LinearLayout body = box.findViewById(R.id.details_body);
        View[] buttons = {box.findViewById(R.id.details_precipitation), box.findViewById(R.id.details_wind),
                box.findViewById(R.id.details_humidity), box.findViewById(R.id.details_temperature),
                box.findViewById(R.id.details_uv), box.findViewById(R.id.details_pressure),
                box.findViewById(R.id.details_visibility), box.findViewById(R.id.details_freezing)};
        java.util.function.IntConsumer select = tab -> {
            for (int i = 0; i < buttons.length; i++) buttons[i].setSelected(i == tab);
            chartTitle.setText(buttons[tab].getContentDescription());
            summary.removeAllViews();
            body.removeAllViews();
            String date = at(daily, "time", index);
            if (tab == PRECIPITATION) {
                detailSummary(summary, activity.getString(R.string.daily_total), formats.number(value(daily, "precipitation_sum", index), "%.1f") + " mm");
            } else if (tab == WIND) {
                detailSummary(summary, activity.getString(R.string.daily_high), formats.windSpeed(value(daily, "wind_speed_10m_max", index), true));
                detailSummary(summary, activity.getString(R.string.daily_average), formats.windSpeed(DailyWeather.hourlySummary(hourly, "wind_speed_10m", date, false), true));
            } else if (tab == HUMIDITY) {
                detailSummary(summary, activity.getString(R.string.daily_high), formats.percent(DailyWeather.hourlySummary(hourly, "relative_humidity_2m", date, true)));
                detailSummary(summary, activity.getString(R.string.daily_average), formats.percent(value(daily, "relative_humidity_2m_mean", index)));
            } else if (tab == TEMPERATURE) {
                detailSummary(summary, activity.getString(R.string.daily_high), formats.temp(value(daily, "temperature_2m_max", index)));
                detailSummary(summary, activity.getString(R.string.daily_low), formats.temp(value(daily, "temperature_2m_min", index)));
            }
            hourlyPlot(summary, body, hourly, start, Math.min(end, ForecastSeries.length(hourly)), now && tab <= TEMPERATURE, tab, elevation);
            summary.setVisibility(summary.getChildCount() == 0 ? View.GONE : View.VISIBLE);
        };
        for (int i = 0; i < buttons.length; i++) {
            final int tab = i;
            buttons[i].setOnClickListener(v -> select.accept(tab));
        }
        select.accept(PRECIPITATION);
        return box;
    }

    private void detailSummary(LinearLayout parent, String heading, String value) {
        View summary = activity.getLayoutInflater().inflate(R.layout.weather_detail_summary, parent, false);
        ((TextView) summary.findViewById(R.id.summary_heading)).setText(heading);
        ((TextView) summary.findViewById(R.id.summary_value)).setText(value);
        parent.addView(summary);
    }


    private void hourlyPlot(LinearLayout summary, LinearLayout body, JSONObject hourly, int start, int end, boolean now, int tab, double elevation) {
        boolean precipitation = tab == PRECIPITATION;
        boolean wind = tab == WIND;
        boolean humidity = tab == HUMIDITY;
        double terrain = tab == FREEZING ? elevation : Double.NaN;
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
        int chartHeight = activity.getResources().getDimensionPixelSize(R.dimen.sky_hourly_chart_height) + (views.largeText() ? views.dp(32) : 0);
        body.addView(chart, new LinearLayout.LayoutParams(-1, chartHeight));
        String firstName = activity.getString(new int[]{R.string.amount, R.string.wind_speed, R.string.humidity,
                R.string.temperature, R.string.uv_index, R.string.pressure, R.string.weather_visibility,
                R.string.weather_freezing_level}[tab]);
        String secondName = secondary ? activity.getString(precipitation ? R.string.rain_chance
                : wind ? R.string.gusts : tab == FREEZING ? (snowLine ? R.string.weather_snow_level : R.string.weather_terrain)
                : tab == UV ? R.string.weather_uv_clear_sky : R.string.feels_like) : "";
        int primaryColor = activity.getColor(new int[]{R.color.sky_hourly_rain, R.color.sky_hourly_wind,
                R.color.sky_hourly_humidity, R.color.sky_hourly_temperature, R.color.sky_hourly_uv,
                R.color.sky_hourly_pressure, R.color.sky_hourly_visibility, R.color.sky_hourly_freezing}[tab]);
        int secondaryColor = activity.getColor(switch (tab) {
            case PRECIPITATION -> R.color.sky_hourly_rain_chance;
            case WIND -> R.color.sky_hourly_gusts;
            case UV -> R.color.sky_hourly_uv_clear;
            case FREEZING -> R.color.sky_hourly_snow_or_terrain;
            default -> R.color.sky_hourly_feels_like;
        });
        LinearLayout legend = views.row();
        TextView firstLegend = views.label((precipitation ? "■ " : "● ") + firstName, 11, primaryColor);
        if (views.largeText()) legend.addView(firstLegend, new LinearLayout.LayoutParams(0, -2, 1));
        else legend.addView(firstLegend);
        if (secondary) {
            TextView secondKey = views.label("┄ " + secondName, 11, secondaryColor);
            secondKey.setPadding(views.dp(12), 0, 0, 0);
            if (views.largeText()) legend.addView(secondKey, new LinearLayout.LayoutParams(0, -2, 1));
            else legend.addView(secondKey);
        }
        String unit = new String[]{"mm", formats.windUnitLabel(), "%", Formats.TEMPERATURE_UNITS[formats.temperatureUnit], "",
                formats.pressureUnitLabel(), "km", activity.getString(R.string.location_elevation, "").trim()}[tab];
        TextView units = views.styled(R.style.SkyText_Micro_Muted, precipitation ? "mm / %" : unit);
        units.setGravity(Gravity.END);
        legend.addView(units, views.largeText() ? new LinearLayout.LayoutParams(-2, -2)
                : new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams legendSize = new LinearLayout.LayoutParams(-1, legendHeight);
        legendSize.bottomMargin = legendGap;
        chart.addView(legend, legendSize);

        Readings readings = readSeries(hourly, start, end, tab, secondary, snowLine, terrain);
        double[] first = readings.primary();
        double[] second = readings.secondary();
        int count = first.length;
        int decimals = tab == PRESSURE && formats.pressureUnit == 2 ? 2
                : precipitation || tab == VISIBILITY || tab == UV || (wind && formats.windUnit == 2) ? 1 : 0;
        if (tab > TEMPERATURE && !Double.isFinite(readings.maximum())) {
            chart.addView(views.styled(R.style.SkyText_Body_Muted, activity.getString(R.string.unavailable)));
            return;
        }
        if (tab > TEMPERATURE) {
            detailSummary(summary, activity.getString(R.string.weather_hourly_high), detailRangeValue(readings.maximum(), unit, decimals));
            if (clearSkyUv) {
                detailSummary(summary, activity.getString(R.string.weather_uv_clear_sky_max), detailRangeValue(readings.clearSkyMaximum(), unit, decimals));
            } else {
                detailSummary(summary, activity.getString(R.string.weather_hourly_low), detailRangeValue(readings.minimum(), unit, decimals));
            }
        }

        int scaleWidth = Math.max(views.dp(24), views.textWidth(axisLabel,
                tab == FREEZING || tab == PRESSURE ? "−6000" : "100.0") + views.dp(5));
        int screenWidth = views.dp(activity.getResources().getConfiguration().screenWidthDp);
        int minimumHourWidth = views.textWidth(axisLabel, formats.clock24 ? "23:00" : "12 PM") + views.dp(7);
        if (now) minimumHourWidth = Math.max(minimumHourWidth, views.textWidth(axisLabel, activity.getString(R.string.now)) + views.dp(4));
        int hourWidth = Math.max(Math.max(views.dp(32), minimumHourWidth),
                (screenWidth - 2 * (views.dp(16) + activity.getResources().getDimensionPixelSize(R.dimen.sky_card_padding)) - scaleWidth * (precipitation ? 2 : 1)) / 8);
        int plotHeight = chartHeight - topGap - legendHeight - legendGap - timeHeight - directionHeight;
        HourlyLineChart plot = new HourlyLineChart(activity, first, second, hourWidth, precipitation, humidity, wind,
                decimals, tab == PRESSURE, primaryColor, secondaryColor);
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
            String hour = index == start && now ? activity.getString(R.string.now) : Formats.formatTime(Formats.localTime(at(hourly, "time", index)), formats.hourClockFormat());
            LinearLayout cell = views.column();
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            TextView time = views.styled(R.style.SkyText_Micro_Muted, hour);
            time.setGravity(Gravity.CENTER);
            String description = hour + ", " + formats.readingDescription(firstName, first[i], unit);
            if (secondary) description += ", " + formats.readingDescription(secondName, second[i], precipitation ? "%" : unit);
            time.setContentDescription(description);
            cell.addView(time, new LinearLayout.LayoutParams(-1, timeHeight));
            hours.addView(cell, new LinearLayout.LayoutParams(hourWidth, -2));
        }
    }

    private record Readings(double[] primary, double[] secondary, double minimum, double maximum,
                            double clearSkyMaximum) {}

    private Readings readSeries(JSONObject hourly, int start, int end, int tab, boolean secondary,
                               boolean snowLine, double terrain) {
        String firstKey = new String[]{"precipitation", "wind_speed_10m", "relative_humidity_2m", "temperature_2m",
                "uv_index", "surface_pressure", "visibility", "freezing_level_height"}[tab];
        String secondField = tab == PRECIPITATION ? "precipitation_probability" : tab == WIND ? "wind_gusts_10m"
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
                case WIND -> formats.displayWind(a);
                case TEMPERATURE -> formats.displayTemperature(a);
                case PRESSURE -> formats.displayPressure(a);
                case VISIBILITY -> a / 1000;
                default -> a;
            };
            if (Double.isFinite(first[i])) {
                low = Math.min(low, first[i]);
                high = Math.max(high, first[i]);
            }
            if (secondary) {
                double b = value(hourly, secondField, start + i);
                second[i] = tab == WIND ? formats.displayWind(b) : tab == TEMPERATURE ? formats.displayTemperature(b)
                        : tab == FREEZING ? (snowLine ? snowLevelInPrecipitation(hourly, start + i) : terrain) : b;
                if (tab == UV && Double.isFinite(second[i])) clearSkyHigh = Math.max(clearSkyHigh, second[i]);
            }
        }
        return new Readings(first, second, low, high, clearSkyHigh);
    }

    private static double snowLevelInPrecipitation(JSONObject hourly, int hour) {
        return value(hourly, "precipitation", hour) > 0 ? value(hourly, "snowfall_height", hour) : Double.NaN;
    }

    private String detailRangeValue(double value, String unit, int decimals) {
        String reading = formats.number(value, "%,." + decimals + "f");
        return unit.isEmpty() ? reading : reading + " " + unit;
    }
}
