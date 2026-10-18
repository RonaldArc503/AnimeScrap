package com.example.anime.player;

import org.junit.Test;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.*;
import static com.example.anime.player.EpisodeControlsTestSupport.*;

public class EpisodeServerTimeoutControllerTest {
    private final Scheduler queue = new Scheduler();
    private final List<String> expired = new ArrayList<>();
    private final EpisodeServerTimeoutController timeout = new EpisodeServerTimeoutController(expired::add, queue, ignored -> {});

    @Test public void unchangedAdaptiveTimeoutsAndCaps() {
        assertEquals(18000, EpisodeServerTimeoutController.calculateTimeout("generic", false, 0));
        assertEquals(45000, EpisodeServerTimeoutController.calculateTimeout("Filemoon", false, 0));
        assertEquals(25000, EpisodeServerTimeoutController.calculateTimeout("VOE", false, 0));
        assertEquals(30000, EpisodeServerTimeoutController.calculateTimeout("Desu", false, 0));
        assertEquals(35000, EpisodeServerTimeoutController.calculateTimeout("HLS", false, 0));
        assertEquals(32000, EpisodeServerTimeoutController.calculateTimeout("mp4upload", false, 0));
        assertEquals(65000, EpisodeServerTimeoutController.calculateTimeout("Moon", false, 100));
        assertEquals(5000, EpisodeServerTimeoutController.calculateTimeout(null, true, 0));
        assertEquals(5500, EpisodeServerTimeoutController.calculateTimeout("generic", true, 100));
    }
    @Test public void currentTimeoutNotifiesItsServer() {
        timeout.startTimeout("VOE", false, 1);
        assertEquals(29000, queue.onlyDelay());
        queue.runNext();
        assertEquals(Arrays.asList("VOE"), expired);
    }
    @Test public void replacingTimeoutRejectsAlreadyDequeuedOldTask() {
        timeout.startTimeout("old", false, 0);
        Runnable old = queue.onlyTask();
        timeout.startTimeout("new", false, 0);
        old.run();
        assertTrue(expired.isEmpty());
        assertEquals(1, queue.tasks.size());
        queue.runNext();
        assertEquals(Arrays.asList("new"), expired);
    }
    @Test public void cancelledTimeoutCannotFireEvenIfDequeued() {
        timeout.startTimeout("old", false, 0);
        Runnable old = queue.onlyTask();
        timeout.cancelTimeout();
        old.run();
        assertTrue(expired.isEmpty());
        assertTrue(queue.tasks.isEmpty());
    }
    @Test public void releaseRejectsOldTaskAndFutureStarts() {
        timeout.startTimeout("old", false, 0);
        Runnable old = queue.onlyTask();
        timeout.release();
        old.run();
        timeout.startTimeout("new", false, 0);
        assertTrue(expired.isEmpty());
        assertTrue(queue.tasks.isEmpty());
    }
}
