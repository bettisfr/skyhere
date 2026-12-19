package it.skynow.app;

import android.content.SharedPreferences;
import org.json.JSONObject;

/** Saved weather location, separate from a temporary phone position. */
record SelectedPlace(long id, String name, double latitude, double longitude, String country, String region) {
    static SelectedPlace read(SharedPreferences prefs) {
        return new SelectedPlace(prefs.getLong("placeId", 0), prefs.getString("place", "Bastia Umbra"),
                Double.parseDouble(prefs.getString("latitude", "43.066")),
                Double.parseDouble(prefs.getString("longitude", "12.548")),
                prefs.getString("countryCode", prefs.contains("place") ? "" : "IT"), "");
    }
    static SelectedPlace from(JSONObject item) {
        return new SelectedPlace(item.optLong("id"), item.optString("name"), item.optDouble("latitude"),
                item.optDouble("longitude"), item.optString("country_code"), item.optString("admin1"));
    }
    void save(SharedPreferences prefs) {
        prefs.edit().putString("place", name).putLong("placeId", id)
                .putString("latitude", Double.toString(latitude)).putString("longitude", Double.toString(longitude))
                .putString("countryCode", country).apply();
    }
}
