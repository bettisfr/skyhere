package it.skynow.app.dashboard;

import android.app.Activity;
import it.skynow.app.R;
import it.skynow.app.astronomy.ApsisDiagram;
import it.skynow.app.astronomy.LunarPhases;
import it.skynow.app.astronomy.OrbitalApsides;
import it.skynow.app.astronomy.Supermoon;
import it.skynow.app.ui.Formats;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;

/** The page of a perihelion, aphelion, perigee or apogee: the orbit, and how the size in the sky changes. */
final class ApsisDetails {
    static final double SUN_DIAMETER_KM = 1_391_400, MOON_DIAMETER_KM = 3_474.8;

    private final Activity activity;
    private final SkyTrackDialog pages;

    ApsisDetails(Activity activity, SkyTrackDialog pages) {
        this.activity = activity;
        this.pages = pages;
    }

    /** {@code nearest} and {@code farthest} are the next of each; {@code near} says which one the page is about. */
    void open(OrbitalApsides.Event nearest, OrbitalApsides.Event farthest, boolean near, boolean moon, ZoneId zone,
              Formats formats) {
        OrbitalApsides.Event event = near ? nearest : farthest;
        ZonedDateTime local = event.time.plusSeconds(30).atZone(zone);
        double ratio = nearest.distanceKm / (double) farthest.distanceKm;
        String difference = formats.number(100 * (1 / ratio - 1), "%.1f") + "%";
        String[] names = {activity.getString(moon ? R.string.apsis_perigee : R.string.apsis_perihelion),
                activity.getString(moon ? R.string.apsis_apogee : R.string.apsis_aphelion)};
        double diameter = moon ? MOON_DIAMETER_KM : SUN_DIAMETER_KM;
        String title = activity.getString(moon ? near ? R.string.lunar_perigee : R.string.lunar_apogee
                : near ? R.string.earth_perihelion : R.string.earth_aphelion);
        String period = local.format(formats.shortDate(true)) + " · " + local.format(formats.clockFormat())
                + " · " + kilometres(event, formats);
        pages.showPage(title, period, panel -> {
            ApsisDiagram orbit = new ApsisDiagram(activity, moon, false, near, ratio, names,
                    new String[]{distance(nearest, moon, formats), distance(farthest, moon, formats)},
                    activity.getString(R.string.apsis_orbit_note));
            pages.addDrawing(panel, activity.getString(moon ? R.string.apsis_orbit_moon_title : R.string.apsis_orbit_earth_title),
                    activity.getString(moon ? R.string.apsis_orbit_moon : R.string.apsis_orbit_earth), orbit, orbit.height());
            ApsisDiagram size = new ApsisDiagram(activity, moon, true, near, ratio, names,
                    new String[]{apparentSize(diameter / nearest.distanceKm), apparentSize(diameter / farthest.distanceKm)},
                    activity.getString(R.string.apsis_size_note, difference));
            String text = activity.getString(moon ? R.string.apsis_size_moon : R.string.apsis_size_sun, difference);
            if (moon) text += fullMoon(event.time, near, zone, formats);
            pages.addDrawing(panel, activity.getString(R.string.apsis_size_title), text, size, size.height());
        });
    }

    /** Names the supermoon of a perigee, or the full moon that falls within a day of an apogee, if any. */
    private String fullMoon(Instant time, boolean near, ZoneId zone, Formats formats) {
        LocalDate full;
        if (near) {
            Instant supermoon = Supermoon.near(time);
            if (supermoon == null) return "";
            full = supermoon.atZone(zone).toLocalDate();
        } else {
            LocalDate date = time.atZone(zone).toLocalDate();
            full = LunarPhases.nextDate(date.minusDays(1), zone, true);
            if (Math.abs(ChronoUnit.DAYS.between(date, full)) > 1) return "";
        }
        return " " + activity.getString(near ? R.string.apsis_full_near : R.string.apsis_full_far,
                full.format(formats.shortDate(false)));
    }

    private static String kilometres(OrbitalApsides.Event event, Formats formats) {
        return String.format(formats.appLocale(), "%,d km", event.distanceKm);
    }

    private String distance(OrbitalApsides.Event event, boolean moon, Formats formats) {
        return moon ? kilometres(event, formats)
                : activity.getString(R.string.apsis_million_km, formats.number(event.distanceKm / 1e6, "%.1f"));
    }

    /** The apparent diameter in minutes and seconds of arc, from the real diameter over the distance. */
    static String apparentSize(double ratio) {
        long seconds = Math.round(Math.toDegrees(2 * Math.asin(ratio / 2)) * 3600);
        return seconds / 60 + "′ " + seconds % 60 + "″";
    }
}
