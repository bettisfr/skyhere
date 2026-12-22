package it.skynow.app.weather;

import static org.junit.Assert.*;

import it.skynow.app.weather.SkyOutlook.Level;
import java.time.Instant;
import org.json.JSONObject;
import org.junit.Test;

public class SkyOutlookTest {
    private static final Instant NOW = Instant.parse("2026-12-22T11:00:00Z");

    private static JSONObject forecast(String clouds) throws Exception {
        return new JSONObject("{\"utc_offset_seconds\":3600,\"hourly\":{\"time\":[\"2026-12-22T20:00\",\"2026-12-22T21:00\","
                + "\"2026-12-22T22:00\"],\"cloud_cover\":" + clouds + "}}");
    }

    private static SkyOutlook at(String clouds, String when, Level best) throws Exception {
        return SkyOutlook.at(forecast(clouds), Instant.parse(when), best, NOW);
    }

    @Test public void readsTheLocalHourAndInterpolates() throws Exception {
        assertEquals(new SkyOutlook(Level.GREAT, 10, false), at("[10,30,90]", "2026-12-22T19:00:00Z", Level.GREAT));
        assertEquals(new SkyOutlook(Level.FAIR, 60, false), at("[10,30,90]", "2026-12-22T20:30:00Z", Level.GREAT));
        assertEquals(Level.CLOUDY, at("[10,30,90]", "2026-12-22T21:00:00Z", Level.GREAT).level());
    }

    @Test public void aClearSkyDoesNotImproveADifficultEvent() throws Exception {
        assertEquals(Level.FAIR, at("[0,0,0]", "2026-12-22T19:00:00Z", Level.FAIR).level());
        assertEquals(Level.CLOUDY, at("[90,90,90]", "2026-12-22T19:00:00Z", Level.FAIR).level());
    }

    @Test public void nothingWithoutAForecastForThatMoment() throws Exception {
        assertNull(at("[0,0,0]", "2026-12-22T18:59:00Z", Level.GREAT));
        assertNull(at("[0,0,0]", "2026-12-22T22:00:00Z", Level.GREAT));
        assertNull(at("[null,null,null]", "2026-12-22T19:00:00Z", Level.GREAT));
        assertNull(SkyOutlook.at(null, NOW, Level.GREAT, NOW));
    }

    @Test public void distantForecastIsUncertain() throws Exception {
        Instant when = Instant.parse("2026-12-22T19:00:00Z");
        assertTrue(SkyOutlook.at(forecast("[0,0,0]"), when, Level.GREAT, when.minusSeconds(6 * 86_400)).uncertain());
    }
}
