package it.skynow.app.net;

import java.util.concurrent.Callable;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.function.Consumer;

/** Owned by the UI thread; cancels replaced work and suppresses callbacks already queued for delivery. */
public final class LatestRequest<T> {
    private final Executor worker;
    private final Executor delivery;
    private FutureTask<Void> pending;
    private int generation;

    public LatestRequest(Executor worker, Executor delivery) {
        this.worker = worker;
        this.delivery = delivery;
    }

    public boolean isLoading() { return pending != null; }

    public void cancel() {
        generation++;
        if (pending != null) pending.cancel(true);
        pending = null;
    }

    public void start(Callable<T> work, Consumer<T> ready, Consumer<Exception> failed) {
        cancel();
        int request = generation;
        pending = new FutureTask<>(() -> {
            T value;
            try {
                value = work.call();
            } catch (Exception error) {
                deliver(request, () -> failed.accept(error));
                return null;
            }
            deliver(request, () -> ready.accept(value));
            return null;
        });
        worker.execute(pending);
    }

    private void deliver(int request, Runnable callback) {
        delivery.execute(() -> {
            if (request != generation) return;
            pending = null;
            callback.run();
        });
    }
}
