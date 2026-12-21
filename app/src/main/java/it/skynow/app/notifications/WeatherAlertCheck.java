package it.skynow.app.notifications;

import android.app.job.JobParameters;
import android.app.job.JobService;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Periodic background check behind {@link WeatherAlerts}. */
public final class WeatherAlertCheck extends JobService {
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private final Map<Integer, Future<?>> pending = new HashMap<>();

    @Override public boolean onStartJob(JobParameters params) {
        pending.put(params.getJobId(), WORKER.submit(() -> {
            boolean retry = false;
            try {
                WeatherAlerts.check(this);
            } catch (Exception error) {
                retry = true;
                android.util.Log.w("SkyHere", "Weather warning background check failed", error);
            }
            if (!Thread.currentThread().isInterrupted()) jobFinished(params, retry);
        }));
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) {
        Future<?> task = pending.remove(params.getJobId());
        if (task != null) task.cancel(true);
        return true;
    }
}
