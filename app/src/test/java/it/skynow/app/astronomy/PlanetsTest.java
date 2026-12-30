package it.skynow.app.astronomy;

import static org.junit.Assert.*;

import io.github.cosinekitty.astronomy.Aberration;
import io.github.cosinekitty.astronomy.Astronomy;
import io.github.cosinekitty.astronomy.Body;
import io.github.cosinekitty.astronomy.Equatorial;
import io.github.cosinekitty.astronomy.EquatorEpoch;
import io.github.cosinekitty.astronomy.Observer;
import io.github.cosinekitty.astronomy.Refraction;
import io.github.cosinekitty.astronomy.Time;
import io.github.cosinekitty.astronomy.Topocentric;
import java.time.Instant;
import org.junit.Test;

/** Checks the low-precision planet model against Astronomy Engine. */
public class PlanetsTest {
    private static final Observer PLACE = new Observer(43.07, 12.55, 0);

    @Test public void positionsAndMagnitudesMatchAstronomyEngine() {
        for (Planets.Body planet : Planets.Body.values()) {
            Body body = Body.valueOf(planet.name().charAt(0) + planet.name().substring(1).toLowerCase(java.util.Locale.ROOT));
            double worstAngle = 0;
            double worstMagnitude = 0;
            Instant start = Instant.parse("2026-01-01T00:00:00Z");
            for (int i = 0; i < 700; i++) {
                Instant now = start.plusSeconds(i * 5 * 86_400L + i * 3_700L);
                Time time = Time.fromMillisecondsSince1970(now.toEpochMilli());
                Equatorial place = Astronomy.equator(body, time, PLACE, EquatorEpoch.OfDate, Aberration.Corrected);
                Topocentric expected = Astronomy.horizon(time, PLACE, place.getRa(), place.getDec(), Refraction.None);
                Planets.Reading actual = Planets.at(planet, now, PLACE.getLatitude(), PLACE.getLongitude());
                worstAngle = Math.max(worstAngle, angle(expected.getAzimuth(),
                        SkyPosition.apparentElevation(expected.getAltitude()), actual.azimuth, actual.elevation));
                worstMagnitude = Math.max(worstMagnitude,
                        Math.abs(actual.magnitude - Astronomy.illumination(body, time).getMag()));
            }
            System.out.printf("PLANET %s worst %.3f deg, %.2f mag%n", planet, worstAngle, worstMagnitude);
            assertTrue(planet + " is off by " + worstAngle, worstAngle < .25);
            if (planet == Planets.Body.URANUS || planet == Planets.Body.NEPTUNE) {
                assertTrue(planet + " is off by mag " + worstMagnitude, worstMagnitude < .3);
            }
        }
    }

    private static double angle(double azimuth, double altitude, double otherAzimuth, double otherAltitude) {
        double a = Math.toRadians(altitude), b = Math.toRadians(otherAltitude);
        double cosine = Math.sin(a) * Math.sin(b)
                + Math.cos(a) * Math.cos(b) * Math.cos(Math.toRadians(azimuth - otherAzimuth));
        return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, cosine))));
    }
}
