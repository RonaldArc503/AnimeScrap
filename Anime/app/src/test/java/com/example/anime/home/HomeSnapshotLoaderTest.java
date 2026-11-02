package com.example.anime.home;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import org.junit.Test;
import static org.junit.Assert.*;

public class HomeSnapshotLoaderTest {
    private final Queue<Runnable> worker = new ArrayDeque<>(), ui = new ArrayDeque<>();
    private final List<Integer> applied = new ArrayList<>();
    private final List<Exception> failures = new ArrayList<>();
    private int revision;
    private final HomeSnapshotLoader<Integer> loader = new HomeSnapshotLoader<>(worker::add, ui::add,
            () -> ++revision, new HomeSnapshotLoader.View<Integer>() {
                public void apply(Integer value) { applied.add(value); }
                public void failed(Exception error) { failures.add(error); }
            });

    @Test public void notificationBurstShowsFirstSnapshotThenCoalescesOneRefresh() {
        loader.setVisible(true);
        loader.request();
        worker.remove().run();
        assertTrue(applied.isEmpty());
        for (int i = 0; i < 20; i++) loader.request();
        assertTrue(worker.isEmpty());
        ui.remove().run();
        assertEquals(java.util.Arrays.asList(1), applied);
        assertEquals(1, worker.size());
        worker.remove().run(); ui.remove().run();
        assertEquals(java.util.Arrays.asList(1, 2), applied);
        assertTrue(worker.isEmpty());
    }

    @Test public void continuousNotificationsCannotStarveVisibleSnapshots() {
        loader.setVisible(true); loader.request();
        for (int i = 1; i <= 5; i++) {
            worker.remove().run();
            loader.request();
            ui.remove().run();
            assertEquals(i, applied.size());
            assertEquals(1, worker.size());
        }
        worker.remove().run(); ui.remove().run();
        assertEquals(6, applied.size());
        assertTrue(worker.isEmpty());
    }

    @Test public void removalDiscardsOldSnapshotAndStillLoadsFreshState() {
        loader.setVisible(true); loader.request(); worker.remove().run();
        loader.request();
        loader.invalidate();
        loader.request();
        ui.remove().run();
        assertTrue(applied.isEmpty());
        assertEquals(1, worker.size());
        worker.remove().run(); ui.remove().run();
        assertEquals(java.util.Arrays.asList(2), applied);
        assertTrue(worker.isEmpty());
    }

    @Test public void hidingDuringPreparationRequiresFreshSnapshotOnReturn() {
        loader.setVisible(true); loader.request();
        worker.remove().run(); loader.setVisible(false); ui.remove().run();
        assertTrue(applied.isEmpty()); assertTrue(worker.isEmpty());
        loader.setVisible(true); worker.remove().run(); ui.remove().run();
        assertEquals(java.util.Arrays.asList(2), applied);
    }

    @Test public void destroyedViewCannotApplyOrScheduleAgain() {
        loader.setVisible(true); loader.request(); worker.remove().run();
        loader.close(); loader.request(); ui.remove().run();
        loader.setVisible(true);
        assertTrue(applied.isEmpty()); assertTrue(worker.isEmpty());
    }

    @Test public void localClearCannotBeUndoneByAnOlderSnapshot() {
        loader.setVisible(true); loader.request(); worker.remove().run();
        loader.invalidate(); ui.remove().run();
        assertTrue(applied.isEmpty()); assertTrue(worker.isEmpty());
    }

    @Test public void hiddenNotificationsPrepareLatestStateOnce() {
        for (int i = 0; i < 20; i++) loader.request();
        assertTrue(worker.isEmpty());
        loader.setVisible(true);
        assertEquals(1, worker.size());
        worker.remove().run(); ui.remove().run();
        assertEquals(java.util.Arrays.asList(1), applied);
    }

    @Test public void failureRetainsVisibleCardsAndAllowsRetry() {
        int[] calls = {0};
        HomeSnapshotLoader<Integer> failing = new HomeSnapshotLoader<>(worker::add, ui::add, () -> {
            if (++calls[0] == 1) throw new IllegalStateException("read failed");
            return 42;
        }, new HomeSnapshotLoader.View<Integer>() {
            public void apply(Integer value) { applied.add(value); }
            public void failed(Exception error) { failures.add(error); }
        });
        failing.setVisible(true); failing.request(); worker.remove().run(); ui.remove().run();
        assertEquals(1, failures.size()); assertTrue(applied.isEmpty());
        failing.request(); worker.remove().run(); ui.remove().run();
        assertEquals(java.util.Arrays.asList(42), applied);
    }
}
