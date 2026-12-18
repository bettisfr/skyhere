package it.skynow.app.maps;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;

import java.io.IOException;
import java.util.function.Consumer;

import it.skynow.app.net.HttpText;

/**
 * The webcams on the map. The list lives in the repository (data/webcams.json), not in the app: it is downloaded
 * each time the map opens, so cameras can be added or fixed without a release. The last list downloaded is kept
 * for when there is no connection.
 */
final class WebcamCatalog {
    private static final String URL = "https://raw.githubusercontent.com/bettisfr/skyhere/main/data/webcams.json";

    private WebcamCatalog() {}

    /** The last list downloaded, or an empty one before the first download. */
    static JSONArray local(Context context) {
        try {
            return parse(context.getSharedPreferences("webcam_catalog", Context.MODE_PRIVATE).getString("json", ""));
        } catch (JSONException none) {
            return new JSONArray();
        }
    }

    /** Downloads the list; on success saves it and hands it on, otherwise reports the failure. */
    static void refresh(Context context, Consumer<JSONArray> updated, Runnable failed) {
        try {
            String body = HttpText.read(URL, 5000, "Accept", "application/json");
            JSONArray catalog = parse(body);
            context.getSharedPreferences("webcam_catalog", Context.MODE_PRIVATE).edit().putString("json", body).apply();
            updated.accept(catalog);
        } catch (IOException | JSONException unavailable) {
            android.util.Log.w("SkyHere", "Webcam catalog unavailable", unavailable);
            failed.run();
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
