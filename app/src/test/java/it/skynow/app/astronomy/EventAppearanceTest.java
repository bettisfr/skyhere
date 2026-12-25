package it.skynow.app.astronomy;

import static org.junit.Assert.*;

import java.time.Instant;
import org.junit.Test;

public class EventAppearanceTest {
    private static SkyEvents.Event find(String from, SkyEvents.Kind kind, String subject, double latitude, double longitude) {
        return SkyEvents.period(latitude, longitude, Instant.parse(from), false).stream()
                .filter(event -> event.kind() == kind && event.subject().equals(subject)).findFirst().orElseThrow();
    }

    private static EventAppearance appearance(SkyEvents.Event event, double latitude, double longitude) {
        return EventAppearance.of(event, event.bodies()[0], event.bodies()[1], latitude, longitude);
    }

    @Test public void directionsHaveTheZenithUpAndGrowingAzimuthOnTheRight() {
        assertEquals(-90, EventAppearance.direction(180, 30, 180, 40), 1e-6);
        assertEquals(90, EventAppearance.direction(180, 30, 180, 20), 1e-6);
        assertEquals(0, EventAppearance.direction(180, 0, 190, 0), 1e-6);
        assertEquals(180, Math.abs(EventAppearance.direction(5, 0, 355, 0)), 1e-6);
    }

    @Test public void eveningCrescentIsLitTowardsTheSunThatHasSet() {
        // After sunset in the south-west the Sun is below and to the right of the Moon.
        EventAppearance sky = appearance(find("2027-11-29T00:00:00Z", SkyEvents.Kind.CONJUNCTION, "Moon,Venus", 43.07, 12.55), 43.07, 12.55);
        assertTrue(sky.phase() < .15);
        assertTrue("" + sky.sun(), sky.sun() > 0 && sky.sun() < 90);
    }

    @Test public void southernMoonHasTheSouthPoleUp() {
        // The Moon culminates in the north there, with the celestial north pole below it.
        assertEquals(90, EventAppearance.direction(0, 50, 0, -34), 1e-6);
        EventAppearance sky = appearance(find("2027-11-29T00:00:00Z", SkyEvents.Kind.CONJUNCTION, "Moon,Venus", -33.9, 151.2), -33.9, 151.2);
        // An evening crescent in the west is lit from below, on the left.
        assertTrue("" + sky.sun(), sky.sun() > 90 && sky.sun() < 180);
    }

    @Test public void waxingMoonHidesWithItsDarkEdge() {
        EventAppearance sky = appearance(find("2030-03-01T00:00:00Z", SkyEvents.Kind.OCCULTATION, "Moon,Uranus", 43.07, 12.55), 43.07, 12.55);
        assertFalse(sky.leaving());
        assertTrue(Math.cos(Math.toRadians(sky.enters() - sky.sun())) < 0);
        assertTrue(Math.cos(Math.toRadians(sky.leaves() - sky.sun())) > 0);
    }

    @Test public void waningMoonHidesWithItsLitEdge() {
        EventAppearance sky = appearance(find("2031-01-10T00:00:00Z", SkyEvents.Kind.OCCULTATION, "Moon,Jupiter", 43.07, 12.55), 43.07, 12.55);
        assertTrue(Math.cos(Math.toRadians(sky.enters() - sky.sun())) > 0);
    }
}
