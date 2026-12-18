package it.skynow.app.maps;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

import it.skynow.app.net.HttpText;

final class WebcamCatalog {
    private static final String ASSET = "radar/webcams.json";
    private static final String URL = "https://raw.githubusercontent.com/bettisfr/skyhere/main/app/src/main/assets/" + ASSET;
    private static final long REFRESH_INTERVAL_MS = 60 * 60 * 1000;

    private WebcamCatalog() {}

    static JSONArray local(Context context) {
        var cache = context.getSharedPreferences("webcam_catalog", Context.MODE_PRIVATE);
        String saved = cache.getLong("checked", 0) >= installedAt(context) ? cache.getString("json", "") : "";
        try {
            return parse(saved);
        } catch (JSONException ignored) {
            try (var stream = context.getAssets().open(ASSET)) {
                var bytes = new java.io.ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                for (int count; (count = stream.read(buffer)) != -1; ) bytes.write(buffer, 0, count);
                return parse(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
            } catch (IOException | JSONException unavailable) {
                return new JSONArray();
            }
        }
    }

    static void refresh(Context context, Consumer<JSONArray> updated) {
        var cache = context.getSharedPreferences("webcam_catalog", Context.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        long last = cache.getLong("checked", 0);
        if (last >= installedAt(context) && now >= last && now - last < REFRESH_INTERVAL_MS) return;
        try {
            String body = HttpText.read(URL, 5000, "Accept", "application/json");
            JSONArray catalog = parse(body);
            cache.edit().putString("json", body).putLong("checked", now).apply();
            updated.accept(catalog);
        } catch (IOException | JSONException unavailable) {
            android.util.Log.w("SkyHere", "Webcam catalog unavailable", unavailable);
        }
    }

    @SuppressWarnings("deprecation") // The int overload also works on Android 8.
    private static long installedAt(Context context) {
        try {
            return context.getPackageManager().getPackageInfo(context.getPackageName(), 0).lastUpdateTime;
        } catch (android.content.pm.PackageManager.NameNotFoundException unavailable) {
            return 0;
        }
    }

    private static JSONArray parse(String json) throws JSONException {
        JSONArray catalog = new JSONArray(json);
        if (catalog.length() == 0 || catalog.length() > 10000) throw new JSONException("Invalid webcam catalog size");
        for (int i = 0; i < catalog.length(); i++) {
            var camera = catalog.getJSONObject(i);
            double lat = camera.getDouble("lat"), lon = camera.getDouble("lon");
            if (!Double.isFinite(lat) || Math.abs(lat) > 85 || !Double.isFinite(lon) || Math.abs(lon) > 180
                    || !isHttps(camera.getString("url"))
                    || camera.getString("name").trim().isEmpty() || camera.getString("source").trim().isEmpty()) {
                throw new JSONException("Invalid webcam at index " + i);
            }
            if (!isHttps(camera.optString("liveUrl"))) camera.remove("liveUrl");
        }
        return catalog;
    }

    private static boolean isHttps(String value) {
        var uri = android.net.Uri.parse(value);
        return "https".equals(uri.getScheme()) && uri.getHost() != null && !uri.getHost().isEmpty();
    }
}
