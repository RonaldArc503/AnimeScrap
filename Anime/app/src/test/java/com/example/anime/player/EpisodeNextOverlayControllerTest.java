package com.example.anime.player;

import org.junit.Test;
import static org.junit.Assert.*;
import static com.example.anime.player.EpisodeControlsTestSupport.*;

public class EpisodeNextOverlayControllerTest {
    private final Scheduler queue = new Scheduler();
    private boolean advancing = true;
    private final EpisodeNextOverlayController overlay = new EpisodeNextOverlayController(
            null, null, null, () -> advancing, () -> fail("No auto navigation from ticker"), queue);

    @Test public void hundredSecondThresholdAndRoundingArePreserved() {
        sync(100_001, true);
        assertFalse(overlay.isShown());
        sync(99_001, true);
        assertTrue(overlay.isShown());
        assertEquals(100, overlay.getRemainingSeconds());
    }

    @Test public void invalidSessionOrUnavailableNextEpisodeDoesNotShow() {
        overlay.show(20, 0, "https://example.test/serie", true);
        overlay.show(20, 3, null, true);
        overlay.show(20, 3, "", true);
        sync(20_000, false);
        assertFalse(overlay.isShown());
        assertTrue(queue.tasks.isEmpty());
    }

    @Test public void countdownAdvancesEverySecondOnlyWhenPlaying() {
        sync(20_000, true);
        tick().run();
        assertEquals(19, overlay.getRemainingSeconds());
        advancing = false;
        tick().run();
        assertEquals(19, overlay.getRemainingSeconds());
    }

    @Test public void seekOutsideWindowOrUnavailableNextEpisodeHidesOverlay() {
        sync(20_000, true);
        sync(101_000, true);
        assertFalse(overlay.isShown());
        assertFalse(hasTicker());
        sync(20_000, true);
        sync(20_000, false);
        assertFalse(overlay.isShown());
    }

    @Test public void remainingCorrectionKeepsTwoSecondTolerance() {
        sync(20_000, true);
        sync(18_000, true);
        assertEquals(20, overlay.getRemainingSeconds());
        sync(17_000, true);
        assertEquals(17, overlay.getRemainingSeconds());
    }

    @Test public void resumeRestartsOnlyOneTickerAndNotWhilePaused() {
        sync(20_000, true);
        overlay.stopCountdownTicker();
        assertFalse(hasTicker());
        overlay.onResume(true);
        assertFalse(hasTicker());
        overlay.onResume(false);
        overlay.onResume(false);
        assertEquals(1, queue.tasks.values().stream().filter(delay -> delay == 1000L).count());
    }

    @Test public void zeroRemainingKeepsManualButtonWithoutAutoNavigation() {
        sync(1000, true);
        tick().run();
        assertEquals(0, overlay.getRemainingSeconds());
        assertFalse(hasTicker());
        sync(0, true);
        assertTrue(overlay.isShown());
        assertEquals(0, overlay.getRemainingSeconds());
        assertFalse(hasTicker());
        sync(0, true);
        overlay.onResume(false);
        assertTrue(overlay.isShown());
        assertFalse(hasTicker());
    }

    @Test public void actualEndClearsLastSecondEvenInsideCorrectionTolerance() {
        sync(1000, true);
        sync(0, true);
        assertTrue(overlay.isShown());
        assertEquals(0, overlay.getRemainingSeconds());
        assertFalse(hasTicker());
    }

    @Test public void endSnapshotCanShowButtonWithoutPriorTick() {
        sync(0, true);
        assertTrue(overlay.isShown());
        assertEquals(0, overlay.getRemainingSeconds());
        assertFalse(hasTicker());
        sync(0, false);
        assertFalse(overlay.isShown());
    }

    @Test public void seekingBackAfterEndRestoresCountdownAndHidesOutsideWindow() {
        sync(0, true);
        sync(20_000, true);
        tick().run();
        assertEquals(19, overlay.getRemainingSeconds());
        sync(101_000, true);
        assertFalse(overlay.isShown());
        assertFalse(hasTicker());
    }

    @Test public void destroyClearsAllTasksAndRejectsLateTickerAndShow() {
        sync(20_000, true);
        Runnable alreadyDequeued = tick();
        overlay.destroy();
        alreadyDequeued.run();
        sync(20_000, true);
        overlay.onResume(false);
        overlay.startCountdownTicker();
        overlay.hide();
        assertFalse(overlay.isShown());
        assertTrue(queue.tasks.isEmpty());
        assertEquals(1, queue.clears);
    }

    @Test public void dynamicRemainingSecondsAboveHundredShowsAndCountsDown() {
        overlay.syncOverlayForRemainingMs(130_000, true, 3, "https://example.test/serie", true);
        assertTrue(overlay.isShown());
        assertEquals(130, overlay.getRemainingSeconds());
        tick().run();
        assertEquals(129, overlay.getRemainingSeconds());

        overlay.syncOverlayForRemainingMs(200_000, false, 3, "https://example.test/serie", true);
        assertFalse(overlay.isShown());
    }

    private void sync(long remainingMs, Boolean available) {
        overlay.syncOverlayForRemainingMs(remainingMs, 3, "https://example.test/serie", available);
    }
    private boolean hasTicker() { return queue.tasks.containsValue(1000L); }
    private Runnable tick() {
        Runnable task = queue.tasks.entrySet().stream().filter(entry -> entry.getValue() == 1000L)
                .findFirst().get().getKey();
        queue.tasks.remove(task);
        return task;
    }
}
