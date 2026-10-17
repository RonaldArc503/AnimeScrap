package com.example.anime.home;

import com.example.anime.models.AnimeItem;
import org.junit.Test;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import static com.example.anime.home.HomeSectionsTestSupport.*;
import static org.junit.Assert.*;

public class HomeSectionsCoordinatorTest {
    @Test public void retryReloadsOnlyFailedSectionAndIgnoresRepeatedTap() {
        Setup s = new Setup();
        s.data.sources.fail = true;
        s.coordinator.load(false);
        s.worker.one();
        s.ui.drain();
        assertEquals("error", s.view.states.get(s.popularKey()));
        int previousJobs = s.worker.tasks.size();
        s.coordinator.retry(s.data.popular);
        s.coordinator.retry(s.data.popular);
        assertEquals(previousJobs + 1, s.worker.tasks.size());
        s.data.sources.fail = false;
        while (!s.worker.tasks.isEmpty()) s.worker.one();
        s.ui.drain();
        assertEquals("items", s.view.states.get(s.popularKey()));
        assertEquals(10, s.view.created.size());
        assertEquals(1, s.view.resets);
        assertTrue(s.data.sources.forces.contains(true));
    }

    @Test public void retryAfterDestroyCannotScheduleOrTouchViews() {
        Setup s = new Setup();
        s.coordinator.load(false);
        s.coordinator.destroyView();
        int jobs = s.worker.tasks.size();
        s.coordinator.retry(s.data.popular);
        assertEquals(jobs, s.worker.tasks.size());
        assertTrue(s.ui.tasks.isEmpty());
    }

    @Test public void emptyNetworkUpdateKeepsStaleContentInsteadOfHidingIt() {
        Setup s = new Setup();
        s.data.memory.put(s.popularKey(), Arrays.asList(item("keep")), NOW - s.data.popular.ttlMs - 1L);
        s.data.sources.items.clear();
        s.coordinator.load(false);
        s.worker.one();
        s.ui.drain();
        assertEquals("items", s.view.states.get(s.popularKey()));
        assertEquals("keep", s.view.titles.get(s.popularKey()));
        assertEquals("keep", s.data.repository.readCache(s.data.popular, false, true).items.get(0).getTitulo());
    }

    @Test public void retryBeforeInitialLoadIsIgnored() {
        Setup s = new Setup();
        s.coordinator.retry(s.data.popular);
        assertTrue(s.worker.tasks.isEmpty());
        assertEquals(0, s.view.renders);
    }

    private static void waitForRelease(CountDownLatch entered, CountDownLatch release) {
        entered.countDown();
        try {
            assertTrue("test must release provider", release.await(5, TimeUnit.SECONDS));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError(e);
        }
    }

    private static FutureTask<Void> runWorkerInBackground(Setup setup) {
        FutureTask<Void> task = new FutureTask<>(setup.worker.tasks.remove(), null);
        Thread thread = new Thread(task, "sections-provider-test");
        thread.setDaemon(true);
        thread.start();
        return task;
    }

    @Test public void reloadDuringProviderCallDiscardsLateDataAndCacheWrite() throws Exception {
        Setup s = new Setup();
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        s.data.sources.beforeReturn = () -> waitForRelease(entered, release);
        s.coordinator.load(false);
        FutureTask<Void> work = runWorkerInBackground(s);
        try {
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            s.coordinator.load(true);
        } finally {
            release.countDown();
        }
        work.get(5, TimeUnit.SECONDS);
        s.ui.drain();
        assertEquals(0, s.data.disk.writes);
        assertEquals(0, s.view.renders);
        assertEquals("loading", s.view.states.get(s.popularKey()));
    }

    @Test public void destroyingViewDuringProviderCallDiscardsLateData() throws Exception {
        Setup s = new Setup();
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        s.data.sources.beforeReturn = () -> waitForRelease(entered, release);
        s.coordinator.load(false);
        FutureTask<Void> work = runWorkerInBackground(s);
        try {
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            s.coordinator.destroyView();
        } finally {
            release.countDown();
        }
        work.get(5, TimeUnit.SECONDS);
        assertEquals(0, s.data.disk.writes);
        assertEquals(0, s.view.renders);
        assertTrue(s.ui.tasks.isEmpty());
        assertEquals(1, s.view.destroyed);
    }

    private static final class Dispatcher implements HomeSectionsCoordinator.Dispatcher {
        final ArrayDeque<Runnable> tasks = new ArrayDeque<>();
        @Override public void post(Runnable task) { tasks.add(task); }
        @Override public void clear() { tasks.clear(); }
        void one() { tasks.remove().run(); }
        void drain() {
            int steps = 0;
            while (!tasks.isEmpty()) {
                assertTrue("UI queue must terminate", ++steps < 200);
                one();
            }
        }
    }

