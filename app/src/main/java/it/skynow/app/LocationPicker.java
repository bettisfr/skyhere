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
import it.skynow.app.net.LatestRequest;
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
    private final LatestRequest<JSONArray> placeSearch;
    private final LatestRequest<JSONArray> clockSearch;
    private final LatestRequest<JSONArray> savedWeather;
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
        placeSearch = new LatestRequest<>(network, activity::runOnUiThread);
        clockSearch = new LatestRequest<>(network, activity::runOnUiThread);
        savedWeather = new LatestRequest<>(network, activity::runOnUiThread);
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
                placeSearch.cancel();
                if (pendingSearch != null) main.removeCallbacks(pendingSearch);
                String query = text.toString().trim();
                clear.setVisibility(text.length() == 0 ? View.GONE : View.VISIBLE);
                shortcuts.setVisibility(query.isEmpty() ? View.VISIBLE : View.GONE);
                results.removeAllViews();
                if (query.length() < 2) return;
                pendingSearch = () -> search(placeSearch, entry, results, query, savedList, select);
                main.postDelayed(pendingSearch, 300);
            }
        });
        entry.setOnEditorActionListener((view, action, event) -> {
            if (action != android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) return false;
            if (pendingSearch != null) main.removeCallbacks(pendingSearch);
            String query = entry.getText().toString().trim();
            if (query.length() >= 2) search(placeSearch, entry, results, query, savedList, select);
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
        placeSearch.cancel();
        clockSearch.cancel();
        savedWeather.cancel();
        if (pendingSearch != null) main.removeCallbacks(pendingSearch);
        pendingSearch = null;
        currentLocationTitle = null;
        currentLocationWeather = null;
    }

    /**
     * A full-screen search whose chosen place is saved, not opened: the world clocks list saved places.
     * {@code added} runs once it is saved.
     */
    void addPlace(Runnable added) {
        clockSearch.cancel();
        android.app.Dialog dialog = new android.app.Dialog(activity, R.style.SkyHereTheme);
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        android.widget.ScrollView scroll = new android.widget.ScrollView(activity);
        LinearLayout page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        int pad = views.dp(16);
        page.setPadding(pad, pad, pad, pad);
        scroll.addView(page);
        View picker = activity.getLayoutInflater().inflate(R.layout.location_search, page, false);
        page.addView(picker);
        picker.findViewById(R.id.search_shortcuts).setVisibility(View.GONE);
        EditText entry = picker.findViewById(R.id.search_entry);
        entry.setHint(R.string.clock_add_place_hint);
        TextView clear = picker.findViewById(R.id.search_clear);
        clear.setOnClickListener(v -> entry.setText(""));
        LinearLayout results = picker.findViewById(R.id.search_results);
        Consumer<JSONObject> save = item -> {
            activity.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(entry.getWindowToken(), 0);
            JSONArray stored = saved();
            JSONArray updated = new JSONArray();
            for (int i = 0; i < stored.length(); i++) {
                JSONObject other = stored.optJSONObject(i);
                if (other.optLong("id") != item.optLong("id")) updated.put(other);
            }
            updated.put(item);
            preferences.edit().putString("saved", updated.toString()).apply();
            dialog.dismiss();
            added.run();
        };
        Runnable[] pending = new Runnable[1];
        picker.findViewById(R.id.search_back).setOnClickListener(v -> dialog.dismiss());
        entry.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable text) {
                clockSearch.cancel();
                if (pending[0] != null) main.removeCallbacks(pending[0]);
                String query = text.toString().trim();
                clear.setVisibility(text.length() == 0 ? View.GONE : View.VISIBLE);
                results.removeAllViews();
                if (query.length() < 2) return;
                pending[0] = () -> search(clockSearch, entry, results, query, null, save);
                main.postDelayed(pending[0], 300);
            }
        });
        dialog.setOnDismissListener(ignored -> {
            clockSearch.cancel();
            if (pending[0] != null) main.removeCallbacks(pending[0]);
        });
        dialog.setContentView(scroll);
        android.view.Window window = dialog.getWindow();
        window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        dialog.show();
        window.setLayout(-1, -1);
        SkyTheme.applySystemBars(window, activity, views.surfaceColor);
        entry.requestFocus();
    }

    private void search(LatestRequest<JSONArray> request, EditText entry, LinearLayout results, String query, LinearLayout savedList,
                        Consumer<JSONObject> open) {
        if (!results.isAttachedToWindow()) return;
        results.removeAllViews();
        results.addView(views.loadingStatus(activity.getString(R.string.searching)));
        String language = formats().appLocale().getLanguage();
        request.start(() -> OpenMeteo.search(query, language).optJSONArray("results"), items -> {
            if (activity.isDestroyed() || !results.isAttachedToWindow()
                    || !query.equals(entry.getText().toString().trim())) return;
            results.removeAllViews();
            if (items == null || items.length() == 0) results.addView(views.styled(R.style.SkyText_Callout_Muted, activity.getString(R.string.no_locations_found)));
            if (items != null) for (int i = 0; i < items.length(); i++) {
                locationRow(results, items.optJSONObject(i), false, savedList, open);
            }
        }, error -> {
            if (activity.isDestroyed() || !results.isAttachedToWindow()
                    || !query.equals(entry.getText().toString().trim())) return;
            results.removeAllViews();
            results.addView(views.styled(R.style.SkyText_Callout_Muted, activity.getString(R.string.search_unavailable)));
        });
    }

    JSONArray saved() {
        try { return new JSONArray(preferences.getString("saved", "[]")); }
        catch (org.json.JSONException error) { return new JSONArray(); }
    }

    /** Removes a saved place, matched by its geocoder ID. */
    void remove(JSONObject place) {
        JSONArray stored = saved();
        JSONArray updated = new JSONArray();
        for (int i = 0; i < stored.length(); i++) {
            JSONObject other = stored.optJSONObject(i);
            if (other.optLong("id") != place.optLong("id")) updated.put(other);
        }
        preferences.edit().putString("saved", updated.toString()).apply();
    }

    private void showSaved(LinearLayout parent) {
        savedWeather.cancel();
        JSONArray items = saved();
        if (items.length() == 0) parent.addView(views.styled(R.style.SkyText_Callout_Muted, activity.getString(R.string.no_saved_locations)));
        View[] rows = new View[items.length()];
        double[] latitudes = new double[items.length()];
        double[] longitudes = new double[items.length()];
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            rows[i] = locationRow(parent, item, true, parent, select);
            latitudes[i] = item.optDouble("latitude");
            longitudes[i] = item.optDouble("longitude");
        }
        if (rows.length > 0) showCurrentWeather(rows, latitudes, longitudes);
    }

    /** Fills in each saved place's current weather: icon and temperature, from one request for all of them. */
    private void showCurrentWeather(View[] rows, double[] latitudes, double[] longitudes) {
        savedWeather.start(() -> OpenMeteo.currentWeather(latitudes, longitudes), current -> {
            if (activity.isDestroyed()) return;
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
        }, error -> android.util.Log.w("SkyHere", "Current weather of saved places unavailable", error));
    }

    /** A place; tapping it runs {@code open}. Without {@code savedList} it has no Save button. */
    private View locationRow(LinearLayout parent, JSONObject item, boolean savedItem, LinearLayout savedList,
                             Consumer<JSONObject> open) {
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
        View opener = line.findViewById(R.id.location_open);
        opener.setOnClickListener(v -> {
            activity.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(opener.getWindowToken(), 0);
            open.accept(item);
        });
        long id = item.optLong("id");
        JSONArray previous = saved();
        boolean alreadySaved = false;
        for (int i = 0; i < previous.length(); i++) {
            if (previous.optJSONObject(i).optLong("id") == id) alreadySaved = true;
        }
        TextView toggle = line.findViewById(R.id.location_toggle);
        if (savedList == null) {
            toggle.setVisibility(View.GONE);
            parent.addView(line);
            return line;
        }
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
