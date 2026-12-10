package it.skynow.app;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.SkyViews;
import it.skynow.app.weather.OpenMeteo;
import it.skynow.app.weather.WeatherCodes;
import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.json.JSONArray;
import org.json.JSONObject;

final class LocationPicker {
    private final Activity activity;
    private final SkyViews views;
    private final SharedPreferences preferences;
    private final Executor network;
    private final Supplier<Formats> formats;
    private final Consumer<JSONObject> select;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Runnable pendingSearch;
    private TextView currentLocationTitle;
    private TextView currentLocationWeather;

    LocationPicker(Activity activity, SkyViews views, SharedPreferences preferences, Executor network,
                   Supplier<Formats> formats, Consumer<JSONObject> select) {
        this.activity = activity;
        this.views = views;
        this.preferences = preferences;
        this.network = network;
        this.formats = formats;
        this.select = select;
    }

    private Formats formats() { return formats.get(); }

    void attach(LinearLayout page, String devicePlace, JSONObject deviceWeather, Runnable back, Runnable useCurrent) {
        View picker = activity.getLayoutInflater().inflate(R.layout.location_search, page, false);
        page.addView(picker);
        picker.findViewById(R.id.search_back).setOnClickListener(v -> back.run());
        EditText entry = picker.findViewById(R.id.search_entry);
        TextView clear = picker.findViewById(R.id.search_clear);
        clear.setOnClickListener(v -> entry.setText(""));
        LinearLayout results = picker.findViewById(R.id.search_results);
        View shortcuts = picker.findViewById(R.id.search_shortcuts);
        currentLocationTitle = picker.findViewById(R.id.current_place);
        currentLocationWeather = picker.findViewById(R.id.current_weather);
        updateShortcut(devicePlace, deviceWeather);
        picker.findViewById(R.id.current_card).setOnClickListener(v -> {
            activity.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(entry.getWindowToken(), 0);
            useCurrent.run();
        });
        LinearLayout savedList = picker.findViewById(R.id.saved_list);
        showSaved(savedList);
        entry.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable text) {
                if (pendingSearch != null) main.removeCallbacks(pendingSearch);
                String query = text.toString().trim();
                clear.setVisibility(text.length() == 0 ? View.GONE : View.VISIBLE);
                shortcuts.setVisibility(query.isEmpty() ? View.VISIBLE : View.GONE);
                results.removeAllViews();
                if (query.length() < 2) return;
                pendingSearch = () -> search(entry, results, query, savedList);
                main.postDelayed(pendingSearch, 300);
            }
        });
        entry.setOnEditorActionListener((view, action, event) -> {
            if (action != android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) return false;
            if (pendingSearch != null) main.removeCallbacks(pendingSearch);
            String query = entry.getText().toString().trim();
            if (query.length() >= 2) search(entry, results, query, savedList);
            return true;
        });
        entry.requestFocus();
        entry.post(() -> {
            if (entry.isAttachedToWindow()) activity.getSystemService(InputMethodManager.class).showSoftInput(entry, InputMethodManager.SHOW_IMPLICIT);
        });
    }

    void updateShortcut(String devicePlace, JSONObject deviceWeather) {
        if (currentLocationTitle == null) return;
        currentLocationTitle.setText(devicePlace == null ? activity.getString(R.string.use_current_location) : devicePlace);
        currentLocationWeather.setVisibility(deviceWeather == null ? View.GONE : View.VISIBLE);
        if (deviceWeather != null) {
            currentLocationWeather.setText(formats().temp(deviceWeather.optDouble("temperature_2m"))
                    + " · " + WeatherCodes.description(activity, deviceWeather.optInt("weather_code")));
        }
    }

    void detach() {
        if (pendingSearch != null) main.removeCallbacks(pendingSearch);
        pendingSearch = null;
        currentLocationTitle = null;
        currentLocationWeather = null;
    }

    private void search(EditText entry, LinearLayout results, String query, LinearLayout savedList) {
        if (!results.isAttachedToWindow()) return;
        results.removeAllViews();
        results.addView(views.loadingStatus(activity.getString(R.string.searching)));
        network.execute(() -> {
            try {
                JSONArray items = OpenMeteo.search(query, formats().appLocale().getLanguage()).optJSONArray("results");
                activity.runOnUiThread(() -> {
                    if (!results.isAttachedToWindow() || !query.equals(entry.getText().toString().trim())) return;
                    results.removeAllViews();
                    if (items == null || items.length() == 0) results.addView(views.styled(R.style.SkyText_Callout_Muted, activity.getString(R.string.no_locations_found)));
                    if (items != null) for (int i = 0; i < items.length(); i++) {
                        locationRow(results, items.optJSONObject(i), false, savedList);
                    }
                });
            } catch (Exception error) {
                activity.runOnUiThread(() -> {
                    if (!results.isAttachedToWindow() || !query.equals(entry.getText().toString().trim())) return;
                    results.removeAllViews();
                    results.addView(views.styled(R.style.SkyText_Callout_Muted, activity.getString(R.string.search_unavailable)));
                });
            }
        });
    }

    JSONArray saved() {
        try { return new JSONArray(preferences.getString("saved", "[]")); }
        catch (org.json.JSONException error) { return new JSONArray(); }
    }

    private void showSaved(LinearLayout parent) {
        JSONArray items = saved();
        if (items.length() == 0) parent.addView(views.styled(R.style.SkyText_Callout_Muted, activity.getString(R.string.no_saved_locations)));
        View[] rows = new View[items.length()];
        double[] latitudes = new double[items.length()];
        double[] longitudes = new double[items.length()];
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            rows[i] = locationRow(parent, item, true, parent);
            latitudes[i] = item.optDouble("latitude");
            longitudes[i] = item.optDouble("longitude");
        }
        if (rows.length > 0) showCurrentWeather(rows, latitudes, longitudes);
    }

    /** Fills in each saved place's current weather: icon and temperature, from one request for all of them. */
    private void showCurrentWeather(View[] rows, double[] latitudes, double[] longitudes) {
        network.execute(() -> {
            JSONArray current;
            try {
                current = OpenMeteo.currentWeather(latitudes, longitudes);
            } catch (Exception error) {
                android.util.Log.w("SkyHere", "Current weather of saved places unavailable", error);
                return;
            }
            main.post(() -> {
                for (int i = 0; i < rows.length && i < current.length(); i++) {
                    JSONObject now = current.optJSONObject(i);
                    if (now == null || !rows[i].isAttachedToWindow()) continue;
                    double temperature = now.optDouble("temperature_2m");
                    if (!Double.isFinite(temperature)) continue;
                    int code = now.optInt("weather_code");
                    TextView weather = rows[i].findViewById(R.id.location_weather);
                    views.setLabelText(weather, WeatherCodes.symbol(code, now.optInt("is_day", 1) == 0)
                            + " " + formats().temp(temperature));
                    weather.setContentDescription(formats().temp(temperature) + ", " + WeatherCodes.description(activity, code));
                    weather.setVisibility(View.VISIBLE);
                }
            });
        });
    }

    private View locationRow(LinearLayout parent, JSONObject item, boolean savedItem, LinearLayout savedList) {
        String name = item.optString("name");
        String placeDetails = item.optString("admin1");
        String country = item.optString("country");
        String countryCode = item.optString("country_code");
        if (countryCode.length() == 2) country = new Locale("", countryCode).getDisplayCountry(formats().appLocale());
        if (!country.isEmpty() && !country.equals(placeDetails)) {
            placeDetails = placeDetails.isEmpty() ? country : placeDetails + ", " + country;
        }
        View line = activity.getLayoutInflater().inflate(R.layout.location_row, parent, false);
        ((TextView) line.findViewById(R.id.location_name)).setText(name);
        if (!placeDetails.isEmpty()) {
            TextView detail = line.findViewById(R.id.location_detail);
            detail.setText(placeDetails);
            detail.setVisibility(View.VISIBLE);
        }
        View open = line.findViewById(R.id.location_open);
        open.setOnClickListener(v -> {
            activity.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(open.getWindowToken(), 0);
            select.accept(item);
        });
        long id = item.optLong("id");
        JSONArray previous = saved();
        boolean alreadySaved = false;
        for (int i = 0; i < previous.length(); i++) {
            if (previous.optJSONObject(i).optLong("id") == id) alreadySaved = true;
        }
        TextView toggle = line.findViewById(R.id.location_toggle);
        toggle.setText(savedItem ? R.string.remove : alreadySaved ? R.string.saved : R.string.save);
        toggle.setEnabled(savedItem || !alreadySaved);
        toggle.setOnClickListener(v -> {
            JSONArray stored = saved();
            JSONArray updated = new JSONArray();
            for (int i = 0; i < stored.length(); i++) {
                JSONObject other = stored.optJSONObject(i);
                if (other.optLong("id") != id) updated.put(other);
            }
            if (!savedItem) {
                updated.put(item);
                toggle.setText(activity.getString(R.string.saved));
                toggle.setEnabled(false);
            }
            preferences.edit().putString("saved", updated.toString()).apply();
            savedList.removeAllViews();
            showSaved(savedList);
        });
        parent.addView(line);
        return line;
    }
}
