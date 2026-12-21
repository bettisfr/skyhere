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
import it.skynow.app.net.LatestRequest;

/** Delivers only the latest forecast request. Requests and invalidation are owned by the UI thread. */
final class ForecastLoader {
    record Result(JSONObject forecast, String serialized, Instant updatedAt) {
        void cache(Context context, double lat, double lon, String place, String country, String region) {
            ForecastCache.write(context, serialized, updatedAt, lat, lon, place, country, region);
        }
    }

    private static final long REFRESH_INTERVAL_MS = 5 * 60 * 1000;
    private final Activity activity;
    private final LatestRequest<Result> request;
    private long attemptedAt;
    private ZonedDateTime forecastHour;

    boolean isLoading() { return request.isLoading(); }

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
        request = new LatestRequest<>(network, activity::runOnUiThread);
    }

    void invalidate() {
        request.cancel();
    }

    void request(double lat, double lon, JSONObject previous, Consumer<Result> ready, Runnable unavailable) {
        if (previous != null) forecastHour = hour(previous);
        attemptedAt = SystemClock.elapsedRealtime();
        request.start(() -> {
            JSONObject forecast = OpenMeteo.forecast(lat, lon);
            return new Result(forecast, forecast.toString(), Instant.now());
        }, result -> {
            if (activity.isDestroyed()) return;
            forecastHour = hour(result.forecast());
            ready.accept(result);
        }, error -> {
            if (activity.isDestroyed()) return;
            android.util.Log.w("MeteoLocale", "Forecast request failed", error);
            unavailable.run();
        });
    }
}
