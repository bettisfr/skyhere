package it.skynow.app.seismic;

import android.content.Context;
import it.skynow.app.R;

import it.skynow.app.net.HttpText;

import android.os.SystemClock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public final class EarthquakeFeed {
    public static final String SOURCE = "https://terremoti.ingv.it/";
    public static final String RADIUS_KEY = "earthquakeRadius";
    public static final String MINIMUM_MAGNITUDE_KEY = "earthquakeMinimumMagnitude";
    public static final int DEFAULT_RADIUS = 50;
    public static final int MAX_RADIUS = 500;
    public static final int RADIUS_STEP_KM = 10;

    public enum Catalog {
        INGV(SOURCE, "event/"),
        EMSC("https://www.emsc-csem.org/", "Earthquake_information/earthquake.php?id="),
        USGS("https://earthquake.usgs.gov/earthquakes/", "eventpage/");

        public final String website;
        private final String eventPath;

        Catalog(String website, String eventPath) {
            this.website = website;
            this.eventPath = eventPath;
        }

        public static Catalog forLocation(boolean italy, double lat, double lon) {
            if (italy) return INGV;
            // Geographic routing for Europe, the Mediterranean and nearby seismic regions.
            return lat >= 27 && lat <= 72 && lon >= -26 && lon <= 46 ? EMSC : USGS;
        }
    }

    public static int alertRadius(android.content.SharedPreferences preferences) {
        int saved = preferences.getInt(RADIUS_KEY, DEFAULT_RADIUS);
        int rounded = Math.round((float) saved / RADIUS_STEP_KM) * RADIUS_STEP_KM;
        return Math.max(RADIUS_STEP_KM, Math.min(rounded, MAX_RADIUS));
    }

    public static Event fromAlert(java.util.Map<String, String> fields) {
        String id = fields.get("id");
        if (id == null || !id.matches("[0-9]+")) throw new IllegalArgumentException("Invalid event ID");
        String[] record = {id, fields.get("time"), fields.get("latitude"), fields.get("longitude"),
                fields.get("depth"), "", "", "", "", fields.get("magnitudeType"), fields.get("magnitude"),
                "", fields.get("region")};
        Event event = new Event(record);
        if (!Double.isFinite(event.latitude) || Math.abs(event.latitude) > 90
                || !Double.isFinite(event.longitude) || Math.abs(event.longitude) > 180
                || !Double.isFinite(event.magnitude) || !Double.isFinite(event.depth)
                || event.zone == null || event.zone.isEmpty() || event.magnitudeType == null) {
            throw new IllegalArgumentException("Invalid INGV event coordinates or readings");
        }
        return event;
    }

    private static final String API = "https://webservices.ingv.it/fdsnws/event/1/query";
    private static final int PAGE_SIZE = 1000;
    private static final DateTimeFormatter API_TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss")
            .withZone(ZoneOffset.UTC);
    private static Catalog cachedCatalog;
    private static double cachedLatitude, cachedLongitude;
    private static int cachedRadius;
    private static long cacheTime;
    private static List<Event> cachedEvents;
    // Swatches from the magnitude column at https://en.wikipedia.org/wiki/Richter_scale.
    private static final MagnitudeBand[] BANDS = {
            new MagnitudeBand(2, "< 2", 4, R.color.quake_magnitude_micro),
            new MagnitudeBand(3, "2–<3", 6, R.color.quake_magnitude_minor),
            new MagnitudeBand(4, "3–<4", 8, R.color.quake_magnitude_slight),
            new MagnitudeBand(5, "4–<5", 10, R.color.quake_magnitude_light),
            new MagnitudeBand(6, "5–<6", 12, R.color.quake_magnitude_moderate),
            new MagnitudeBand(7, "6–<7", 13, R.color.quake_magnitude_strong),
            new MagnitudeBand(8, "7–<8", 14, R.color.quake_magnitude_major),
            new MagnitudeBand(9, "8–<9", 15, R.color.quake_magnitude_great),
            new MagnitudeBand(Double.POSITIVE_INFINITY, "≥ 9", 16, R.color.quake_magnitude_extreme)
    };

    public static int magnitudeColor(Context context, double magnitude) {
        for (MagnitudeBand band : BANDS) if (magnitude < band.limit) return context.getColor(band.colorRes);
        return context.getColor(BANDS[BANDS.length - 1].colorRes);
    }

    public static JSONArray magnitudeBands(Context context) throws JSONException {
        JSONArray bands = new JSONArray();
        for (MagnitudeBand band : BANDS) {
            JSONObject item = new JSONObject().put("label", band.label).put("radius", band.radius)
                    .put("color", String.format(Locale.ROOT, "#%06x", context.getColor(band.colorRes) & 0x00ffffff));
            if (Double.isFinite(band.limit)) item.put("limit", band.limit);
            bands.put(item);
        }
        return bands;
    }

    private static final class MagnitudeBand {
        final double limit;
        final String label;
        final int radius, colorRes;

        MagnitudeBand(double limit, String label, int radius, int colorRes) {
            this.limit = limit;
            this.label = label;
            this.radius = radius;
            this.colorRes = colorRes;
        }
    }

    public static synchronized List<Event> recent(double lat, double lon, int radius, Catalog catalog) throws Exception {
        if (cachedEvents != null && cachedCatalog == catalog && cachedLatitude == lat && cachedLongitude == lon && cachedRadius == radius
                && SystemClock.elapsedRealtime() - cacheTime < 5 * 60_000) return cachedEvents;

        List<Event> events = catalog == Catalog.INGV ? fetch(lat, lon, radius, 7 * 24)
                : fetchGeoJson(lat, lon, radius, catalog);
        cachedCatalog = catalog;
        cachedLatitude = lat;
        cachedLongitude = lon;
        cachedRadius = radius;
        cacheTime = SystemClock.elapsedRealtime();
        cachedEvents = events;
        return cachedEvents;
    }

    public static List<Event> fetch(double lat, double lon, int radius, int windowHours) throws Exception {
        Instant end = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        String query = API + "?format=text&orderby=time&starttime=" + API_TIME.format(end.minus(windowHours, ChronoUnit.HOURS))
                + "&endtime=" + API_TIME.format(end) + "&latitude=" + lat + "&longitude=" + lon
                + "&maxradiuskm=" + radius + "&limit=" + PAGE_SIZE;
        List<Event> events = new ArrayList<>();
        for (int offset = 1; ; offset += PAGE_SIZE) {
            String body = HttpText.read(query + "&offset=" + offset);
            int rows = 0;
            for (String line : body.split("\\r?\\n")) {
                if (line.isEmpty() || line.startsWith("#")) continue;
                rows++;
                String[] fields = line.split("\\|", -1);
                if (fields.length < 13 || !fields[0].matches("[0-9]+")) continue;
                if (fields.length > 13 && !"earthquake".equalsIgnoreCase(fields[13])) continue;
                try {
                    Event event = new Event(fields);
                    if (Double.isFinite(event.latitude) && Double.isFinite(event.longitude)
                            && Double.isFinite(event.magnitude) && Double.isFinite(event.depth)) events.add(event);
                } catch (DateTimeException | NumberFormatException invalidRecord) {
                    android.util.Log.w("SkyHere", "Invalid INGV event " + fields[0], invalidRecord);
                }
            }
            if (rows < PAGE_SIZE) break;
        }
        return events;
    }

    private static String readCatalogPage(String url, Catalog catalog) throws java.io.IOException {
        try {
            return HttpText.read(url);
        } catch (java.net.SocketException reset) {
            if (catalog != Catalog.EMSC) throw reset;
            return HttpText.read(url, 10000, "Connection", "close");
        }
    }

    private static List<Event> fetchGeoJson(double lat, double lon, int radius, Catalog catalog) throws Exception {
        Instant end = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        boolean emsc = catalog == Catalog.EMSC;
        String endpoint = emsc ? "https://www.seismicportal.eu/fdsnws/event/1/query?format=json"
                : "https://earthquake.usgs.gov/fdsnws/event/1/query?format=geojson&eventtype=earthquake";
        // EMSC takes angular degrees. Use a slightly wider query, then apply the exact local distance.
        String radiusParameter = emsc ? "&maxradius=" + radius / 110.0 : "&maxradiuskm=" + radius;
        String query = endpoint + "&orderby=time&starttime=" + end.minus(7, ChronoUnit.DAYS) + "&endtime=" + end
                + "&latitude=" + lat + "&longitude=" + lon + radiusParameter + "&limit=" + PAGE_SIZE;
        List<Event> events = new ArrayList<>();
        float[] distance = new float[1];
        for (int offset = 1; ; offset += PAGE_SIZE) {
            String body = readCatalogPage(query + "&offset=" + offset, catalog);
            if (body.trim().isEmpty()) return events;
            JSONArray features = new JSONObject(body).getJSONArray("features");
            for (int i = 0; i < features.length(); i++) {
                JSONObject feature = features.getJSONObject(i);
                JSONObject properties = feature.getJSONObject("properties");
                JSONArray coordinates = feature.getJSONObject("geometry").getJSONArray("coordinates");
                double eventLat = coordinates.getDouble(1);
                double eventLon = coordinates.getDouble(0);
                if (emsc) {
                    if (!"ke".equals(properties.optString("evtype"))) continue;
                    android.location.Location.distanceBetween(lat, lon, eventLat, eventLon, distance);
                    if (distance[0] > radius * 1000) continue;
                }
                String id = emsc ? properties.optString("source_id") : feature.getString("id");
                double magnitude = properties.optDouble("mag");
                if (!id.matches("[a-zA-Z0-9_-]+") || !Double.isFinite(magnitude)) continue;
                String type = properties.optString(emsc ? "magtype" : "magType", "M");
                if (type.isEmpty()) type = "M";
                String zone = emsc ? properties.getString("flynn_region")
                        : properties.isNull("place") ? properties.getString("title") : properties.getString("place");
                Instant time = emsc ? Instant.parse(properties.getString("time"))
                        : Instant.ofEpochMilli(properties.getLong("time"));
                double depth = emsc ? properties.getDouble("depth") : coordinates.getDouble(2);
                events.add(new Event(id, time, eventLat, eventLon, depth,
                        type.toUpperCase(Locale.ROOT), magnitude, zone, catalog));
            }
            if (features.length() < PAGE_SIZE) return events;
        }
    }

    public static final class Event {
        public final String id, zone, magnitudeType;
        public final Instant time;
        public final double latitude, longitude, depth, magnitude;

        public final Catalog catalog;

        Event(String[] fields) {
            this(fields[0], Instant.parse(fields[1].endsWith("Z") ? fields[1] : fields[1] + "Z"),
                    Double.parseDouble(fields[2]), Double.parseDouble(fields[3]), Double.parseDouble(fields[4]),
                    fields[9], Double.parseDouble(fields[10]), fields[12], Catalog.INGV);
        }

        private Event(String id, Instant time, double latitude, double longitude, double depth,
                      String magnitudeType, double magnitude, String zone, Catalog catalog) {
            this.id = id;
            this.time = time;
            this.latitude = latitude;
            this.longitude = longitude;
            this.depth = depth;
            this.magnitudeType = magnitudeType;
            this.magnitude = magnitude;
            this.zone = zone;
            this.catalog = catalog;
        }

        public String url() { return catalog.website + catalog.eventPath + id; }

        public boolean matchesMagnitude(int minimum) { return minimum == 0 || magnitude >= minimum; }

        public JSONObject mapData() throws JSONException {
            return new JSONObject().put("time", time.toEpochMilli()).put("lat", latitude).put("lon", longitude)
                    .put("depth", depth).put("magnitude", magnitude).put("magnitudeType", magnitudeType)
                    .put("zone", zone).put("url", url());
        }
    }

    private EarthquakeFeed() {}
}
