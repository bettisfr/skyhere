package it.skynow.app.dashboard;

import android.app.Activity;
import android.view.View;
import it.skynow.app.R;
import it.skynow.app.maps.RadarActivity;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.SkyViews;
import it.skynow.app.weather.ForecastData;
import it.skynow.app.weather.ForecastSeries;
import it.skynow.app.weather.UpperAir;
import it.skynow.app.weather.views.HumidityDiagram;
import it.skynow.app.weather.views.UvDiagram;
import it.skynow.app.weather.views.VisibilityDiagram;
import it.skynow.app.weather.views.WeatherDiagram;
import it.skynow.app.weather.views.WindDiagram;
import it.skynow.app.weather.views.WindIndicator;
import java.time.LocalTime;
import java.util.function.Supplier;
import org.json.JSONObject;

/** The pages that explain the present conditions, opened from their tiles. */
final class ConditionDetails {
    /** Sea-level pressures, in hPa, below which it is low and above which it is high. */
    private static final int LOW = 1005, HIGH = 1020;
    /** Changes in three hours, in hPa, that count as a change and as a quick one. */
    private static final double CHANGING = 1, QUICK = 3;
    /** Under this elevation, in metres, the pressure is about the same as at sea level. */
    private static final int HILL = 40;
    private static final double WET = .1;
    /** Below the first temperature, in °C, the air is compared with that of a room, which is at the second. */
    private static final int COOL = 15, ROOM = 20;
    /** Degrees above the dew point under which fog or dew can form at night, and the temperature for frost. */
    private static final int NEAR_DEW = 2, NEAR_FROST = 2;
    private static final int UV_PROTECTION = 3;

    private final Activity activity;
    private final Supplier<Formats> format;
    private final SkyTrackDialog pages;
    private final FactBoxes boxes;
    private final AirQualityDetails air;

    ConditionDetails(Activity activity, SkyViews views, Supplier<Formats> format) {
        this.activity = activity;
        this.format = format;
        AstronomyWidgets widgets = new AstronomyWidgets(activity, views, format);
        boxes = new FactBoxes(activity, views, widgets);
        pages = new SkyTrackDialog(activity, views, new AstronomyTab.Host() {
            @Override public Formats formats() { return format.get(); }
            @Override public void openMap(RadarActivity.Layer layer) {}
        }, widgets, () -> {});
        air = new AirQualityDetails(activity, pages, boxes);
    }

    private static double value(JSONObject series, String key, int index) {
        return index < 0 || index >= ForecastSeries.length(series) ? Double.NaN : ForecastSeries.value(series, key, index);
    }

    /** {@code hour} is the hourly row of the present hour. */
    void open(ConditionTiles.Condition condition, ForecastData forecast, int hour) {
        switch (condition) {
            case WIND -> openWind(forecast, hour);
            case HUMIDITY -> openHumidity(forecast, hour);
            case UV -> openUv(forecast, hour);
            case PRESSURE -> openPressure(forecast, hour);
            case VISIBILITY -> openVisibility(forecast, hour);
            case FREEZING -> openFreezing(forecast, hour);
        }
    }

    void openAirQuality(JSONObject current) {
        air.open(current);
    }

    /** The row with the highest or lowest reading in the 24 hours from {@code hour}; -1 without readings. */
    private static int extreme(JSONObject hourly, String key, int hour, boolean highest) {
        int found = -1;
        for (int i = hour; i < hour + 24; i++) {
            double value = value(hourly, key, i);
            if (Double.isFinite(value) && (found < 0 || (highest ? value > value(hourly, key, found) : value < value(hourly, key, found)))) found = i;
        }
        return found;
    }

    private String now(String reading) {
        return activity.getString(R.string.now) + " · " + reading;
    }

    /** "around 13:00", for the time of an hourly row. */
    private String around(JSONObject hourly, int index, Formats formats) {
        return activity.getString(R.string.freezing_around, formats.clock(ForecastSeries.text(hourly, "time", index)));
    }

