package it.skynow.app.dashboard;

import android.app.Activity;
import it.skynow.app.R;
import it.skynow.app.astronomy.EarthDiagram;
import it.skynow.app.astronomy.SkyPosition;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.SkyViews;
import java.time.Instant;

/** The pages of Earth's turning and of the Sun's declination. */
final class EarthDetails {
    /** One turn with respect to the stars. */
    private static final double TURN_HOURS = 23.9345;

    private final Activity activity;
    private final AstronomyWidgets widgets;
    private final SkyTrackDialog pages;
    private final FactBoxes boxes;

    EarthDetails(Activity activity, SkyViews views, AstronomyWidgets widgets, SkyTrackDialog pages) {
        this.activity = activity;
        this.widgets = widgets;
        this.pages = pages;
        boxes = new FactBoxes(activity, views, widgets);
    }

    void openRotation(double latitude, double longitude, String place, Formats formats) {
        double here = SkyPosition.rotationSpeedKmh(latitude);
        String speed = formats.number(here, "%,.0f") + " km/h";
        pages.showPage(activity.getString(R.string.earth_rotation), place, panel -> {
            EarthDiagram turning = new EarthDiagram(activity, EarthDiagram.Kind.ROTATION, Instant.now(), latitude, longitude,
                    formats.appLocale(), activity.getString(R.string.earth_page_arrows),
                    formats.number(SkyPosition.rotationSpeedKmh(0), "%,.0f") + " km/h", speed,
                    activity.getString(R.string.earth_page_equator), place);
            pages.addDrawing(panel, activity.getString(R.string.earth_page_rotation_title),
                    activity.getString(R.string.earth_page_rotation), turning, turning.height());
            boxes.closeUp(turning);
            boxes.addPair(panel,
                    boxes.fact(R.string.earth_page_speed, speed, formats.number(here / 3.6, "%.0f") + " m/s"),
                    boxes.fact(R.string.earth_page_way, formats.number(here * TURN_HOURS, "%,.0f") + " km",
                            activity.getString(R.string.earth_page_way_hint)));
            boxes.addPair(panel,
                    boxes.fact(R.string.earth_page_turn, "23 h 56 min 4 s", activity.getString(R.string.earth_page_turn_hint)),
                    boxes.fact(R.string.earth_page_sky, activity.getString(R.string.earth_page_sky_value),
                            activity.getString(R.string.earth_page_sky_hint)));
        });
    }

    void openDeclination(double latitude, double longitude, String place, Formats formats) {
        Instant now = Instant.now();
        double declination = SkyPosition.solarDeclinationDegrees(now), tilt = SkyPosition.obliquityDegrees(now);
        double[] sun = SkyPosition.subsolarPoint(now);
        double change = SkyPosition.solarDeclinationDegrees(now.plusSeconds(86_400)) - declination;
        double noon = 90 - Math.abs(latitude - declination);
        pages.showPage(activity.getString(R.string.solar_declination), place, panel -> {
            EarthDiagram map = new EarthDiagram(activity, EarthDiagram.Kind.OVERHEAD, now, latitude, longitude,
                    formats.appLocale(), "", place);
            pages.addDrawing(panel, activity.getString(R.string.earth_page_overhead_title),
                    activity.getString(R.string.earth_page_overhead), map, map.height());
            boxes.closeUp(map);
            boxes.addPair(panel,
                    boxes.fact(R.string.earth_page_overhead_now, degrees(sun[0], 0, 180, formats),
                            degrees(sun[1], 90, 270, formats)),
                    boxes.fact(R.string.earth_page_noon, noon <= 0 ? activity.getString(R.string.earth_page_noon_below)
                                    : formats.number(noon, "%.1f") + "°", activity.getString(R.string.earth_page_noon_hint)));
            boxes.addGap(panel);
            EarthDiagram year = new EarthDiagram(activity, EarthDiagram.Kind.YEAR, now, latitude, longitude,
                    formats.appLocale(), "", formats.number(tilt, "%+.1f") + "°", formats.number(-tilt, "%.1f") + "°",
                    activity.getString(R.string.earth_page_cancer), activity.getString(R.string.earth_page_capricorn));
            pages.addDrawing(panel, activity.getString(R.string.earth_page_year_title),
                    activity.getString(R.string.earth_page_year), year, year.height());
            boxes.closeUp(year);
            boxes.addPair(panel,
                    boxes.fact(R.string.solar_declination, formats.number(declination, "%+.2f") + "°", activity.getString(
                            change > 0 ? R.string.earth_page_northward : R.string.earth_page_southward,
                            formats.number(Math.abs(change), "%.2f"))),
                    boxes.fact(R.string.earth_page_tilt, formats.number(tilt, "%.2f") + "°",
                            activity.getString(R.string.earth_page_tilt_hint)));
        });
    }

    private String degrees(double value, int positive, int negative, Formats formats) {
        return formats.number(Math.abs(value), "%.1f") + "° " + widgets.compassDirection(value < 0 ? negative : positive);
    }
}
