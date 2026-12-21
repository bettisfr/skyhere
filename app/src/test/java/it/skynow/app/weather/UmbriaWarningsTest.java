package it.skynow.app.weather;

import static org.junit.Assert.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public class UmbriaWarningsTest {
    private static JSONObject area(String code, String hydrogeological) throws Exception {
        return new JSONObject().put("area", code).put("eventi", "idraulica:green,idrogeologica:"
                + hydrogeological + ",temporali:green,vento:green,neve:green,ghiaccio-pioggia-gela:green");
    }

    @Test public void showsOnlyLocalHazardsAndUsesItalianMidnight() throws Exception {
        JSONArray data = new JSONArray().put(area("C", "yellow")).put(area("D", "red"));
        List<WeatherWarning> warnings = UmbriaWarnings.parse(data, Set.of("C"), LocalDate.of(2026, 12, 21), false);
        assertEquals(1, warnings.size());
        WeatherWarning warning = warnings.get(0);
        assertEquals("Yellow Hydrogeological Risk Warning", warning.event);
        assertEquals("Chiascio-Topino", warning.area);
        assertEquals(Instant.parse("2026-12-20T23:00:00Z"), warning.start);
        assertEquals(Instant.parse("2026-12-21T23:00:00Z"), warning.expires);
    }

    @Test public void municipalityWithTwoZonesShowsHighestSeverity() throws Exception {
        JSONArray data = new JSONArray().put(area("A", "yellow")).put(area("E", "orange"));
        List<WeatherWarning> warnings = UmbriaWarnings.parse(data, Set.of("A", "E"), LocalDate.of(2026, 7, 1), false);
        assertEquals(1, warnings.size());
        assertEquals("Orange Hydrogeological Risk Warning", warnings.get(0).event);
        assertEquals("Trasimeno-Nestore", warnings.get(0).area);
        assertEquals(Instant.parse("2026-07-01T22:00:00Z"), warnings.get(0).expires);
    }

    @Test public void missingTomorrowAndGreenAreValidEmptyForecasts() throws Exception {
        LocalDate date = LocalDate.of(2026, 12, 22);
        assertTrue(UmbriaWarnings.parse(new JSONArray(), Set.of("C"), date, true).isEmpty());
        assertTrue(UmbriaWarnings.parse(new JSONArray().put(area("C", "green")), Set.of("C"), date, false).isEmpty());
    }

    @Test(expected = java.io.IOException.class) public void missingTodayIsUnavailable() throws Exception {
        UmbriaWarnings.parse(new JSONArray(), Set.of("C"), LocalDate.of(2026, 12, 21), false);
    }

    @Test public void coordinatesSelectMunicipalityAndBothAssignedZones() throws Exception {
        JSONArray features = new JSONArray("[{\"properties\":{\"NOME_1\":\"A\",\"XNOME_1\":\"E\"},"
                + "\"geometry\":{\"type\":\"Polygon\",\"coordinates\":[[[12,43],[13,43],[13,44],[12,44],[12,43]]]}}]");
        assertEquals(Set.of("A", "E"), UmbriaWarnings.zonesAt(features, 43.5, 12.5));
        assertTrue(UmbriaWarnings.zonesAt(features, 42, 12.5).isEmpty());
    }
}
