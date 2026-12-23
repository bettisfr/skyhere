package it.skynow.app.dashboard;

import it.skynow.app.net.Background;
import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import it.skynow.app.R;
import it.skynow.app.astronomy.AuroraForecast;
import it.skynow.app.astronomy.SkyPosition;
import it.skynow.app.maps.RadarActivity;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.SkyViews;
import it.skynow.app.weather.ForecastSeries;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import org.json.JSONObject;

/** The aurora card of the Astronomy tab: NOAA's visibility outlook, current Kp and the Kp forecast. */
final class AuroraSection {
    private final Activity activity;
    private final SkyViews views;
    private final AstronomyTab.Host host;
    private final AstronomyWidgets widgets;
    private final AuroraDetails details;
    private final Handler main = new Handler(Looper.getMainLooper());

    // The forecast the section was last attached with.
    private LinearLayout page;
    private JSONObject data;
    private double latitude;
    private double longitude;
    private String place;

    private AuroraForecast auroraForecast;
    private long auroraAttempt;
    private boolean auroraLoading;
    private TextView auroraStatus;
    private TextView auroraNow;
    private TextView auroraTimes;
    private TextView currentKpView;
    private View currentKpBar;
    private AuroraForecast.KpReading currentKp;
    private LinearLayout kpTable;
    private List<AuroraForecast.KpPeriod> kpPeriods = List.of();
    private long kpAttempt;
    private boolean kpLoading;

    AuroraSection(Activity activity, SkyViews views, AstronomyTab.Host host, AstronomyWidgets widgets,
                  AuroraDetails details) {
        this.activity = activity;
        this.views = views;
        this.host = host;
        this.widgets = widgets;
        this.details = details;
    }

    private Formats formats() {
        return host.formats();
    }

    private static int length(JSONObject series) { return ForecastSeries.length(series); }
    private static String at(JSONObject series, String key, int index) { return ForecastSeries.text(series, key, index); }
    private static double value(JSONObject series, String key, int index) { return ForecastSeries.value(series, key, index); }

    /** Adds the aurora card to the end of {@code page} and starts loading NOAA data. */
    void attach(LinearLayout page, JSONObject data, double latitude, double longitude, String place) {
        this.page = page;
        this.data = data;
        this.latitude = latitude;
        this.longitude = longitude;
        this.place = place;
        aurora();
    }

    void detach() {
        auroraStatus = null;
        auroraNow = null;
        auroraTimes = null;
        currentKpView = null;
        currentKpBar = null;
        kpTable = null;
    }

    /** Minute update; reloads NOAA data when due. Does nothing while detached. */
    void tick(Instant now) {
        refreshAurora();
        if (kpTable != null && kpTable.isShown()) refreshKp();
        updateAurora(now);
    }

    void resetRefreshThrottles() {
        auroraAttempt = 0;
        kpAttempt = 0;
    }

    private void aurora() {
        LinearLayout tile = (LinearLayout) activity.getLayoutInflater().inflate(R.layout.astronomy_aurora, page, false);
        LinearLayout heading = widgets.astronomyTitle(R.drawable.ic_aurora_astronomy, activity.getString(R.string.aurora));
        heading.setMinimumHeight(views.dp(32));
        auroraNow = widgets.nowActionBadge(() -> host.openMap(RadarActivity.Layer.AURORA));
        auroraNow.setVisibility(View.GONE);
        LinearLayout.LayoutParams badgeSize = new LinearLayout.LayoutParams(-2, -2);
        badgeSize.setMarginStart(views.dp(6));
        heading.addView(auroraNow, badgeSize);
        tile.addView(heading, 0);
        auroraStatus = tile.findViewById(R.id.aurora_status);
        auroraTimes = tile.findViewById(R.id.aurora_times);
        currentKpView = tile.findViewById(R.id.aurora_kp);
        currentKpBar = tile.findViewById(R.id.aurora_kp_bar);
        currentKpBar.setBackground(kpBarDrawable());
        tile.findViewById(R.id.aurora_map).setOnClickListener(v -> host.openMap(RadarActivity.Layer.AURORA));
        View about = tile.findViewById(R.id.aurora_page);
        ((TextView) about.findViewById(R.id.apsis_title)).setText(R.string.aurora);
        ((TextView) about.findViewById(R.id.apsis_date)).setText(R.string.aurora_page_open);
        about.findViewById(R.id.apsis_detail).setVisibility(View.GONE);
        widgets.opens(about, () -> details.open(latitude, longitude, place, kpNow(Instant.now()), formats()));
        LinearLayout table = tile.findViewById(R.id.aurora_kp_table);
        kpTable = table;
        Button toggle = tile.findViewById(R.id.aurora_kp_toggle);
        views.updateAccordion(toggle, false);
        toggle.setOnClickListener(v -> {
            boolean open = table.getVisibility() != View.VISIBLE;
            table.setVisibility(open ? View.VISIBLE : View.GONE);
            views.updateAccordion(toggle, open);
            if (open) {
                refreshKp();
                renderKp();
            }
        });
        page.addView(tile);
        refreshAurora();
        updateAurora(Instant.now());
    }

