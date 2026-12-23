package it.skynow.app.astronomy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import org.junit.Test;

public class TonightTest {
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    private static Tonight at(String time) {
        return Tonight.at(Instant.parse(time), ROME, 43.07, 12.55);
    }

    @Test public void staysOnTheSameNightUntilSunrise() {
        Tonight day = at("2026-12-23T10:00:00Z"), night = at("2026-12-24T03:00:00Z"), next = at("2026-12-24T07:30:00Z");
        assertEquals(day.night, night.night);
        assertTrue(next.night.start() > night.night.end());
        assertTrue(day.dark.start() > day.night.start() && day.dark.end() < day.night.end());
    }

    @Test public void joinsPlanetsAcrossMidnight() {
        Tonight tonight = at("2026-12-23T10:00:00Z");
        List<Tonight.Span> jupiter = tonight.planets.get(Planets.Body.JUPITER);
        assertEquals(1, jupiter.size());
        assertTrue(jupiter.get(0).end() - jupiter.get(0).start() > 9 * 3600);
        assertNull(tonight.planets.get(Planets.Body.MERCURY));
        assertEquals(Tonight.Moonlight.ALL_NIGHT, tonight.moonlight);
    }

    @Test public void readsTheMoonlight() {
        Tonight.Span dark = new Tonight.Span(1000, 2000);
        assertEquals(Tonight.Moonlight.EVENING, Tonight.moonlight(dark, List.of(new Tonight.Span(500, 1400)), .4));
        assertEquals(Tonight.Moonlight.MORNING, Tonight.moonlight(dark, List.of(new Tonight.Span(1500, 2500)), .4));
        assertEquals(Tonight.Moonlight.MIDDLE, Tonight.moonlight(dark, List.of(new Tonight.Span(1300, 1700)), .4));
        assertEquals(Tonight.Moonlight.NONE, Tonight.moonlight(dark, List.of(), .9));
        assertEquals(Tonight.Moonlight.NONE, Tonight.moonlight(dark, List.of(new Tonight.Span(500, 2500)), .05));
    }

    @Test public void handlesTheFarNorth() {
        ZoneId oslo = ZoneId.of("Europe/Oslo");
        assertNull(Tonight.at(Instant.parse("2027-06-21T10:00:00Z"), oslo, 69.65, 18.96));
        Tonight polarNight = Tonight.at(Instant.parse("2026-12-21T12:00:00Z"), oslo, 69.65, 18.96);
        assertNotNull(polarNight);
        assertEquals(86400, polarNight.night.end() - polarNight.night.start(), 120);
    }
}
