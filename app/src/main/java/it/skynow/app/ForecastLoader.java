package it.skynow.app;

import android.app.Activity;
import android.content.Context;
import it.skynow.app.weather.ForecastCache;
import it.skynow.app.weather.OpenMeteo;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import android.os.SystemClock;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import org.json.JSONObject;

/** Delivers only the latest forecast request. Requests and invalidation are owned by the UI thread. */
final class ForecastLoader {
    record Result(JSONObject forecast, String serialized, Instant updatedAt) {
        void cache(Context context, double lat, double lon, String place, String country, String region) {
            ForecastCache.write(context, serialized, updatedAt, lat, lon, place, country, region);
        }
    }

    private static final long REFRESH_INTERVAL_MS = 5 * 60 * 1000;
    private final Activity activity;
    private final Executor network;
    private int generation;
    private boolean loading;
    private long attemptedAt;
    private ZonedDateTime forecastHour;

    boolean isLoading() { return loading; }

    boolean refreshDue(JSONObject forecast) {
        return SystemClock.elapsedRealtime() - attemptedAt >= REFRESH_INTERVAL_MS
                || !hour(forecast).equals(forecastHour);
    }

    private static ZonedDateTime hour(JSONObject forecast) {
        return Instant.now().atZone(ZoneId.of(forecast.optString("timezone", "UTC")))
                .truncatedTo(ChronoUnit.HOURS);
    }

    ForecastCache cached() { return ForecastCache.read(activity); }

    ForecastLoader(Activity activity, Executor network) {
        this.activity = activity;
        this.network = network;
    }

    void invalidate() {
        generation++;
        loading = false;
    }

    void request(double lat, double lon, JSONObject previous, Consumer<Result> ready, Runnable unavailable) {
        int request = ++generation;
        loading = true;
        if (previous != null) forecastHour = hour(previous);
        attemptedAt = SystemClock.elapsedRealtime();
        network.execute(() -> {
            Result result;
            try {
                JSONObject forecast = OpenMeteo.forecast(lat, lon);
                result = new Result(forecast, forecast.toString(), Instant.now());
            } catch (Exception error) {
                android.util.Log.w("MeteoLocale", "Forecast request failed", error);
                deliver(request, unavailable);
                return;
            }
            deliver(request, () -> {
                forecastHour = hour(result.forecast());
                ready.accept(result);
            });
        });
    }

    private void deliver(int request, Runnable callback) {
        activity.runOnUiThread(() -> {
            if (request == generation && !activity.isDestroyed()) {
                loading = false;
                callback.run();
            }
        });
    }
}
