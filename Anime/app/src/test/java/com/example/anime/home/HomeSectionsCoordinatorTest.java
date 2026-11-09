package com.example.anime.home;

import com.example.anime.models.AnimeItem;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import static com.example.anime.home.HomeSectionsTestSupport.*;
import static org.junit.Assert.*;

public class HomeSectionsCoordinatorTest {
    static final class Queue implements Executor, HomeSectionsCoordinator.Dispatcher {
        final ArrayDeque<Runnable> tasks = new ArrayDeque<>();
        boolean reject;
        @Override public void execute(Runnable task) {
            if (reject) throw new java.util.concurrent.RejectedExecutionException("closed worker");
            tasks.add(task);
        }
        @Override public void post(Runnable task) { tasks.add(task); }
        @Override public void clear() { tasks.clear(); }
        void one() { tasks.remove().run(); }
        void drain() { int steps=0; while (!tasks.isEmpty()) { assertTrue(++steps<200); one(); } }
    }
    static final class View implements HomeSectionsCoordinator.View {
        final List<String> created = new ArrayList<>();
        final Map<String,String> states = new HashMap<>(), titles = new HashMap<>();
        boolean available=true, onDemand;
        @Override public boolean loadsOnDemand() { return onDemand; }
        int resets,renders,destroyed,refreshed;
        @Override public boolean isAvailable() { return available; }
        @Override public void reset() { resets++;created.clear();states.clear();titles.clear(); }
        @Override public void create(HomeSectionsRepository.Section section) { created.add(section.cacheKey); }
        @Override public void showLoading(HomeSectionsRepository.Section section) { states.put(section.cacheKey,"loading"); }
        @Override public void showItems(HomeSectionsRepository.Section section,List<AnimeItem> items) {
            renders++;states.put(section.cacheKey,items.isEmpty()?"empty":"items");
            if (!items.isEmpty()) titles.put(section.cacheKey,items.get(0).getTitulo());
        }
        @Override public void showError(HomeSectionsRepository.Section section,boolean keepCached) {
            if (!keepCached) states.put(section.cacheKey,"error");
        }
        @Override public void refresh() { refreshed++; }
        @Override public void destroy() { destroyed++;available=false;states.clear(); }
    }
    static final class Setup {
        final Fixture data=new Fixture();
        final Queue cache=new Queue(),worker=new Queue(),ui=new Queue();
        final View view=new View();
        final List<Exception> errors=new ArrayList<>();
        final HomeSectionsCoordinator coordinator=new HomeSectionsCoordinator(data.repository,view,cache,worker,ui,
                (section,error)->errors.add(error));
        String key() { return data.popular.cacheKey; }
        void start(boolean force) { coordinator.load(force);ui.drain();cache.drain();ui.drain(); }
        void finishOne() { worker.one();cache.drain();ui.drain(); }
        void pump() {
            for(int i=0;i<100;i++) {
                ui.drain();cache.drain();worker.drain();
                if(ui.tasks.isEmpty()&&cache.tasks.isEmpty()&&worker.tasks.isEmpty()) return;
            }
            fail("queues must terminate");
        }
    }
    @Test public void creatingSectionsDoesNotReadDiskOrCallProviderOnUi() {
        Setup s=new Setup();s.coordinator.load(false);
        assertEquals(Arrays.asList(s.key()),s.view.created);
        assertEquals(0,s.data.disk.reads);assertTrue(s.data.sources.calls.isEmpty());
        s.ui.drain();assertEquals(14,s.view.created.size());assertEquals(0,s.data.disk.reads);
        s.cache.drain();assertTrue(s.data.sources.calls.isEmpty());assertEquals(0,s.view.renders);
    }
    @Test public void viewportLoadsOnlyRequestedRowsAndDeduplicatesCompletedRows() {
        Setup s = new Setup(); s.view.onDemand = true; s.start(false);
        assertEquals(14, s.view.created.size()); assertEquals(0, s.data.disk.reads);
        assertTrue(s.cache.tasks.isEmpty()); assertTrue(s.worker.tasks.isEmpty());
        s.coordinator.ensureLoaded(s.data.popular); s.coordinator.ensureLoaded(s.data.popular);
        assertEquals(1, s.cache.tasks.size()); s.pump();
        int reads = s.data.disk.reads;
        s.coordinator.ensureLoaded(s.data.popular); s.pump();
        assertEquals(reads, s.data.disk.reads); assertEquals(1, s.view.renders);
    }
    @Test public void freshCacheRendersWithoutProviderRequests() {
        Setup s=new Setup();s.data.cacheAll(Arrays.asList(item("cached")));s.start(false);
        assertEquals(14,s.view.renders);assertTrue(s.worker.tasks.isEmpty());
        assertEquals("cached",s.view.titles.get(s.key()));
    }
    @Test public void categoryRowsWaitForViewportAndLoadOnlyOnce() {
        Setup s = new Setup(); s.view.onDemand = true; s.start(false); s.pump();
        assertTrue(s.data.sources.calls.isEmpty());
        HomeSectionsRepository.Section movies = s.data.sections.get(4);
        s.coordinator.ensureLoaded(movies); s.coordinator.ensureLoaded(movies); s.pump();
        assertEquals(Arrays.asList("category:pelicula"), s.data.sources.calls);
        s.coordinator.ensureLoaded(movies); s.pump();
        assertEquals(1, s.data.sources.calls.size());
        assertEquals("items", s.view.states.get(movies.cacheKey));
    }
    @Test public void freshEmptyCacheFinishesAllLoadingStates() {
        Setup s=new Setup();s.data.cacheAll(new ArrayList<>());s.start(false);
        assertEquals(14,s.view.renders);assertTrue(s.worker.tasks.isEmpty());
        for(String state:s.view.states.values()) assertEquals("empty",state);
    }
    @Test public void staleCacheIsVisibleWhileProviderIsQueued() {
        Setup s=new Setup();s.data.memory.put(s.key(),Arrays.asList(item("stale")),NOW-s.data.popular.ttlMs-1);
        s.start(false);assertEquals("stale",s.view.titles.get(s.key()));
        s.worker.one();assertEquals("stale",s.view.titles.get(s.key()));
        s.cache.drain();assertEquals("stale",s.view.titles.get(s.key()));
        s.ui.drain();assertEquals("network",s.view.titles.get(s.key()));
    }
    @Test public void failedProviderKeepsCachedContent() {
        Setup s=new Setup();s.data.sources.fail=true;
        s.data.memory.put(s.key(),Arrays.asList(item("stale")),NOW-s.data.popular.ttlMs-1);
        s.start(false);s.finishOne();assertEquals("items",s.view.states.get(s.key()));
        assertEquals("stale",s.view.titles.get(s.key()));assertEquals(1,s.errors.size());
    }
    @Test public void emptyProviderDoesNotEraseStaleCache() {
        Setup s=new Setup();s.data.sources.items.clear();
        s.data.memory.put(s.key(),Arrays.asList(item("stale")),NOW-s.data.popular.ttlMs-1);
        s.start(false);s.finishOne();assertEquals("stale",s.view.titles.get(s.key()));
        assertEquals("stale",s.data.repository.readCache(s.data.popular,false,true).items.get(0).getTitulo());
    }
    @Test public void failedSectionCanRetryWithoutRestartingOtherSections() {
        Setup s=new Setup();s.data.sources.fail=true;s.start(false);s.finishOne();
        assertEquals("error",s.view.states.get(s.key()));
        s.coordinator.retry(s.data.popular);s.coordinator.retry(s.data.popular);
        assertEquals(1,s.cache.tasks.size());s.data.sources.fail=false;s.pump();
        assertEquals("items",s.view.states.get(s.key()));assertEquals(1,s.view.resets);
        assertEquals(14,s.view.created.size());assertTrue(s.data.sources.forces.contains(true));
    }
    @Test public void forceRefreshShowsCachedItemsAndStillRequestsProviders() {
        Setup s=new Setup();s.data.cacheAll(Arrays.asList(item("cached")));s.start(true);
        assertEquals(14,s.view.renders);assertEquals(14,s.worker.tasks.size());
        s.finishOne();assertTrue(s.data.sources.forces.contains(true));
    }
    @Test public void supersededFetchCannotWriteCacheOrPresentOldItems() {
        Setup s=new Setup();s.start(false);s.worker.one();
        s.coordinator.load(true);s.cache.drain();s.ui.drain();
        assertEquals(0,s.data.disk.writes);assertEquals(0,s.view.renders);
        s.pump();assertEquals("network",s.view.titles.get(s.key()));
    }
    @Test public void destroyDiscardsQueuedCacheAndUiResults() {
        Setup s=new Setup();s.start(false);s.worker.one();s.coordinator.destroyView();s.pump();
        assertEquals(0,s.data.disk.writes);assertEquals(0,s.view.renders);assertEquals(1,s.view.destroyed);
        s.coordinator.load(true);s.coordinator.retry(s.data.popular);s.coordinator.refreshAdapters();
        assertEquals(1,s.view.resets);assertEquals(0,s.view.refreshed);
    }
    @Test public void reloadDuringActualSlowProviderDiscardsLateResult() throws Exception {
        Setup s=new Setup();CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
        s.data.sources.beforeReturn=()->{
            entered.countDown();try { assertTrue(release.await(5,TimeUnit.SECONDS)); }
            catch(InterruptedException e) { throw new AssertionError(e); }
        };
        s.start(false);FutureTask<Void> job=new FutureTask<>(s.worker.tasks.remove(),null);
        Thread thread=new Thread(job,"slow-home-provider");thread.setDaemon(true);thread.start();
        try { assertTrue(entered.await(5,TimeUnit.SECONDS));s.coordinator.load(true); }
        finally { release.countDown(); }
        job.get(5,TimeUnit.SECONDS);s.cache.drain();s.ui.drain();
        assertEquals(0,s.data.disk.writes);assertEquals(0,s.view.renders);
    }
    @Test public void noContainerOrLoadMeansNoWork() {
        Setup s=new Setup();s.coordinator.retry(s.data.popular);assertTrue(s.cache.tasks.isEmpty());
        s.view.available=false;s.coordinator.load(false);assertTrue(s.cache.tasks.isEmpty());
        assertTrue(s.ui.tasks.isEmpty());assertEquals(0,s.view.resets);
    }
    @Test public void emptyNetworkResultTerminatesLoading() {
        Setup s=new Setup();s.data.sources.items.clear();s.start(false);s.finishOne();
        assertEquals("empty",s.view.states.get(s.key()));
        assertTrue(s.data.repository.readCache(s.data.popular,false,true).fresh);
    }
    @Test public void generationRejectsOldAndDestroyedRequests() {
        HomeSectionsCoordinator.LoadGeneration state=new HomeSectionsCoordinator.LoadGeneration();
        long first=state.next(),second=state.next();assertFalse(state.isCurrent(first));assertTrue(state.isCurrent(second));
        state.close();assertFalse(state.isCurrent(second));assertEquals(-1L,state.next());
    }
    @Test public void rejectedNetworkExecutorTerminatesEveryLoadingState() {
        Setup s = new Setup(); s.worker.reject = true; s.start(false);
        assertEquals(14, s.errors.size());
        for (String state : s.view.states.values()) assertEquals("error", state);
        assertTrue(s.data.sources.calls.isEmpty());
    }
    @Test public void rejectedCacheExecutorCanRecoverWithAnIsolatedRetry() {
        Setup s = new Setup(); s.cache.reject = true; s.start(false);
        assertEquals("error", s.view.states.get(s.key()));
        s.cache.reject = false; s.coordinator.retry(s.data.popular); s.pump();
        assertEquals("items", s.view.states.get(s.key())); assertEquals(1, s.view.resets);
    }
    @Test public void failedFirstSectionDoesNotPreventOtherSectionsFromCompleting() {
        Setup s = new Setup(); s.start(false); s.data.sources.fail = true; s.finishOne();
        assertEquals("error", s.view.states.get(s.key()));
        s.data.sources.fail = false; s.pump();
        assertEquals(13, s.view.renders); assertEquals("error", s.view.states.get(s.key()));
    }
    @Test public void supersededQueuedWorkDoesNotStartProviderRequests() {
        Setup s = new Setup(); s.start(false); s.coordinator.load(true);
        s.worker.drain(); assertTrue(s.data.sources.calls.isEmpty());
        s.pump(); assertEquals(14, s.data.sources.calls.size());
    }
    @Test public void queuedUiResponsesCannotRenderAfterReload() {
        Setup s = new Setup(); s.start(false); s.worker.one(); s.cache.drain();
        assertEquals(0, s.view.renders);
        s.data.sources.items.clear(); s.data.sources.items.add(item("new request"));
        s.coordinator.load(true); s.ui.drain(); assertEquals(0, s.view.renders);
        s.pump();
        // The new request may present the already committed cache, then all fourteen fresh sections.
        assertEquals(15, s.view.renders);
        for (String title : s.view.titles.values()) assertEquals("new request", title);
    }
    @Test public void refreshDelegatesOnlyToLiveView() {
        Setup s = new Setup(); s.coordinator.refreshAdapters(); assertEquals(1, s.view.refreshed);
        s.coordinator.destroyView(); s.coordinator.refreshAdapters(); assertEquals(1, s.view.refreshed);
    }
    @Test public void destroyClearsScheduledSectionConstructionAndLazyLoadRequests() {
        Setup s = new Setup(); s.view.onDemand = true; s.coordinator.load(false);
        assertEquals(1, s.view.created.size()); assertFalse(s.ui.tasks.isEmpty());
        s.coordinator.destroyView(); assertTrue(s.ui.tasks.isEmpty());
        s.coordinator.ensureLoaded(s.data.popular); s.coordinator.retry(s.data.popular); s.pump();
        assertTrue(s.data.sources.calls.isEmpty()); assertEquals(0, s.data.disk.reads);
    }
    @Test public void destroyDuringActualProviderCallDiscardsResultAndWrite() throws Exception {
        Setup s = new Setup(); CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        s.data.sources.beforeReturn = () -> {
            entered.countDown(); try { assertTrue(release.await(5, TimeUnit.SECONDS)); }
            catch (InterruptedException error) { throw new AssertionError(error); }
        };
        s.start(false); FutureTask<Void> job = new FutureTask<>(s.worker.tasks.remove(), null);
        Thread thread = new Thread(job, "destroyed-home-provider"); thread.setDaemon(true); thread.start();
        try { assertTrue(entered.await(5, TimeUnit.SECONDS)); s.coordinator.destroyView(); }
        finally { release.countDown(); }
        job.get(5, TimeUnit.SECONDS); s.cache.drain(); s.ui.drain();
        assertEquals(0, s.data.disk.writes); assertEquals(0, s.view.renders);
    }
}
