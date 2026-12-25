package it.skynow.app.dashboard;

import android.app.Activity;
import android.view.View;
import android.widget.*;
import it.skynow.app.R;
import it.skynow.app.astronomy.PlanetIcon;
import it.skynow.app.astronomy.Planets;
import it.skynow.app.astronomy.SkyPosition;
import it.skynow.app.astronomy.SkyToday;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.SkyViews;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

final class PlanetsSection {
    interface OpenTrack {
        void open(String name, Planets.Body body, CharSequence observingWindows);
    }

    /** By {@link Planets.Body}. */
    static final int[] NAMES = {R.string.mercury, R.string.venus, R.string.mars, R.string.jupiter, R.string.saturn,
            R.string.uranus, R.string.neptune};

    private final Activity activity;
    private final SkyViews views;
    private final AstronomyWidgets widgets;
    private final java.util.function.Supplier<Formats> format;
    private final OpenTrack openTrack;
    private ZoneId zone;
    private double latitude;
    private double longitude;
    private final List<PlanetRow> planetRows = new ArrayList<>();
    private boolean observablePlanetsOnly;
    private TextView noObservablePlanets;
    private LocalDate planetWindowDate;

    PlanetsSection(Activity activity, SkyViews views, AstronomyWidgets widgets,
                   java.util.function.Supplier<Formats> format, OpenTrack openTrack) {
        this.activity = activity;
        this.views = views;
        this.widgets = widgets;
        this.format = format;
        this.openTrack = openTrack;
    }

    private Formats formats() { return format.get(); }

    void detach() {
        planetRows.clear();
        noObservablePlanets = null;
        planetWindowDate = null;
    }

    private static final class PlanetRow {
        final Planets.Body body;
        final View entry;
        final TextView now, magnitude, position, windows;
        List<Planets.Window> observingWindows = List.of();

        PlanetRow(Planets.Body body, View entry, TextView now, TextView magnitude,
                  TextView position, TextView windows) {
            this.body = body;
            this.entry = entry;
            this.now = now;
            this.magnitude = magnitude;
            this.position = position;
            this.windows = windows;
        }

        boolean observesAt(Instant now) {
            return observingWindows.stream().anyMatch(window -> !now.isBefore(window.start) && now.isBefore(window.end));
        }
    }

    void attach(LinearLayout page, ZoneId zone, double latitude, double longitude) {
        this.zone = zone;
        this.latitude = latitude;
        this.longitude = longitude;
        LinearLayout tile = (LinearLayout) activity.getLayoutInflater().inflate(R.layout.astronomy_planets, page, false);
        CheckBox visibleOnly = tile.findViewById(R.id.planets_visible_only);
        visibleOnly.setChecked(observablePlanetsOnly);
        visibleOnly.setOnCheckedChangeListener((button, checked) -> {
            observablePlanetsOnly = checked;
            tick(Instant.now());
        });
        LinearLayout list = tile.findViewById(R.id.planets_list);
        for (Planets.Body body : Planets.Body.values()) {
            View entry = activity.getLayoutInflater().inflate(R.layout.astronomy_planet, list, false);
            LinearLayout planetTitle = entry.findViewById(R.id.planet_title);
            LinearLayout.LayoutParams iconSize = new LinearLayout.LayoutParams(views.dp(23), views.dp(23));
            iconSize.setMarginEnd(views.dp(7));
            PlanetIcon icon = new PlanetIcon(activity, body);
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            planetTitle.addView(icon, 0, iconSize);
            TextView name = entry.findViewById(R.id.planet_name);
            name.setText(NAMES[body.ordinal()]);
            TextView now = widgets.nowActionBadge(entry::performClick);
            LinearLayout.LayoutParams nowSize = new LinearLayout.LayoutParams(-2, -2);
            nowSize.setMarginStart(views.dp(6));
            planetTitle.addView(now, nowSize);
            if (body == Planets.Body.URANUS || body == Planets.Body.NEPTUNE) {
                TextView optics = entry.findViewById(R.id.planet_optics);
                optics.setText(body == Planets.Body.URANUS ? R.string.uranus_binoculars : R.string.neptune_binoculars);
                optics.setVisibility(View.VISIBLE);
            }
            PlanetRow planet = new PlanetRow(body, entry, now, entry.findViewById(R.id.planet_magnitude),
                    entry.findViewById(R.id.planet_position), entry.findViewById(R.id.planet_windows));
            planetRows.add(planet);
            // Today's night path can be opened at any time; "Now" marks a planet observable at the moment.
            entry.setOnClickListener(v -> openTrack.open(name.getText().toString(), body, planet.windows.getText()));
            list.addView(entry);
        }
        noObservablePlanets = tile.findViewById(R.id.planets_none);
        tick(Instant.now());
        page.addView(tile);
    }

    void tick(Instant now) {
        if (planetRows.isEmpty()) return;
        LocalDate today = now.atZone(zone).toLocalDate();
        Instant tomorrow = today.plusDays(1).atStartOfDay(zone).toInstant();
        boolean sunBelowHorizon = SkyPosition.at(now, latitude, longitude, false).zenith > 90;
        boolean anyObservable = false;
        for (PlanetRow row : planetRows) {
            Planets.Reading reading = Planets.at(row.body, now, latitude, longitude);
            boolean showMagnitude = reading.elevation > 0 && sunBelowHorizon;
            row.magnitude.setVisibility(showMagnitude ? View.VISIBLE : View.GONE);
            if (showMagnitude) {
                widgets.setMagnitudeBadge(row.magnitude, reading.magnitude, widgets.magnitudeColor(reading.magnitude));
            }
            if (!today.equals(planetWindowDate)) {
                List<String> hours = new ArrayList<>();
                row.observingWindows = SkyToday.at(now, zone, latitude, longitude).day.windows.get(row.body);
                for (Planets.Window window : row.observingWindows) {
                    String start = window.start.atZone(zone).format(formats().clockFormat());
                    String end = window.end.equals(tomorrow) && formats().clock24 ? "24:00" : window.end.atZone(zone).format(formats().clockFormat());
                    hours.add(start + "–" + end);
                }
                row.windows.setText(hours.isEmpty() ? activity.getString(R.string.planet_no_window)
                        : activity.getString(R.string.planet_today_windows, android.text.TextUtils.join(" · ", hours)));
            }
            boolean observingNow = row.observesAt(now);
            anyObservable |= observingNow;
            row.entry.setVisibility(!observablePlanetsOnly || observingNow ? View.VISIBLE : View.GONE);
            row.now.setVisibility(observingNow ? View.VISIBLE : View.GONE);
            row.position.setVisibility(observingNow ? View.VISIBLE : View.GONE);
            if (observingNow) {
                row.position.setText(activity.getString(R.string.planet_position, Math.round(reading.azimuth) % 360,
                        widgets.compassDirection(reading.azimuth), Math.round(reading.elevation)));
            }
        }
        noObservablePlanets.setVisibility(observablePlanetsOnly && !anyObservable ? View.VISIBLE : View.GONE);
        planetWindowDate = today;
    }
}
