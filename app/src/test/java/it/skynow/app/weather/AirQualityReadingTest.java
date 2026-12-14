package it.skynow.app.weather;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

public class AirQualityReadingTest {
    @Test
    public void allZerosAreNoReading() throws Exception {
        assertFalse(OpenMeteo.hasAirQualityReading(new JSONObject("{\"european_aqi\":0,\"pm2_5\":0.0,\"pm10\":0.0,"
                + "\"ozone\":0.0,\"nitrogen_dioxide\":0.0,\"sulphur_dioxide\":0.0}")));
        assertFalse(OpenMeteo.hasAirQualityReading(new JSONObject("{\"european_aqi\":null}")));
    }

    @Test
    public void anyValueIsAReading() throws Exception {
        assertTrue(OpenMeteo.hasAirQualityReading(new JSONObject("{\"european_aqi\":0,\"pm2_5\":0.0,\"ozone\":44.0}")));
    }
}
