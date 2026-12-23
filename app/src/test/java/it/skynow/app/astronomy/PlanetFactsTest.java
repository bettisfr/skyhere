package it.skynow.app.astronomy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.time.Instant;
import org.junit.Test;

public class PlanetFactsTest {
    @Test public void factsAgreeWithEachOther() {
        for (PlanetFacts planet : PlanetFacts.values()) {
            // Kepler's third law, within what NASA's rounded means allow, and the speed along a nearly circular orbit.
            double au = planet.sunDistance / PlanetFacts.EARTH_SUN_DISTANCE;
            assertEquals(planet.name(), 1, Math.pow(au, 1.5) * 365.25 / planet.yearDays, .015);
            assertEquals(planet.name(), 1,
                    2 * Math.PI * planet.sunDistance * 1e6 / (planet.yearDays * 86400) / planet.speedKmPerSecond, .03);
            assertEquals(planet.name(), planet.sunDistance, (planet.perihelion + planet.aphelion) / 2, planet.sunDistance * .001);
            assertEquals(planet.name(), planet.eccentricity,
                    (planet.aphelion - planet.perihelion) / (planet.aphelion + planet.perihelion), .001);
            assertEquals(planet.name(), planet.rotationHours < 0, planet.axisTilt > 90);
        }
    }

    @Test public void readsAPlanetNow() {
        Instant now = Instant.parse("2026-12-23T09:00:00Z");
        for (Planets.Body body : Planets.Body.values()) {
            PlanetFacts.Now facts = PlanetFacts.at(body, now, 43.07, 12.55);
            PlanetFacts planet = PlanetFacts.of(body);
            assertTrue(body.name(), facts.lit > 0 && facts.lit <= 1);
            assertEquals(body.name(), planet.sunDistance, facts.sunKm / 1e6, planet.sunDistance * .22);
            assertTrue(body.name(), Math.abs(facts.earthKm - facts.sunKm) < 153e6);
            assertNotNull(facts.rise);
            assertNotNull(facts.set);
        }
    }

    /** Jupiter was at opposition on 10 January 2026, in Gemini, 633 million km away. */
    @Test public void readsJupiterAtOpposition() {
        PlanetFacts.Now jupiter = PlanetFacts.at(Planets.Body.JUPITER, Instant.parse("2026-01-10T09:00:00Z"), 43.07, 12.55);
        assertEquals("Gem", jupiter.constellation[0]);
        assertEquals(633, jupiter.earthKm / 1e6, 1);
        assertEquals(46.6, jupiter.arcSeconds, .2);
        assertEquals(1, jupiter.lit, .001);
    }
}