    private void openWind(ForecastData forecast, int hour) {
        Formats formats = format.get();
        double speed = forecast.current().optDouble("wind_speed_10m"), direction = forecast.current().optDouble("wind_direction_10m");
        if (!Double.isFinite(speed)) return;
        int force = WindIndicator.beaufortForce(speed);
        String name = activity.getResources().getStringArray(R.array.wind_beaufort_names)[force];
        String period = now(formats.windSpeed(speed, true) + " · " + activity.getString(R.string.wind_beaufort_caption, name, force));
        pages.showPage(activity.getString(R.string.wind), period, panel -> {
            WindDiagram strength = WindDiagram.strength(activity, force);
            pages.addDrawing(panel, activity.getString(R.string.wind_strength_title), activity.getString(R.string.wind_strength,
                    force, activity.getResources().getStringArray(R.array.wind_effects)[force]), strength, strength.height());
            boxes.closeUp(strength);
            boxes.addPair(panel, strongest(R.string.wind_gusts_day, forecast.hourly(), "wind_gusts_10m", hour, formats),
                    strongest(R.string.wind_speed_day, forecast.hourly(), "wind_speed_10m", hour, formats));
            // Calm air comes from nowhere.
            if (force == 0 || !Double.isFinite(direction)) return;
            boxes.addGap(panel);
            String[] compass = activity.getResources().getStringArray(R.array.compass_points), points = new String[8];
            for (int i = 0; i < points.length; i++) points[i] = compass[i * 2];
            int from = Math.floorMod((int) Math.round(direction / 45), points.length);
            WindDiagram origin = WindDiagram.origin(activity, direction, points);
            pages.addDrawing(panel, activity.getString(R.string.wind_origin_title), activity.getString(R.string.wind_origin,
                    activity.getResources().getStringArray(R.array.wind_names_in_text)[from]), origin, origin.height());
        });
    }

    private View strongest(int title, JSONObject hourly, String key, int hour, Formats formats) {
        int row = extreme(hourly, key, hour, true);
        return row < 0 ? boxes.fact(title, "—", null) : boxes.fact(title, activity.getString(R.string.wind_up_to,
                formats.windSpeed(value(hourly, key, row), true)), around(hourly, row, formats));
    }

    private void openHumidity(ForecastData forecast, int hour) {
        Formats formats = format.get();
        JSONObject hourly = forecast.hourly();
        double humidity = forecast.current().optDouble("relative_humidity_2m"), celsius = forecast.current().optDouble("temperature_2m");
        double dewPoint = value(hourly, "dew_point_2m", hour);
        if (!Double.isFinite(humidity) || !Double.isFinite(celsius) || !Double.isFinite(dewPoint)) return;
        String period = now(formats.percent(humidity) + " · " + activity.getString(R.string.dew_point, formats.temp(dewPoint)));
        pages.showPage(activity.getString(R.string.humidity), period, panel -> {
            HumidityDiagram drawing;
            if (celsius < COOL) {
                double outside = UpperAir.vapourLimit(celsius), inside = UpperAir.vapourLimit(ROOM), water = outside * humidity / 100;
                String indoors = formats.percent(100 * water / inside), room = formats.temp(ROOM);
                drawing = HumidityDiagram.glasses(activity, water, outside, inside,
                        activity.getString(R.string.humidity_water, formats.number(water, "%.1f")), formats.percent(humidity),
                        activity.getString(R.string.humidity_outside_label, formats.temp(celsius)),
                        activity.getString(R.string.humidity_room, formats.number(outside, "%.0f")), indoors,
                        activity.getString(R.string.humidity_inside_label, room),
                        activity.getString(R.string.humidity_room, formats.number(inside, "%.0f")));
                pages.addDrawing(panel, activity.getString(R.string.humidity_indoors_title),
                        activity.getString(R.string.humidity_indoors, formats.percent(humidity), indoors, room), drawing, drawing.height());
            } else {
                String[] scale = new String[HumidityDiagram.MUGGY.length];
                for (int i = 0; i < scale.length; i++) scale[i] = formats.temp(HumidityDiagram.MUGGY[i]);
                drawing = HumidityDiagram.muggy(activity, dewPoint, scale);
                pages.addDrawing(panel, activity.getString(R.string.humidity_muggy_title), activity.getString(R.string.humidity_muggy),
                        drawing, drawing.height());
            }
            boxes.closeUp(drawing);
            int coldest = extreme(hourly, "temperature_2m", hour, false);
            double lowest = value(hourly, "temperature_2m", coldest);
            // Clear ground and grass get colder than the air, so dew comes before the air reaches the dew point.
            boolean near = lowest - value(hourly, "dew_point_2m", coldest) <= NEAR_DEW;
            boxes.addPair(panel, boxes.fact(R.string.humidity_dew_point, formats.temp(dewPoint), activity.getString(R.string.humidity_dew_point_hint)),
                    boxes.fact(R.string.humidity_lowest, formats.temp(lowest), activity.getString(!near ? R.string.humidity_no_dew
                            : lowest <= NEAR_FROST ? R.string.humidity_mist_frost : R.string.humidity_mist_dew)));
        });
    }

