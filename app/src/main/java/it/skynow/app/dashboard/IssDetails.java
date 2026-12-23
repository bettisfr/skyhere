package it.skynow.app.dashboard;

import android.app.Activity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import it.skynow.app.R;
import it.skynow.app.astronomy.IssDiagram;
import it.skynow.app.astronomy.IssNow;
import it.skynow.app.net.Background;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.SkyViews;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;

/** The page of the space station: where it is, followed while the page is open, and what it is like. */
final class IssDetails {
    private static final long REFRESH_MILLIS = 5_000;

    private final Activity activity;
    private final SkyViews views;
    private final AstronomyWidgets widgets;
    private final SkyTrackDialog pages;
    private final FactBoxes boxes;

    IssDetails(Activity activity, SkyViews views, AstronomyWidgets widgets, SkyTrackDialog pages) {
        this.activity = activity;
        this.views = views;
        this.widgets = widgets;
        this.pages = pages;
        boxes = new FactBoxes(activity, views, widgets);
    }

    void open(double latitude, double longitude, String place, Formats formats) {
        pages.showPage(activity.getString(R.string.iss_name), activity.getString(R.string.iss_live), panel -> {
            LinearLayout live = views.column();
            TextView status = views.styled(R.style.SkyText_Caption_Muted, activity.getString(R.string.iss_locating));
            views.addSpaced(live, status, 14);
            panel.addView(live);
            addIdentity(panel, formats);
            new Live(live, status, latitude, longitude, place, formats).refresh();
        });
    }

    /** The part of the page that follows the station. */
    private final class Live {
        final LinearLayout panel;
        final TextView status;
        final double latitude, longitude;
        final String place;
        final Formats formats;
        IssDiagram map, orbit;
        View height, speed, distance, light;

        Live(LinearLayout panel, TextView status, double latitude, double longitude, String place, Formats formats) {
            this.panel = panel;
            this.status = status;
            this.latitude = latitude;
            this.longitude = longitude;
            this.place = place;
            this.formats = formats;
        }

        void refresh() {
            if (panel.isAttachedToWindow() && panel.getWindowVisibility() != View.VISIBLE) {
                panel.postDelayed(this::refresh, REFRESH_MILLIS);
                return;
            }
            CompletableFuture.supplyAsync(() -> {
                try {
                    return IssNow.at(activity.getApplicationContext(), Instant.now());
                } catch (Exception error) {
                    android.util.Log.w("SkyHere", "ISS position unavailable", error);
                    return null;
                }
            }, Background.IO).thenAccept(iss -> activity.runOnUiThread(() -> {
                // Closing the page ends the updates.
                if (activity.isDestroyed() || !panel.isAttachedToWindow()) return;
                if (iss != null) show(iss);
                else if (map == null) {
                    status.setText(R.string.iss_unavailable);
                    return;
                }
                panel.postDelayed(this::refresh, REFRESH_MILLIS);
            }));
        }

        private void show(IssNow iss) {
            if (map == null) build(iss);
            map.setPosition(iss);
            orbit.setPosition(iss, height(iss));
            boolean south = iss.latitude < 0, west = iss.longitude < 0;
            fill(height, height(iss), formats.number(Math.abs(iss.latitude), "%.1f") + "° " + widgets.compassDirection(south ? 180 : 0)
                    + " · " + formats.number(Math.abs(iss.longitude), "%.1f") + "° " + widgets.compassDirection(west ? 270 : 90));
            fill(speed, formats.number(iss.speedKmPerSecond, "%.2f") + " km/s",
                    formats.number(iss.speedKmPerSecond * 3600, "%,.0f") + " km/h");
            fill(distance, formats.number(iss.groundDistanceKm(latitude, longitude), "%,.0f") + " km",
                    activity.getString(R.string.iss_along_ground));
            fill(light, activity.getString(iss.sunlit ? R.string.iss_in_sunlight : R.string.iss_in_shadow),
                    activity.getString(R.string.iss_light_hint));
        }

        private void build(IssNow iss) {
            panel.removeView(status);
            map = new IssDiagram(activity, IssDiagram.Kind.MAP, iss, latitude, longitude, "", place);
            pages.addDrawing(panel, activity.getString(R.string.planet_now_title), activity.getString(R.string.iss_map_text),
                    map, map.height());
            boxes.closeUp(map);
            height = boxes.fact(R.string.iss_height, "", "");
            speed = boxes.fact(R.string.iss_speed, "", "");
            distance = boxes.fact(R.string.iss_distance, "", "");
            light = boxes.fact(R.string.iss_light, "", "");
            boxes.addPair(panel, height, speed);
            boxes.addPair(panel, distance, light);
            boxes.addGap(panel);
            orbit = new IssDiagram(activity, IssDiagram.Kind.ORBIT, iss, latitude, longitude,
                    activity.getString(R.string.iss_orbit_note), height(iss));
            pages.addDrawing(panel, activity.getString(R.string.iss_orbit_title), activity.getString(R.string.iss_orbit_text),
                    orbit, orbit.height());
        }

        private String height(IssNow iss) {
            return formats.number(iss.heightKm, "%.0f") + " km";
        }

        private void fill(View box, String reading, String detail) {
            ((TextView) box.findViewById(R.id.apsis_date)).setText(reading);
            ((TextView) box.findViewById(R.id.apsis_detail)).setText(detail);
        }
    }

    private void addIdentity(LinearLayout panel, Formats formats) {
        IssDiagram size = new IssDiagram(activity, IssDiagram.Kind.SIZE, null, 0, 0,
                activity.getString(R.string.phase_true_proportions), activity.getResources().getStringArray(R.array.iss_parts));
        pages.addDrawing(panel, activity.getString(R.string.planet_identity_title), activity.getString(R.string.iss_curiosity),
                size, size.height());
        boxes.closeUp(size);
        boxes.addPair(panel,
                boxes.fact(R.string.planet_mass, activity.getString(R.string.iss_mass), activity.getString(R.string.iss_mass_hint)),
                boxes.fact(R.string.iss_volume, "388 m³", activity.getString(R.string.iss_volume_hint)));
        boxes.addPair(panel,
                boxes.fact(R.string.iss_orbit_time, activity.getString(R.string.iss_orbit_time_value),
                        activity.getString(R.string.iss_orbit_time_hint)),
                boxes.fact(R.string.iss_inclination, formats.number(51.6, "%.1f") + "°",
                        activity.getString(R.string.iss_inclination_hint)));
        boxes.addPair(panel,
                boxes.fact(R.string.iss_built, activity.getString(R.string.iss_built_value), activity.getString(R.string.iss_built_hint)),
                boxes.fact(R.string.iss_crew, activity.getString(R.string.iss_crew_value), activity.getString(R.string.iss_crew_hint)));
    }
}
