package it.skynow.app.weather;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class UpperAirTest {
    @Test public void seaLevelPressureMatchesTheForecastModel() {
        // Open-Meteo for Bastia Umbra, 24 December 2026 at 10:00.
        assertEquals(1024.8, UpperAir.seaLevelPressure(999.7, 5.5, 203), .3);
        assertEquals(1013.25, UpperAir.seaLevelPressure(1013.25, 15, 0), 1e-9);
        // The standard atmosphere at 2000 m.
        assertEquals(1013.25, UpperAir.seaLevelPressure(794.95, 2, 2000), .5);
    }

    @Test public void temperatureFollowsTheFreezingLevel() {
        assertEquals(5.5, UpperAir.temperatureAt(203, 5.5, 203, 2070), 1e-9);
        assertEquals(0, UpperAir.temperatureAt(2070, 5.5, 203, 2070), 1e-9);
        assertEquals(3.2, UpperAir.temperatureAt(1000, 5.5, 203, 2070), .1);
        assertEquals(-6.5, UpperAir.temperatureAt(3070, 5.5, 203, 2070), 1e-9);
    }

    @Test public void coldOrUnknownAirCoolsAtTheUsualRate() {
        assertEquals(-8.5, UpperAir.temperatureAt(1000, -2, 0, 0), 1e-9);
        assertEquals(-5.5, UpperAir.temperatureAt(1000, 1, 0, 150), 1e-9);
        assertEquals(8.5, UpperAir.temperatureAt(1000, 15, 0, Double.NaN), 1e-9);
    }

    @Test public void warmAirHoldsMoreVapour() {
        assertEquals(17.3, UpperAir.vapourLimit(20), .1);
        assertEquals(4.85, UpperAir.vapourLimit(0), .05);
        assertEquals(30.4, UpperAir.vapourLimit(30), .2);
    }
}
