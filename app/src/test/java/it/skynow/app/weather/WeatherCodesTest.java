package it.skynow.app.weather;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import it.skynow.app.R;
import org.junit.Test;

public class WeatherCodesTest {
    /** Every WMO code that Open-Meteo documents. */
    private static final int[] CODES = {0, 1, 2, 3, 45, 48, 51, 53, 55, 56, 57, 61, 63, 65, 66, 67,
            71, 73, 75, 77, 80, 81, 82, 85, 86, 95, 96, 99};

    @Test public void everyCodeHasADescription() {
        for (int code : CODES) {
            assertNotEquals("Code " + code, R.string.conditions_unavailable, WeatherCodes.descriptionRes(code));
        }
        assertEquals(R.string.conditions_unavailable, WeatherCodes.descriptionRes(42));
    }

    @Test public void everyCodeIsDrawnByTheApp() {
        for (int code : CODES) {
            for (boolean night : new boolean[] {false, true}) {
                String symbol = WeatherCodes.symbol(code, night);
                assertEquals("Code " + code, 1, symbol.length());
                int filled = WeatherCodes.glyphDrawable(symbol.charAt(0), false);
                int outline = WeatherCodes.glyphDrawable(symbol.charAt(0), true);
                assertNotEquals("Code " + code, 0, filled);
                assertNotEquals("Code " + code, 0, outline);
                assertNotEquals("Code " + code, filled, outline);
            }
        }
    }

    @Test public void everyCodeHasItsOwnIcon() {
        java.util.Set<String> symbols = new java.util.HashSet<>();
        for (int code : CODES) symbols.add(WeatherCodes.symbol(code, false));
        assertEquals(CODES.length, symbols.size());
    }

    @Test public void ordinaryCharactersHaveNoDrawable() {
        assertEquals(0, WeatherCodes.glyphDrawable('A', false));
        assertEquals(0, WeatherCodes.glyphDrawable('\uE024', true));
    }

    @Test public void dayAndNightVariants() {
        for (int code : new int[] {0, 1, 2, 80, 81, 82, 85, 86}) {
            assertNotEquals("Code " + code, WeatherCodes.symbol(code, false), WeatherCodes.symbol(code, true));
        }
        assertEquals(WeatherCodes.symbol(61, false), WeatherCodes.symbol(61, true));
    }
}
