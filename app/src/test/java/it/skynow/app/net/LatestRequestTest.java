package it.skynow.app.net;

import org.junit.Test;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;

public class LatestRequestTest {
    private static final class QueueExecutor implements Executor {
        final Queue<Runnable> tasks = new ArrayDeque<>();
        public void execute(Runnable task) { tasks.add(task); }
        void drain() { while (!tasks.isEmpty()) tasks.remove().run(); }
    }

    @Test public void cancelsQueuedObsoleteWorkBeforeItStarts() {
        QueueExecutor worker = new QueueExecutor(), ui = new QueueExecutor();
        LatestRequest<String> request = new LatestRequest<>(worker, ui);
        List<String> calls = new ArrayList<>(), results = new ArrayList<>();
        request.start(() -> { calls.add("old"); return "old"; }, results::add, error -> fail());
        request.start(() -> { calls.add("new"); return "new"; }, results::add, error -> fail());
        worker.drain();
        assertTrue(request.isLoading());
        ui.drain();
        assertEquals(List.of("new"), calls);
        assertEquals(List.of("new"), results);
        assertFalse(request.isLoading());
    }

    @Test public void ignoresAlreadyQueuedResultsAndErrorsAfterCancellation() {
        QueueExecutor ui = new QueueExecutor();
        LatestRequest<String> request = new LatestRequest<>(Runnable::run, ui);
        List<String> results = new ArrayList<>();
        request.start(() -> "old", results::add, error -> fail());
        request.start(() -> { throw new Exception("obsolete failure"); }, results::add, error -> fail());
        request.cancel();
        ui.drain();
        assertTrue(results.isEmpty());
        assertFalse(request.isLoading());
    }

    @Test public void currentFailureFinishesLoadingAndAllowsRetry() {
        QueueExecutor ui = new QueueExecutor();
        LatestRequest<String> request = new LatestRequest<>(Runnable::run, ui);
        List<String> results = new ArrayList<>();
        request.start(() -> { throw new Exception("offline"); }, results::add,
                error -> results.add(error.getMessage()));
        ui.drain();
        assertFalse(request.isLoading());
        request.start(() -> "retry", results::add, error -> fail());
        ui.drain();
        assertEquals(List.of("offline", "retry"), results);
    }

    @Test public void replacementInterruptsRunningWork() throws Exception {
        var worker = Executors.newSingleThreadExecutor();
        // Delivery stays off the worker; no queued callback is run in this interruption check.
        LatestRequest<String> request = new LatestRequest<>(worker, ignored -> {});
        CountDownLatch started = new CountDownLatch(1), interrupted = new CountDownLatch(1), fresh = new CountDownLatch(1);
        try {
            request.start(() -> {
                started.countDown();
                try { new CountDownLatch(1).await(); }
                catch (InterruptedException stopped) { interrupted.countDown(); throw stopped; }
                return "old";
            }, value -> fail(), error -> fail());
            assertTrue(started.await(2, TimeUnit.SECONDS));
            request.start(() -> { fresh.countDown(); return "new"; }, value -> {}, error -> fail());
            assertTrue(interrupted.await(2, TimeUnit.SECONDS));
            assertTrue(fresh.await(2, TimeUnit.SECONDS));
        } finally {
            request.cancel();
            worker.shutdownNow();
        }
    }
}
