package it.skynow.app.weather;

import it.skynow.app.net.HttpText;
import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/** Forecasts and municipal boundaries used by the regional Civil Protection map. */
public final class UmbriaWarnings {
    public static final String PORTAL = "https://cfumbria.regione.umbria.it/";
    private static final String API = PORTAL + "o/api/allerta/get-stato-allerta";
    private static final String MUNICIPALITIES = PORTAL + "o/allerta-frontend-js/js/am.data.comuni-new.js?v=1.41";
    private static final ZoneId ITALY = ZoneId.of("Europe/Rome");
    private static final Map<String, String> HAZARDS = Map.of(
            "idraulica", "River Flooding", "idrogeologica", "Hydrogeological Risk",
            "temporali", "Thunderstorm", "vento", "Wind", "neve", "Snow", "ghiaccio-pioggia-gela", "Ice");
    private static final Map<String, String> ZONES = Map.of(
            "A", "Alto Tevere", "B", "Medio Tevere", "C", "Chiascio-Topino",
            "D", "Nera-Corno", "E", "Trasimeno-Nestore", "F", "Chiani-Paglia");
    private static volatile JSONArray municipalities;

    private UmbriaWarnings() {}

    public static List<WeatherWarning> warnings(double latitude, double longitude, LocalDate today) throws Exception {
        return snapshot(latitude, longitude, today).warnings();
    }

    public record Snapshot(String scope, List<WeatherWarning> warnings) {}

    public static Snapshot snapshot(double latitude, double longitude, LocalDate today) throws Exception {
        JSONArray boundaries = municipalities;
        if (boundaries == null) {
            String script = HttpText.read(MUNICIPALITIES, 10000);
            boundaries = new JSONObject(script.substring(script.indexOf('{'), script.lastIndexOf('}') + 1)).getJSONArray("features");
            municipalities = boundaries;
        }
        Set<String> zones = zonesAt(boundaries, latitude, longitude);
        if (zones.isEmpty()) throw new IOException("No Umbria alert zone at selected position");
        List<WeatherWarning> warnings = parse(new JSONArray(HttpText.read(API, 8000)), zones, today, false);
        try {
            warnings.addAll(parse(new JSONArray(HttpText.read(API + "-domani", 8000)), zones, today.plusDays(1), true));
        } catch (Exception error) {
            if (Thread.currentThread().isInterrupted()) throw error;
            // A failed request for tomorrow must not discard today’s official warnings.
            android.util.Log.w("UmbriaWarnings", "Tomorrow warning feed unavailable", error);
        }
        return new Snapshot(String.join(",", new java.util.TreeSet<>(zones)), warnings);
    }

    static Set<String> zonesAt(JSONArray features, double latitude, double longitude) throws Exception {
        Set<String> zones = new LinkedHashSet<>();
        for (int i = 0; i < features.length(); i++) {
            JSONObject feature = features.getJSONObject(i);
            JSONObject geometry = feature.getJSONObject("geometry");
            JSONArray coordinates = geometry.getJSONArray("coordinates");
            boolean contains = false;
            if (geometry.getString("type").equals("Polygon")) {
                contains = inPolygon(coordinates, latitude, longitude);
            } else if (geometry.getString("type").equals("MultiPolygon")) {
                for (int j = 0; j < coordinates.length(); j++) {
                    if (inPolygon(coordinates.getJSONArray(j), latitude, longitude)) contains = true;
                }
            }
            if (contains) {
                JSONObject properties = feature.getJSONObject("properties");
                zones.add(properties.getString("NOME_1"));
                String second = properties.optString("XNOME_1");
                if (ZONES.containsKey(second)) zones.add(second);
            }
        }
        return zones;
    }

    private static boolean inPolygon(JSONArray polygon, double latitude, double longitude) throws Exception {
        if (!inRing(polygon.getJSONArray(0), latitude, longitude)) return false;
        for (int i = 1; i < polygon.length(); i++) {
            if (inRing(polygon.getJSONArray(i), latitude, longitude)) return false;
        }
        return true;
    }

    private static boolean inRing(JSONArray ring, double latitude, double longitude) throws Exception {
        boolean inside = false;
        JSONArray previous = ring.getJSONArray(ring.length() - 1);
        for (int i = 0; i < ring.length(); i++) {
            JSONArray current = ring.getJSONArray(i);
            double x1 = previous.getDouble(0), y1 = previous.getDouble(1);
            double x2 = current.getDouble(0), y2 = current.getDouble(1);
            if ((y1 > latitude) != (y2 > latitude)
                    && longitude < (x2 - x1) * (latitude - y1) / (y2 - y1) + x1) inside = !inside;
            previous = current;
        }
        return inside;
    }

    static List<WeatherWarning> parse(JSONArray data, Set<String> zones, LocalDate date, boolean allowEmpty) throws Exception {
        List<WeatherWarning> result = new ArrayList<>();
        if (allowEmpty && data.length() == 0) return result;
        Map<String, Integer> levels = new LinkedHashMap<>();
        Map<String, Set<String>> affected = new LinkedHashMap<>();
        Set<String> seen = new LinkedHashSet<>();
        List<String> colors = List.of("green", "yellow", "orange", "red");
        for (int i = 0; i < data.length(); i++) {
            JSONObject area = data.getJSONObject(i);
            String zone = area.getString("area");
            if (!zones.contains(zone)) continue;
            seen.add(zone);
            Set<String> events = new LinkedHashSet<>();
            for (String event : area.getString("eventi").split(",")) {
                String[] parts = event.split(":", 2);
                if (parts.length != 2 || !HAZARDS.containsKey(parts[0])) continue;
                int level = colors.indexOf(parts[1]);
                if (level < 0) throw new IOException("Unknown alert level: " + event);
                events.add(parts[0]);
                if (level == 0) continue;
                int previous = levels.getOrDefault(parts[0], 0);
                if (level > previous) {
                    levels.put(parts[0], level);
                    affected.put(parts[0], new LinkedHashSet<>());
                }
                if (level >= previous) affected.get(parts[0]).add(ZONES.get(zone));
            }
            if (!events.containsAll(HAZARDS.keySet())) throw new IOException("Incomplete Umbria alert area " + zone);
        }
        if (!seen.containsAll(zones)) throw new IOException("Missing Umbria alert area");
        for (Map.Entry<String, Integer> entry : levels.entrySet()) {
            String color = colors.get(entry.getValue());
            String event = Character.toUpperCase(color.charAt(0)) + color.substring(1) + " " + HAZARDS.get(entry.getKey()) + " Warning";
            result.add(new WeatherWarning(String.join(", ", affected.get(entry.getKey())), event,
                    "Protezione Civile Umbria", PORTAL, date.atStartOfDay(ITALY).toInstant(),
                    date.plusDays(1).atStartOfDay(ITALY).toInstant()));
        }
        return result;
    }
}
