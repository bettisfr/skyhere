package it.skynow.app.dashboard;

import android.app.Activity;
import android.view.View;
import android.widget.LinearLayout;
import it.skynow.app.R;
import it.skynow.app.astronomy.AuroraDiagram;
import it.skynow.app.astronomy.AuroraForecast;
import it.skynow.app.astronomy.MagneticLatitude;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.SkyViews;
import java.io.IOException;

/** The page of the aurora: where it comes from, what it takes to see it here, and its colours. */
final class AuroraDetails {
    private final Activity activity;
    private final SkyTrackDialog pages;
    private final FactBoxes boxes;

    AuroraDetails(Activity activity, SkyViews views, AstronomyWidgets widgets, SkyTrackDialog pages) {
        this.activity = activity;
        this.pages = pages;
        boxes = new FactBoxes(activity, views, widgets);
    }

    /** {@code current} is null when unknown. */
    void open(double latitude, double longitude, String place, AuroraForecast.KpReading current, Formats formats) {
        MagneticLatitude magnetic;
        try {
            magnetic = MagneticLatitude.load(activity);
        } catch (IOException | RuntimeException error) {
            android.util.Log.w("SkyHere", "Magnetic latitudes unavailable", error);
            magnetic = null;
        }
        MagneticLatitude table = magnetic;
        pages.showPage(activity.getString(R.string.aurora), place, panel -> {
            if (table != null) addReach(panel, table, latitude, longitude, place, current, formats);
            add(panel, AuroraDiagram.Kind.ORIGIN, R.string.aurora_page_origin_title, R.string.aurora_page_origin,
                    R.string.event_diagram_not_to_scale, R.array.aurora_page_origin_labels);
            View colors = add(panel, AuroraDiagram.Kind.COLORS, R.string.aurora_page_colors_title, R.string.aurora_page_colors,
                    0, R.array.aurora_page_color_labels);
            boxes.closeUp(colors);
            boxes.addPair(panel,
                    boxes.fact(R.string.aurora_page_when, activity.getString(R.string.aurora_page_when_value),
                            activity.getString(R.string.aurora_page_when_hint)),
                    boxes.fact(R.string.aurora_page_eye, activity.getString(R.string.aurora_page_eye_value),
                            activity.getString(R.string.aurora_page_eye_hint)));
        });
    }

    private void addReach(LinearLayout panel, MagneticLatitude table, double latitude, double longitude, String place,
                          AuroraForecast.KpReading current, Formats formats) {
        AuroraDiagram reach = new AuroraDiagram(activity, AuroraDiagram.Kind.REACH, table, latitude, longitude, "", place);
        pages.addDrawing(panel, activity.getString(R.string.aurora_page_reach_title),
                activity.getString(R.string.aurora_page_reach), reach, reach.height());
        boxes.closeUp(reach);
        double here = table.at(latitude, longitude);
        boxes.addPair(panel,
                boxes.fact(R.string.aurora_page_horizon, needed(here, false), activity.getString(R.string.aurora_page_horizon_hint)),
                boxes.fact(R.string.aurora_page_overhead, needed(here, true), activity.getString(R.string.aurora_page_overhead_hint)));
        boxes.addPair(panel,
                boxes.fact(R.string.aurora_page_now, current == null ? "—" : "Kp " + formats.number(current.kp, "%.1f"),
                        activity.getString(R.string.aurora_page_now_hint)),
                boxes.fact(R.string.aurora_page_magnetic, formats.number(Math.abs(here), "%.0f") + "°",
                        activity.getString(R.string.aurora_page_magnetic_hint, formats.number(Math.abs(latitude), "%.0f"))));
        boxes.addGap(panel);
    }

    private String needed(double magneticLatitude, boolean overhead) {
        int kp = MagneticLatitude.kpNeeded(magneticLatitude, overhead);
        return kp > 9 ? activity.getString(R.string.aurora_page_beyond)
                : kp == 0 ? activity.getString(R.string.aurora_page_always) : activity.getString(R.string.aurora_page_from, kp);
    }

    private View add(LinearLayout panel, AuroraDiagram.Kind kind, int title, int text, int note, int labels) {
        AuroraDiagram drawing = new AuroraDiagram(activity, kind, null, 0, 0, note == 0 ? "" : activity.getString(note),
                activity.getResources().getStringArray(labels));
        pages.addDrawing(panel, activity.getString(title), activity.getString(text), drawing, drawing.height());
        return drawing;
    }
}
