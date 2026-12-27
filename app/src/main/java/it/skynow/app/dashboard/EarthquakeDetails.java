package it.skynow.app.dashboard;

import android.app.Activity;
import android.widget.Button;
import android.widget.LinearLayout;
import it.skynow.app.R;
import it.skynow.app.seismic.EarthquakeFeed;
import it.skynow.app.seismic.QuakeDiagram;
import it.skynow.app.seismic.QuakeWaves;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.SkyViews;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/** The page of an earthquake: where it began, when its waves got here and how strong it was. */
final class EarthquakeDetails {
    private final Activity activity;
    private final SkyTrackDialog pages;
    private final FactBoxes boxes;

    EarthquakeDetails(Activity activity, SkyViews views, AstronomyWidgets widgets, SkyTrackDialog pages) {
        this.activity = activity;
        this.pages = pages;
        boxes = new FactBoxes(activity, views, widgets);
    }

    void open(EarthquakeFeed.Event event, double distanceKm, String place, ZoneId zone, Formats formats, Runnable map) {
        String magnitude = event.magnitudeType + " " + formats.number(event.magnitude, "%.1f");
        DateTimeFormatter date = DateTimeFormatter.ofPattern("EEE d MMM, " + (formats.clock24 ? "HH:mm:ss" : "h:mm:ss a"),
                formats.appLocale()).withZone(zone);
        pages.showPage(event.zone, magnitude + " · " + date.format(event.time), panel -> {
            Button button = (Button) activity.getLayoutInflater().inflate(R.layout.earthquake_map_button, panel, false);
            button.setOnClickListener(v -> map.run());
            panel.addView(button);
            addSection(panel, event, distanceKm, place, zone, formats);
            addStrength(panel, event, magnitude, formats);
        });
    }

    private void addSection(LinearLayout panel, EarthquakeFeed.Event event, double distance, String place, ZoneId zone,
                            Formats formats) {
        String depth = formats.number(event.depth, "%.0f") + " km", away = formats.number(distance, "%,.0f") + " km";
        double first = QuakeWaves.first(distance, event.depth), second = QuakeWaves.second(distance, event.depth);
        QuakeDiagram section = new QuakeDiagram(activity, QuakeDiagram.Kind.SECTION, distance, event.depth,
                activity.getString(R.string.phase_true_proportions), place, depth, away,
                activity.getString(R.string.quake_page_distance, away),
                activity.getString(R.string.quake_page_first_waves, duration(first, formats)),
                activity.getString(R.string.quake_page_second_waves, duration(second, formats)));
        pages.addDrawing(panel, activity.getString(R.string.quake_page_section_title),
                activity.getString(R.string.quake_page_section), section, section.height());
        boxes.closeUp(section);
        boxes.addPair(panel,
                boxes.fact(R.string.quake_page_first, after(first, formats), arrival(event.time, first, zone, formats)),
                boxes.fact(R.string.quake_page_second, after(second, formats), arrival(event.time, second, zone, formats)));
        boxes.addPair(panel,
                boxes.fact(R.string.earthquake_depth, formats.number(event.depth, "%.1f") + " km", activity.getString(
                        event.depth < 70 ? R.string.quake_page_shallow : event.depth < 300 ? R.string.quake_page_intermediate
                                : R.string.quake_page_deep)),
                boxes.fact(R.string.quake_page_straight, formats.number(QuakeWaves.straight(distance, Math.max(0, event.depth)),
                        "%,.0f") + " km", activity.getString(R.string.quake_page_straight_hint)));
        boxes.addGap(panel);
    }

    private void addStrength(LinearLayout panel, EarthquakeFeed.Event event, String magnitude, Formats formats) {
        String[] labels = new String[6];
        for (int i = 0; i < 3; i++) {
            double shown = event.magnitude + i - 1;
            labels[i] = i == 1 ? magnitude : formats.number(shown, "%.1f").replace('-', '−');
            labels[i + 3] = tnt(QuakeWaves.tonnesOfTnt(shown), formats);
        }
        QuakeDiagram energy = new QuakeDiagram(activity, QuakeDiagram.Kind.ENERGY, 0, 0,
                activity.getString(R.string.quake_page_energy_note), labels);
        pages.addDrawing(panel, activity.getString(R.string.quake_page_strength_title),
                activity.getText(R.string.quake_page_strength), energy, energy.height());
        boxes.closeUp(energy);
        boxes.addPair(panel,
                boxes.fact(R.string.quake_page_energy, tnt(QuakeWaves.tonnesOfTnt(event.magnitude), formats),
                        activity.getString(R.string.quake_page_energy_hint)),
                boxes.fact(R.string.quake_page_effects, activity.getString(event.magnitude < 2.5 ? R.string.quake_page_not_felt
                        : event.magnitude < 5.5 ? R.string.quake_page_felt : event.magnitude < 6.1 ? R.string.quake_page_slight
                        : event.magnitude < 7 ? R.string.quake_page_strong : R.string.quake_page_major),
                        activity.getString(R.string.quake_page_effects_hint)));
        boxes.addGap(panel);
        // Only ML is Richter's own scale; the others were made to agree with it.
        String type = event.magnitudeType, title, text;
        if (type.equals("ML")) {
            title = activity.getString(R.string.quake_page_scale_title_local);
            text = activity.getString(R.string.quake_page_scale_local);
        } else if (type.startsWith("Mw")) {
            title = activity.getString(R.string.quake_page_scale_title_moment);
            text = activity.getString(R.string.quake_page_scale_moment, type);
        } else {
            title = activity.getString(R.string.quake_page_scale_title_other, type);
            text = activity.getString(R.string.quake_page_scale_other, type);
        }
        pages.addText(panel, title, text + "\n\n" + activity.getString(R.string.quake_page_scale));
    }

    private String after(double seconds, Formats formats) {
        return activity.getString(R.string.quake_page_after, duration(seconds, formats));
    }

    private static String duration(double seconds, Formats formats) {
        return seconds < 90 ? Math.max(1, Math.round(seconds)) + " s" : formats.number(seconds / 60, "%.1f") + " min";
    }

    private String arrival(Instant start, double seconds, ZoneId zone, Formats formats) {
        return activity.getString(R.string.quake_page_arrival, start.plusMillis(Math.round(seconds * 1000)).atZone(zone)
                .format(DateTimeFormatter.ofPattern(formats.clock24 ? "HH:mm:ss" : "h:mm:ss a", formats.appLocale())));
    }

    /** Two digits at most: the energy is an estimate. */
    private String tnt(double tonnes, Formats formats) {
        double grams = tonnes * 1e6, value = grams < 1000 ? grams : grams < 1e6 ? grams / 1000 : tonnes;
        double unit = Math.pow(10, Math.floor(Math.log10(value)) - 1);
        value = Math.round(value / unit) * unit;
        return formats.number(value, value < 1 ? "%.2f" : value < 10 ? "%.1f" : "%,.0f") + " "
                + (grams < 1000 ? "g" : grams < 1e6 ? "kg" : activity.getString(R.string.quake_page_tonnes));
    }
}
