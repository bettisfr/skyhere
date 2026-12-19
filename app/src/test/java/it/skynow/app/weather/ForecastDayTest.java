package it.skynow.app.weather;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;
public class ForecastDayTest {
    @Test public void missingEventsRemainUnavailable() throws Exception {
        ForecastDay day = ForecastDay.read(new JSONObject("{\"time\":[\"2026-12-21\"]}"), 0);
        assertEquals(-1, day.daylightSeconds());
        assertFalse(day.polarDaylight());
        assertNull(day.moonrise());
        assertTrue(Double.isNaN(day.temperatureMax()));
    }
    @Test public void midnightSunRetainsNextDaySunset() throws Exception {
        ForecastDay day = ForecastDay.read(new JSONObject("{\"time\":[\"2026-06-21\"],\"sunrise\":[\"2026-06-21T00:00\"],\"sunset\":[\"2026-06-22T00:00\"]}"), 0);
        assertEquals(86400, day.daylightSeconds());
        assertTrue(day.polarDaylight());
        assertEquals(day.date().plusDays(1), day.sunset().toLocalDate());
    }
    @Test public void polarNightAndMissingEventsNeedNoDateColumn() throws Exception {
        JSONObject night = new JSONObject("{\"sunrise\":[\"2026-12-21T00:00\"],\"sunset\":[\"2026-12-21T00:00\"]}");
        assertEquals(0, ForecastDay.daylightSeconds(night, 0));
        assertEquals(-1, ForecastDay.daylightSeconds(new JSONObject(), 0));
        assertEquals(-1, ForecastDay.daylightSeconds(new JSONObject("{\"sunrise\":[null],\"sunset\":[\"\"]}"), 0));
    }
}
