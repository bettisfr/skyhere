package it.skynow.app.notifications;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class EarthquakeAlertRuleTest {
    private static final long CHECKED = 1_796_140_000L;

    @Test public void locationDriftKeepsTheSameArea() {
        // About 50 m apart, same radius: the search is the same.
        assertTrue(EarthquakeAlertRule.sameArea(43.0628, 12.5509, 50, 43.0632, 12.5512, 50));
        assertTrue(EarthquakeAlertRule.sameArea(43.0628, 12.5509, 50, 43.0628, 12.5509, 30));
        // About 11 km apart, a wider radius, or no previous search.
        assertFalse(EarthquakeAlertRule.sameArea(43.0628, 12.5509, 50, 43.1628, 12.5509, 50));
        assertFalse(EarthquakeAlertRule.sameArea(43.0628, 12.5509, 50, 43.0628, 12.5509, 100));
        assertFalse(EarthquakeAlertRule.sameArea(Double.NaN, Double.NaN, 0, 43.0628, 12.5509, 50));
    }

    @Test public void sameSearchAlertsEveryUnseenEvent() {
        assertTrue(EarthquakeAlertRule.isNew(true, CHECKED - 7200, CHECKED));
    }

    @Test public void movedSearchAlertsOnlyRecentEvents() {
        // Happened after the previous check, or just before it but published late.
        assertTrue(EarthquakeAlertRule.isNew(false, CHECKED + 60, CHECKED));
        assertTrue(EarthquakeAlertRule.isNew(false, CHECKED - 600, CHECKED));
        // Two hours old: it only entered the search because the place or radius changed.
        assertFalse(EarthquakeAlertRule.isNew(false, CHECKED - 7200, CHECKED));
    }
}
