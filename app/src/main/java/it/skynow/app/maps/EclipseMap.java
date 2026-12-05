package it.skynow.app.maps;

import android.app.Activity;
import android.content.Intent;
import android.location.Address;
import android.location.Geocoder;
import android.net.Uri;
import it.skynow.app.R;
import it.skynow.app.astronomy.EclipseCatalog;
import it.skynow.app.astronomy.TransitCatalog;
import it.skynow.app.net.Background;
import it.skynow.app.weather.OpenMeteo;
import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class EclipseMap {
    private final Activity activity;
    private final Intent options;
    private final ExecutorService network;
    private final Consumer<String> evaluate;
    private Future<?> visibilityRequest;

    EclipseMap(Activity activity, ExecutorService network, Consumer<String> evaluate) {
        this.activity = activity;
        this.options = activity.getIntent();
        this.network = network;
        this.evaluate = evaluate;
    }

    void parameters(JSONObject result) throws JSONException {
        String kind = options.getStringExtra("visibilityKind");
        boolean lunar = "lunar".equals(kind);
        boolean transit = "transit".equals(kind);
        String catalogUrl = options.getStringExtra("catalogUrl");
        String detailsUrl = options.getStringExtra("detailsUrl");
        result.put("date", options.getStringExtra("eventDate"));
        result.put("kind", kind);
        result.put("contacts", new org.json.JSONArray(options.getStringExtra("visibilitySamples")));
        result.put("place", options.getStringExtra("place"));
        result.put("detailsUrl", detailsUrl);
        result.put("catalogUrl", catalogUrl);
        result.put("localDetails", new org.json.JSONArray(options.getStringArrayListExtra("localDetails")));
        result.put("mapLabel", activity.getString(transit ? R.string.transit_map : R.string.eclipse_map));
        result.put("totality", activity.getString(R.string.eclipse_totality_band));
        result.put("annularity", activity.getString(R.string.eclipse_annularity_band));
        result.put("mixed", activity.getString(R.string.eclipse_mixed_band));
        result.put("partial", activity.getString(transit ? R.string.transit_partial_band
                : lunar ? R.string.eclipse_partial_lunar_band : R.string.eclipse_partial_solar_band));
        result.put("whole", activity.getString(transit ? R.string.transit_whole_band : R.string.eclipse_whole_lunar_band));
        result.put("loading", activity.getString(R.string.eclipse_map_loading));
        result.put("approximate", activity.getString(R.string.eclipse_map_approximate));
        result.put("obscuration", activity.getString(R.string.eclipse_map_obscuration));
        result.put("unavailable", activity.getString(R.string.eclipse_map_unavailable));
        result.put("pointLoading", activity.getString(R.string.visibility_point_loading));
        result.put("openDetails", activity.getString(transit && detailsUrl.equals(catalogUrl)
                ? R.string.transit_open_nasa : R.string.eclipse_open_timeanddate));
    }

    void selectPoint(Uri request) {
        int sequence;
        double latitude, longitude;
        try {
            sequence = Integer.parseInt(request.getQueryParameter("id"));
            latitude = Double.parseDouble(request.getQueryParameter("lat"));
            longitude = Double.parseDouble(request.getQueryParameter("lon"));
        } catch (IllegalArgumentException | NullPointerException error) {
            return;
        }
        if (sequence < 1 || !Double.isFinite(latitude) || !Double.isFinite(longitude)
                || Math.abs(latitude) > 90 || Math.abs(longitude) > 180) return;

        LocalDate date = LocalDate.parse(options.getStringExtra("eventDate"));
        String catalog = options.getStringExtra("catalogUrl");
        boolean useCatalog = catalog != null && catalog.equals(options.getStringExtra("detailsUrl"));
        String url = useCatalog ? catalog : EclipseCatalog.localDetailsUrl(date, latitude, longitude);
        String label = activity.getString(useCatalog ? R.string.transit_open_nasa : R.string.eclipse_open_timeanddate);
        if (visibilityRequest != null) visibilityRequest.cancel(true);
        resolveVisibilityPlace(sequence, latitude, longitude);
        visibilityRequest = network.submit(() -> showOfflineVisibilityPoint(sequence, date, latitude, longitude,
                options.getBooleanExtra("clock24", true), url, label));
    }

    private void showOfflineVisibilityPoint(int sequence, LocalDate date, double latitude, double longitude,
                                            boolean clock24, String url, String label) {
        java.util.function.Function<ZoneId, JSONArray> describe;
        boolean visible;
        try {
            String kind = options.getStringExtra("visibilityKind");
            if ("transit".equals(kind)) {
                TransitCatalog.Event event = TransitCatalog.atDate(date, latitude, longitude);
                visible = event != null;
                describe = zone -> VisibilityPointDetails.transit(activity, event, zone, clock24);
            } else {
                EclipseCatalog.Event event = EclipseCatalog.atDate(activity, date, "lunar".equals(kind), latitude, longitude);
                visible = event != null;
                describe = zone -> VisibilityPointDetails.eclipse(activity, event, zone, clock24);
            }
        } catch (Exception error) {
            android.util.Log.w("SkyHere", "Offline visibility details unavailable", error);
            sendVisibilityPoint(sequence, new JSONArray().put(activity.getString(R.string.visibility_point_unavailable)), url, label);
            return;
        }
        boolean atPlace = Math.abs(latitude - options.getDoubleExtra("lat", Double.NaN)) < .0001
                && Math.abs(longitude - options.getDoubleExtra("lon", Double.NaN)) < .0001;
        String placeZone = options.getStringExtra("timeZone");
        ZoneId initialZone = atPlace && placeZone != null ? ZoneId.of(placeZone) : ZoneOffset.UTC;
        sendVisibilityPoint(sequence, describe.apply(initialZone), url, label);
        if (!visible || atPlace) return;
        CompletableFuture.runAsync(() -> {
            try {
                ZoneId zone = OpenMeteo.timeZone(latitude, longitude);
                if (!zone.equals(initialZone)) {
                    sendVisibilityPoint(sequence, describe.apply(zone), url, label);
                }
            } catch (Exception error) {
                // UTC circumstances are already displayed when a local zone is unavailable offline.
            }
        }, Background.IO);
    }

    private void sendVisibilityPoint(int sequence, JSONArray lines, String url, String label) {
        String script = "showVisibilityPoint(" + sequence + "," + lines + ","
                + JSONObject.quote(url) + "," + JSONObject.quote(label) + ")";
        activity.runOnUiThread(() -> evaluate.accept(script));
    }

    private void resolveVisibilityPlace(int sequence, double latitude, double longitude) {
        if (!Geocoder.isPresent()) return;
        Geocoder geocoder = new Geocoder(activity, Locale.forLanguageTag(activity.getString(R.string.app_language_tag)));
        java.util.function.Consumer<List<Address>> resolved = addresses -> {
            if (addresses == null || addresses.isEmpty()) return;
            Address address = addresses.get(0);
            String city = address.getLocality();
            if (city == null) city = address.getSubAdminArea();
            if (city == null) return;
            String name = city;
            activity.runOnUiThread(() -> evaluate.accept("setVisibilityPlace(" + sequence + "," + JSONObject.quote(name) + ")"));
        };
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            geocoder.getFromLocation(latitude, longitude, 1, resolved::accept);
        } else {
            CompletableFuture.runAsync(() -> {
                try {
                    @SuppressWarnings("deprecation") // Synchronous fallback before Android 13.
                    List<Address> addresses = geocoder.getFromLocation(latitude, longitude, 1);
                    resolved.accept(addresses);
                } catch (IOException ignored) {
                    // The popup already displays the selected coordinates.
                }
            }, Background.IO);
        }
    }
}