    private static final class Worker implements Executor {
        final ArrayDeque<Runnable> tasks = new ArrayDeque<>();
        boolean reject;
        @Override public void execute(Runnable task) {
            if (reject) throw new RejectedExecutionException("closed");
            tasks.add(task);
        }
        void one() { tasks.remove().run(); }
    }

    private static final class View implements HomeSectionsCoordinator.View {
        final List<String> created = new ArrayList<>();
        final Map<String, String> states = new HashMap<>();
        final Map<String, String> titles = new HashMap<>();
        boolean available = true;
        int resets, renders, destroyed, refreshed;
        @Override public boolean isAvailable() { return available; }
        @Override public void reset() { resets++; created.clear(); states.clear(); titles.clear(); }
        @Override public void create(HomeSectionsRepository.Section section) { created.add(section.cacheKey); }
        @Override public void showLoading(HomeSectionsRepository.Section section) {
            states.put(section.cacheKey, "loading");
        }
        @Override public void showItems(HomeSectionsRepository.Section section, List<AnimeItem> items) {
            renders++;
            states.put(section.cacheKey, items.isEmpty() ? "empty" : "items");
            if (!items.isEmpty()) titles.put(section.cacheKey, items.get(0).getTitulo());
        }
        @Override public void showError(HomeSectionsRepository.Section section, boolean keepCached) {
            if (!keepCached) states.put(section.cacheKey, "error");
        }
        @Override public void refresh() { refreshed++; }
        @Override public void destroy() { destroyed++; available = false; states.clear(); }
    }

    private static final class Setup {
        final Fixture data = new Fixture();
        final Dispatcher ui = new Dispatcher();
        final Worker worker = new Worker();
        final View view = new View();
        final List<Exception> errors = new ArrayList<>();
        final HomeSectionsCoordinator coordinator = new HomeSectionsCoordinator(
                data.repository, view, worker, ui, (section, error) -> errors.add(error));
        String popularKey() { return data.popular.cacheKey; }
    }

    @Test public void constructionIsStaggeredOneSectionPerUiTurn() {
        Setup s = new Setup();
        s.coordinator.load(false);
        assertEquals(Arrays.asList("home:popular"), s.view.created);
        assertEquals(1, s.worker.tasks.size());
        s.ui.one();
        assertEquals(Arrays.asList("home:popular", "home:recommendations"), s.view.created);
        s.ui.drain();
        List<String> expected = new ArrayList<>();
        for (HomeSectionsRepository.Section section : s.data.sections) expected.add(section.cacheKey);
        assertEquals(expected, s.view.created);
        assertEquals(10, s.worker.tasks.size());
    }

    @Test public void freshCacheRendersWithoutBackgroundRequests() {
        Setup s = new Setup();
        s.data.cacheAll(Arrays.asList(item("cached")));
        s.coordinator.load(false);
        s.ui.drain();
        assertEquals(10, s.view.renders);
        assertTrue(s.worker.tasks.isEmpty());
        assertTrue(s.data.sources.calls.isEmpty());
        assertEquals("cached", s.view.titles.get(s.popularKey()));
    }

    @Test public void staleCacheIsShownBeforeNetworkCompletes() {
        Setup s = new Setup();
        s.data.memory.put(s.popularKey(), Arrays.asList(item("stale")),
                NOW - s.data.popular.ttlMs - 1L);
        s.coordinator.load(false);
        assertEquals("stale", s.view.titles.get(s.popularKey()));
        assertEquals("items", s.view.states.get(s.popularKey()));
        s.worker.one();
        assertEquals("stale", s.view.titles.get(s.popularKey()));
        s.ui.drain();
        assertEquals("network", s.view.titles.get(s.popularKey()));
    }

    @Test public void networkFailureRetainsStaleVisibleContent() {
        Setup s = new Setup();
        s.data.sources.fail = true;
        s.data.memory.put(s.popularKey(), Arrays.asList(item("stale")),
                NOW - s.data.popular.ttlMs - 1L);
        s.coordinator.load(false);
        s.worker.one();
        s.ui.drain();
        assertEquals("items", s.view.states.get(s.popularKey()));
        assertEquals("stale", s.view.titles.get(s.popularKey()));
        assertEquals(1, s.errors.size());
    }

    @Test public void networkFailureWithoutCacheStopsLoadingAndKeepsOtherSections() {
        Setup s = new Setup();
        s.data.sources.fail = true;
        s.coordinator.load(false);
        s.worker.one();
        s.ui.drain();
        assertEquals("error", s.view.states.get(s.popularKey()));
        assertEquals(10, s.view.created.size());
        assertEquals(9, s.worker.tasks.size());
    }

