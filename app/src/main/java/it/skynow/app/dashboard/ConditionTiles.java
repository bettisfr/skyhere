package it.skynow.app.dashboard;

import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import it.skynow.app.R;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.GaugeTile;
import it.skynow.app.ui.SkyViews;
import it.skynow.app.weather.views.FreezingLevelGauge;
import it.skynow.app.weather.views.HumidityGauge;
import it.skynow.app.weather.views.PressureGauge;
import it.skynow.app.weather.views.UvGauge;
import it.skynow.app.weather.views.WindIndicator;
import java.util.function.IntConsumer;

/** The grid of condition tiles on the Weather tab: wind, humidity, UV, pressure, visibility and freezing level. */
final class ConditionTiles {
    private final Activity activity;
    private final SkyViews views;
    private final Formats formats;
    private final LinearLayout page;
    private final IntConsumer openHourlyDetails;

    /** Tiles go at the end of {@code page}; {@code openHourlyDetails} gets the id of a chart's button. */
    ConditionTiles(Activity activity, SkyViews views, Formats formats, LinearLayout page, IntConsumer openHourlyDetails) {
        this.activity = activity;
        this.views = views;
        this.formats = formats;
        this.page = page;
        this.openHourlyDetails = openHourlyDetails;
    }

    /** Adds the present conditions; tapping one opens its hourly chart. */
    void addCurrent(double wind, double direction, double humidity, double dewPoint, double uv, double pressure,
                    double visibility, double freezingLevel, double elevation) {
        String pressureValue = formats.pressureReading(pressure);
        android.text.SpannableString pressureWithUnit = new android.text.SpannableString(
                // A plain space lets the unit move whole to the next line with large text, instead of splitting "hPa".
                pressureValue + " " + formats.pressureUnitLabel());
        pressureWithUnit.setSpan(new android.text.style.RelativeSizeSpan(13f / 25),
                pressureValue.length(), pressureWithUnit.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        String altitude = Double.isFinite(elevation) ? activity.getString(R.string.location_elevation, formats.number(elevation, "%,.0f")) : null;
        LinearLayout pressureTile = gaugeTile(activity.getString(R.string.pressure), pressureWithUnit,
                altitude, new PressureGauge(activity, pressure, formats::pressureReading), 60);
        GaugeTile visibilityTile = new GaugeTile(activity, activity.getString(R.string.weather_visibility))
                .reading(Double.isFinite(visibility) ? activity.getString(R.string.weather_visibility_km,
                        formats.number(visibility / 1000, "%.1f")) : "—");
        if (Double.isFinite(visibility)) {
            visibilityTile.detail(activity.getString(visibilityLabel(visibility)));
        }
        Integer visibilityColor = Double.isFinite(visibility) && visibility < 2000 ? activity.getColor(R.color.signal_orange) : null;
        addMetricIcon(visibilityTile, R.drawable.ic_weather_visibility, visibilityColor);
        GaugeTile freezingTile = new GaugeTile(activity, activity.getString(R.string.weather_freezing_level)).reading("—");
        if (Double.isFinite(freezingLevel)) {
            String height = formats.number(freezingLevel, "%,.0f");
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

    /** Adds a forecast day's conditions, with {@code sunTimes} as the last tile. */
    void addDaily(double wind, double direction, double humidity, double uv, View sunTimes) {
        addMetricGrid(windTile(activity.getString(R.string.average_wind), wind, direction),
                humidityTile(activity.getString(R.string.average_humidity), humidity, Double.NaN),
                uvTile(activity.getString(R.string.max_uv), uv), sunTimes);
    }

    private void linkHourlyDetails(View tile, int buttonId) {
        tile.setOnClickListener(v -> openHourlyDetails.accept(buttonId));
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
        GaugeTile wind = new GaugeTile(activity, title).reading(formats.windSpeed(speed, true));
        wind.reading.setTextAppearance(R.style.SkyText_Reading_Small);
        wind.detail.setPadding(0, 0, 0, 0);
        if (Double.isFinite(direction)) {
            String[] compass = formats.italian() ? new String[]{"N", "NE", "E", "SE", "S", "SO", "O", "NO"}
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
        String detail = Double.isFinite(dewPoint) ? activity.getString(R.string.dew_point, formats.temp(dewPoint)) : null;
        return gaugeTile(title, formats.percent(humidity), detail, new HumidityGauge(activity, humidity), 38);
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
        return gaugeTile(title, formats.number(index, "%.1f"), level, new UvGauge(activity, index), 38);
    }

    private LinearLayout gaugeTile(String title, CharSequence value, String detail, View gauge, int gaugeWidth) {
        return new GaugeTile(activity, title).reading(value).detail(detail)
                .gauge(gauge, views.dp(gaugeWidth), views.dp(58)).root;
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
        return Math.max(1, views.stackedCards() ? width : (width - activity.getResources().getDimensionPixelSize(R.dimen.sky_metric_gap)) / 2);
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
        params.leftMargin = activity.getResources().getDimensionPixelSize(R.dimen.sky_metric_gap);
        tiles.addView(second, params);
        views.addSpaced(page, tiles, 9);
    }
}
