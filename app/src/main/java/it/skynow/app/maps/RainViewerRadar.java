package it.skynow.app.maps;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import it.skynow.app.net.HttpText;
import java.io.IOException;
import java.util.SortedMap;
import java.util.TreeMap;
import org.json.JSONArray;
import org.json.JSONObject;

final class RainViewerRadar {
    private static final String METADATA = "https://api.rainviewer.com/public/weather-maps.json";
    private static final String TILES = "https://tilecache.rainviewer.com";
    private static final int COVERAGE_ZOOM = 7;
    private static final int TILE_SIZE = 256;

    private RainViewerRadar() {}

    static boolean covers(double latitude, double longitude, String userAgent) throws IOException {
        if (Math.abs(latitude) > 85.05112878) return false;
        int tileCount = 1 << COVERAGE_ZOOM;
        double x = ((longitude + 180) % 360 + 360) % 360 / 360 * tileCount;
        double sine = Math.sin(Math.toRadians(latitude));
        double y = Math.max(0, Math.min(Math.nextDown((double) tileCount),
                (0.5 - Math.log((1 + sine) / (1 - sine)) / (4 * Math.PI)) * tileCount));
        int tileX = (int) x;
        int tileY = (int) y;
        String path = "/v2/coverage/0/" + TILE_SIZE + "/" + COVERAGE_ZOOM + "/" + tileX + "/" + tileY + "/0/0_0.png";
        byte[] response = HttpText.bytes(TILES + path, 8000, "User-Agent", userAgent);
        Bitmap mask = BitmapFactory.decodeByteArray(response, 0, response.length);
        if (mask == null) throw new IOException("Missing RainViewer coverage mask");
        try {
            int pixel = mask.getPixel((int) ((x - tileX) * mask.getWidth()), (int) ((y - tileY) * mask.getHeight()));
            // Transparent mask pixels indicate existing radar coverage.
            return (pixel >>> 24) < 128;
        } finally {
            mask.recycle();
        }
    }

    static JSONArray frames(String userAgent) throws Exception {
        JSONObject data = new JSONObject(HttpText.read(METADATA, 8000, "User-Agent", userAgent));
        JSONArray past = data.getJSONObject("radar").getJSONArray("past");
        SortedMap<Long, String> ordered = new TreeMap<>();
        for (int i = 0; i < past.length(); i++) {
            JSONObject item = past.getJSONObject(i);
            long time = item.optLong("time", 0);
            String path = item.optString("path");
            if (time > 0 && path.matches("/v2/radar/[A-Za-z0-9_-]+")) ordered.put(time, path);
        }
        if (ordered.isEmpty()) throw new IOException("RainViewer returned no radar frames");
        JSONArray frames = new JSONArray();
        for (var entry : ordered.entrySet()) {
            // Colour scheme 2, smoothed, with snow in its own colours.
            frames.put(new JSONObject().put("time", entry.getKey() * 1000)
                    .put("tiles", TILES + entry.getValue() + "/512/{z}/{x}/{y}/2/1_1.png"));
        }
        return frames;
    }
}
