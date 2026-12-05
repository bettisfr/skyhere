package it.skynow.app.dashboard;

import it.skynow.app.net.Background;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.location.Location;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import it.skynow.app.R;
import it.skynow.app.maps.RadarActivity;
import it.skynow.app.seismic.EarthquakeFeed;
import it.skynow.app.seismic.SeismogramActivity;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.SignalColors;
import it.skynow.app.ui.SkyViews;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** The Earthquakes dashboard tab: nearby INGV seismograms and recent events around the phone. */
public final class EarthquakeTab {
    private static final int[] MAGNITUDE_THRESHOLDS = {0, 2, 3, 4};
    private static final int PAGE_SIZE = 10;
    private static final ZoneId ITALY = ZoneId.of("Europe/Rome");

    /** State the tab reads from the activity. */
    public interface Host {
        /** Whether the forecast location is in Italy. */
        boolean inItaly();
        double selectedLatitude();
        double selectedLongitude();
        String selectedPlace();
        ZoneId selectedZone();
        double deviceLatitude();
        double deviceLongitude();
        /** ISO country of the phone's location, or empty while unknown. */
        String deviceCountry();
        /** Locality of the phone's location, or null while unknown. */
        String devicePlace();
        Formats formats();
    }

    private final Activity activity;
    private final SkyViews views;
    private final Host host;
    private int radiusKm;
    private int minimumMagnitude;
    private LinearLayout eventsPanel;
    private LinearLayout seismogramPanel;
    private Spinner station;
    private int eventRequest;

    public EarthquakeTab(Activity activity, SkyViews views, Host host) {
        this.activity = activity;
        this.views = views;
        this.host = host;
    }

    /** Reads the alert radius and magnitude filter; returns whether either changed. */
    public boolean readPreferences(SharedPreferences preferences) {
        int radius = EarthquakeFeed.alertRadius(preferences);
        int magnitude = preferences.getInt(EarthquakeFeed.MINIMUM_MAGNITUDE_KEY, 0);
        boolean changed = radius != radiusKm || magnitude != minimumMagnitude;
        radiusKm = radius;
        minimumMagnitude = magnitude;
        return changed;
    }

    /** Builds the tab at the end of {@code page} and starts loading events. */
    public void attach(LinearLayout page) {
        activity.getLayoutInflater().inflate(R.layout.earthquake_tab, page, true);
        seismogramPanel = page.findViewById(R.id.quake_seismograms);
        eventsPanel = page.findViewById(R.id.quake_events);
        station = page.findViewById(R.id.quake_station);
        page.findViewById(R.id.quake_open).setOnClickListener(v -> activity.startActivity(
                SeismogramActivity.intent(activity, (SeismogramActivity.Station) station.getSelectedItem())));
        refresh();
    }

    /** Forgets the views of a page that is being replaced. */
    public void detach() {
        eventsPanel = null;
        seismogramPanel = null;
        station = null;
    }

    /** Re-renders after the phone's location or country changes; does nothing while detached. */
    public void refresh() {
        LinearLayout panel = eventsPanel;
        if (panel == null) return;
        boolean italy = host.inItaly();
        renderSeismograms(italy && "IT".equalsIgnoreCase(host.deviceCountry()));

        Button map = panel.findViewById(R.id.quake_map);
        TextView scope = panel.findViewById(R.id.quake_scope);
        TextView status = panel.findViewById(R.id.quake_status);
        LinearLayout rows = panel.findViewById(R.id.quake_rows);
        Button more = panel.findViewById(R.id.quake_more);
        int request = ++eventRequest;
        map.setVisibility(View.GONE);
        scope.setVisibility(View.GONE);
        status.setVisibility(View.VISIBLE);
        rows.removeAllViews();
        more.setVisibility(View.GONE);
        double lat = italy ? host.deviceLatitude() : host.selectedLatitude();
        double lon = italy ? host.deviceLongitude() : host.selectedLongitude();
        if ((italy && !"IT".equalsIgnoreCase(host.deviceCountry())) || !Double.isFinite(lat) || !Double.isFinite(lon)) {
            status.setText(R.string.earthquake_location_required);
            return;
        }
        EarthquakeFeed.Catalog catalog = EarthquakeFeed.Catalog.forLocation(italy, lat, lon);
        int radius = radiusKm;
        int magnitude = minimumMagnitude;
        String place = italy ? host.devicePlace() : host.selectedPlace();
        ZoneId zone = italy ? ITALY : host.selectedZone();
        map.setOnClickListener(v -> activity.startActivity(
                new Intent(activity, RadarActivity.class)
                        .putExtra("layer", RadarActivity.Layer.EARTHQUAKES.name())
                        .putExtra("place", place == null ? activity.getString(R.string.current_location) : place)
                        .putExtra("lat", lat).putExtra("lon", lon).putExtra("radiusKm", radius)
                        .putExtra("minimumMagnitude", magnitude)
                        .putExtra("earthquakeCatalog", catalog.name()).putExtra("timeZone", zone.getId()).putExtra("clock24", host.formats().clock24)));
        map.setVisibility(View.VISIBLE);
        String magnitudeFilter = magnitude == 0 ? activity.getString(R.string.earthquake_all_magnitudes)
                : activity.getString(R.string.earthquake_minimum_magnitude_value, magnitude);
        scope.setText(activity.getString(italy ? R.string.earthquake_scope : R.string.earthquake_map_scope, radius)
                + " · " + catalog.name() + "\n" + magnitudeFilter);
        scope.setVisibility(View.VISIBLE);
        status.setText(R.string.earthquake_loading);
        CompletableFuture.supplyAsync(() -> {
            try {
                return EarthquakeFeed.recent(lat, lon, radius, catalog);
            } catch (Exception error) {
                android.util.Log.w("SkyHere", "Earthquake events unavailable", error);
                return null;
            }
        }, Background.IO).thenAccept(events -> activity.runOnUiThread(() -> {
            if (activity.isDestroyed() || panel != eventsPanel || request != eventRequest) return;
            if (events == null || events.isEmpty()) {
                status.setText(events == null ? activity.getString(R.string.earthquake_unavailable)
                        : activity.getString(R.string.earthquake_empty, catalog.name()));
                return;
            }
            List<EarthquakeFeed.Event> visible = new ArrayList<>();
            for (EarthquakeFeed.Event event : events) {
                if (event.matchesMagnitude(magnitude)) visible.add(event);
            }
            if (visible.isEmpty()) {
                status.setText(R.string.earthquake_filter_empty);
                return;
            }
            status.setVisibility(View.GONE);
            more.setOnClickListener(v -> appendEvents(rows, more, visible, lat, lon, zone));
            appendEvents(rows, more, visible, lat, lon, zone);
        }));
    }

