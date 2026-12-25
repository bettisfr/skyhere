package it.skynow.app.dashboard;

import android.app.Activity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import it.skynow.app.R;
import it.skynow.app.astronomy.IssPasses;
import it.skynow.app.astronomy.Planets;
import it.skynow.app.astronomy.Tonight;
import it.skynow.app.astronomy.TonightChart;
import it.skynow.app.net.Background;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.SkyViews;
import it.skynow.app.weather.ForecastSeries;
import it.skynow.app.weather.SkyOutlook;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import org.json.JSONObject;

/** The card that sums up the night: clouds, darkness, Moon, planets and passes of the ISS. */
final class TonightSection {
    private static final int CLOUD_STEPS = 24;
    /** Lower passes are short and easily hidden. */
    private static final double LOWEST_PASS = 15;
    /** Two times for the rise or set of the Moon this close, in seconds, are the same event. */
    private static final int SAME_EVENT = 30 * 60;

    private final Activity activity;
    private final SkyViews views;
    private final AstronomyWidgets widgets;
    private final Supplier<Formats> format;
    private final TonightDetails details;
    private String place;
    private List<IssPasses.Pass> passes = List.of();
    private LinearLayout tile;
    private JSONObject data;
    private double latitude, longitude;
    private Tonight tonight;
    private TonightChart chart;

    TonightSection(Activity activity, SkyViews views, AstronomyWidgets widgets, Supplier<Formats> format,
                   SkyTrackDialog pages, TonightDetails.Open open) {
        this.activity = activity;
        this.views = views;
        this.widgets = widgets;
        this.format = format;
        details = new TonightDetails(activity, views, widgets, pages, format, open);
    }

    void attach(LinearLayout page, JSONObject data, double latitude, double longitude, String place) {
        this.place = place;
        this.data = data;
        this.latitude = latitude;
        this.longitude = longitude;
        tile = (LinearLayout) activity.getLayoutInflater().inflate(R.layout.astronomy_tonight, page, false);
        LinearLayout title = widgets.astronomyTitle(R.drawable.ic_star_astronomy, activity.getString(R.string.tonight_title));
        TextView arrow = views.styled(R.style.SkyText_Caption_Muted, "›");
        arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        title.addView(arrow);
        tile.addView(title, 0);
        views.cardAction(tile, this::openDetails);
        page.addView(tile);
        fill(Instant.now());
    }

    void detach() {
        tile = null;
        tonight = null;
        chart = null;
    }

    void tick(Instant now) {
        if (tile == null) return;
        // After sunrise the card moves on to the next night.
        if (tonight == null || now.getEpochSecond() >= tonight.night.end()) fill(now);
        else chart.setNow(now);
        details.tick(now);
    }

    private void openDetails() {
        if (tonight == null) return;
        ZoneId zone = ZoneId.of(data.optString("timezone", "UTC"));
        details.open(tonight, moonTimes(zone), passes, latitude, longitude, zone, place);
    }

    /** When the Moon is up, with the forecast's own moonrise and moonset where it has them, as on the Moon's card. */
    private List<Tonight.Span> moonTimes(ZoneId zone) {
        JSONObject daily = data.optJSONObject("daily");
        List<Tonight.Span> spans = new ArrayList<>();
        for (Tonight.Span span : tonight.moon) {
            spans.add(new Tonight.Span(span.start() == tonight.night.start() ? span.start() : forecast(daily, "moonrise", span.start(), zone),
                    span.end() == tonight.night.end() ? span.end() : forecast(daily, "moonset", span.end(), zone)));
        }
        return spans;
    }

    private static long forecast(JSONObject daily, String field, long estimate, ZoneId zone) {
        for (int i = 0; i < ForecastSeries.length(daily); i++) {
            String time = ForecastSeries.text(daily, field, i);
            if (time.length() < 16) continue;
            long second = LocalDateTime.parse(time).truncatedTo(ChronoUnit.MINUTES).atZone(zone).toEpochSecond();
            if (Math.abs(second - estimate) < SAME_EVENT) return second;
        }
        return estimate;
    }

