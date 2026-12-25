package it.skynow.app.astronomy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.junit.Test;

public class SkyTodayTest {
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    private static SkyToday at(String time, double latitude) {
        Instant now = LocalDateTime.parse(time).atZone(ROME).toInstant();
        return SkyToday.at(now, ROME, latitude, 12.55);
    }

    @Test public void keptWhileTheDayAndTheNightLast() {
        SkyToday morning = at("2026-12-25T09:00", 43.07);
        assertSame(morning, at("2026-12-25T23:59", 43.07));
    }

    @Test public void workedOutAgainAfterSunriseMidnightAndForAnotherPlace() {
        SkyToday early = at("2026-12-25T05:00", 43.07);
        SkyToday morning = at("2026-12-25T09:00", 43.07);
        assertNotSame(early, morning);
        assertEquals(early.day.span, morning.day.span);
        assertNotSame(early.tonight.night, morning.tonight.night);
        SkyToday next = at("2026-12-26T00:00", 43.07);
        assertNotSame(morning, next);
        assertEquals(morning.day.span.end(), next.day.span.start());
        assertEquals(morning.tonight.night, next.tonight.night);
        assertNotSame(next, at("2026-12-26T00:00", 45));
    }

    @Test public void windowsAreThoseOfThePlanets() {
        SkyToday today = at("2026-12-25T09:00", 43.07);
        for (Planets.Body body : Planets.Body.values()) {
            java.util.List<Planets.Window> expected = Planets.windows(body, java.time.LocalDate.of(2026, 12, 25), ROME, 43.07, 12.55);
            assertEquals(expected.size(), today.day.windows.get(body).size());
            for (int i = 0; i < expected.size(); i++) {
                assertEquals(expected.get(i).start, today.day.windows.get(body).get(i).start);
                assertEquals(expected.get(i).end, today.day.windows.get(body).get(i).end);
            }
        }
    }
}
