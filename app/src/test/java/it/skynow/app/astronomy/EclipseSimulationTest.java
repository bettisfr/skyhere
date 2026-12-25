package it.skynow.app.astronomy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import io.github.cosinekitty.astronomy.Aberration;
import io.github.cosinekitty.astronomy.Astronomy;
import io.github.cosinekitty.astronomy.Body;
import io.github.cosinekitty.astronomy.EquatorEpoch;
import io.github.cosinekitty.astronomy.Equatorial;
import io.github.cosinekitty.astronomy.Observer;
import io.github.cosinekitty.astronomy.Refraction;
import io.github.cosinekitty.astronomy.Time;
import io.github.cosinekitty.astronomy.Topocentric;
import it.skynow.app.astronomy.EclipseSimulation.Moment;
import it.skynow.app.astronomy.EclipseSimulation.Phase;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.json.JSONArray;
import org.junit.Test;

public class EclipseSimulationTest {
    private static SolarEclipses.Elements elements(String date) throws Exception {
        int hour = 0;
        for (String line : Files.readAllLines(Path.of("src/main/assets/solar-eclipse-epochs.txt"))) {
            if (line.startsWith(date)) hour = Integer.parseInt(line.split(" ")[1]);
        }
        for (String line : Files.readAllLines(Path.of("src/main/assets/radar/eclipse-elements.js"))) {
            if (line.startsWith("    \"" + date)) {
                return new SolarEclipses.Elements(LocalDate.parse(date), hour,
                        new JSONArray(line.substring(line.indexOf('['), line.lastIndexOf(']') + 1)));
            }
        }
        throw new AssertionError(date);
    }

    private static EclipseSimulation solar(String date, double latitude, double longitude) throws Exception {
        SolarEclipses.Elements elements = elements(date);
        return EclipseSimulation.solar(elements.at(latitude, longitude), elements, latitude, longitude);
    }

    /** The Moon must be where an independent calculation of both bodies puts it, on the correct side. */
    private static void assertMoonPlaced(EclipseSimulation eclipse, double latitude, double longitude) {
        Observer observer = new Observer(latitude, longitude, 0);
        for (int i = 0; i <= 10; i++) {
            EclipseSimulation.Frame frame = eclipse.at(eclipse.start + (eclipse.end - eclipse.start) * i / 10);
            Time time = Time.fromMillisecondsSince1970(frame.time() * 1000);
            Topocentric sun = horizontal(Body.Sun, time, observer), moon = horizontal(Body.Moon, time, observer);
            double right = Math.IEEEremainder(moon.getAzimuth() - sun.getAzimuth(), 360) * Math.cos(Math.toRadians(sun.getAltitude()));
            assertEquals("right at " + i, right / frame.degrees(), frame.x(), .03);
            assertEquals("up at " + i, (moon.getAltitude() - sun.getAltitude()) / frame.degrees(), frame.y(), .03);
        }
    }

    private static Topocentric horizontal(Body body, Time time, Observer observer) {
        Equatorial position = Astronomy.equator(body, time, observer, EquatorEpoch.OfDate, Aberration.Corrected);
        return Astronomy.horizon(time, observer, position.getRa(), position.getDec(), Refraction.None);
    }

    @Test public void partialSolarEclipseInItaly() throws Exception {
        EclipseSimulation eclipse = solar("2027-08-02", 43.07, 12.55);
        assertMoonPlaced(eclipse, 43.07, 12.55);
        assertEquals(3, eclipse.moments.size());
        assertEquals(Phase.PARTIAL, eclipse.at(eclipse.maximum).phase());
        assertTrue(eclipse.at(eclipse.start).covered() < .1);
    }

    @Test public void totalSolarEclipseAtLuxor() throws Exception {
        SolarEclipses.Elements elements = elements("2027-08-02");
        EclipseCatalog.Event event = elements.at(25.69, 32.64);
        EclipseSimulation eclipse = EclipseSimulation.solar(event, elements, 25.69, 32.64);
        assertMoonPlaced(eclipse, 25.69, 32.64);
        List<Moment> moments = eclipse.moments;
        assertEquals(5, moments.size());
        assertEquals(Phase.TOTAL, moments.get(1).to());
        assertEquals(eclipse.maximum, moments.get(2).time());
        assertEquals(event.totalitySeconds, moments.get(3).time() - moments.get(1).time(), 1.0);
        assertEquals(100, eclipse.at(eclipse.maximum).covered(), .001);
    }

