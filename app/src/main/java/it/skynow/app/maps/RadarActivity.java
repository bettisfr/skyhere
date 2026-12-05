package it.skynow.app.maps;

import it.skynow.app.net.Background;
import it.skynow.app.net.HttpText;
import it.skynow.app.R;
import it.skynow.app.SkyTheme;
import it.skynow.app.astronomy.AuroraForecast;
import it.skynow.app.astronomy.EclipseCatalog;
import it.skynow.app.astronomy.TransitCatalog;
import it.skynow.app.seismic.EarthquakeFeed;
import it.skynow.app.weather.AirQualityBand;
import it.skynow.app.weather.OpenMeteo;

import android.app.Activity;
import android.content.Intent;
import android.location.Address;
import android.location.Geocoder;
import android.net.Uri;
import android.os.Bundle;
import android.widget.TextView;
import android.view.View;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import java.io.IOException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public final class RadarActivity extends Activity {
    private static final String ASSET_ORIGIN = "https://appassets.androidplatform.net";
    private static final String VISIBILITY_POINT_PATH = "/radar/visibility-point";
    public enum Layer {
        RADAR("index", R.string.radar_title), RAINVIEWER("index", R.string.radar_title),
        AURORA("aurora", R.string.aurora_map_title),
        AIR_QUALITY("aurora", R.string.air_quality_map_title), SATELLITE("satellite", R.string.satellite_title),
        EARTHQUAKES("earthquakes", R.string.earthquake_map_title),
        ECLIPSE("eclipse", R.string.eclipse_map_title);

        final String page;
        final int title;

        Layer(String page, int title) {
            this.page = ASSET_ORIGIN + "/radar/" + page + ".html";
            this.title = title;
        }
    }
    private static final String METADATA = "https://radar-api.protezionecivile.it/findLastProductByType?type=SRI";
    private static final String LIGHTNING_ROOT = "https://s3-prod-dpc-radar-webp-cache.s3.eu-south-1.amazonaws.com/LGT/lgt_5min_";
    private static final int RADAR_FRAME_COUNT = 13;
    private static final long LIGHTNING_STEP_MS = Duration.ofMinutes(5).toMillis();
    private static final long LIGHTNING_MAX_AGE_MS = Duration.ofMinutes(20).toMillis();
    private static final String USER_AGENT_PROJECT = " (+https://github.com/bettisfr/skyhere)";
    private final ExecutorService network = Executors.newSingleThreadExecutor();
    private WebView web;
    private Layer layer;
    private String selectedEarthquake;
    private Future<?> visibilityRequest;

    @Override protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(SkyTheme.withPreference(base));
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        String requested = getIntent().getStringExtra("layer");
        layer = requested == null ? Layer.RADAR : Layer.valueOf(requested);
        if (layer == Layer.EARTHQUAKES) selectedEarthquake = getIntent().getStringExtra("selectedEarthquake");
        String page = layer.page;
        int surface = getColor(R.color.sky_background);
        SkyTheme.applySystemBars(this);

        View screen = getLayoutInflater().inflate(R.layout.activity_map, null);
        String visibilityKind = getIntent().getStringExtra("visibilityKind");
        int titleResource = layer == Layer.ECLIPSE && "lunar".equals(visibilityKind)
                ? R.string.lunar_eclipse_map_title : layer.title;
        String place = getIntent().getStringExtra("place");
        String title = layer == Layer.ECLIPSE && "transit".equals(visibilityKind)
                ? getString(R.string.transit_map_title, getIntent().getStringExtra("transitName"), place)
                : getString(titleResource, place);
        View header = screen.findViewById(R.id.map_header);
        ((TextView) header.findViewById(R.id.header_title)).setText(title);
        View back = header.findViewById(R.id.header_back);
        back.setContentDescription(getString(R.string.radar_back));
        back.setOnClickListener(v -> finish());

        web = screen.findViewById(R.id.map_web);
        web.setBackgroundColor(surface);
        web.getSettings().setJavaScriptEnabled(true);
        if (layer == Layer.ECLIPSE) web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(false);
        web.getSettings().setUserAgentString(web.getSettings().getUserAgentString() + " " + userAgent());
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri url = request.getUrl();
                if (!"https".equals(url.getScheme()) || !"appassets.androidplatform.net".equals(url.getHost())) return null;
                String path = url.getPath();
                String type = mapAssetType(path);
                if (type == null) return null;
                try {
                    return new WebResourceResponse(type, "UTF-8", getAssets().open(path.substring(1)));
                } catch (IOException error) {
                    return null;
                }
            }

            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (page.equals(uri.toString())) return false;
                if (request.isForMainFrame() && layer == Layer.ECLIPSE
                        && "https".equals(uri.getScheme()) && "appassets.androidplatform.net".equals(uri.getHost())
                        && VISIBILITY_POINT_PATH.equals(uri.getPath())) {
                    loadVisibilityPoint(uri);
                    return true;
                }
                if (request.isForMainFrame() && "https".equals(uri.getScheme())) {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, uri));
                    } catch (android.content.ActivityNotFoundException ignored) { }
                }
                return true;
            }

            @Override public void onPageFinished(WebView view, String url) {
                if (!page.equals(url) || isFinishing()) return;
                view.evaluateJavascript("initialize(" + parameters() + ")", null);
                if (layer == Layer.AIR_QUALITY || layer == Layer.ECLIPSE || selectedEarthquake != null) return;
                if (layer == Layer.RADAR) Background.IO.execute(RadarActivity.this::loadInternationalRadar);
                network.execute(() -> {
                    switch (layer) {
                        case AURORA: loadAurora(); break;
                        case SATELLITE: loadSatellite(); break;
                        case EARTHQUAKES: loadEarthquakes(); break;
                        case RAINVIEWER: loadInternationalRadar(); break;
                        default: loadLatest();
                    }
                });
            }
        });
        setContentView(screen);
        web.loadUrl(page);
    }

    private JSONObject parameters() {
        Intent options = getIntent();
        JSONObject result = new JSONObject();
        try {
            result.put("lat", options.getDoubleExtra("lat", 42));
            result.put("lon", options.getDoubleExtra("lon", 12));
            result.put("timeZone", options.getStringExtra("timeZone"));
            result.put("clock24", options.getBooleanExtra("clock24", true));
            result.put("dark", SkyTheme.isDark(this));
            result.put("language", getString(R.string.app_language_tag));
            result.put("updated", getString(R.string.map_updated));
            if (layer == Layer.ECLIPSE) {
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
                result.put("mapLabel", getString(transit ? R.string.transit_map : R.string.eclipse_map));
                result.put("totality", getString(R.string.eclipse_totality_band));
                result.put("annularity", getString(R.string.eclipse_annularity_band));
                result.put("mixed", getString(R.string.eclipse_mixed_band));
                result.put("partial", getString(transit ? R.string.transit_partial_band
                        : lunar ? R.string.eclipse_partial_lunar_band : R.string.eclipse_partial_solar_band));
                result.put("whole", getString(transit ? R.string.transit_whole_band : R.string.eclipse_whole_lunar_band));
                result.put("loading", getString(R.string.eclipse_map_loading));
                result.put("approximate", getString(R.string.eclipse_map_approximate));
                result.put("obscuration", getString(R.string.eclipse_map_obscuration));
                result.put("unavailable", getString(R.string.eclipse_map_unavailable));
                result.put("pointLoading", getString(R.string.visibility_point_loading));
                result.put("openDetails", getString(transit && detailsUrl.equals(catalogUrl)
                        ? R.string.transit_open_nasa : R.string.eclipse_open_timeanddate));
                return result;
            }
            if (layer == Layer.EARTHQUAKES) {
                int radius = options.getIntExtra("radiusKm", EarthquakeFeed.DEFAULT_RADIUS);
                int minimum = options.getIntExtra("minimumMagnitude", 0);
                result.put("radiusKm", radius);
                String scope = getString(R.string.earthquake_map_scope, radius);
                if (minimum > 0) scope += " · M ≥ " + minimum;
                result.put("scope", scope);
                result.put("mapLabel", getString(R.string.earthquake_map));
                result.put("loading", getString(R.string.earthquake_loading));
                EarthquakeFeed.Catalog catalog = earthquakeCatalog();
                result.put("empty", minimum > 0 ? getString(R.string.earthquake_filter_empty)
                        : getString(R.string.earthquake_empty, catalog.name()));
                result.put("depthLabel", getString(R.string.earthquake_depth));
                result.put("magnitudeLabel", getString(R.string.earthquake_magnitude));
                result.put("magnitudeBands", EarthquakeFeed.magnitudeBands(this));
                result.put("source", catalog.website);
                result.put("sourceName", catalog.name());
                if (catalog == EarthquakeFeed.Catalog.INGV) result.put("faults", faultStrings());
                if (selectedEarthquake != null) {
                    result.put("selectedEvent", new JSONObject(selectedEarthquake));
                    result.put("openEvent", getString(R.string.earthquake_open_event, catalog.name()));
                }
                return result;
            }
            if (layer == Layer.AIR_QUALITY) {
                result.put("airQuality", true);
                result.put("source", "https://open-meteo.com/en/docs/air-quality-api");
                result.put("zoomIn", getString(R.string.air_quality_map_zoom_in));
                result.put("unavailable", getString(R.string.air_quality_unavailable));
                result.put("mapLabel", getString(R.string.air_quality_map));
                result.put("forecast", getString(R.string.air_quality_grid));
                result.put("intensity", getString(R.string.air_quality));
                org.json.JSONArray bands = new org.json.JSONArray();
                for (AirQualityBand band : AirQualityBand.values()) {
                    bands.put(new JSONObject()
                            .put("upper", band.upper)
                            .put("label", getString(band.label))
                            .put("legend", getString(band == AirQualityBand.EXTREME ? R.string.aqi_extreme_short : band.label))
                            .put("color", String.format(java.util.Locale.ROOT, "#%06x", band.color & 0x00ffffff)));
                }
                result.put("bands", bands);
                result.put("loading", getString(R.string.air_quality_loading));
                return result;
            }
            if (layer == Layer.SATELLITE) {
                result.put("updated", getString(R.string.satellite_downloaded));
                result.put("regionalSource", SatelliteImagery.EUMETSAT);
                result.put("geocolourSource", SatelliteImagery.GEOCOLOUR_SOURCE);
                result.put("globalSource", SatelliteImagery.SOURCE);
                result.put("observed", getString(R.string.satellite_observed));
                result.put("meteosat", getString(R.string.satellite_meteosat));
                result.put("modeLabel", getString(R.string.satellite_mode));
                result.put("coverage", getString(R.string.satellite_coverage));
                result.put("timelineLabel", getString(R.string.satellite_timeline));
                result.put("play", getString(R.string.radar_play));
                result.put("pause", getString(R.string.radar_pause));
                result.put("loading", getString(R.string.satellite_loading));
                result.put("unavailable", getString(R.string.satellite_unavailable));
                return result;
            }
            if (layer == Layer.AURORA) {
                result.put("minActivity", AuroraForecast.MAP_MIN_ACTIVITY);
                result.put("localActivity", getString(R.string.aurora_local_activity));
                result.put("noLocalActivity", getString(R.string.aurora_no_local_activity));
                result.put("localProbability", getString(R.string.aurora_local_probability));
                result.put("unavailable", getString(R.string.aurora_unavailable));
                result.put("source", AuroraForecast.MAP);
                result.put("mapLabel", getString(R.string.aurora_map));
                result.put("forecast", getString(R.string.aurora_map_forecast));
                result.put("intensity", getString(R.string.aurora_map_intensity));
                result.put("low", getString(R.string.aurora_map_low));
                result.put("high", getString(R.string.aurora_map_high));
                result.put("loading", getString(R.string.aurora_loading));
                return result;
            }
            result.put("observed", getString(R.string.radar_observed));
            result.put("latest", getString(R.string.radar_latest));
            result.put("loading", getString(R.string.radar_loading));
            result.put("noTiles", getString(R.string.radar_no_tiles));
            result.put("mapLabel", getString(R.string.radar_map));
            result.put("timelineLabel", getString(R.string.radar_timeline));
            result.put("play", getString(R.string.radar_play));
            result.put("pause", getString(R.string.radar_pause));
            result.put("international", layer == Layer.RAINVIEWER);
            result.put("frameCount", RADAR_FRAME_COUNT);
            result.put("providerLabel", getString(R.string.radar_provider));
            result.put("lightning", getString(R.string.radar_lightning));
            result.put("lightningMaxAge", LIGHTNING_MAX_AGE_MS);
        } catch (JSONException error) {
            throw new IllegalStateException(error);
        }
        return result;
    }

    private void loadSatellite() {
        try {
            JSONObject products = null;
            try {
                products = SatelliteImagery.regionalFrames(getIntent().getDoubleExtra("lat", 42),
                        getIntent().getDoubleExtra("lon", 12));
            } catch (Exception unavailable) {
                android.util.Log.w("SkyHere", "Meteosat imagery unavailable", unavailable);
            }
            if (products == null) {
                org.json.JSONArray frames = SatelliteImagery.recentFrames();
                if (frames.length() == 0) {
                    showMapError(R.string.satellite_unavailable);
                    return;
                }
                products = new JSONObject().put("infrared", new JSONObject().put("frames", frames));
            }
            String payload = products.toString();
            runOnUiThread(() -> evaluate("setProducts(" + payload + ")"));
        } catch (Exception error) {
            android.util.Log.w("SkyHere", "NOAA satellite imagery unavailable", error);
            showMapError(R.string.satellite_unavailable);
        }
    }

    private void showMapError(int message) {
        runOnUiThread(() -> evaluate("status(" + JSONObject.quote(getString(message)) + ")"));
    }

    private EarthquakeFeed.Catalog earthquakeCatalog() {
        String catalog = getIntent().getStringExtra("earthquakeCatalog");
        return catalog == null ? EarthquakeFeed.Catalog.INGV : EarthquakeFeed.Catalog.valueOf(catalog);
    }

    private void loadEarthquakes() {
        Intent options = getIntent();
        try {
            org.json.JSONArray events = new org.json.JSONArray();
            int minimum = options.getIntExtra("minimumMagnitude", 0);
            for (EarthquakeFeed.Event event : EarthquakeFeed.recent(options.getDoubleExtra("lat", 42),
                    options.getDoubleExtra("lon", 12), options.getIntExtra("radiusKm", EarthquakeFeed.DEFAULT_RADIUS),
                    earthquakeCatalog())) {
                if (event.matchesMagnitude(minimum)) events.put(event.mapData());
            }
            runOnUiThread(() -> evaluate("showEarthquakes(" + events + ")"));
        } catch (Exception error) {
            android.util.Log.w("SkyHere", "Earthquake map unavailable", error);
            showMapError(R.string.earthquake_unavailable);
        }
    }

    private void loadVisibilityPoint(Uri request) {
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

        Intent options = getIntent();
        LocalDate date = LocalDate.parse(options.getStringExtra("eventDate"));
        String catalog = options.getStringExtra("catalogUrl");
        boolean useCatalog = catalog != null && catalog.equals(options.getStringExtra("detailsUrl"));
        String url = useCatalog ? catalog : EclipseCatalog.localDetailsUrl(date, latitude, longitude);
        String label = getString(useCatalog ? R.string.transit_open_nasa : R.string.eclipse_open_timeanddate);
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
            String kind = getIntent().getStringExtra("visibilityKind");
            if ("transit".equals(kind)) {
                TransitCatalog.Event event = TransitCatalog.atDate(date, latitude, longitude);
                visible = event != null;
                describe = zone -> VisibilityPointDetails.transit(this, event, zone, clock24);
            } else {
                EclipseCatalog.Event event = EclipseCatalog.atDate(this, date, "lunar".equals(kind), latitude, longitude);
                visible = event != null;
                describe = zone -> VisibilityPointDetails.eclipse(this, event, zone, clock24);
            }
        } catch (Exception error) {
            android.util.Log.w("SkyHere", "Offline visibility details unavailable", error);
            sendVisibilityPoint(sequence, new JSONArray().put(getString(R.string.visibility_point_unavailable)), url, label);
            return;
        }
        boolean atPlace = Math.abs(latitude - getIntent().getDoubleExtra("lat", Double.NaN)) < .0001
                && Math.abs(longitude - getIntent().getDoubleExtra("lon", Double.NaN)) < .0001;
        String placeZone = getIntent().getStringExtra("timeZone");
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
        runOnUiThread(() -> evaluate(script));
    }

    private void resolveVisibilityPlace(int sequence, double latitude, double longitude) {
        if (!Geocoder.isPresent()) return;
        Geocoder geocoder = new Geocoder(this, Locale.forLanguageTag(getString(R.string.app_language_tag)));
        java.util.function.Consumer<List<Address>> resolved = addresses -> {
            if (addresses == null || addresses.isEmpty()) return;
            Address address = addresses.get(0);
            String city = address.getLocality();
            if (city == null) city = address.getSubAdminArea();
            if (city == null) return;
            String name = city;
            runOnUiThread(() -> evaluate("setVisibilityPlace(" + sequence + "," + JSONObject.quote(name) + ")"));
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

    private void loadAurora() {
        try {
            AuroraForecast forecast = AuroraForecast.load();
            if (!forecast.isCurrentAt(java.time.Instant.now())) {
                runOnUiThread(() -> evaluate("status(" + JSONObject.quote(getString(R.string.aurora_unavailable)) + ")"));
                return;
            }
            String grid = forecast.mapGrid();
            runOnUiThread(() -> evaluate("setAurora(" + JSONObject.quote(grid) + ","
                    + forecast.forecastTime.toEpochMilli() + ")"));
        } catch (Exception error) {
            android.util.Log.w("SkyHere", "NOAA aurora map unavailable", error);
            runOnUiThread(() -> evaluate("status(" + JSONObject.quote(getString(R.string.aurora_unavailable)) + ")"));
        }
    }


    private void loadInternationalRadar() {
        try {
            double latitude = getIntent().getDoubleExtra("lat", 42);
            double longitude = getIntent().getDoubleExtra("lon", 12);
            if (!RainViewerRadar.covers(latitude, longitude, userAgent())) {
                runOnUiThread(() -> evaluate("setRadarError(true," + JSONObject.quote(getString(R.string.radar_no_coverage)) + ")"));
                return;
            }
            JSONArray frames = RainViewerRadar.frames(userAgent());
            runOnUiThread(() -> evaluate("setRainViewerFrames(" + frames + ")"));
        } catch (Exception error) {
            android.util.Log.w("SkyHere", "RainViewer radar unavailable", error);
            runOnUiThread(() -> evaluate("setRadarError(true," + JSONObject.quote(getString(R.string.radar_unavailable)) + ")"));
        }
    }

    private void loadLatest() {
        try {
            JSONObject product = new JSONObject(HttpText.read(METADATA, 8000,
                    "Origin", "https://radar.protezionecivile.it", "User-Agent", userAgent()))
                    .getJSONArray("lastProducts").getJSONObject(0);
            long time = product.getLong("time");
            long step = Duration.parse(product.getString("period")).toMillis();
            runOnUiThread(() -> evaluate("setRadarTime(" + time + "," + step + ")"));
            loadLightning(time, step);
        } catch (Exception error) {
            android.util.Log.w("SkyHere", "Radar-DPC metadata unavailable", error);
            runOnUiThread(() -> evaluate("setRadarError(false," + JSONObject.quote(getString(R.string.radar_unavailable)) + ")"));
        }
    }

    private void loadLightning(long latest, long radarStep) {
        long newestBin = Math.floorDiv(latest, LIGHTNING_STEP_MS) * LIGHTNING_STEP_MS;
        long oldest = latest - (RADAR_FRAME_COUNT - 1) * radarStep - LIGHTNING_MAX_AGE_MS;
        for (long time = newestBin; time >= oldest && !Thread.currentThread().isInterrupted();
             time -= LIGHTNING_STEP_MS) {
            try {
                // The public bucket answers 403 or 404 for a missing time slot.
                byte[] frame = HttpText.bytesIfOk(LIGHTNING_ROOT + time + ".bin", 2000, "User-Agent", userAgent());
                if (frame == null) continue;
                String encoded = android.util.Base64.encodeToString(frame, android.util.Base64.NO_WRAP);
                long binTime = time;
                runOnUiThread(() -> evaluate("setLightningFrame(" + binTime + "," + JSONObject.quote(encoded) + ")"));
            } catch (IOException error) {
                android.util.Log.d("SkyHere", "Radar-DPC lightning frame unavailable", error);
            }
        }
    }

    private void evaluate(String code) {
        if (!isFinishing() && !isDestroyed() && web != null) web.evaluateJavascript(code, null);
    }

    /**
     * The media type of a page, script or style sheet of the maps in assets/radar, or null for any
     * other path, which the WebView then does not get from the app.
     */
    static String mapAssetType(String path) {
        if (path == null || !path.startsWith("/radar/") || path.contains("..") || path.indexOf('/', 7) >= 0) return null;
        if (path.endsWith(".html")) return "text/html";
        if (path.endsWith(".js")) return "application/javascript";
        if (path.endsWith(".css")) return "text/css";
        return null;
    }

    /** Labels for the ISPRA ITHACA fault layer of the earthquake map; codes as in ithaca-faults.js. */
    private JSONObject faultStrings() throws org.json.JSONException {
        org.json.JSONArray activity = new org.json.JSONArray();
        for (int label : new int[]{R.string.fault_activity_historical, R.string.fault_activity_holocene,
                R.string.fault_activity_glacial, R.string.fault_activity_late_pleistocene,
                R.string.fault_activity_middle_pleistocene, R.string.fault_activity_investigate,
                R.string.fault_activity_debated}) {
            activity.put(getString(label));
        }
        JSONObject kinematics = new JSONObject()
                .put("N", getString(R.string.fault_normal)).put("R", getString(R.string.fault_reverse))
                .put("T", getString(R.string.fault_strike_slip))
                .put("TD", getString(R.string.fault_strike_slip_right)).put("TS", getString(R.string.fault_strike_slip_left))
                .put("NOD", getString(R.string.fault_oblique_normal)).put("NOS", getString(R.string.fault_oblique_normal))
                .put("ROD", getString(R.string.fault_oblique_reverse)).put("ROS", getString(R.string.fault_oblique_reverse))
                .put("A", getString(R.string.fault_anticline));
        return new JSONObject().put("title", getString(R.string.faults_title))
                .put("lastActivity", getString(R.string.fault_last_activity)).put("activity", activity)
                .put("kinematics", kinematics)
                .put("attribution", "<a href=\"https://ithaca.isprambiente.it/\">ISPRA ITHACA</a> · CC BY 4.0");
    }

    private String userAgent() {
        return "SkyHere/" + getString(R.string.sky_version_name) + USER_AGENT_PROJECT;
    }

    @Override protected void onPause() {
        evaluate("typeof setPlaying === 'function' && setPlaying(false)");
        if (web != null) web.onPause();
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        if (web != null) web.onResume();
    }

    @Override protected void onDestroy() {
        network.shutdownNow();
        if (web != null) {
            ((LinearLayout) web.getParent()).removeView(web);
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
