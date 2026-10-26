package com.example.anime.player;

import androidx.media3.common.C;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.example.anime.player.EpisodeControlsTestSupport.*;

public class EpisodePlaybackTimeCoordinatorTest {
    @Test public void startAndRestartScheduleOneQuarterSecondTick() {
        Fixture f = new Fixture();
        f.time.startTimeUpdater();
        assertEquals(250, f.timeQueue.onlyDelay());
        f.time.startTimeUpdater();
        assertEquals(1, f.timeQueue.tasks.size());
        f.timeQueue.runNext();
        assertEquals(1, f.timeQueue.tasks.size());
        assertEquals(250, f.timeQueue.onlyDelay());
    }

    @Test public void stoppingRemovesTimeTask() {
        Fixture f = new Fixture();
        f.time.startTimeUpdater();
        f.time.stopTimeUpdater();
        assertTrue(f.timeQueue.tasks.isEmpty());
    }

    @Test public void destroyBlocksAlreadyDequeuedTickAndRestart() {
        Fixture f = new Fixture();
        f.time.startTimeUpdater();
        Runnable alreadyDequeued = f.timeQueue.onlyTask();
        f.time.destroy();
        alreadyDequeued.run();
        f.time.startTimeUpdater();
        assertTrue(f.timeQueue.tasks.isEmpty());
        assertEquals(1, f.timeQueue.clears);
    }

    @Test public void durationComesFromCurrentPlayerAndRejectsUnknownValues() {
        Fixture f = new Fixture();
        assertEquals(200_000, f.time.getVideoDurationMs());
        f.host.duration = C.TIME_UNSET;
        assertEquals(0, f.time.getVideoDurationMs());
        f.host.duration = 0;
        assertEquals(0, f.time.getVideoDurationMs());
    }

    @Test public void invalidationPreservesMonotonicGeneration() {
        Fixture f = new Fixture();
        long initial = f.time.getPlaybackTimingGeneration();
        f.time.invalidatePlaybackTiming();
        f.time.invalidatePlaybackTiming();
        assertEquals(initial + 2, f.time.getPlaybackTimingGeneration());
    }

    @Test public void watchedThresholdTriggersAtNinetyPercentOnlyWhileAdvancing() {
        Fixture f = new Fixture();
        // 90% de 200_000 = 180_000
        f.time.syncOverlayFromRealPosition(200_000, 179_999, true);
        assertEquals(0, f.host.watchedMarks);
        f.time.syncOverlayFromRealPosition(200_000, 180_000, false);
        assertEquals(0, f.host.watchedMarks);
        f.time.syncOverlayFromRealPosition(200_000, 180_000, true);
        f.time.syncOverlayFromRealPosition(200_000, 190_000, true);
        assertEquals(1, f.host.watchedMarks);
    }

    @Test public void stalePlayerCannotUpdateOverlayOrMarkWatched() {
        Fixture f = new Fixture();
        Playback stale = new Playback();
        stale.position = 190_000;
        f.time.syncOverlayFromActiveExoPlayer(stale.player);
        assertEquals(0, f.host.watchedMarks);
    }

    @Test public void timeFormattingAndParsingAreUnchanged() {
        assertEquals("01:01", EpisodePlaybackTimeCoordinator.formatTime(61_000));
        assertEquals("1:01:01", EpisodePlaybackTimeCoordinator.formatTime(3_661_000));
        assertEquals(3_661_000, EpisodePlaybackTimeCoordinator.parseTimeToMs("1:01:01"));
        assertEquals(0, EpisodePlaybackTimeCoordinator.parseTimeToMs("--:--"));
    }

    @Test public void autoNextAt90sTriggersOnlyWhenEnabledAdvancingAndNextAvailable() {
        Fixture f = new Fixture();
        // Case 1: Deshabilitado -> restantes 85s (200_000 - 115_000 = 85_000) no dispara auto-next
        f.host.autoNextEnabled = false;
        f.time.syncOverlayFromRealPosition(200_000, 115_000, true);
        assertEquals(0, f.host.autoNextTriggerCount);

        // Case 2: Habilitado, pero restan >90s (200_000 - 105_000 = 95_000) -> no dispara
        f.host.autoNextEnabled = true;
        f.time.syncOverlayFromRealPosition(200_000, 105_000, true);
        assertEquals(0, f.host.autoNextTriggerCount);

        // Case 3: Habilitado, reproduciendo, y restan <= 90s (200_000 - 110_000 = 90_000) -> dispara
        f.time.syncOverlayFromRealPosition(200_000, 110_000, true);
        assertEquals(1, f.host.autoNextTriggerCount);

        // No vuelve a disparar si ya fue activado (autoNextTriggered es true)
        f.time.syncOverlayFromRealPosition(200_000, 120_000, true);
        assertEquals(1, f.host.autoNextTriggerCount);
    }

    @Test public void autoNextAt90sDoesNotTriggerWhenNextEpisodeUnavailable() {
        Fixture f = new Fixture();
        f.host.autoNextEnabled = true;
        f.host.nextAvailable = false;
        f.time.syncOverlayFromRealPosition(200_000, 115_000, true);
        assertEquals(0, f.host.autoNextTriggerCount);
    }

    @Test public void earlySkipDoesNotNavigateWhilePaused() {
        Fixture f = new Fixture();
        f.host.autoNextEnabled = true;
        f.time.syncOverlayFromRealPosition(1_200_000, 1_110_000, false);
        assertEquals(0, f.host.autoNextTriggerCount);
    }

    @Test public void realPositionShowsManualOverlayAtNinetyTwoPercentAndKeepsItAtZero() {
        Fixture f = new Fixture();
        Scheduler overlayQueue = new Scheduler();
        EpisodeNextOverlayController overlay = new EpisodeNextOverlayController(
                null, null, null, () -> f.host.playing, () -> fail("Manual button was not pressed"), overlayQueue);
        EpisodePlaybackTimeCoordinator time = new EpisodePlaybackTimeCoordinator(
                f.host, f.views, null, null, overlay, f.timeQueue, f.host.state);
        time.syncOverlayFromRealPosition(1_200_000, 1_080_000, true);
        assertFalse(overlay.isShown());
        assertEquals(1, f.host.watchedMarks);
        time.syncOverlayFromRealPosition(1_200_000, 1_103_999, true);
        assertFalse(overlay.isShown());
        time.syncOverlayFromRealPosition(1_200_000, 1_104_000, true);
        assertTrue(overlay.isShown());
        assertEquals(96, overlay.getRemainingSeconds());
        time.syncOverlayFromRealPosition(1_200_000, 1_200_000, false);
        time.syncOverlayFromRealPosition(1_200_000, 1_200_000, false);
        assertTrue(overlay.isShown());
        assertEquals(0, overlay.getRemainingSeconds());
        assertEquals(0, f.host.autoNextTriggerCount);
    }
}