    private void openUv(ForecastData forecast, int hour) {
        Formats formats = format.get();
        JSONObject hourly = forecast.hourly();
        double index = value(hourly, "uv_index", hour);
        if (!Double.isFinite(index)) return;
        String date = ForecastSeries.text(hourly, "time", hour).substring(0, 10);
        double[] day = new double[24];
        String[] hours = new String[24];
        int highest = 0, first = -1, last = -1;
        for (int i = 0; i < ForecastSeries.length(hourly); i++) {
            String time = ForecastSeries.text(hourly, "time", i);
            double value = value(hourly, "uv_index", i);
            if (time.startsWith(date) && Double.isFinite(value)) day[Formats.localTime(time).getHour()] = value;
        }
        for (int i = 0; i < day.length; i++) {
            hours[i] = formats.clock24 ? String.valueOf(i) : LocalTime.of(i, 0).format(formats.hourClockFormat());
            if (day[i] > day[highest]) highest = i;
            if (Math.round(day[i]) < UV_PROTECTION) continue;
            if (first < 0) first = i;
            last = i;
        }
        boolean low = first < 0;
        // A single hour stands for the one that follows it.
        String from = low ? null : clock(first, formats), to = low ? null : clock(Math.max(first + 1, last), formats);
        int peak = highest;
        double now = Formats.localTime(ForecastSeries.text(hourly, "time", hour)).getHour() + LocalTime.now(forecast.zone()).getMinute() / 60.;
        String period = now(formats.number(index, "%.1f") + " · " + activity.getString(ConditionTiles.uvLabel(index)));
        pages.showPage(activity.getString(R.string.uv_index), period, panel -> {
            UvDiagram today = UvDiagram.today(activity, day, now, hours);
            pages.addDrawing(panel, activity.getString(R.string.uv_today_title), low ? activity.getString(R.string.uv_today_low)
                    : activity.getString(R.string.uv_today_protect, from, to), today, today.height());
            boxes.closeUp(today);
            boxes.addPair(panel, boxes.fact(R.string.uv_highest, formats.number(day[peak], "%.1f"),
                            day[peak] > 0 ? activity.getString(R.string.freezing_around, clock(peak, formats)) : null),
                    boxes.fact(R.string.uv_protection, low ? activity.getString(R.string.uv_not_needed) : from + " – " + to,
                            activity.getString(low ? R.string.uv_always_low : R.string.uv_from_three)));
            boxes.addGap(panel);
            UvDiagram stronger = UvDiagram.stronger(activity);
            pages.addDrawing(panel, activity.getString(R.string.uv_stronger_title), activity.getString(R.string.uv_stronger),
                    stronger, stronger.height());
        });
    }

    private static String clock(int hour, Formats formats) {
        return LocalTime.of(hour % 24, 0).format(formats.clockFormat());
    }

