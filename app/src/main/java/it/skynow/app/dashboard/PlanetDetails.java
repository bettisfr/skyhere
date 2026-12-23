package it.skynow.app.dashboard;

import android.app.Activity;
import android.view.View;
import android.widget.LinearLayout;
import it.skynow.app.R;
import it.skynow.app.astronomy.PlanetDiagram;
import it.skynow.app.astronomy.PlanetFacts;
import it.skynow.app.astronomy.Planets;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.SkyViews;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;

/** The facts under a planet's sky chart: where it is now, and what it is like. */
final class PlanetDetails {
    private static final double MOON_ARC_SECONDS = 1865;
    /** By {@link Planets.Body}. */
    private static final int[] MOON_NAMES = {0, 0, R.string.planet_moons_mars, R.string.planet_moons_jupiter,
            R.string.planet_moons_saturn, R.string.planet_moons_uranus, R.string.planet_moons_neptune};
    private static final int[] CURIOSITIES = {R.string.planet_curiosity_mercury, R.string.planet_curiosity_venus,
            R.string.planet_curiosity_mars, R.string.planet_curiosity_jupiter, R.string.planet_curiosity_saturn,
            R.string.planet_curiosity_uranus, R.string.planet_curiosity_neptune};
    private static final int[] AIR = {R.string.planet_air_mercury, R.string.planet_air_venus, R.string.planet_air_mars,
            R.string.planet_air_jupiter, R.string.planet_air_saturn, R.string.planet_air_uranus,
            R.string.planet_air_neptune};
    private static final int[] AIR_DETAILS = {R.string.planet_air_mercury_detail, R.string.planet_air_venus_detail, R.string.planet_air_mars_detail,
            R.string.planet_air_jupiter_detail, R.string.planet_air_saturn_detail, R.string.planet_air_uranus_detail,
            R.string.planet_air_neptune_detail};

    private final Activity activity;
    private final SkyTrackDialog pages;
    private final FactBoxes boxes;

    PlanetDetails(Activity activity, SkyViews views, AstronomyWidgets widgets, SkyTrackDialog pages) {
        this.activity = activity;
        this.pages = pages;
        boxes = new FactBoxes(activity, views, widgets);
    }

    void addTo(LinearLayout panel, Planets.Body body, Instant now, ZoneId zone, double latitude, double longitude,
               Formats formats) {
        boxes.addGap(panel);
        addNow(panel, body, now, zone, latitude, longitude, formats);
        addIdentity(panel, body, now, formats);
    }

    private static String name(Planets.Body body) {
        return body.name().charAt(0) + body.name().substring(1).toLowerCase(java.util.Locale.ROOT);
    }

    private void addNow(LinearLayout panel, Planets.Body body, Instant now, ZoneId zone, double latitude,
                        double longitude, Formats formats) {
        PlanetFacts.Now facts = PlanetFacts.at(body, now, latitude, longitude);
        PlanetDiagram orbits = PlanetDiagram.orbits(activity, name(body), now, activity.getString(R.string.planet_orbits_note));
        pages.addDrawing(panel, activity.getString(R.string.planet_now_title), activity.getString(R.string.planet_now_text),
                orbits, orbits.height());
        boxes.closeUp(orbits);
        double magnitude = Planets.at(body, now, latitude, longitude).magnitude;
        boxes.addPair(panel,
                boxes.constellation(facts.constellation),
                boxes.magnitude(magnitude, formats));
        boxes.addPair(panel,
                boxes.fact(R.string.planet_from_earth, boxes.millions(facts.earthKm / 1e6, formats),
                        activity.getString(R.string.planet_light_time, formats.durationText(Math.round(facts.lightMinutes)))),
                boxes.fact(R.string.planet_from_sun, boxes.millions(facts.sunKm / 1e6, formats),
                        activity.getString(R.string.planet_au, formats.number(facts.sunAu, "%.2f"))));
        boxes.addPair(panel,
                boxes.fact(R.string.planet_lit, formats.number(100 * facts.lit, "%.0f") + "%", null),
                boxes.fact(R.string.planet_apparent_size, formats.number(facts.arcSeconds, "%.1f") + "″",
                        activity.getString(R.string.planet_apparent_moon,
                                Math.round(MOON_ARC_SECONDS / facts.arcSeconds))));
        boxes.addPair(panel, time(R.string.planet_rise, facts.rise, now, zone, formats),
                time(R.string.planet_set, facts.set, now, zone, formats));
        boxes.addGap(panel);
    }

