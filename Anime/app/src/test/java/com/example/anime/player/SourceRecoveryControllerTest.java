package com.example.anime.player;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SourceRecoveryControllerTest {
    private final List<Runnable> tasks = new ArrayList<>();
    private long delay;
    private int retries;
    private boolean allowed = true;
    private boolean prolonged;
    private final EpisodePlayerScheduler queue = new EpisodePlayerScheduler() {
        public void postDelayed(Runnable task, long ms) { tasks.add(task); delay = ms; }
        public void remove(Runnable task) { tasks.remove(task); }
        public void clear() { tasks.clear(); }
    };
    private final SourceRecoveryController controller = new SourceRecoveryController(new SourceRecoveryController.Host() {
        public boolean canRetry() { return allowed; }
        public void retry() { retries++; }
        public void showWaiting(boolean value) { prolonged = value; }
    }, queue);

    @Test public void failuresUseBackoffAndExposeActionsAfterSecondAttempt() {
        controller.setForeground(true); controller.failed();
        assertEquals(30_000, delay); assertFalse(prolonged);
        run(); controller.failed();
        assertEquals(60_000, delay); assertTrue(prolonged);
        run(); controller.failed(); assertEquals(120_000, delay);
        run(); controller.failed(); assertEquals(240_000, delay);
        run(); controller.failed(); assertEquals(300_000, delay);
        run(); controller.failed(); assertEquals(300_000, delay);
    }
    @Test public void backgroundCancelsRetriesAndResumeSchedulesOnlyOne() {
        controller.setForeground(true); controller.failed();
        Runnable stale = tasks.get(0);
        controller.setForeground(false); stale.run();
        assertEquals(0, retries); assertTrue(tasks.isEmpty());
        controller.setForeground(true); controller.setForeground(true);
        assertEquals(1, tasks.size()); run(); assertEquals(1, retries);
    }
    @Test public void activePlaybackIsNeverReplacedByRecovery() {
        controller.setForeground(true); controller.failed(); allowed = false;
        run(); assertEquals(0, retries); assertEquals(1, tasks.size());
        controller.reset(); assertTrue(tasks.isEmpty());
    }
    @Test public void previousEpisodeTimerCannotRetryNewEpisode() {
        controller.setForeground(true); controller.failed(); Runnable old = tasks.get(0);
        controller.reset(); controller.failed(); old.run();
        assertEquals(0, retries); run(); assertEquals(1, retries);
    }
    @Test public void manualRetryIsImmediateAndDoesNotDuplicateAutomaticWork() {
        controller.setForeground(true); controller.failed(); controller.retryNow(); controller.retryNow();
        assertEquals(1, retries); assertTrue(tasks.isEmpty());
    }
    @Test public void releaseRejectsAlreadyDequeuedTimer() {
        controller.setForeground(true); controller.failed(); Runnable old = tasks.get(0);
        controller.release(); old.run(); assertEquals(0, retries);
    }
    private void run() { tasks.remove(0).run(); }
}
