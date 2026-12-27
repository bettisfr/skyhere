package it.skynow.app.maps;

import android.content.Context;
import android.content.Intent;
import it.skynow.app.R;
import it.skynow.app.astronomy.AuroraForecast;
import it.skynow.app.net.HttpText;
import it.skynow.app.seismic.EarthquakeFeed;
import it.skynow.app.seismic.EarthquakePreferences;
import java.io.IOException;
import java.time.Duration;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONObject;

/** Loads native map feeds on a worker thread and emits updates to their WebView scripts. */
final class MapLayerLoader {
    private static final String METADATA = "https://radar-api.protezionecivile.it/findLastProductByType?type=SRI";
    private static final String LIGHTNING_ROOT = "https://s3-prod-dpc-radar-webp-cache.s3.eu-south-1.amazonaws.com/LGT/lgt_5min_";
    static final int RADAR_FRAME_COUNT = 13;
    private static final long LIGHTNING_STEP_MS = Duration.ofMinutes(5).toMillis();
    static final long LIGHTNING_MAX_AGE_MS = Duration.ofMinutes(20).toMillis();

    private final Context context;
    private final Intent options;
    private final EarthquakeFeed.Catalog catalog;
    private final String userAgent;
    private final Consumer<String> evaluate;

    MapLayerLoader(Context context, Intent options, EarthquakeFeed.Catalog catalog,
                   String userAgent, Consumer<String> evaluate) {
        this.context = context;
        this.options = options;
        this.catalog = catalog;
        this.userAgent = userAgent;
        this.evaluate = evaluate;
    }

    void load(RadarActivity.Layer layer) {
        switch (layer) {
            case AURORA -> loadAurora();
            case SATELLITE -> loadSatellite();
            case EARTHQUAKES -> loadEarthquakes();
            case RAINVIEWER -> loadInternationalRadar();
            case RADAR -> loadLatest();
            case AIR_QUALITY, ECLIPSE, DAY_NIGHT, TIME_ZONES, DISTANCE, WEBCAMS -> { }
        }
    }

    private void loadSatellite() {
        try {
            JSONObject products = null;
            try {
                products = SatelliteImagery.regionalFrames(options.getDoubleExtra("lat", 42),
                        options.getDoubleExtra("lon", 12));
            } catch (Exception unavailable) {
                android.util.Log.w("SkyHere", "Meteosat imagery unavailable", unavailable);
            }
            if (products == null) {
                JSONArray frames = SatelliteImagery.recentFrames();
                if (frames.length() == 0) {
                    showMapError(R.string.satellite_unavailable);
                    return;
                }
                products = new JSONObject().put("infrared", new JSONObject().put("frames", frames));
            }
            String payload = products.toString();
            evaluate.accept("setProducts(" + payload + ")");
        } catch (Exception error) {
            android.util.Log.w("SkyHere", "NOAA satellite imagery unavailable", error);
            showMapError(R.string.satellite_unavailable);
        }
    }

    private void showMapError(int message) {
        evaluate.accept("status(" + JSONObject.quote(context.getString(message)) + ")");
    }

    private void loadEarthquakes() {
        try {
            JSONArray events = new JSONArray();
            double minimum = options.getDoubleExtra("minimumMagnitude", 0);
            for (EarthquakeFeed.Event event : EarthquakeFeed.recent(options.getDoubleExtra("lat", 42),
                    options.getDoubleExtra("lon", 12), options.getIntExtra("radiusKm", EarthquakePreferences.DEFAULT_RADIUS),
                    catalog)) {
                if (event.matchesMagnitude(minimum)) events.put(event.mapData());
            }
            evaluate.accept("showEarthquakes(" + events + ")");
        } catch (Exception error) {
            android.util.Log.w("SkyHere", "Earthquake map unavailable", error);
            showMapError(R.string.earthquake_unavailable);
        }
    }

    private void loadAurora() {
        try {
            AuroraForecast forecast = AuroraForecast.load();
            if (!forecast.isCurrentAt(java.time.Instant.now())) {
                showMapError(R.string.aurora_unavailable);
                return;
            }
            String grid = forecast.mapGrid();
            evaluate.accept("setAurora(" + JSONObject.quote(grid) + ","
                    + forecast.forecastTime.toEpochMilli() + ")");
        } catch (Exception error) {
            android.util.Log.w("SkyHere", "NOAA aurora map unavailable", error);
            showMapError(R.string.aurora_unavailable);
        }
    }


    void loadInternationalRadar() {
        try {
            double latitude = options.getDoubleExtra("lat", 42);
            double longitude = options.getDoubleExtra("lon", 12);
            if (!RainViewerRadar.covers(latitude, longitude, userAgent)) {
                evaluate.accept("setRadarError(true," + JSONObject.quote(context.getString(R.string.radar_no_coverage)) + ")");
                return;
            }
            JSONArray frames = RainViewerRadar.frames(userAgent);
            evaluate.accept("setRainViewerFrames(" + frames + ")");
        } catch (Exception error) {
            android.util.Log.w("SkyHere", "RainViewer radar unavailable", error);
            evaluate.accept("setRadarError(true," + JSONObject.quote(context.getString(R.string.radar_unavailable)) + ")");
        }
    }

    private void loadLatest() {
        try {
            JSONObject product = new JSONObject(HttpText.read(METADATA, 8000,
                    "Origin", "https://radar.protezionecivile.it", "User-Agent", userAgent))
                    .getJSONArray("lastProducts").getJSONObject(0);
            long time = product.getLong("time");
            long step = Duration.parse(product.getString("period")).toMillis();
            evaluate.accept("setRadarTime(" + time + "," + step + ")");
            loadLightning(time, step);
        } catch (Exception error) {
            android.util.Log.w("SkyHere", "Radar-DPC metadata unavailable", error);
            evaluate.accept("setRadarError(false," + JSONObject.quote(context.getString(R.string.radar_unavailable)) + ")");
        }
    }

    private void loadLightning(long latest, long radarStep) {
        long newestBin = Math.floorDiv(latest, LIGHTNING_STEP_MS) * LIGHTNING_STEP_MS;
        long oldest = latest - (RADAR_FRAME_COUNT - 1) * radarStep - LIGHTNING_MAX_AGE_MS;
        for (long time = newestBin; time >= oldest && !Thread.currentThread().isInterrupted();
             time -= LIGHTNING_STEP_MS) {
            try {
                // The public bucket answers 403 or 404 for a missing time slot.
                byte[] frame = HttpText.bytesIfOk(LIGHTNING_ROOT + time + ".bin", 2000, "User-Agent", userAgent);
                if (frame == null) continue;
                String encoded = android.util.Base64.encodeToString(frame, android.util.Base64.NO_WRAP);
                long binTime = time;
                evaluate.accept("setLightningFrame(" + binTime + "," + JSONObject.quote(encoded) + ")");
            } catch (IOException error) {
                android.util.Log.d("SkyHere", "Radar-DPC lightning frame unavailable", error);
            }
        }
    }
}