    private void openVisibility(ForecastData forecast, int hour) {
        Formats formats = format.get();
        double metres = forecast.current().optDouble("visibility");
        if (!Double.isFinite(metres)) return;
        String period = now(kilometres(metres, formats) + " · " + activity.getString(ConditionTiles.visibilityLabel(metres)));
        pages.showPage(activity.getString(R.string.weather_visibility), period, panel -> {
            VisibilityDiagram hills = new VisibilityDiagram(activity, metres / 1000);
            pages.addDrawing(panel, activity.getString(R.string.visibility_title), activity.getString(R.string.visibility_text), hills, hills.height());
            boxes.closeUp(hills);
            boxes.addPair(panel, farthest(R.string.visibility_worst, forecast.hourly(), hour, false, formats),
                    farthest(R.string.visibility_best, forecast.hourly(), hour, true, formats));
        });
    }

    private String kilometres(double metres, Formats formats) {
        return activity.getString(R.string.weather_visibility_km, formats.number(metres / 1000, "%.1f"));
    }

    private View farthest(int title, JSONObject hourly, int hour, boolean highest, Formats formats) {
        int row = extreme(hourly, "visibility", hour, highest);
        return row < 0 ? boxes.fact(title, "—", null)
                : boxes.fact(title, kilometres(value(hourly, "visibility", row), formats), around(hourly, row, formats));
    }

    private void openPressure(ForecastData forecast, int hour) {
        Formats formats = format.get();
        double elevation = Double.isFinite(forecast.elevation()) ? forecast.elevation() : 0;
        double here = forecast.current().optDouble("surface_pressure");
        double sea = UpperAir.seaLevelPressure(here, forecast.current().optDouble("temperature_2m"), elevation);
        if (!Double.isFinite(sea)) return;
        String level = activity.getString(sea < LOW ? R.string.pressure_is_low : sea > HIGH ? R.string.pressure_is_high
                : R.string.pressure_is_average);
        String unit = " " + formats.pressureUnitLabel();
        String period = activity.getString(R.string.pressure_period, formats.pressureReading(sea) + unit, level);
        pages.showPage(activity.getString(R.string.pressure), period, panel -> {
            String[] scale = new String[WeatherDiagram.PRESSURES.length];
            for (int i = 0; i < scale.length; i++) scale[i] = formats.pressureReading(WeatherDiagram.PRESSURES[i]);
            WeatherDiagram highLow = WeatherDiagram.highLow(activity, sea,
                    activity.getString(R.string.now) + " " + formats.pressureReading(sea), scale);
            pages.addDrawing(panel, activity.getString(R.string.pressure_high_low_title),
                    activity.getString(R.string.pressure_high_low), highLow, highLow.height());
            boxes.closeUp(highLow);
            double before = change(forecast, elevation, hour - 3, hour), after = change(forecast, elevation, hour, hour + 3);
            // Just after midnight the forecast has no earlier hours.
            if (Double.isFinite(before)) {
                boxes.addPair(panel, trend(R.string.pressure_last_hours, before, 3, formats),
                        trend(R.string.pressure_next_hours, after, 3, formats));
            } else {
                boxes.addPair(panel, trend(R.string.pressure_next_hours, after, 3, formats),
                        trend(R.string.pressure_next_six_hours, change(forecast, elevation, hour, hour + 6), 6, formats));
            }
            if (elevation < HILL) return;
            boxes.addGap(panel);
            WeatherDiagram hill = WeatherDiagram.seaLevel(activity, formats.pressureReading(here) + unit,
                    activity.getString(R.string.pressure_here, formats.number(elevation, "%,.0f")),
                    formats.pressureReading(sea) + unit);
            pages.addDrawing(panel, activity.getString(R.string.pressure_hill_title, formats.pressureReading(here)),
                    activity.getString(R.string.pressure_hill), hill, hill.height());
        });
    }

    /** The change of the sea-level pressure between two hourly rows; NaN outside the forecast. */
    private static double change(ForecastData forecast, double elevation, int from, int to) {
        return seaLevel(forecast.hourly(), elevation, to) - seaLevel(forecast.hourly(), elevation, from);
    }

    private static double seaLevel(JSONObject hourly, double elevation, int index) {
        return UpperAir.seaLevelPressure(value(hourly, "surface_pressure", index), value(hourly, "temperature_2m", index), elevation);
    }

