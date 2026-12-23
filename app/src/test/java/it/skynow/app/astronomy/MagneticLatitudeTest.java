package it.skynow.app.astronomy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Test;

public class MagneticLatitudeTest {
    @Test public void matchesKnownPlaces() throws Exception {
        MagneticLatitude table = MagneticLatitude.read(Files.newBufferedReader(Path.of("src/main/assets/magnetic-latitude.txt")));
        // Traced directly through the same model.
        assertEquals(37.6, table.at(43.07, 12.55), .3);
        assertEquals(56.9, table.at(59.9, 10.7), .3);
        assertEquals(67.1, table.at(69.65, 18.96), .3);
        assertEquals(-53.4, table.at(-42.9, 147.3), .5);
        assertEquals(table.at(60, 179.99), table.at(60, -179.99), .05);
    }

    @Test public void readsTheKpNeeded() {
        assertEquals(0, MagneticLatitude.kpNeeded(67.1, true));
        assertEquals(5, MagneticLatitude.kpNeeded(56.9, true));
        assertEquals(1, MagneticLatitude.kpNeeded(-56.9, false));
        // Central Italy: seen low and red on 5 November 2023, when Kp reached 7+, but never overhead.
        assertEquals(7, MagneticLatitude.kpNeeded(37.6, false));
        assertTrue(MagneticLatitude.kpNeeded(37.6, true) > 9);
        assertTrue(MagneticLatitude.kpNeeded(25, false) > 9);
        for (double at = 0; at < 80; at += .5) {
            assertTrue(MagneticLatitude.kpNeeded(at + .5, false) <= MagneticLatitude.kpNeeded(at, false));
        }
    }
}
