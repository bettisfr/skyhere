package it.skynow.app.dashboard;

import android.app.Activity;
import android.widget.LinearLayout;
import io.github.cosinekitty.astronomy.Aberration;
import io.github.cosinekitty.astronomy.Astronomy;
import io.github.cosinekitty.astronomy.Body;
import io.github.cosinekitty.astronomy.IlluminationInfo;
import io.github.cosinekitty.astronomy.Time;
import it.skynow.app.R;
import it.skynow.app.astronomy.HorizonsDistance;
import it.skynow.app.astronomy.MoonPhaseDiagram;
import it.skynow.app.astronomy.PlanetDiagram;
import it.skynow.app.astronomy.PlanetFacts;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.SkyViews;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/** The page of the Sun or the Moon: where it is now, and what it is like, from NASA's fact sheets. */
final class SunMoonDetails {
    private static final double AU_KM = 149_597_870.7, LIGHT_KM_PER_SECOND = 299_792.458;
    /** The Sun's gravitational parameter, in km³/s². */
    private static final double SUN_GM = 1.32712e11;

    private final Activity activity;
    private final SkyTrackDialog pages;
    private final FactBoxes boxes;

    SunMoonDetails(Activity activity, SkyViews views, AstronomyWidgets widgets, SkyTrackDialog pages) {
        this.activity = activity;
        this.pages = pages;
        boxes = new FactBoxes(activity, views, widgets);
    }

    void open(boolean moon, ZoneId zone, double latitude, double longitude, Formats formats) {
        Instant now = Instant.now();
        ZonedDateTime local = now.atZone(zone);
        String period = local.format(formats.shortDate(true)) + " · " + local.format(formats.clockFormat());
        pages.showPage(activity.getString(moon ? R.string.moon : R.string.sun), period, panel -> {
            if (moon) {
                addMoonNow(panel, now, latitude, longitude, formats);
                addMoon(panel, now, formats);
            } else {
                addSunNow(panel, now, latitude, longitude, formats);
                addSun(panel, now, formats);
            }
        });
    }

    private void addSunNow(LinearLayout panel, Instant now, double latitude, double longitude, Formats formats) {
        IlluminationInfo light = Astronomy.illumination(Body.Sun, time(now));
        double km = distance(Body.Sun, HorizonsDistance.Body.SUN, now);
        PlanetDiagram orbits = PlanetDiagram.orbits(activity, "Sun", now, activity.getString(R.string.planet_orbits_note));
        pages.addDrawing(panel, activity.getString(R.string.sun_now_title), activity.getString(R.string.planet_now_text),
                orbits, orbits.height());
        boxes.closeUp(orbits);
        long seconds = Math.round(km / LIGHT_KM_PER_SECOND);
        boxes.addPair(panel, boxes.constellation(PlanetFacts.constellation("Sun", now, latitude, longitude)),
                boxes.magnitude(light.getMag(), formats));
        boxes.addPair(panel,
                boxes.fact(R.string.planet_from_earth, boxes.millions(km / 1e6, formats), activity.getString(
                        R.string.planet_light_time, seconds / 60 + " min " + seconds % 60 + " s")),
                boxes.fact(R.string.planet_apparent_size, ApsisDetails.apparentSize(ApsisDetails.SUN_DIAMETER_KM / km), null));
        double speed = Math.sqrt(SUN_GM * (2 / km - 1 / AU_KM));
        boxes.addPair(panel,
                boxes.fact(R.string.sun_earth_speed, formats.number(speed, "%.2f") + " km/s",
                        activity.getString(R.string.sun_earth_speed_hour, formats.number(speed * 3600, "%,.0f"))),
                boxes.fact(R.string.sun_from_mean, formats.number(100 * (km / AU_KM - 1), "%+.1f") + "%",
                        activity.getString(R.string.sun_from_mean_hint, boxes.millions(AU_KM / 1e6, formats))));
        boxes.addGap(panel);
    }

    private void addSun(LinearLayout panel, Instant now, Formats formats) {
        PlanetDiagram size = PlanetDiagram.size(activity, "Sun", ApsisDetails.SUN_DIAMETER_KM, now,
                activity.getString(R.string.phase_true_proportions));
        pages.addDrawing(panel, activity.getString(R.string.planet_identity_title), activity.getString(R.string.sun_curiosity),
                size, size.height());
        boxes.closeUp(size);
        boxes.addPair(panel, boxes.diameter(ApsisDetails.SUN_DIAMETER_KM, formats), boxes.mass(1_988_400, formats));
        boxes.addPair(panel, boxes.gravity(274, formats),
                boxes.fact(R.string.sun_rotation, boxes.days(609.12 / 24, "%.1f", formats),
                        activity.getString(R.string.sun_rotation_hint)));
        boxes.addPair(panel,
                boxes.fact(R.string.sun_surface, formats.number(formats.displayTemperature(5772 - 273.15), "%,.0f")
                        + formats.temperatureSuffix(), activity.getString(R.string.sun_surface_hint)),
                boxes.fact(R.string.sun_center, activity.getString(
                        formats.temperatureUnit == 2 ? R.string.sun_millions_kelvin : R.string.sun_millions,
                        formats.number(formats.displayTemperature(1.571e7 - 273.15) / 1e6, "%.1f")), activity.getString(R.string.sun_center_hint)));
        boxes.addPair(panel,
                boxes.fact(R.string.sun_age, activity.getString(R.string.sun_age_value, formats.number(4.6, "%.1f")),
                        activity.getString(R.string.sun_age_hint)),
                boxes.fact(R.string.sun_galaxy, activity.getString(R.string.sun_galaxy_value),
                        activity.getString(R.string.sun_galaxy_hint)));
    }

