package it.skynow.app.dashboard;

import it.skynow.app.net.Background;
import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import it.skynow.app.R;
import it.skynow.app.astronomy.IssPasses;
import it.skynow.app.astronomy.SkyTrack;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.SkyViews;
import it.skynow.app.weather.SkyOutlook;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import org.json.JSONObject;

final class IssSection {
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Activity activity;
    private final SkyViews views;
    private final AstronomyWidgets widgets;
    private final SkyTrackDialog skyTrack;
    private final java.util.function.Supplier<Formats> format;
    private final List<AstronomyTab.VisibilityBadge> visibilityBadges;
    private final Runnable refreshVisibility;
    private boolean expanded;

    IssSection(Activity activity, SkyViews views, AstronomyWidgets widgets, SkyTrackDialog skyTrack,
               java.util.function.Supplier<Formats> format, List<AstronomyTab.VisibilityBadge> visibilityBadges,
               Runnable refreshVisibility) {
        this.activity = activity;
        this.views = views;
        this.widgets = widgets;
        this.skyTrack = skyTrack;
        this.format = format;
        this.visibilityBadges = visibilityBadges;
        this.refreshVisibility = refreshVisibility;
    }

    private Formats formats() { return format.get(); }

    void attach(LinearLayout page, double lat, double lon, String place, JSONObject data) {
        views.addSpaced(page, widgets.astronomyAccordion(R.string.iss_passes, expanded, value -> expanded = value,
                content -> load(content, lat, lon, place, data)), 9);
    }

    private void load(LinearLayout content, double lat, double lon, String place, JSONObject data) {
        View tile = activity.getLayoutInflater().inflate(R.layout.astronomy_iss, content, false);
        content.addView(tile);
        View station = tile.findViewById(R.id.iss_station);
        ((TextView) station.findViewById(R.id.apsis_title)).setText(R.string.iss_name);
        ((TextView) station.findViewById(R.id.apsis_date)).setText(R.string.iss_open);
        station.findViewById(R.id.apsis_detail).setVisibility(View.GONE);
        station.findViewById(R.id.apsis_arrow).setVisibility(View.VISIBLE);
        station.setForeground(activity.getDrawable(R.drawable.sky_list_item_ripple));
        station.setOnClickListener(v -> new IssDetails(activity, views, widgets, skyTrack).open(lat, lon, place, formats()));
        TextView status = tile.findViewById(R.id.iss_status);
        double height = data.optDouble("elevation");
        ZoneId zone = ZoneId.of(data.optString("timezone", "UTC"));
        CompletableFuture.supplyAsync(() -> {
            try {
                return IssPasses.upcoming(activity.getApplicationContext(), lat, lon, height, Instant.now());
            } catch (Exception error) {
                android.util.Log.w("SkyHere", "ISS predictions unavailable", error);
                return null;
            }
        }, Background.IO).thenAccept(passes -> main.post(() -> {
            if (activity.isDestroyed() || !tile.isAttachedToWindow()) return;
            if (passes == null || passes.isEmpty()) {
                status.setText(passes == null ? R.string.iss_unavailable : R.string.iss_empty);
                return;
            }
            status.setVisibility(View.GONE);
            LinearLayout rows = tile.findViewById(R.id.iss_rows);
            Button more = tile.findViewById(R.id.iss_more);
            more.setOnClickListener(v -> appendIssPasses(rows, more, passes, zone, lat, lon, data, place));
            appendIssPasses(rows, more, passes, zone, lat, lon, data, place);
        }));
    }

    private void appendIssPasses(LinearLayout rows, Button more, List<IssPasses.Pass> passes, ZoneId zone,
                                 double lat, double lon, JSONObject data, String place) {
        double height = data.optDouble("elevation", 0);
        int start = rows.getChildCount();
        int end = Math.min(start + AstronomyTab.ASTRONOMY_PAGE_SIZE, passes.size());
        for (int i = start; i < end; i++) {
            IssPasses.Pass pass = passes.get(i);
            long duration = pass.set.time - pass.rise.time;
            View entry = activity.getLayoutInflater().inflate(R.layout.astronomy_iss_pass, rows, false);
            String headingText = period(pass, zone);
            ((TextView) entry.findViewById(R.id.pass_period)).setText(headingText.replace(" – ", "\u00a0–\u00a0"));
            widgets.setMagnitudeBadge(entry.findViewById(R.id.pass_magnitude), pass.magnitude, widgets.magnitudeColor(pass.magnitude));
            LinearLayout heading = entry.findViewById(R.id.pass_heading);
            View arrow = entry.findViewById(R.id.pass_arrow);
            TextView live = widgets.nowActionBadge(entry::performClick);
            live.setVisibility(View.GONE);
            // A pass low on the horizon is short and easily hidden, even in a clear sky.
            boolean forecast = widgets.showOutlook(entry, data, Instant.ofEpochSecond(pass.peak.time),
                    pass.peak.elevation >= 30 ? SkyOutlook.Level.GREAT
                            : pass.peak.elevation >= 15 ? SkyOutlook.Level.GOOD : SkyOutlook.Level.FAIR);
            View replaced = arrow;
            if (forecast) {
                // During the pass "Now" takes the place of the outlook: the heading has no room beside the magnitude.
                replaced = entry.findViewById(R.id.outlook_level);
                ((LinearLayout) entry.findViewById(R.id.outlook)).addView(live, 0);
            } else {
                LinearLayout.LayoutParams liveSize = new LinearLayout.LayoutParams(-2, -2);
                liveSize.setMarginStart(views.dp(6));
                heading.addView(live, heading.indexOfChild(arrow), liveSize);
            }
            visibilityBadges.add(new AstronomyTab.VisibilityBadge(pass.rise.time, pass.set.time, live, replaced));
            ((TextView) entry.findViewById(R.id.pass_details)).setText(activity.getString(R.string.iss_details,
                    duration / 60, duration % 60, Math.round(pass.peak.elevation)));
            String appears = widgets.issBearing(pass.rise.azimuth);
            String culminates = widgets.issBearing(pass.peak.azimuth);
            String disappears = widgets.issBearing(pass.set.azimuth);
            TextView directions = entry.findViewById(R.id.pass_directions);
            directions.setText(activity.getString(R.string.iss_directions_short, appears, culminates, disappears));
            directions.setContentDescription(activity.getString(R.string.iss_directions, appears, culminates, disappears));
            String url = issPassUrl(pass, zone, lat, lon, height, place);
            entry.setOnClickListener(v -> showIssPass(pass, zone, headingText, url));
            rows.addView(entry);
        }
        more.setVisibility(end < passes.size() ? View.VISIBLE : View.GONE);
        refreshVisibility.run();
    }

