package it.skynow.app.maps;

import it.skynow.app.seismic.EarthquakePreferences;
import it.skynow.app.net.Background;
import it.skynow.app.net.RepositoryData;
import it.skynow.app.net.HttpText;
import it.skynow.app.R;
import it.skynow.app.SkyTheme;
import it.skynow.app.astronomy.AuroraForecast;
import it.skynow.app.seismic.EarthquakeFeed;
import it.skynow.app.weather.AirQualityBand;

import android.app.Activity;
import android.content.Intent;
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
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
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
        ECLIPSE("eclipse", R.string.eclipse_map_title),
        DAY_NIGHT("day-night", R.string.day_night_map_title),
        TIME_ZONES("day-night", R.string.time_zones_map_title),
        DISTANCE("measure", R.string.distance_map_title),
        WEBCAMS("webcams", R.string.weather_webcams_nearby);

        final String page;
        final int title;

        Layer(String page, int title) {
            this.page = ASSET_ORIGIN + "/radar/" + page + ".html";
            this.title = title;
        }
    }
    private static final String USER_AGENT_PROJECT = " (+https://github.com/bettisfr/skyhere)";
    private static final String FAULTS_PATH = "/radar/ithaca-faults.json";
    private final ExecutorService network = Executors.newSingleThreadExecutor();
    private WebView web;
    private Layer layer;
    private String selectedEarthquake;
    private EclipseMap eclipseMap;

    @Override protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(SkyTheme.withPreference(base));
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        String requested = getIntent().getStringExtra("layer");
        layer = requested == null ? Layer.RADAR : Layer.valueOf(requested);
        if (layer == Layer.ECLIPSE) eclipseMap = new EclipseMap(this, network, this::evaluate);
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
                if (isNoaaInfrared(url)) return infraredWithoutMap(url);
                if (!"https".equals(url.getScheme()) || !"appassets.androidplatform.net".equals(url.getHost())) return null;
                String path = url.getPath();
                if (FAULTS_PATH.equals(path)) return faults();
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
                    eclipseMap.selectPoint(uri);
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
                if (layer == Layer.WEBCAMS) {
                    network.execute(() -> WebcamCatalog.refresh(RadarActivity.this,
                            catalog -> runOnUiThread(() -> evaluate("showWebcams(" + catalog + ")")),
                            () -> runOnUiThread(() -> evaluate("catalogUnavailable()"))));
                    return;
                }
                if (layer == Layer.AIR_QUALITY || layer == Layer.ECLIPSE || layer == Layer.DAY_NIGHT
                        || layer == Layer.TIME_ZONES || layer == Layer.DISTANCE
                        || selectedEarthquake != null) return;
                MapLayerLoader loader = new MapLayerLoader(RadarActivity.this, getIntent(), earthquakeCatalog(),
                        userAgent(), code -> runOnUiThread(() -> evaluate(code)));
                if (layer == Layer.RADAR) Background.IO.execute(loader::loadInternationalRadar);
                network.execute(() -> loader.load(layer));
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
            result.put("mapStyle", MapStyle.name(this));
            result.put("darkBasemap", SkyTheme.isDark(this) && !MapStyle.lightInDarkTheme(this));
            result.put("language", getString(R.string.app_language_tag));
            result.put("updated", getString(R.string.map_updated));
            if (layer == Layer.WEBCAMS) {
                result.put("webcams", WebcamCatalog.local(this));
                result.put("webcamLive", getString(R.string.weather_webcams_live));
                result.put("webcamCatalog", getString(R.string.weather_webcams_catalog));
                result.put("webcamLoading", getString(R.string.weather_webcams_loading));
                result.put("webcamUnavailable", getString(R.string.weather_webcams_unavailable));
                result.put("webcamItaly", getString(R.string.weather_webcams_italy));
            }
            if (layer == Layer.ECLIPSE) {
                eclipseMap.parameters(result);
                return result;
            }
            if (layer == Layer.DISTANCE) {
                result.put("mapLabel", getString(R.string.distance_map));
                result.put("place", options.getStringExtra("place"));
                result.put("tapHint", getString(R.string.distance_tap_hint));
                result.put("bearing", getString(R.string.distance_bearing));
                result.put("moreHint", getString(R.string.distance_more_hint));
                result.put("total", getString(R.string.distance_total));
                result.put("undo", getString(R.string.distance_undo));
                result.put("reset", getString(R.string.distance_reset));
                result.put("openSea", getString(R.string.day_night_open_sea));
                result.put("directions", new org.json.JSONArray(java.util.Arrays.asList(getResources().getStringArray(R.array.compass_points))));
                return result;
            }
            if (layer == Layer.DAY_NIGHT || layer == Layer.TIME_ZONES) {
                result.put("mode", layer == Layer.TIME_ZONES ? "zones" : "light");
                String clockPlaces = options.getStringExtra("clockPlaces");
                if (layer == Layer.TIME_ZONES && clockPlaces != null) {
                    result.put("clockPlaces", new org.json.JSONArray(clockPlaces));
                    result.put("clockPlaceId", options.getLongExtra("clockPlaceId", 0));
                }
                result.put("mapLabel", getString(layer == Layer.TIME_ZONES ? R.string.time_zones_map : R.string.day_night_map));
                result.put("day", getString(R.string.day_night_legend_day));
                result.put("twilight", getString(R.string.day_night_legend_twilight));
                result.put("night", getString(R.string.day_night_legend_night));
                result.put("sun", getString(R.string.day_night_sun));
                result.put("nadir", getString(R.string.day_night_nadir));
                result.put("parallels", new org.json.JSONArray(java.util.Arrays.asList(getResources().getStringArray(R.array.day_night_parallels))));
                result.put("stateDay", getString(R.string.day_night_state_day));
                result.put("stateCivil", getString(R.string.day_night_state_civil));
                result.put("stateNautical", getString(R.string.day_night_state_nautical));
                result.put("stateAstronomical", getString(R.string.day_night_state_astronomical));
                result.put("stateNight", getString(R.string.day_night_state_night));
                result.put("solarTime", getString(R.string.day_night_solar_time));
                result.put("sunrise", getString(R.string.day_night_sunrise));
                result.put("sunset", getString(R.string.day_night_sunset));
                result.put("daylight", getString(R.string.day_night_daylight));
                result.put("polarDay", getString(R.string.day_night_polar_day));
                result.put("polarNight", getString(R.string.day_night_polar_night));
                result.put("locating", getString(R.string.day_night_locating));
                result.put("openSea", getString(R.string.day_night_open_sea));
                result.put("localTime", getString(R.string.day_night_local_time));
                result.put("place", options.getStringExtra("place"));
                result.put("zoneStrip", getString(R.string.time_zone_strip));
                result.put("zoneName", getString(R.string.time_zone_popup_zone));
                result.put("zoneLocalTime", getString(R.string.time_zone_popup_time));
                result.put("zoneDifference", getString(R.string.time_zone_popup_difference));
                result.put("zoneSame", getString(R.string.time_zone_popup_same));
                result.put("nextDay", getString(R.string.clock_next_day));
                result.put("previousDay", getString(R.string.clock_previous_day));
                result.put("cardinals", new org.json.JSONArray(java.util.Arrays.asList(getResources().getStringArray(R.array.cardinal_points))));
                return result;
            }
            if (layer == Layer.EARTHQUAKES) {
                int radius = options.getIntExtra("radiusKm", EarthquakePreferences.DEFAULT_RADIUS);
                double minimum = options.getDoubleExtra("minimumMagnitude", 0);
                result.put("radiusKm", radius);
                String scope = getString(R.string.earthquake_map_scope, radius);
                if (minimum > 0) scope += " · " + getString(R.string.earthquake_magnitude_threshold, minimum);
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
                            .put("color", String.format(java.util.Locale.ROOT, "#%06x", getColor(band.colorRes) & 0x00ffffff)));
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
            result.put("frameCount", MapLayerLoader.RADAR_FRAME_COUNT);
            result.put("providerLabel", getString(R.string.radar_provider));
            result.put("rain", getString(R.string.radar_rain));
            result.put("snow", getString(R.string.radar_snow));
            result.put("lightning", getString(R.string.radar_lightning));
            result.put("lightningMaxAge", MapLayerLoader.LIGHTNING_MAX_AGE_MS);
        } catch (JSONException error) {
            throw new IllegalStateException(error);
        }
        return result;
    }

    private EarthquakeFeed.Catalog earthquakeCatalog() {
        String catalog = getIntent().getStringExtra("earthquakeCatalog");
        return catalog == null ? EarthquakeFeed.Catalog.INGV : EarthquakeFeed.Catalog.valueOf(catalog);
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

    /** The fault table, downloaded the first time it is asked for. Runs on a thread of the WebView. */
    private WebResourceResponse faults() {
        try {
            return new WebResourceResponse("application/json", "UTF-8",
                    new java.io.FileInputStream(RepositoryData.file(this, "faults/ithaca-faults.json")));
        } catch (IOException error) {
            android.util.Log.w("SkyHere", "Faults unavailable", error);
            return new WebResourceResponse("text/plain", "UTF-8", 503, "Unavailable", java.util.Map.of(),
                    new java.io.ByteArrayInputStream(new byte[0]));
        }
    }

    /** Labels for the ISPRA ITHACA fault layer of the earthquake map; codes as in data/faults. */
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
        return new JSONObject().put("title", getString(R.string.faults_title)).put("unavailable", getString(R.string.faults_unavailable))
                .put("lastActivity", getString(R.string.fault_last_activity)).put("activity", activity)
                .put("kinematics", kinematics)
                .put("attribution", "<a href=\"https://ithaca.isprambiente.it/\">ISPRA ITHACA</a> · CC BY 4.0");
    }

    /** A frame of NOAA's infrared mosaic, which has coastlines, borders and a grid drawn into it. */
    static boolean isNoaaInfrared(Uri url) {
        String path = url.getPath();
        return "https".equals(url.getScheme()) && "www.ospo.noaa.gov".equals(url.getHost())
                && path != null && path.contains("/GMGSI/") && path.endsWith(".gif");
    }

    /**
     * The infrared frame with its magenta borders and cyan grid painted over in grey, which become thick bands
     * when zoomed in; the base map underneath still shows the coastlines. Null leaves the frame as it is.
     */
    private final java.util.LinkedHashMap<String, byte[]> cleanedFrames = new java.util.LinkedHashMap<>(16, .75f, true) {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, byte[]> eldest) { return size() > 10; }
    };

    private WebResourceResponse infraredWithoutMap(Uri url) {
        byte[] cached;
        synchronized (cleanedFrames) { cached = cleanedFrames.get(url.toString()); }
        if (cached != null) return jpegResponse(cached);
        try {
            byte[] gif = HttpText.bytes(url.toString(), 20000);
            android.graphics.Bitmap frame = android.graphics.BitmapFactory.decodeByteArray(gif, 0, gif.length);
            if (frame == null) return null;
            int width = frame.getWidth();
            int height = frame.getHeight();
            int[] pixels = new int[width * height];
            frame.getPixels(pixels, 0, width, 0, 0, width, height);
            frame.recycle();
            OverlayCleaner.clean(pixels, width, height);
            android.graphics.Bitmap cleaned = android.graphics.Bitmap.createBitmap(pixels, width, height,
                    android.graphics.Bitmap.Config.ARGB_8888);
            java.io.ByteArrayOutputStream jpeg = new java.io.ByteArrayOutputStream();
            cleaned.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, jpeg);
            cleaned.recycle();
            byte[] bytes = jpeg.toByteArray();
            synchronized (cleanedFrames) { cleanedFrames.put(url.toString(), bytes); }
            return jpegResponse(bytes);
        } catch (Exception | OutOfMemoryError error) {
            android.util.Log.w("SkyHere", "Infrared frame kept with its map", error);
            return null;
        }
    }

    private static WebResourceResponse jpegResponse(byte[] bytes) {
        java.util.Map<String, String> headers = new java.util.HashMap<>();
        headers.put("Access-Control-Allow-Origin", "*");
        headers.put("Cache-Control", "max-age=3600");
        return new WebResourceResponse("image/jpeg", null, 200, "OK", headers, new java.io.ByteArrayInputStream(bytes));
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
