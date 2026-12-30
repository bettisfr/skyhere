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

    @Test public void starsComeOutAfterCivilTwilight() {
        Tonight tonight = at("2026-12-25T14:00:00Z");
        assertTrue(!tonight.starsOut(tonight.night.start()) && !tonight.starsOut(tonight.night.start() + 20 * 60));
        assertTrue(tonight.starsOut(tonight.night.start() + 40 * 60));
    }

    @Test public void splitsTheDayAtMidnight() {
        SkyDay day = new SkyDay(java.time.LocalDate.of(2026, 12, 25), ROME, 43.07, 12.55);
        assertEquals(86400, day.span.end() - day.span.start());
        assertEquals(1, day.sun.size());
        assertEquals(at("2026-12-25T10:00:00Z").day.start(), day.sun.get(0).start(), 300);
        // The Moon sets in the morning and rises again in the evening.
        assertEquals(2, day.moon.size());
        assertEquals(day.span.start(), day.moon.get(0).start());
        assertEquals(day.span.end(), day.moon.get(1).end());
        assertEquals(2, day.planets.get(Planets.Body.JUPITER).size());
        SkyDay summer = new SkyDay(java.time.LocalDate.of(2027, 6, 21), ZoneId.of("Europe/Oslo"), 69.65, 18.96);
        assertEquals(List.of(summer.span), summer.sun);
    }

    @Test public void followsTheMoonAndPlanetsOfANight() {
        Tonight tonight = at("2026-12-25T21:30:00Z");
        long second = Instant.parse("2026-12-25T21:30:00Z").getEpochSecond();
        for (NightObject object : NightObject.of(tonight, tonight.day, tonight.moon)) {
            object.moveTo(second);
            if (object.body.equals("Venus")) assertTrue(object.current() == null && object.next().start() > second);
            if (object.body.equals("Jupiter")) assertTrue(object.current() != null && object.climbsTo().elevation > 50);
            if (object.body.equals("Saturn")) assertTrue(object.current() != null && object.climbsTo() == null);
        }
    }

    @Test public void showsTheSunByDay() {
        Tonight tonight = at("2026-12-25T10:00:00Z");
        long noon = Instant.parse("2026-12-25T10:00:00Z").getEpochSecond();
        assertEquals(tonight.night.start(), tonight.day.end());
        assertEquals(9.1 * 3600, tonight.day.end() - tonight.day.start(), 900);
        for (NightObject object : NightObject.of(tonight, tonight.day, tonight.moonFromDay)) {
            object.moveTo(noon);
            // A nearly full Moon is still below the horizon in the morning.
            assertEquals(object.body, object.isSun(), object.current() != null);
            object.moveTo(tonight.night.start() + 3 * 3600);
            if (object.isSun()) assertTrue(object.current() == null && object.next() == null);
            if (object.isMoon()) assertNotNull(object.current());
        }
    }
}