    private void addMoonNow(LinearLayout panel, Instant now, double latitude, double longitude, Formats formats) {
        Time time = time(now);
        IlluminationInfo light = Astronomy.illumination(Body.Moon, time);
        double km = distance(Body.Moon, HorizonsDistance.Body.MOON, now);
        MoonPhaseDiagram orbit = new MoonPhaseDiagram(activity, Astronomy.moonPhase(time),
                activity.getString(R.string.event_diagram_not_to_scale));
        pages.addDrawing(panel, activity.getString(R.string.planet_now_title), activity.getString(R.string.moon_now_text),
                orbit, orbit.height());
        boxes.closeUp(orbit);
        boxes.addPair(panel, boxes.constellation(PlanetFacts.constellation("Moon", now, latitude, longitude)),
                boxes.magnitude(light.getMag(), formats));
        boxes.addPair(panel,
                boxes.fact(R.string.planet_from_earth, formats.number(km, "%,.0f") + " km", activity.getString(
                        R.string.planet_light_time, formats.number(km / LIGHT_KM_PER_SECOND, "%.2f") + " s")),
                boxes.fact(R.string.planet_apparent_size, ApsisDetails.apparentSize(ApsisDetails.MOON_DIAMETER_KM / km), null));
        Time newMoon = Astronomy.searchMoonPhase(0, time.addDays(-30), 31);
        for (Time next = newMoon; next != null && next.getUt() <= time.getUt();
                next = Astronomy.searchMoonPhase(0, next.addDays(1), 31)) newMoon = next;
        boxes.addPair(panel,
                boxes.fact(R.string.planet_lit, formats.number(100 * light.getPhaseFraction(), "%.1f") + "%", null),
                boxes.fact(R.string.moon_age, newMoon == null ? "—" : boxes.days(time.getUt() - newMoon.getUt(), "%.1f", formats),
                        activity.getString(R.string.moon_age_hint)));
        boxes.addGap(panel);
    }

    private void addMoon(LinearLayout panel, Instant now, Formats formats) {
        PlanetDiagram size = PlanetDiagram.size(activity, "Moon", ApsisDetails.MOON_DIAMETER_KM, now,
                activity.getString(R.string.phase_true_proportions));
        pages.addDrawing(panel, activity.getString(R.string.planet_identity_title), activity.getString(R.string.moon_curiosity),
                size, size.height());
        boxes.closeUp(size);
        boxes.addPair(panel, boxes.diameter(ApsisDetails.MOON_DIAMETER_KM, formats), boxes.mass(.07346, formats));
        boxes.addPair(panel, boxes.gravity(1.62, formats),
                boxes.fact(R.string.moon_temperature, activity.getString(R.string.moon_temperature_range,
                        formats.temp(95 - 273.15), formats.temp(390 - 273.15)),
                        activity.getString(R.string.moon_temperature_hint)));
        boxes.addPair(panel,
                boxes.fact(R.string.planet_day, boxes.days(29.53, "%.1f", formats), activity.getString(R.string.moon_day_hint)),
                boxes.fact(R.string.moon_orbit, boxes.days(27.32, "%.1f", formats),
                        activity.getString(R.string.planet_speed, formats.number(1.02, "%.1f"))));
        boxes.addPair(panel,
                boxes.fact(R.string.moon_mean_distance, formats.number(384_400, "%,.0f") + " km",
                        activity.getString(R.string.moon_mean_distance_hint)),
                boxes.fact(R.string.moon_recession, activity.getString(R.string.moon_recession_value, formats.number(3.8, "%.1f")),
                        activity.getString(R.string.moon_recession_hint)));
    }

    private static Time time(Instant now) {
        return Time.fromMillisecondsSince1970(now.toEpochMilli());
    }

    /** The distance the card shows, from JPL, or the app's own while that is missing. */
    private static double distance(Body body, HorizonsDistance.Body source, Instant now) {
        HorizonsDistance table = HorizonsDistance.cached(source);
        double km = table != null && table.covers(now) ? table.kmAt(now) : Double.NaN;
        return Double.isFinite(km) ? km : Astronomy.geoVector(body, time(now), Aberration.Corrected).length() * AU_KM;
    }
}