    private void refreshKp() {
        long elapsed = SystemClock.elapsedRealtime();
        if (kpLoading || (kpAttempt != 0 && elapsed - kpAttempt < 15 * 60 * 1000L)) return;
        kpAttempt = elapsed;
        kpLoading = true;
        CompletableFuture.supplyAsync(() -> {
            try {
                return AuroraForecast.loadKp();
            } catch (Exception error) {
                android.util.Log.w("AuroraForecast", "NOAA Kp forecast unavailable", error);
                return null;
            }
        }, Background.IO).thenAccept(result -> main.post(() -> {
            if (activity.isDestroyed()) return;
            kpLoading = false;
            if (result != null) kpPeriods = result;
            renderKp();
        }));
    }

    private void renderKp() {
        if (kpTable == null || kpTable.getVisibility() != View.VISIBLE) return;
        kpTable.removeAllViews();
        ZoneId zone = ZoneId.of(data.optString("timezone", "UTC"));
        DateTimeFormatter hours = DateTimeFormatter.ofPattern(formats().clock24 ? "HH:mm" : "h:mm a", formats().appLocale()).withZone(zone);
        DateTimeFormatter dates = formats().shortDate(false).withZone(zone);
        Instant now = Instant.now();
        LocalDate currentDate = null;
        for (AuroraForecast.KpPeriod period : kpPeriods) {
            // The interval in progress is shown above as the current Kp.
            if (!period.start.isAfter(now)) continue;
            LocalDate date = period.start.atZone(zone).toLocalDate();
            if (!date.equals(currentDate)) {
                TextView dayLabel = views.styled(R.style.SkyText_Caption_Muted, dates.format(period.start));
                dayLabel.setPadding(0, views.dp(currentDate == null ? 0 : 12), 0, 0);
                kpTable.addView(dayLabel);
                currentDate = date;
            }
            View line = activity.getLayoutInflater().inflate(R.layout.astronomy_kp_row, kpTable, false);
            ((TextView) line.findViewById(R.id.kp_time)).setText(hours.format(period.start) + "–" + hours.format(period.end()));
            View bar = line.findViewById(R.id.kp_bar);
            bar.setBackground(kpBarDrawable());
            bar.getBackground().setLevel((int) Math.round(period.kp * 10000 / 9));
            ((TextView) line.findViewById(R.id.kp_value)).setText(activity.getString(R.string.aurora_kp_value, formats().number(period.kp, "%.2f")));
            kpTable.addView(line);
        }
        int text = currentDate != null ? R.string.aurora_kp_hint
                : kpLoading ? R.string.aurora_loading : R.string.aurora_unavailable;
        views.addSpaced(kpTable, views.styled(R.style.SkyText_Footnote_Muted, activity.getString(text)), 8);
    }

