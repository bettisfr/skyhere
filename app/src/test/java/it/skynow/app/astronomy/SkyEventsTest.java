package it.skynow.app.astronomy;

import static org.junit.Assert.*;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.Test;

public class SkyEventsTest {
    private static final Instant NOW = Instant.parse("2026-12-22T11:00:00Z");
    private static final double LATITUDE = 43.07, LONGITUDE = 12.55;

    private static List<SkyEvents.Event> events() {
        return SkyEvents.upcoming(LATITUDE, LONGITUDE, NOW);
    }

    private static SkyEvents.Event find(SkyEvents.Kind kind, String subject) {
        return events().stream().filter(event -> event.kind() == kind && event.subject().equals(subject))
                .findFirst().orElseThrow();
    }

    private static void near(String expected, Instant actual, int minutes) {
        long difference = Math.abs(Duration.between(Instant.parse(expected), actual).toMinutes());
        assertTrue(actual + " is not near " + expected, difference <= minutes);
    }

    @Test public void showerMaximaMatchTheImoCalendar() {
        near("2027-01-04T03:25:00Z", find(SkyEvents.Kind.SHOWER, "QUADRANTIDS").exact(), 20);
        near("2027-05-06T15:00:00Z", find(SkyEvents.Kind.SHOWER, "ETA_AQUARIIDS").exact(), 400);
        near("2027-10-09T07:00:00Z", find(SkyEvents.Kind.SHOWER, "DRACONIDS").exact(), 60);
        near("2027-11-18T06:00:00Z", find(SkyEvents.Kind.SHOWER, "LEONIDS").exact(), 60);
    }

    @Test public void moonlightLowersTheRating() {
        assertEquals(SkyEvents.Rating.GOOD, find(SkyEvents.Kind.SHOWER, "QUADRANTIDS").rating());
        SkyEvents.Event ursids = find(SkyEvents.Kind.SHOWER, "URSIDS");
        assertEquals(SkyEvents.Rating.POOR, ursids.rating());
        assertFalse(ursids.worthAlert());
    }

    @Test public void conjunctionIsShownWhenItCanBeSeen() {
        SkyEvents.Event event = events().stream().filter(e -> e.subject().equals("Moon,Jupiter")
                && e.exact().isAfter(Instant.parse("2027-01-20T00:00:00Z"))).findFirst().orElseThrow();
        near("2027-01-23T23:21:00Z", event.exact(), 5);
        near("2027-01-23T22:10:00Z", event.best(), 20);
        assertEquals(1.7, event.value(), .1);
        assertTrue(event.worthAlert());
    }

    @Test public void eventsLostInTwilightAreLeftOut() {
        assertTrue(events().stream().noneMatch(e -> e.subject().equals("Mercury,Saturn")
                && e.exact().isBefore(Instant.parse("2027-05-01T00:00:00Z"))));
    }

    @Test public void oppositionsAndElongations() {
        near("2027-02-11T00:17:00Z", find(SkyEvents.Kind.OPPOSITION, "Jupiter").exact(), 5);
        near("2027-02-19T15:44:00Z", find(SkyEvents.Kind.OPPOSITION, "Mars").exact(), 5);
        assertEquals(47, find(SkyEvents.Kind.ELONGATION, "Venus").value(), .1);
    }

    @Test public void quadraturesAreAtRightAnglesToTheSun() {
        SkyEvents.Event saturn = find(SkyEvents.Kind.QUADRATURE_EAST, "Saturn");
        assertTrue(saturn.exact().isAfter(Instant.parse("2026-12-28T00:00:00Z")));
        assertTrue(saturn.exact().isBefore(Instant.parse("2026-12-31T00:00:00Z")));
        assertEquals(90, saturn.value(), .001);
        assertEquals(90, find(SkyEvents.Kind.QUADRATURE_WEST, "Jupiter").value(), .001);
        assertTrue(events().stream().noneMatch(e -> (e.kind() == SkyEvents.Kind.QUADRATURE_EAST
                || e.kind() == SkyEvents.Kind.QUADRATURE_WEST)
                && (e.subject().equals("Mercury") || e.subject().equals("Venus"))));
    }

    @Test public void brightnessPeaksMatchTheVisiblePlanetaryMaxima() {
        near("2027-02-10T21:00:49Z", find(SkyEvents.Kind.BRIGHTNESS, "Jupiter").exact(), 1);
        near("2027-02-19T16:23:42Z", find(SkyEvents.Kind.BRIGHTNESS, "Mars").exact(), 1);
        assertEquals(-2.56, find(SkyEvents.Kind.BRIGHTNESS, "Jupiter").value(), .01);
        assertTrue(events().stream().noneMatch(e -> e.kind() == SkyEvents.Kind.BRIGHTNESS
                && e.subject().equals("Venus")));
        assertTrue(events().stream().noneMatch(e -> e.kind() == SkyEvents.Kind.BRIGHTNESS
                && e.subject().equals("Mercury")));
        // Geocentric apparent magnitude from JPL Horizons, 2027-11-11 00:00 UTC.
        assertEquals(-.786, SkyEvents.apparentMagnitude(io.github.cosinekitty.astronomy.Body.Mercury,
                new io.github.cosinekitty.astronomy.Time(2027, 11, 11, 0, 0, 0)), .005);
        SkyEvents.Event venus = SkyEvents.period(LATITUDE, LONGITUDE, NOW.plus(Duration.ofDays(365)), false)
                .stream().filter(e -> e.kind() == SkyEvents.Kind.BRIGHTNESS && e.subject().equals("Venus"))
                .findFirst().orElseThrow();
        near("2028-04-27T17:52:12Z", venus.exact(), 1);
        assertEquals(-4.735, venus.value(), .001);
    }

