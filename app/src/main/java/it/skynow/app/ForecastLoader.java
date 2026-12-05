package it.skynow.app;

import android.app.Activity;
import android.content.Context;
import it.skynow.app.weather.ForecastCache;
import it.skynow.app.weather.OpenMeteo;
import java.time.Instant;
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

    private final Activity activity;
    private final Executor network;
    private int generation;

    ForecastLoader(Activity activity, Executor network) {
        this.activity = activity;
        this.network = network;
    }

    void invalidate() {
        generation++;
    }

    void request(double lat, double lon, Consumer<Result> ready, Runnable unavailable) {
        int request = ++generation;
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
            deliver(request, () -> ready.accept(result));
        });
    }

    private void deliver(int request, Runnable callback) {
        activity.runOnUiThread(() -> {
            if (request == generation && !activity.isDestroyed()) callback.run();
        });
    }
}