    @Test public void annularSolarEclipseInTheSouth() throws Exception {
        // Near the point of greatest eclipse in Uruguay.
        EclipseSimulation eclipse = solar("2027-02-06", -31.3, -48.5);
        assertMoonPlaced(eclipse, -31.3, -48.5);
        assertEquals(Phase.ANNULAR, eclipse.at(eclipse.maximum).phase());
    }

    private static EclipseSimulation lunar(String start, String maximum, String end, double latitude, double longitude) {
        return EclipseSimulation.lunar(new EclipseCatalog.Event("Lunar", second(start), second(maximum), second(end), false,
                true, false, false, 0, 0, 0, 0, 0, 0, LocalDate.parse(start.substring(0, 10)), List.of()), latitude, longitude);
    }

    private static long second(String time) {
        return Instant.parse(time + "Z").getEpochSecond();
    }

    @Test public void partialLunarEclipseMatchesTheCatalog() {
        // Contacts of the NASA catalog in assets/lunar-eclipse-contacts.json.
        EclipseSimulation eclipse = lunar("2028-01-12T02:07:43", "2028-01-12T04:13:04", "2028-01-12T06:18:25", 43.07, 12.55);
        assertEquals(5, eclipse.moments.size());
        assertEquals(Phase.PARTIAL, eclipse.moments.get(1).to());
        assertEquals(second("2028-01-12T03:45:04"), eclipse.moments.get(1).time(), 60.0);
        assertEquals(second("2028-01-12T04:41:04"), eclipse.moments.get(3).time(), 60.0);
        // The shadow is closest at the maximum, and the Moon just touches the penumbra at both ends.
        double closest = eclipse.at(eclipse.maximum).distance();
        assertTrue(closest <= eclipse.at(eclipse.maximum - 600).distance() && closest <= eclipse.at(eclipse.maximum + 600).distance());
        for (long time : new long[] {eclipse.start, eclipse.end}) {
            assertEquals(eclipse.at(time).penumbra() + 1, eclipse.at(time).distance(), .05);
        }
    }

    /** Times published by timeanddate.com for 43°03'24.4"N 12°33'52.9"E. */
    @Test public void solarTimesMatchPublishedOnes() throws Exception {
        EclipseCatalog.Event event = elements("2027-08-02").at(43.05678, 12.56469);
        assertEquals(second("2027-08-02T08:03:19"), event.start.getEpochSecond(), 3.0);
        assertEquals(second("2027-08-02T09:12:45"), event.maximum.getEpochSecond(), 3.0);
        assertEquals(second("2027-08-02T10:25:26"), event.end.getEpochSecond(), 3.0);
        assertEquals(69.76, event.obscuration, .1);
    }

    /** From where the Sun is highest the planet must lie as in the catalog, which comes from another ephemeris. */
    @Test public void transitsMatchTheCatalog() {
        int checked = 0;
        for (TransitCatalog.Event event : TransitCatalog.upcoming(0, 0, Instant.parse("2026-01-01T00:00:00Z"))) {
            TransitCatalog.Transit transit = event.transit;
            if (transit.date.getYear() > 2130) continue;
            long greatest = transit.greatest.getEpochSecond();
            for (int longitude = -180; longitude < 180; longitude++) {
                if (!transit.aboveHorizon(greatest, 0, longitude) || transit.aboveHorizon(greatest, 0, longitude - 90)
                        || !transit.aboveHorizon(greatest, 0, longitude - 89)) continue;
                TransitCatalog.Event whole = new TransitCatalog.Event(transit, transit.start, transit.end);
                EclipseSimulation simulation = EclipseSimulation.transit(whole, 50, longitude);
                // The catalog gives minutes; the place moves the contacts by a few more, most for Venus.
                double tolerance = transit.planet.equals("Venus") ? 600 : 180;
                assertEquals(transit.date + " start", transit.start.getEpochSecond(), simulation.start, tolerance);
                assertEquals(transit.date + " end", transit.end.getEpochSecond(), simulation.end, tolerance);
                TransitCatalog.DiskPosition expected = transit.diskPosition(transit.greatest, transit.greatest);
                EclipseSimulation.Frame frame = simulation.at(greatest);
                assertEquals(transit.date + " x", expected.x, frame.x(), .05);
                assertEquals(transit.date + " y", -expected.y, frame.y(), .05);
                assertEquals(transit.date.toString(), 5, simulation.moments.size());
                checked++;
                break;
            }
        }
        assertTrue("checked " + checked, checked >= 5);
    }

