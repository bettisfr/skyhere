package it.skynow.app.dashboard;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import it.skynow.app.R;
import it.skynow.app.net.Background;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.GaugeTile;
import it.skynow.app.ui.SkyViews;
import it.skynow.app.weather.AirQualityBand;
import it.skynow.app.weather.OpenMeteo;
import it.skynow.app.weather.views.AqiGauge;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import org.json.JSONObject;

final class AirQualityCard {
    /** Desert dust from which its dot is full, in µg/m³. It has no official levels. */
    private static final double DUST_PRESENT = 10;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Activity activity;
    private final SkyViews views;
    private final Formats formats;
    private final Runnable openMap;
    /** Gets the present index and concentrations. */
    private final Consumer<JSONObject> openDetails;

    AirQualityCard(Activity activity, SkyViews views, Formats formats, Runnable openMap, Consumer<JSONObject> openDetails) {
        this.activity = activity;
        this.views = views;
        this.formats = formats;
        this.openMap = openMap;
        this.openDetails = openDetails;
    }

    void attach(LinearLayout page, double latitude, double longitude) {
        GaugeTile air = new GaugeTile(activity, activity.getString(R.string.air_quality))
                .reading("—").detail(activity.getString(R.string.air_quality_loading));
        LinearLayout tile = air.root;
        Button airQualityMapButton = views.iconActionButton(R.string.aurora_map_short, R.drawable.ic_map_air_quality,
                openMap);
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
            tile.setOnClickListener(v -> openDetails.accept(result));
        }));
    }

    private void addAirQualityPollutants(LinearLayout grid, JSONObject result) {
        View divider = new View(activity);
        divider.setBackgroundColor(activity.getColor(R.color.sky_grid));
        LinearLayout.LayoutParams dividerSize = new LinearLayout.LayoutParams(-1, Math.max(1, views.dp(1) / 2));
        dividerSize.topMargin = views.dp(10);
        dividerSize.bottomMargin = views.dp(10);
        grid.addView(divider, dividerSize);
        String[] fields = {"pm2_5", "pm10", "ozone", "nitrogen_dioxide", "sulphur_dioxide", "dust"};
        String[] symbols = {activity.getString(R.string.air_quality_pm25), "PM10", "O₃", "NO₂", "SO₂", activity.getString(R.string.air_quality_dust)};
        int[] names = {R.string.air_quality_pm25, R.string.air_quality_pm10, R.string.air_quality_ozone,
                R.string.air_quality_nitrogen_dioxide, R.string.air_quality_sulphur_dioxide, R.string.air_quality_dust};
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
                String value = formats.number(concentration, "%.1f");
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
                String description = formats.readingDescription(activity.getString(names[i]), concentration, unit);
                boolean dust = fields[i].equals("dust") && Double.isFinite(concentration);
                if (band != null || dust) {
                    View dot = new View(activity);
                    dot.setBackground(dust ? dustDot(concentration) : views.background(activity.getColor(band.colorRes), 4));
                    LinearLayout.LayoutParams dotSize = new LinearLayout.LayoutParams(views.dp(8), views.dp(8));
                    dotSize.setMarginEnd(views.dp(6));
                    readingRow.addView(dot, dotSize);
                    if (band != null) description += " · " + activity.getString(band.label);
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

    /** A ring while there is next to no dust, a full dot when there is some. */
    private GradientDrawable dustDot(double concentration) {
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        int sand = activity.getColor(R.color.air_dust);
        if (concentration >= DUST_PRESENT) dot.setColor(sand);
        else dot.setStroke(Math.round(1.5f * activity.getResources().getDisplayMetrics().density), sand);
        return dot;
    }
}
