package it.skynow.app.notifications;

import android.app.job.JobParameters;
import android.app.job.JobService;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Future;

public final class IssAlertRefresh extends JobService {
    private final Map<Integer, Future<?>> pending = new HashMap<>();

    @Override public boolean onStartJob(JobParameters params) {
        pending.put(params.getJobId(), IssAlerts.WORKER.submit(() -> {
            boolean retry = false;
            try {
                IssAlerts.refresh(this);
            } catch (Exception error) {
                retry = true;
                android.util.Log.w("SkyHere", "Astronomy alerts could not be refreshed", error);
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