    @Test public void listIsSortedAndEachMomentIsInItsNight() {
        Instant previous = NOW.minusSeconds(86_400);
        for (SkyEvents.Event event : events()) {
            assertFalse(event.best().isBefore(previous));
            assertFalse(event.best().isBefore(event.start()));
            assertTrue(event.best().isBefore(event.end()));
            assertTrue(event.altitude() >= 5);
            previous = event.best();
        }
    }

    @Test public void successivePeriodsContinueIntoTheFuture() {
        Instant boundary = NOW.plus(Duration.ofDays(SkyEvents.DAYS));
        List<SkyEvents.Event> first = SkyEvents.period(LATITUDE, LONGITUDE, NOW, true);
        List<SkyEvents.Event> later = SkyEvents.period(LATITUDE, LONGITUDE, boundary, false);
        assertTrue(first.stream().allMatch(event -> event.best().isBefore(boundary)));
        assertTrue(later.stream().allMatch(event -> !event.best().isBefore(boundary)));
        assertTrue(later.stream().anyMatch(event -> event.kind() == SkyEvents.Kind.OCCULTATION
                && event.bodies()[1].equals("Venus")));
        assertTrue(later.stream().anyMatch(event -> event.kind() == SkyEvents.Kind.SHOWER
                && event.subject().equals("QUADRANTIDS")));
    }

    /** Alerts recognise an event already shown by its best moment, so it must not depend on the day of the search. */
    @Test public void timesDoNotDependOnTheDayOfTheSearch() {
        SkyEvents.Event shower = find(SkyEvents.Kind.SHOWER, "QUADRANTIDS");
        SkyEvents.Event opposition = find(SkyEvents.Kind.OPPOSITION, "Jupiter");
        List<SkyEvents.Event> later = SkyEvents.upcoming(LATITUDE, LONGITUDE, NOW.plusSeconds(5 * 86_400));
        assertTrue(later.stream().anyMatch(e -> e.subject().equals("QUADRANTIDS") && e.best().equals(shower.best())));
        assertTrue(later.stream().anyMatch(e -> e.kind() == SkyEvents.Kind.OPPOSITION
                && e.subject().equals("Jupiter") && e.best().equals(opposition.best())));
    }

    @Test public void worksNearThePole() {
        assertNotNull(SkyEvents.upcoming(78.2, 15.6, NOW));
    }

    private static SkyEvents.Event occultation(String now, String subject) {
        return SkyEvents.upcoming(LATITUDE, LONGITUDE, Instant.parse(now)).stream()
                .filter(e -> e.kind() == SkyEvents.Kind.OCCULTATION && e.subject().equals(subject)).findFirst().orElseThrow();
    }

    /** Checked against a separate calculation with the Python edition of Astronomy Engine. */
    @Test public void moonCoversPlanetsAndStars() {
        SkyEvents.Event jupiter = occultation("2030-12-01T00:00:00Z", "Moon,Jupiter");
        near("2031-01-20T05:49:00Z", jupiter.exact(), 15);
        assertTrue(jupiter.start().isBefore(jupiter.exact()) && jupiter.end().isAfter(jupiter.exact()));
        assertTrue(Duration.between(jupiter.start(), jupiter.end()).toMinutes() < 100);
        near("2032-03-01T04:11:00Z", occultation("2032-01-01T00:00:00Z", "Moon,Spica").exact(), 15);
        SkyEvents.Event venus = occultation("2028-01-01T00:00:00Z", "Moon,Venus");
        near("2028-05-25T04:45:00Z", venus.exact(), 15);
        assertEquals(SkyEvents.Rating.POOR, venus.rating());
    }

    @Test public void occultationReplacesTheConjunction() {
        assertTrue(SkyEvents.upcoming(LATITUDE, LONGITUDE, Instant.parse("2030-12-01T00:00:00Z")).stream()
                .noneMatch(e -> e.kind() == SkyEvents.Kind.CONJUNCTION && e.subject().equals("Moon,Jupiter")
                        && Math.abs(Duration.between(Instant.parse("2031-01-20T06:00:00Z"), e.exact()).toHours()) < 24));
    }

    @Test public void chartPathMatchesTheListedDirection() {
        for (SkyEvents.Event event : events()) {
            SkyEventPath path = SkyEventPath.of(event, LATITUDE, LONGITUDE);
            assertEquals(event.subject(), event.azimuth(), path.best.azimuth, .01);
            assertEquals(event.start().getEpochSecond(), path.start.time);
            assertEquals(event.end().getEpochSecond(), path.end.time);
            assertEquals(event.bodies().length > 1 || event.kind() == SkyEvents.Kind.SHOWER, path.companion != null);
            assertNull(path.during(path.end.time + 1));
        }
    }
}