    private void addIdentity(LinearLayout panel, Planets.Body body, Instant now, Formats formats) {
        PlanetFacts facts = PlanetFacts.of(body);
        PlanetDiagram size = PlanetDiagram.size(activity, name(body), facts.diameterKm, now, activity.getString(R.string.phase_true_proportions));
        pages.addDrawing(panel, activity.getString(R.string.planet_identity_title),
                activity.getString(CURIOSITIES[body.ordinal()]), size, size.height());
        boxes.closeUp(size);
        boxes.addPair(panel,
                boxes.diameter(facts.diameterKm, formats), boxes.mass(facts.mass, formats));
        boxes.addPair(panel,
                boxes.gravity(facts.gravity, formats),
                boxes.fact(R.string.planet_temperature, formats.temp(facts.temperatureCelsius),
                        activity.getString(body.ordinal() < 3 ? R.string.planet_at_surface : R.string.planet_at_one_bar)));
        boxes.addPair(panel, pressure(body, facts.pressureBar, formats),
                boxes.fact(R.string.planet_atmosphere, activity.getString(AIR[body.ordinal()]),
                        activity.getString(AIR_DETAILS[body.ordinal()])));
        String rotation = body.ordinal() < 2 ? activity.getString(body == Planets.Body.VENUS
                ? R.string.planet_rotation_backwards : R.string.planet_rotation,
                formats.number(Math.abs(facts.rotationHours) / 24, "%.0f")) : null;
        boxes.addPair(panel,
                boxes.fact(R.string.planet_day, facts.dayHours > 100 ? boxes.days(facts.dayHours / 24, "%.0f", formats)
                        : activity.getString(R.string.planet_hours, formats.number(facts.dayHours, "%.1f")), rotation),
                boxes.fact(R.string.planet_year, facts.yearDays < 1000 ? boxes.days(facts.yearDays, "%.0f", formats)
                        : activity.getString(R.string.planet_years, formats.number(facts.yearDays / 365.25, "%.1f")),
                        activity.getString(R.string.planet_speed, formats.number(facts.speedKmPerSecond, "%.1f"))));
        boxes.addPair(panel,
                boxes.fact(R.string.planet_axis_tilt, formats.number(facts.axisTilt, facts.axisTilt < 1 ? "%.2f" : "%.1f") + "°",
                        body == Planets.Body.VENUS ? activity.getString(R.string.planet_axis_upside_down)
                                : body == Planets.Body.URANUS ? activity.getString(R.string.planet_axis_sideways)
                                : activity.getString(R.string.planet_earth_value,
                                        formats.number(PlanetFacts.EARTH_TILT, "%.1f") + "°")),
                boxes.fact(R.string.planet_orbit_tilt, formats.number(facts.orbitTilt, "%.1f") + "°",
                        activity.getString(R.string.planet_orbit_tilt_hint)));
        String distances = facts.aphelion < 1000 ? "%,.1f" : "%,.0f";
        boxes.addPair(panel,
                boxes.fact(R.string.planet_eccentricity, formats.number(facts.eccentricity, "%.3f"),
                        activity.getString(R.string.planet_earth_value,
                                formats.number(PlanetFacts.EARTH_ECCENTRICITY, "%.3f"))),
                boxes.fact(R.string.planet_apsides, activity.getString(R.string.apsis_million_km,
                        formats.number(facts.perihelion, distances) + "–" + formats.number(facts.aphelion, distances)),
                        activity.getString(R.string.planet_apsides_hint)));
        int moons = MOON_NAMES[body.ordinal()];
        boxes.addPair(panel,
                boxes.fact(R.string.planet_mean_distance, boxes.millions(facts.sunDistance, formats),
                        boxes.times(facts.sunDistance / PlanetFacts.EARTH_SUN_DISTANCE, formats)),
                boxes.fact(R.string.planet_moons, facts.moons == 0 ? activity.getString(R.string.planet_no_moons)
                        : formats.number(facts.moons, "%.0f"), moons == 0 ? null : activity.getString(moons)));
    }

    private View pressure(Planets.Body body, double bar, Formats formats) {
        return switch (body) {
            case MERCURY -> boxes.fact(R.string.pressure, activity.getString(R.string.planet_pressure_none),
                    activity.getString(R.string.planet_pressure_vacuum));
            // In bar whatever the chosen unit: 92,000 hPa says little.
            case VENUS -> boxes.fact(R.string.pressure, formats.number(bar, "%.0f") + " bar",
                    activity.getString(R.string.planet_pressure_deep));
            case MARS -> boxes.fact(R.string.pressure, formats.pressureReading(1000 * bar) + " " + formats.pressureUnitLabel(),
                    activity.getString(R.string.planet_pressure_thin));
            default -> boxes.fact(R.string.pressure, activity.getString(R.string.planet_pressure_no_surface),
                    activity.getString(R.string.planet_pressure_inside));
        };
    }

    private View time(int title, Instant event, Instant now, ZoneId zone, Formats formats) {
        if (event == null) return boxes.fact(title, "—", null);
        ZonedDateTime local = event.atZone(zone);
        long days = ChronoUnit.DAYS.between(now.atZone(zone).toLocalDate(), local.toLocalDate());
        return boxes.fact(title, local.format(formats.clockFormat()), days == 0 ? activity.getString(R.string.today)
                : days == 1 ? activity.getString(R.string.tomorrow) : local.format(formats.shortDate(false)));
    }
}