    @Test public void freshEmptyCacheDoesNotLeaveAnEndlessShimmer() {
        Setup s = new Setup();
        s.data.cacheAll(new ArrayList<>());
        s.coordinator.load(false);
        s.ui.drain();
        assertTrue(s.worker.tasks.isEmpty());
        assertEquals(10, s.view.renders);
        for (String state : s.view.states.values()) assertEquals("empty", state);
    }

    @Test public void emptyNetworkResultFinishesLoading() {
        Setup s = new Setup();
        s.data.sources.items.clear();
        s.coordinator.load(false);
        s.worker.one();
        s.ui.drain();
        assertEquals("empty", s.view.states.get(s.popularKey()));
        assertTrue(s.data.repository.readCache(s.data.popular, false, true).fresh);
    }

    @Test public void forceRefreshKeepsCacheVisibleWhileRequestingFreshData() {
        Setup s = new Setup();
        s.data.cacheAll(Arrays.asList(item("cached")));
        s.coordinator.load(true);
        s.ui.drain();
        assertEquals(10, s.worker.tasks.size());
        assertEquals(10, s.view.renders);
        assertEquals("items", s.view.states.get(s.popularKey()));
    }

    @Test public void dataIsAppliedOnlyThroughUiDispatcher() {
        Setup s = new Setup();
        s.coordinator.load(false);
        s.worker.one();
        assertEquals(0, s.view.renders);
        assertEquals("loading", s.view.states.get(s.popularKey()));
        s.ui.drain();
        assertEquals("items", s.view.states.get(s.popularKey()));
    }

    @Test public void reloadDiscardsAlreadyQueuedOldResults() {
        Setup s = new Setup();
        s.coordinator.load(false);
        s.worker.one();
        assertEquals(0, s.view.renders);
        s.coordinator.load(true);
        s.ui.drain();
        assertEquals(1, s.view.renders);
        assertEquals("items", s.view.states.get(s.popularKey()));
        assertEquals(10, s.view.created.size());
        assertEquals(2, s.view.resets);
    }

    @Test public void oldPendingWorkDoesNotStartProviderCallsAfterReload() {
        Setup s = new Setup();
        s.coordinator.load(false);
        s.coordinator.load(true);
        s.worker.one();
        assertTrue(s.data.sources.calls.isEmpty());
        s.worker.one();
        assertEquals(Arrays.asList("popular"), s.data.sources.calls);
    }

    @Test public void destroyRemovesScheduledConstructionAndPreventsQueuedWork() {
        Setup s = new Setup();
        s.coordinator.load(false);
        s.coordinator.destroyView();
        assertTrue(s.ui.tasks.isEmpty());
        s.worker.one();
        assertTrue(s.data.sources.calls.isEmpty());
        assertEquals(1, s.view.destroyed);
        s.coordinator.load(true);
        s.coordinator.refreshAdapters();
        assertEquals(1, s.view.resets);
        assertEquals(0, s.view.refreshed);
    }

    @Test public void destroyDiscardsQueuedResponseBeforeItTouchesViews() {
        Setup s = new Setup();
        s.coordinator.load(false);
        s.worker.one();
        s.coordinator.destroyView();
        s.ui.drain();
        assertEquals(0, s.view.renders);
        assertEquals(1, s.view.destroyed);
    }

    @Test public void executorRejectionFinishesAllLoadingStates() {
        Setup s = new Setup();
        s.worker.reject = true;
        s.coordinator.load(false);
        s.ui.drain();
        assertEquals(10, s.errors.size());
        assertEquals(10, s.view.created.size());
        for (String state : s.view.states.values()) assertEquals("error", state);
    }

    @Test public void missingContainerDoesNotScheduleNetworkOrUiWork() {
        Setup s = new Setup();
        s.view.available = false;
        s.coordinator.load(false);
        assertEquals(0, s.view.resets);
        assertTrue(s.worker.tasks.isEmpty());
        assertTrue(s.ui.tasks.isEmpty());
    }

    @Test public void refreshDelegatesToCurrentAdaptersOnly() {
        Setup s = new Setup();
        s.coordinator.refreshAdapters();
        assertEquals(1, s.view.refreshed);
        s.coordinator.destroyView();
        s.coordinator.refreshAdapters();
        assertEquals(1, s.view.refreshed);
    }

    @Test public void generationRejectsOldAndDestroyedRequests() {
        HomeSectionsCoordinator.LoadGeneration state = new HomeSectionsCoordinator.LoadGeneration();
        long first = state.next();
        long second = state.next();
        assertFalse(state.isCurrent(first));
        assertTrue(state.isCurrent(second));
        state.close();
        assertFalse(state.isCurrent(second));
        assertFalse(state.isOpen());
        assertEquals(-1L, state.next());
    }
}
