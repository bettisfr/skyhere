package it.skynow.app.astronomy;

import java.time.Month;
import java.time.ZoneId;
import org.junit.Test;
import static org.junit.Assert.*;

public class SolarExtremesTest {
    @Test public void annualExtremesIncludeCivilTimeAndDifferFromSolstices() {
        ZoneId zone = ZoneId.of("Europe/Rome");
        SolarExtremes.Events events = SolarExtremes.annual(2026, zone, 43.066, 12.548);
        var earliestRise = events.earliestSunrise().atZone(zone);
        var latestRise = events.latestSunrise().atZone(zone);
        var earliestSet = events.earliestSunset().atZone(zone);
        var latestSet = events.latestSunset().atZone(zone);
        assertEquals(Month.JUNE, earliestRise.getMonth());
        assertTrue(earliestRise.getDayOfMonth() < 21);
        assertEquals(5, earliestRise.getHour());
        assertEquals(Month.JANUARY, latestRise.getMonth());
        assertEquals(7, latestRise.getHour());
        assertEquals(Month.DECEMBER, earliestSet.getMonth());
        assertTrue(earliestSet.getDayOfMonth() < 21);
        assertEquals(16, earliestSet.getHour());
        assertEquals(Month.JUNE, latestSet.getMonth());
        assertTrue(latestSet.getDayOfMonth() > 21);
        assertEquals(20, latestSet.getHour());
    }

    @Test public void southernHemisphereHasReversedSeasons() {
        ZoneId standard = java.time.ZoneOffset.ofHours(10);
        SolarExtremes.Events events = SolarExtremes.annual(2026, standard, -33.87, 151.21);
        assertEquals(Month.DECEMBER, events.earliestSunrise().atZone(standard).getMonth());
        assertEquals(Month.JUNE, events.earliestSunset().atZone(standard).getMonth());
        ZoneId civil = ZoneId.of("Australia/Sydney");
        // The spring clock change can move the year's earliest civil-clock sunrise away from the solstice.
        assertEquals(Month.OCTOBER, SolarExtremes.annual(2026, civil, -33.87, 151.21)
                .earliestSunrise().atZone(civil).getMonth());
    }
}
