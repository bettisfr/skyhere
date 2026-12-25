package it.skynow.app.astronomy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.time.Instant;
import org.junit.Test;

public class BrightStarTest {
    private static final long EVENING = Instant.parse("2026-12-25T21:30:00Z").getEpochSecond();

    @Test public void thePoleStarMarksTheNorth() {
        SkyTrajectory.Point polaris = BrightStar.POLARIS.at(EVENING, 43.07, 12.55);
        assertEquals(43.07, polaris.elevation, 1);
        assertEquals(0, Math.sin(Math.toRadians(polaris.azimuth)), .03);
        assertTrue(polaris.azimuth < 2 || polaris.azimuth > 358);
    }

    @Test public void aStarMovesLikeThePlanetNextToIt() {
        // On 25 December 2026 the Moon is in Gemini, east of the meridian like Pollux.
        SkyTrajectory.Point pollux = BrightStar.POLLUX.at(EVENING, 43.07, 12.55);
        SkyTrajectory.Point moon = SkyTrajectory.positionAt(EVENING, 43.07, 12.55, true, null);
        assertEquals(moon.azimuth, pollux.azimuth, 20);
        assertEquals(moon.elevation, pollux.elevation, 15);
    }

    @Test public void starsAreListedByBrightness() {
        double last = -2;
        int unordered = 0;
        for (BrightStar star : BrightStar.values()) {
            if (star.magnitude < last) unordered++;
            last = star.magnitude;
        }
        assertEquals(0, unordered);
    }

    @Test public void theMilkyWayPassesThroughCygnusAndSagittarius() {
        double[] deneb = galactic(BrightStar.DENEB), regulus = galactic(BrightStar.REGULUS);
        assertEquals(84.3, deneb[0], .5);
        assertEquals(2, deneb[1], .5);
        assertEquals(48.9, regulus[1], .5);
        assertTrue(MilkyWay.light(deneb[0], deneb[1]) > .3);
        assertTrue(MilkyWay.light(regulus[0], regulus[1]) < .01);
    }

    private static double[] galactic(BrightStar star) {
        SkyTrajectory.Point at = star.at(EVENING, 43.07, 12.55);
        double azimuth = Math.toRadians(at.azimuth), elevation = Math.toRadians(at.elevation);
        double[] seen = BrightStar.rotate(MilkyWay.galaxy(EVENING, 43.07, 12.55), Math.cos(elevation) * Math.cos(azimuth),
                -Math.cos(elevation) * Math.sin(azimuth), Math.sin(elevation));
        return new double[]{Math.toDegrees(Math.atan2(seen[1], seen[0])), Math.toDegrees(Math.asin(seen[2]))};
    }
}
