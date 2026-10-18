package com.example.anime.home;

import org.junit.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.*;

public class HomeCarouselControllerTest {
    private static final class Scheduler implements HomeCarouselController.AutoScroll.Scheduler {
        final List<Runnable> pending = new ArrayList<>();
        long delay;
        @Override public void postDelayed(Runnable task, long delayMs) {
            pending.add(task);
            delay = delayMs;
        }
        @Override public void remove(Runnable task) {
            pending.removeIf(candidate -> candidate == task);
        }
        void fire() {
            assertEquals(1, pending.size());
            pending.remove(0).run();
        }
    }

    @Test public void repeatedStartSchedulesOnlyOneSevenSecondTick() {
        Scheduler scheduler = new Scheduler();
        HomeCarouselController.AutoScroll scroll =
                new HomeCarouselController.AutoScroll(scheduler, () -> true, () -> { });
        scroll.start();
        scroll.start();
        assertEquals(1, scheduler.pending.size());
        assertEquals(7000L, scheduler.delay);
    }

    @Test public void stopRemovesPendingTick() {
        Scheduler scheduler = new Scheduler();
        HomeCarouselController.AutoScroll scroll =
                new HomeCarouselController.AutoScroll(scheduler, () -> true, () -> { });
        scroll.start();
        scroll.stop();
        assertTrue(scheduler.pending.isEmpty());
    }

    @Test public void inactiveOrEmptyCarouselDoesNotSchedule() {
        Scheduler scheduler = new Scheduler();
        HomeCarouselController.AutoScroll scroll =
                new HomeCarouselController.AutoScroll(scheduler, () -> false, () -> fail("must not advance"));
        scroll.start();
        assertTrue(scheduler.pending.isEmpty());
    }

    @Test public void tickAdvancesOnceAndReschedulesOnce() {
        Scheduler scheduler = new Scheduler();
        int[] advances = {0};
        HomeCarouselController.AutoScroll scroll =
                new HomeCarouselController.AutoScroll(scheduler, () -> true, () -> advances[0]++);
        scroll.start();
        scheduler.fire();
        assertEquals(1, advances[0]);
        assertEquals(1, scheduler.pending.size());
        scheduler.fire();
        assertEquals(2, advances[0]);
        assertEquals(1, scheduler.pending.size());
    }

    @Test public void losingEligibilityStopsWithoutAdvancing() {
        Scheduler scheduler = new Scheduler();
        boolean[] active = {true};
        HomeCarouselController.AutoScroll scroll = new HomeCarouselController.AutoScroll(
                scheduler, () -> active[0], () -> fail("must not advance"));
        scroll.start();
        active[0] = false;
        scheduler.fire();
        assertTrue(scheduler.pending.isEmpty());
    }

    @Test public void pagerCallbackRestartDoesNotDuplicateNextTick() {
        Scheduler scheduler = new Scheduler();
        HomeCarouselController.AutoScroll[] scroll = new HomeCarouselController.AutoScroll[1];
        scroll[0] = new HomeCarouselController.AutoScroll(scheduler, () -> true, () -> scroll[0].start());
        scroll[0].start();
        scheduler.fire();
        assertEquals(1, scheduler.pending.size());
    }

    @Test public void pagerCallbackStopDoesNotReschedule() {
        Scheduler scheduler = new Scheduler();
        HomeCarouselController.AutoScroll[] scroll = new HomeCarouselController.AutoScroll[1];
        scroll[0] = new HomeCarouselController.AutoScroll(scheduler, () -> true, () -> scroll[0].stop());
        scroll[0].start();
        scheduler.fire();
        assertTrue(scheduler.pending.isEmpty());
    }

    @Test public void staleTickAfterStopCannotAdvance() {
        Scheduler scheduler = new Scheduler();
        HomeCarouselController.AutoScroll scroll = new HomeCarouselController.AutoScroll(
                scheduler, () -> true, () -> fail("must not advance"));
        scroll.start();
        Runnable old = scheduler.pending.get(0);
        scroll.stop();
        old.run();
        assertTrue(scheduler.pending.isEmpty());
    }

    @Test public void pauseThenResumeSchedulesExactlyOnce() {
        Scheduler scheduler = new Scheduler();
        boolean[] resumed = {true};
        HomeCarouselController.AutoScroll scroll =
                new HomeCarouselController.AutoScroll(scheduler, () -> resumed[0], () -> { });
        scroll.start();
        resumed[0] = false;
        scroll.stop();
        scroll.start();
        assertTrue(scheduler.pending.isEmpty());
        resumed[0] = true;
        scroll.start();
        assertEquals(1, scheduler.pending.size());
    }

    @Test public void newerRequestInvalidatesOlderResponse() {
        HomeCarouselController.RequestState requests = new HomeCarouselController.RequestState();
        long first = requests.next();
        assertTrue(requests.isCurrent(first));
        long second = requests.next();
        assertFalse(requests.isCurrent(first));
        assertTrue(requests.isCurrent(second));
    }

    @Test public void destroyedViewRejectsResponsesAndNewRequests() {
        HomeCarouselController.RequestState requests = new HomeCarouselController.RequestState();
        long first = requests.next();
        requests.close();
        assertFalse(requests.isCurrent(first));
        assertFalse(requests.isOpen());
        assertEquals(-1L, requests.next());
        requests.close();
        assertFalse(requests.isCurrent(first));
    }

    @Test public void recreatedViewHasIndependentRequestState() {
        HomeCarouselController.RequestState old = new HomeCarouselController.RequestState();
        long oldToken = old.next();
        old.close();
        HomeCarouselController.RequestState current = new HomeCarouselController.RequestState();
        long newToken = current.next();
        assertFalse(old.isCurrent(oldToken));
        assertTrue(current.isCurrent(newToken));
    }

    @Test public void centeredPositionKeepsRealBannerIndex() {
        for (int count = 1; count <= 10; count++) {
            for (int index = 0; index < 20; index++) {
                int position = HomeCarouselController.centeredPosition(count, index);
                assertEquals(index % count, position % count);
                assertTrue(position > 1_000_000_000);
            }
        }
    }
}
