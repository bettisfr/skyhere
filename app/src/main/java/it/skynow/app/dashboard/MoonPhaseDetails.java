package it.skynow.app.dashboard;

import android.app.Activity;
import io.github.cosinekitty.astronomy.Astronomy;
import io.github.cosinekitty.astronomy.EclipseKind;
import io.github.cosinekitty.astronomy.GlobalSolarEclipseInfo;
import io.github.cosinekitty.astronomy.LunarEclipseInfo;
import io.github.cosinekitty.astronomy.Spherical;
import io.github.cosinekitty.astronomy.Time;
import it.skynow.app.R;
import it.skynow.app.astronomy.MoonPhaseDiagram;
import it.skynow.app.ui.Formats;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/** The page of a full or new moon: where the Moon is, and why there is an eclipse or, most times, there is not. */
final class MoonPhaseDetails {
    private static final double AU_KM = 149_597_870.7;

    private final Activity activity;
    private final SkyTrackDialog pages;

    MoonPhaseDetails(Activity activity, SkyTrackDialog pages) {
        this.activity = activity;
        this.pages = pages;
    }

    void open(LocalDate date, boolean full, ZoneId zone, Formats formats) {
        Time from = Time.fromMillisecondsSince1970(date.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli());
        Time time = Astronomy.searchMoonPhase(full ? 180 : 0, from, 4);
        if (time == null) return;
        Spherical moon = Astronomy.eclipticGeoMoon(time);
        double latitude = moon.getLat();
        boolean rising = Astronomy.eclipticGeoMoon(time.addDays(.05)).getLat() > latitude;
        double distance = moon.getDist() * AU_KM;
        String apart = formats.number(Math.abs(latitude), "%.1f") + "°";
        ZonedDateTime local = Instant.ofEpochMilli(time.toMillisecondsSince1970()).atZone(zone);
        String period = local.format(formats.shortDate(true)) + " · " + local.format(formats.clockFormat())
                + " · " + String.format(formats.appLocale(), "%,d km", Math.round(distance));
        int eclipse = eclipse(time, full);
        pages.showPage(activity.getString(full ? R.string.moon_full : R.string.moon_new), period, panel -> {
            String shadow = activity.getString(R.string.phase_shadow);
            MoonPhaseDiagram geometry = new MoonPhaseDiagram(activity, false, full, latitude, rising, distance, apart,
                    shadow, activity.getString(R.string.event_diagram_not_to_scale));
            pages.addDrawing(panel, activity.getString(R.string.phase_geometry_title),
                    activity.getString(full ? R.string.phase_geometry_full : R.string.phase_geometry_new),
                    geometry, geometry.height());
            MoonPhaseDiagram passage = new MoonPhaseDiagram(activity, true, full, latitude, rising, distance, apart,
                    shadow, activity.getString(R.string.phase_true_proportions));
            String text;
            if (eclipse != 0) {
                text = activity.getString(full ? R.string.phase_eclipse_full : R.string.phase_eclipse_new)
                        + " " + activity.getString(R.string.phase_eclipse_events);
            } else {
                String side = activity.getString(latitude > 0 ? R.string.phase_north : R.string.phase_south);
                text = activity.getString(full ? R.string.phase_miss_full : R.string.phase_miss_new, apart, side);
            }
            pages.addDrawing(panel, activity.getString(eclipse != 0 ? eclipse : R.string.phase_miss_title), text,
                    passage, passage.height());
        });
    }

    /** The name of the eclipse, anywhere on Earth, at this full or new moon; 0 when there is none. */
    static int eclipse(Time phase, boolean full) {
        Time from = phase.addDays(-1);
        if (full) {
            LunarEclipseInfo next = Astronomy.searchLunarEclipse(from);
            if (Math.abs(next.getPeak().getUt() - phase.getUt()) > 1) return 0;
            return next.getKind() == EclipseKind.Total ? R.string.eclipse_total_lunar
                    : next.getKind() == EclipseKind.Partial ? R.string.eclipse_partial_lunar : R.string.eclipse_penumbral_lunar;
        }
        GlobalSolarEclipseInfo next = Astronomy.searchGlobalSolarEclipse(from);
        if (Math.abs(next.getPeak().getUt() - phase.getUt()) > 1) return 0;
        return next.getKind() == EclipseKind.Total ? R.string.eclipse_total_solar
                : next.getKind() == EclipseKind.Annular ? R.string.eclipse_annular_solar : R.string.eclipse_partial_solar;
    }
}
