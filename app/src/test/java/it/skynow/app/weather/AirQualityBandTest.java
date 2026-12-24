package it.skynow.app.weather;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AirQualityBandTest {
    @Test public void indexesMatchOpenMeteo() {
        // Open-Meteo for Bastia Umbra, 24 December 2026 at 10:00.
        assertEquals(37, AirQualityBand.indexOf("pm2_5", 13.6), .5);
        assertEquals(20, AirQualityBand.indexOf("pm10", 15.6), .5);
        assertEquals(14, AirQualityBand.indexOf("ozone", 41), .5);
        assertEquals(19, AirQualityBand.indexOf("nitrogen_dioxide", 9.6), .5);
        assertEquals(1, AirQualityBand.indexOf("sulphur_dioxide", .5), .5);
    }

    @Test public void bandsEndAtTheirThresholds() {
        assertEquals(AirQualityBand.GOOD, AirQualityBand.forConcentration("pm2_5", 0));
        assertEquals(AirQualityBand.FAIR, AirQualityBand.forConcentration("pm2_5", 15));
        assertEquals(AirQualityBand.MODERATE, AirQualityBand.forConcentration("pm2_5", 15.1));
        assertEquals(AirQualityBand.VERY_POOR, AirQualityBand.forConcentration("ozone", 180));
        assertEquals(AirQualityBand.EXTREME, AirQualityBand.forConcentration("ozone", 181));
        assertNull(AirQualityBand.forConcentration("pm10", Double.NaN));
        assertNull(AirQualityBand.forConcentration("pm10", -1));
        assertTrue(Double.isNaN(AirQualityBand.indexOf("unknown", 3)));
    }
}