    /** Opens a pass from outside this section, with the same heading as its own rows. */
    void showIssPass(IssPasses.Pass pass, double lat, double lon, String place, JSONObject data) {
        ZoneId zone = ZoneId.of(data.optString("timezone", "UTC"));
        showIssPass(pass, zone, period(pass, zone), issPassUrl(pass, zone, lat, lon, data.optDouble("elevation", 0), place));
    }

    private String period(IssPasses.Pass pass, ZoneId zone) {
        DateTimeFormatter timeFormat = formats().clockFormat();
        ZonedDateTime rise = Instant.ofEpochSecond(pass.rise.time).atZone(zone);
        ZonedDateTime set = Instant.ofEpochSecond(pass.set.time).atZone(zone);
        String range = timeFormat.format(rise) + " – " + timeFormat.format(set);
        if (!rise.toLocalDate().equals(set.toLocalDate())) range += activity.getString(R.string.next_day_suffix);
        return formats().shortDate(true).format(rise) + " · " + range;
    }

    void showIssPass(IssPasses.Pass pass, ZoneId zone, String period, String url) {
        LocalDate date = Instant.ofEpochSecond(pass.rise.time).atZone(zone).toLocalDate();
        skyTrack.showSkyTrack(activity.getString(R.string.iss_track), period, pass.magnitude, widgets.magnitudeColor(pass.magnitude), panel -> {
            TextView live = skyTrack.issVisibilityBadge();
            LinearLayout.LayoutParams liveSize = new LinearLayout.LayoutParams(-2, -2);
            liveSize.topMargin = views.dp(6);
            panel.addView(live, liveSize);
            skyTrack.trackIss(pass, live);
            skyTrack.addSkyTrack(panel, pass.track, pass.rise, pass.peak, pass.set, null, pass.brightest, SkyTrack.ISS);
            skyTrack.addSkyTrackPoint(panel, R.string.iss_track_start, pass.rise, activity.getColor(SkyTrack.START_COLOR_RES), zone, date);
            skyTrack.addSkyTrackPoint(panel, R.string.iss_track_peak, pass.peak, activity.getColor(SkyTrack.MAX_COLOR_RES), zone, date);
            skyTrack.addSkyTrackPoint(panel, R.string.iss_track_brightest, pass.brightest, activity.getColor(SkyTrack.BRIGHTEST_COLOR_RES), zone, date);
            skyTrack.addSkyTrackPoint(panel, R.string.iss_track_end, pass.set, activity.getColor(SkyTrack.END_COLOR_RES), zone, date);

            if (url != null) {
                Button link = views.iconActionButton(R.string.iss_open_heavens_above, R.drawable.ic_open_external,
                        () -> widgets.openAstronomyPage(url));
                LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-2, -2);
                size.topMargin = views.dp(13);
                size.gravity = Gravity.CENTER_HORIZONTAL;
                panel.addView(link, size);
            }
        });
        refreshVisibility.run();
    }

    String issPassUrl(IssPasses.Pass pass, ZoneId zone, double latitude, double longitude,
                              double altitude, String place) {
        double modifiedJulianDate = 40587 + pass.peak.time / 86400.0;
        return android.net.Uri.parse("https://heavens-above.com/passdetails.aspx").buildUpon()
                .appendQueryParameter("satid", "25544")
                .appendQueryParameter("mjd", String.format(Locale.ROOT, "%.8f", modifiedJulianDate))
                .appendQueryParameter("type", "V")
                .appendQueryParameter("lat", Double.toString(latitude))
                .appendQueryParameter("lng", Double.toString(longitude))
                .appendQueryParameter("alt", Long.toString(Math.round(altitude)))
                .appendQueryParameter("loc", place)
                .appendQueryParameter("tz", "Europe/Rome".equals(zone.getId()) ? "CET" : "UCT")
                .appendQueryParameter("cul", formats().italian() ? "it" : "en").build().toString();
    }
}