    /** A track with a green-to-red fill whose level (0–10000) shows the Kp on the 0–9 scale. */
    private android.graphics.drawable.Drawable kpBarDrawable() {
        android.graphics.drawable.ClipDrawable fill = new android.graphics.drawable.ClipDrawable(
                new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                        new int[]{activity.getColor(R.color.signal_green), activity.getColor(R.color.signal_yellow), activity.getColor(R.color.signal_red)}),
                Gravity.START, android.graphics.drawable.ClipDrawable.HORIZONTAL);
        return new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
                views.background(activity.getColor(R.color.sky_selected), 3), fill});
    }

    private void refreshAurora() {
        long elapsed = SystemClock.elapsedRealtime();
        if (auroraStatus == null || auroraLoading
                || (auroraAttempt != 0 && elapsed - auroraAttempt < 5 * 60 * 1000L)) return;
        auroraAttempt = elapsed;
        auroraLoading = true;
        CompletableFuture.supplyAsync(() -> {
            try {
                return AuroraForecast.loadCurrentKp(Instant.now());
            } catch (Exception error) {
                android.util.Log.w("AuroraForecast", "NOAA current Kp unavailable", error);
                return null;
            }
        }, Background.IO).thenAccept(result -> main.post(() -> {
            if (activity.isDestroyed()) return;
            if (result != null) currentKp = result;
            updateCurrentKp(Instant.now());
        }));
        CompletableFuture.supplyAsync(() -> {
            try {
                return AuroraForecast.load();
            } catch (Exception error) {
                android.util.Log.w("AuroraForecast", "NOAA forecast unavailable", error);
                return null;
            }
        }, Background.IO).thenAccept(result -> main.post(() -> {
            if (activity.isDestroyed()) return;
            auroraLoading = false;
            if (result != null) auroraForecast = result;
            updateAurora(Instant.now());
        }));
    }

    /** The reading belongs to one interval; the minute refresh replaces it soon after the next begins. */
    private AuroraForecast.KpReading kpNow(Instant now) {
        return currentKp == null || now.isAfter(currentKp.end().plusSeconds(600)) ? null : currentKp;
    }

    private void updateCurrentKp(Instant now) {
        if (currentKpView == null) return;
        if (kpNow(now) == null) {
            currentKpBar.setVisibility(View.GONE);
            currentKpView.setText(R.string.aurora_kp_current_unavailable);
            return;
        }
        currentKpBar.setVisibility(View.VISIBLE);
        currentKpBar.getBackground().setLevel((int) Math.round(currentKp.kp * 10000 / 9));
        ZoneId zone = ZoneId.of(data.optString("timezone", "UTC"));
        String interval = Formats.formatTime(currentKp.time.atZone(zone).toLocalTime(), formats().clockFormat())
                + "–" + Formats.formatTime(currentKp.end().atZone(zone).toLocalTime(), formats().clockFormat());
        currentKpView.setText(activity.getString(R.string.aurora_kp_current, formats().number(currentKp.kp, "%.2f"), interval));
    }

    private void updateAurora(Instant now) {
        if (auroraStatus == null) return;
        updateCurrentKp(now);
        boolean night = SkyPosition.at(now, latitude, longitude, false).zenith > 90;
        auroraStatus.setVisibility(night ? View.VISIBLE : View.GONE);
        auroraNow.setVisibility(View.GONE);
        if (auroraForecast == null || !auroraForecast.isCurrentAt(now)) {
            auroraStatus.setText(auroraLoading ? R.string.aurora_loading : R.string.aurora_unavailable);
            auroraTimes.setVisibility(View.GONE);
            return;
        }
        Instant forecastTime = auroraForecast.forecastTime;
        Instant viewingTime = forecastTime.isBefore(now) ? now : forecastTime;
        ZoneId zone = ZoneId.of(data.optString("timezone", "UTC"));
        LocalDate today = now.atZone(zone).toLocalDate();
        auroraTimes.setVisibility(View.VISIBLE);
        auroraTimes.setText(activity.getString(R.string.aurora_times,
                auroraTimestamp(auroraForecast.observationTime.atZone(zone), today),
                auroraTimestamp(forecastTime.atZone(zone), today)));
        if (!night) return;
        boolean covered = auroraForecast.coversOnMap(latitude, longitude);
        auroraNow.setVisibility(covered ? View.VISIBLE : View.GONE);
        double direction = auroraForecast.estimatedDirection(latitude, longitude);
        if (!covered && !Double.isFinite(direction)) {
            auroraStatus.setText(R.string.aurora_unlikely);
        } else if (SkyPosition.at(viewingTime, latitude, longitude, false).zenith < 96) {
            auroraStatus.setText(R.string.aurora_too_light);
        } else if (auroraCloudCover(viewingTime, zone) >= 80) {
            auroraStatus.setText(R.string.aurora_cloudy);
        } else if (covered || direction < 0) {
            auroraStatus.setText(R.string.aurora_possible);
        } else {
            auroraStatus.setText(activity.getString(R.string.aurora_direction, widgets.compassDirection(direction)));
        }
    }

    private String auroraTimestamp(ZonedDateTime timestamp, LocalDate today) {
        String time = timestamp.format(formats().clockFormat());
        return timestamp.toLocalDate().equals(today) ? time
                : timestamp.format(DateTimeFormatter.ofPattern(formats().italian() ? "d/M" : "M/d", formats().appLocale())) + " " + time;
    }

    private double auroraCloudCover(Instant time, ZoneId zone) {
        JSONObject hourly = data.optJSONObject("hourly");
        String hour = time.atZone(zone).format(DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH", Locale.ROOT));
        for (int i = 0; i < length(hourly); i++) {
            if (at(hourly, "time", i).startsWith(hour)) return value(hourly, "cloud_cover", i);
        }
        return Double.NaN;
    }
}