    private void renderSeismograms(boolean show) {
        seismogramPanel.setVisibility(show ? View.VISIBLE : View.GONE);
        if (!show) return;

        Object selected = station.getSelectedItem();
        double latitude = host.deviceLatitude();
        double longitude = host.deviceLongitude();
        List<SeismogramActivity.Station> nearest = SeismogramActivity.nearestStations(latitude, longitude);
        ArrayAdapter<SeismogramActivity.Station> adapter =
                new ArrayAdapter<SeismogramActivity.Station>(activity, android.R.layout.simple_spinner_item, nearest) {
                    private View showDistance(View view, int position) {
                        SeismogramActivity.Station item = getItem(position);
                        double distance = item.distanceKm(latitude, longitude);
                        if (Double.isFinite(distance)) {
                            ((TextView) view).setText(String.format(host.formats().appLocale(), "%s · %.1f km", item, distance));
                        }
                        return view;
                    }

                    @Override public View getView(int position, View recycled, ViewGroup parent) {
                        return showDistance(super.getView(position, recycled, parent), position);
                    }

                    @Override public View getDropDownView(int position, View recycled, ViewGroup parent) {
                        return showDistance(super.getDropDownView(position, recycled, parent), position);
                    }
                };
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        station.setAdapter(adapter);
        station.setSelection(Math.max(0, nearest.indexOf(selected)));
    }

    private void appendEvents(LinearLayout rows, Button more, List<EarthquakeFeed.Event> events, double lat, double lon, ZoneId zone) {
        Formats formats = host.formats();
        int start = rows.getChildCount();
        int end = Math.min(start + PAGE_SIZE, events.size());
        DateTimeFormatter date = DateTimeFormatter.ofPattern("EEE d MMM, " + (formats.clock24 ? "HH:mm" : "h:mm a"),
                formats.appLocale()).withZone(zone);
        float[] distance = new float[1];
        for (int i = start; i < end; i++) {
            EarthquakeFeed.Event event = events.get(i);
            Location.distanceBetween(lat, lon, event.latitude, event.longitude, distance);
            View entry = activity.getLayoutInflater().inflate(R.layout.earthquake_event, rows, false);
            TextView magnitude = entry.findViewById(R.id.event_magnitude);
            magnitude.setText(event.magnitudeType + " " + formats.number(event.magnitude, "%.1f"));
            int color = EarthquakeFeed.magnitudeColor(activity, event.magnitude);
            android.graphics.drawable.GradientDrawable badge = views.background(SignalColors.tint(color), 6);
            if (color == android.graphics.Color.WHITE) {
                badge.setStroke(views.dp(1), activity.getColor(R.color.sky_grid));
            }
            magnitude.setBackground(badge);
            ((TextView) entry.findViewById(R.id.event_zone)).setText(event.zone);
            ((TextView) entry.findViewById(R.id.event_details)).setText(activity.getString(R.string.earthquake_details,
                    date.format(event.time), Math.round(distance[0] / 1000), formats.number(event.depth, "%.1f")));
            entry.setOnClickListener(v -> open(event, zone));
            rows.addView(entry);
        }
        more.setVisibility(end < events.size() ? View.VISIBLE : View.GONE);
    }

    private void open(EarthquakeFeed.Event event, ZoneId zone) {
        try {
            activity.startActivity(new Intent(activity, RadarActivity.class)
                    .putExtra("layer", RadarActivity.Layer.EARTHQUAKES.name())
                    .putExtra("place", event.zone)
                    .putExtra("selectedEarthquake", event.mapData().toString())
                    .putExtra("earthquakeCatalog", event.catalog.name()).putExtra("timeZone", zone.getId()).putExtra("clock24", host.formats().clock24));
        } catch (org.json.JSONException error) {
            Toast.makeText(activity, activity.getString(R.string.earthquake_unavailable), Toast.LENGTH_SHORT).show();
        }
    }

    // Settings choices for the minimum magnitude.

    public static String[] magnitudeOptions(Context context) {
        String[] options = new String[MAGNITUDE_THRESHOLDS.length];
        options[0] = context.getString(R.string.earthquake_all_magnitudes);
        for (int i = 1; i < options.length; i++) options[i] = context.getString(R.string.earthquake_magnitude_threshold, MAGNITUDE_THRESHOLDS[i]);
        return options;
    }

    public static int magnitudeIndex(int threshold) {
        for (int i = 0; i < MAGNITUDE_THRESHOLDS.length; i++) {
            if (MAGNITUDE_THRESHOLDS[i] == threshold) return i;
        }
        return 0;
    }

    public static int magnitudeThreshold(int index) {
        return MAGNITUDE_THRESHOLDS[index];
    }
}