    private void fill(Instant now) {
        ZoneId zone = ZoneId.of(data.optString("timezone", "UTC"));
        tonight = Tonight.at(now, zone, latitude, longitude);
        tile.setVisibility(tonight == null ? View.GONE : View.VISIBLE);
        passes = List.of();
        if (tonight == null) return;
        Tonight.Span night = tonight.night;
        double[] clouds = new double[CLOUD_STEPS + 1];
        double sum = 0;
        int known = 0;
        for (int i = 0; i <= CLOUD_STEPS; i++) {
            clouds[i] = SkyOutlook.cloudCover(data, Instant.ofEpochSecond(night.start() + (night.end() - night.start()) * i / CLOUD_STEPS));
            if (Double.isNaN(clouds[i])) continue;
            sum += clouds[i];
            known++;
        }
        if (known > 0) {
            widgets.showOutlook(tile, SkyOutlook.of(sum / known, false));
            ((TextView) tile.findViewById(R.id.outlook_clouds)).setText(
                    activity.getString(R.string.tonight_clouds_mean, Math.round(sum / known)));
        }

        chart = new TonightChart(activity, tonight, known == 0 ? null : clouds, zone, format.get().hourClockFormat());
        chart.setNow(now);
        FrameLayout frame = tile.findViewById(R.id.tonight_chart);
        frame.removeAllViews();
        frame.addView(chart, new FrameLayout.LayoutParams(-1, -2));

        List<String> bright = new ArrayList<>(), faint = new ArrayList<>();
        for (Planets.Body body : tonight.planets.keySet()) {
            (TonightChart.nakedEye(body) ? bright : faint).add(activity.getString(PlanetsSection.NAMES[body.ordinal()]));
        }
        String dark = tonight.dark == null ? activity.getString(R.string.tonight_never_dark)
                : activity.getString(R.string.tonight_dark, clock(tonight.dark.start(), zone), clock(tonight.dark.end(), zone));
        ((TextView) tile.findViewById(R.id.tonight_dark)).setText(dark);
        String moon = activity.getString(switch (tonight.moonlight) {
            case NONE -> R.string.tonight_moon_none;
            case EVENING -> R.string.tonight_moon_evening;
            case MORNING -> R.string.tonight_moon_morning;
            case MIDDLE -> R.string.tonight_moon_middle;
            case ALL_NIGHT -> R.string.tonight_moon_all_night;
        }, Math.round(100 * tonight.moonLit));
        ((TextView) tile.findViewById(R.id.tonight_moon)).setText(moon);
        TextView optics = tile.findViewById(R.id.tonight_optics);
        optics.setVisibility(faint.isEmpty() ? View.GONE : View.VISIBLE);
        optics.setText(activity.getString(R.string.tonight_binoculars, String.join(", ", faint)));
        // The lines below tell the rest; only the planets are nowhere else in words.
        chart.setContentDescription(bright.isEmpty() ? activity.getString(R.string.tonight_no_planets)
                : activity.getString(R.string.tonight_planets, String.join(", ", bright)));
        tile.findViewById(R.id.tonight_iss).setVisibility(View.GONE);
        loadPasses(tonight, now, zone);
    }

    private void loadPasses(Tonight shown, Instant now, ZoneId zone) {
        double height = data.optDouble("elevation");
        CompletableFuture.supplyAsync(() -> {
            try {
                return IssPasses.upcoming(activity.getApplicationContext(), latitude, longitude, height, now);
            } catch (Exception error) {
                android.util.Log.w("SkyHere", "ISS passes unavailable for tonight", error);
                return List.<IssPasses.Pass>of();
            }
        }, Background.IO).thenAccept(all -> activity.runOnUiThread(() -> {
            if (activity.isDestroyed() || tonight != shown) return;
            List<IssPasses.Pass> passes = new ArrayList<>();
            List<String> times = new ArrayList<>();
            for (IssPasses.Pass pass : all) {
                if (pass.peak.time < shown.night.start() || pass.peak.time > shown.night.end()
                        || pass.peak.elevation < LOWEST_PASS) continue;
                passes.add(pass);
                times.add(activity.getString(R.string.tonight_iss_pass, clock(pass.rise.time, zone),
                        Math.round(pass.peak.elevation)));
            }
            if (passes.isEmpty()) return;
            chart.setPasses(passes);
            this.passes = passes;
            details.setPasses(shown, passes);
            TextView iss = tile.findViewById(R.id.tonight_iss);
            iss.setText(activity.getString(R.string.tonight_iss, String.join(", ", times)));
            iss.setVisibility(View.VISIBLE);
        }));
    }

    private String clock(long second, ZoneId zone) {
        return Instant.ofEpochSecond(second + 30).atZone(zone).format(format.get().clockFormat());
    }
}