    private View trend(int title, double change, int hours, Formats formats) {
        if (!Double.isFinite(change)) return boxes.fact(title, "—", null);
        double size = Math.abs(change) * 3 / hours;
        int remark = size < CHANGING ? R.string.pressure_steady
                : change > 0 ? size < QUICK ? R.string.pressure_rising : R.string.pressure_rising_fast
                : size < QUICK ? R.string.pressure_falling : R.string.pressure_falling_fast;
        String amount = formats.number(formats.displayPressure(change), formats.pressureUnit == 2 ? "%+.2f" : "%+.1f");
        return boxes.fact(title, amount + " " + formats.pressureUnitLabel(), activity.getString(remark));
    }

    private void openFreezing(ForecastData forecast, int hour) {
        Formats formats = format.get();
        JSONObject hourly = forecast.hourly();
        double zero = forecast.current().optDouble("freezing_level_height");
        if (!Double.isFinite(zero)) return;
        double elevation = Double.isFinite(forecast.elevation()) ? forecast.elevation() : 0;
        double celsius = forecast.current().optDouble("temperature_2m");
        int high = extreme(hourly, "freezing_level_height", hour, true), low = extreme(hourly, "freezing_level_height", hour, false);
        int wettest = -1;
        for (int i = hour; i < hour + 24; i++) {
            double rain = value(hourly, "precipitation", i);
            if (rain >= WET && Double.isFinite(value(hourly, "snowfall_height", i))
                    && (wettest < 0 || rain > value(hourly, "precipitation", wettest))) wettest = i;
        }
        // Where it would snow means something only when something is going to fall.
        double snow = wettest < 0 ? Double.NaN : Math.max(0, value(hourly, "snowfall_height", wettest));
        String snowTime = wettest < 0 ? null : formats.clock(ForecastSeries.text(hourly, "time", wettest));
        pages.showPage(activity.getString(R.string.weather_freezing_level), now(metres(zero, formats)), panel -> {
            int[] heights = WeatherDiagram.heights(zero);
            String[] scale = new String[heights.length];
            for (int i = 0; i < scale.length; i++) scale[i] = formats.number(heights[i], "%,.0f");
            String text = activity.getString(R.string.freezing_text) + " " + (snowTime == null ? activity.getString(R.string.freezing_dry)
                    : activity.getString(R.string.freezing_snow, formats.number(snow, "%,.0f"), snowTime));
            WeatherDiagram mountain = WeatherDiagram.freezing(activity, zero,
                    activity.getString(R.string.freezing_zero_label, formats.temp(0), formats.number(zero, "%,.0f")), snow,
                    activity.getString(R.string.freezing_snow_label, formats.number(snow, "%,.0f")), elevation,
                    activity.getString(R.string.freezing_here_label, formats.number(elevation, "%,.0f"), formats.temp(celsius)), scale);
            pages.addDrawing(panel, activity.getString(R.string.freezing_title), text, mountain, mountain.height());
            boxes.closeUp(mountain);
            int first = (int) Math.max(1, Math.floor((elevation + 200) / 1000) + 1) * 1000;
            boxes.addPair(panel, aloft(first, celsius, elevation, zero, formats), aloft(first + 1000, celsius, elevation, zero, formats));
            if (high >= 0) {
                boxes.addPair(panel, level(R.string.freezing_highest, hourly, high, formats),
                        level(R.string.freezing_lowest, hourly, low, formats));
            }
        });
    }

    private String metres(double value, Formats formats) {
        return activity.getString(R.string.location_elevation, formats.number(value, "%,.0f"));
    }

    private View aloft(int height, double celsius, double elevation, double zero, Formats formats) {
        return boxes.fact(activity.getString(R.string.freezing_at_height, formats.number(height, "%,.0f")),
                formats.temp(UpperAir.temperatureAt(height, celsius, elevation, zero)), activity.getString(R.string.freezing_estimate));
    }

    private View level(int title, JSONObject hourly, int index, Formats formats) {
        return boxes.fact(title, formats.number(value(hourly, "freezing_level_height", index), "%,.0f") + " m",
                around(hourly, index, formats));
    }
}
