package it.skynow.app.seismic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class QuakeWavesTest {
    @Test public void timesTheWaves() {
        // Close by, straight through the crust.
        assertEquals(Math.hypot(30, 10) / 6, QuakeWaves.first(30, 10), .01);
        // The usual rule: about 8 km for each second between the first and the second waves.
        assertEquals(100, 8 * (QuakeWaves.second(100, 10) - QuakeWaves.first(100, 10)), 8);
        // Standard travel-time tables give about 45 s at 300 km.
        assertEquals(45, QuakeWaves.first(300, 10), 3);
        // Right above a deep one: about 38 s from 300 km down.
        assertEquals(38, QuakeWaves.first(0, 300), 3);
    }

    @Test public void neverGoesBackwards() {
        for (double depth : new double[]{0, 10, 32.9, 33.1, 100}) {
            for (int km = 1; km < 1000; km++) {
                assertTrue(QuakeWaves.first(km, depth) >= QuakeWaves.first(km - 1, depth) - .01);
                assertTrue(QuakeWaves.second(km, depth) > QuakeWaves.first(km, depth));
            }
        }
    }

    @Test public void measuresTheEnergy() {
        assertEquals(15_000, QuakeWaves.tonnesOfTnt(6), 200);
        assertEquals(31.6, QuakeWaves.tonnesOfTnt(5) / QuakeWaves.tonnesOfTnt(4), .1);
    }
}