    @Test public void transitContactsOf2032FromItaly() {
        TransitCatalog.Event event = TransitCatalog.atDate(LocalDate.of(2032, 11, 13), 43.07, 12.55);
        EclipseSimulation simulation = EclipseSimulation.transit(event, 43.07, 12.55);
        StringBuilder phases = new StringBuilder();
        for (Moment moment : simulation.moments) phases.append(moment.to()).append(' ');
        assertEquals("PARTIAL ANNULAR null PARTIAL NONE ", phases.toString());
        assertTrue(simulation.touches(simulation.start) && simulation.touches(simulation.end));
        assertEquals(second("2032-11-13T08:54:00"), simulation.maximum, 120.0);
    }

    /** The card and the simulation must agree on every lunar eclipse, also when the Moon rises or sets during it. */
    @Test public void lunarCatalogGivesTheSameCoverage() throws Exception {
        org.json.JSONArray rows = new org.json.JSONObject(
                new String(Files.readAllBytes(Path.of("src/main/assets/lunar-eclipse-contacts.json")), java.nio.charset.StandardCharsets.UTF_8)).getJSONArray("events");
        int cut = 0;
        for (int i = 0; i < rows.length(); i++) {
            EclipseCatalog.Event event = EclipseCatalog.visibleEvent(rows.getJSONObject(i), true, 43.07, 12.55);
            if (event == null || event.penumbral) continue;
            if (event.estimatedPeak) cut++;
            double covered = EclipseSimulation.lunar(event, 43.07, 12.55).at(event.maximum.getEpochSecond()).covered();
            assertEquals(event.maximum.toString(), covered, event.obscuration, .3);
        }
        assertTrue(cut > 5);
    }

    /** Read from timeanddate.com's animation of 6 July 2028 at 18:19 UTC, drawn from the equator under the Moon. */
    @Test public void lunarShadowMatchesPublishedAnimation() {
        EclipseSimulation.Frame frame = lunar("2028-07-06T15:44:30", "2028-07-06T18:19:48", "2028-07-06T20:55:06", 0, 86.4)
                .at(second("2028-07-06T18:19:48"));
        assertEquals(.62, frame.x(), .1);
        assertEquals(2.82, frame.y(), .1);
        assertEquals(.39, (frame.radius() + 1 - frame.distance()) / 2, .01);
    }

    @Test public void totalLunarEclipseHasEachMomentOnce() {
        EclipseSimulation eclipse = lunar("2028-12-31T14:04:00", "2028-12-31T16:52:06", "2028-12-31T19:40:12", 43.07, 12.55);
        String[] times = {"14:04:00", "15:07:42", "16:16:27", "16:52:06", "17:27:45", "18:36:30", "19:40:12"};
        assertEquals(times.length, eclipse.moments.size());
        for (int i = 0; i < times.length; i++) {
            assertEquals(times[i], second("2028-12-31T" + times[i]), eclipse.moments.get(i).time(), 60.0);
        }
    }

    /** The shadow must lie where the antisolar point is in the observer's sky, seen from Earth's centre. */
    @Test public void earthShadowIsOnTheCorrectSide() {
        for (double latitude : new double[] {43.07, -33.9}) {
            EclipseSimulation eclipse = lunar("2028-12-31T14:03:00", "2028-12-31T16:52:00", "2028-12-31T19:40:00", latitude, 12.55);
            Observer observer = new Observer(latitude, 12.55, 0);
            for (long time = eclipse.start; time <= eclipse.end; time += 1800) {
                Time at = Time.fromMillisecondsSince1970(time * 1000);
                var turn = Astronomy.rotationEqjHor(at, observer);
                var moon = turn.rotate(Astronomy.geoVector(Body.Moon, at, Aberration.Corrected));
                var sun = turn.rotate(Astronomy.geoVector(Body.Sun, at, Aberration.Corrected));
                EclipseSimulation.Frame frame = eclipse.at(time);
                // Axes: north, west and up. Project the antisolar direction on the plane facing the Moon.
                double flat = Math.hypot(moon.getX(), moon.getY());
                double north = moon.getX() / flat, west = moon.getY() / flat;
                double sine = moon.getZ() / moon.length(), cosine = flat / moon.length();
                double right = -(sun.getX() * west - sun.getY() * north) / sun.length();
                double up = -(sun.getZ() * cosine - (sun.getX() * north + sun.getY() * west) * sine) / sun.length();
                assertEquals(Math.toDegrees(right) / frame.degrees(), frame.x(), .02);
                assertEquals(Math.toDegrees(up) / frame.degrees(), frame.y(), .02);
            }
        }
    }
}
