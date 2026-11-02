package com.example.anime.home;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import org.junit.Test;
import static org.junit.Assert.*;

public class HomeDataLoaderTest {
    static final class Queue implements Executor {
        final ArrayDeque<Runnable> tasks = new ArrayDeque<>();
        boolean reject;
        @Override public void execute(Runnable r) {
            if (reject) throw new RejectedExecutionException("closed");
            tasks.add(r);
        }
        void one() { tasks.remove().run(); }
        void drain() { while (!tasks.isEmpty()) one(); }
    }
    static final class Fixture implements HomeDataLoader.Source<String, String>, HomeDataLoader.View<String, String> {
        final Queue cache = new Queue(), network = new Queue(), ui = new Queue();
        final HomeDataLoader<String, String> loader = new HomeDataLoader<>(cache, network, ui);
        final List<String> events = new ArrayList<>();
        String value = "stale", fetched = "new";
        boolean refresh = true, fail;
        int reads, calls, saves;
        @Override public String readCache() { reads++; return value; }
        @Override public boolean shouldRefresh(String cached) { return refresh; }
        @Override public String fetch(boolean force) throws Exception {
            calls++;
            if (fail) throw new Exception("offline");
            return fetched;
        }
        @Override public void save(String value) { saves++; this.value = value; }
        @Override public void cached(String value) { events.add("cache:" + value); }
        @Override public void fresh(String value) { events.add("fresh:" + value); }
        @Override public void failed(Exception error) { events.add("error"); }
        void load(boolean force) { loader.load(force, this, this); }
    }

    @Test public void readAndParseWaitForIoAndNeverRunInLoadCall() {
        Fixture f = new Fixture();
        f.load(false);
        assertEquals(0, f.reads);
        assertTrue(f.events.isEmpty());
        assertTrue(f.network.tasks.isEmpty());
        f.cache.one();
        assertEquals(1, f.reads);
        assertTrue(f.events.isEmpty());
        f.ui.drain();
        assertEquals(Arrays.asList("cache:stale"), f.events);
        assertEquals(0, f.calls);
    }
    @Test public void freshCacheNeverRequestsAProvider() {
        Fixture f = new Fixture(); f.refresh = false;
        f.load(false);f.cache.drain();f.ui.drain();
        assertEquals(Arrays.asList("cache:stale"), f.events);
        assertTrue(f.network.tasks.isEmpty());
        assertFalse(f.loader.isRunning());
    }
    @Test public void cacheCanRenderWhileNetworkIsStillQueued() {
        Fixture f = new Fixture();
        f.load(false);f.cache.drain();f.ui.drain();
        assertEquals(Arrays.asList("cache:stale"), f.events);
        f.network.one();
        assertEquals(0, f.saves);
        f.cache.drain();
        assertEquals(1, f.saves);
        assertEquals(Arrays.asList("cache:stale"), f.events);
        f.ui.drain();
        assertEquals(Arrays.asList("cache:stale", "fresh:new"), f.events);
    }
    @Test public void ordinaryDuplicateDoesNotScheduleAnotherRead() {
        Fixture f = new Fixture();f.load(false);f.load(false);
        assertEquals(1, f.cache.tasks.size());
    }
    @Test public void forceRefreshSupersedesQueuedOldCacheAndFetch() {
        Fixture f = new Fixture();f.refresh = false;
        f.load(false);f.load(true);f.cache.drain();f.ui.drain();
        assertEquals(1, f.reads);
        assertEquals(1, f.network.tasks.size());
        assertEquals(Arrays.asList("cache:stale"), f.events);
    }
    @Test public void forceRefreshDiscardsAnAlreadyFetchedOldResultBeforeSaving() {
        Fixture f = new Fixture();
        f.load(false);f.cache.drain();f.network.one();
        f.load(true);f.fetched = "latest";
        f.cache.drain();f.ui.drain();
        assertEquals(0, f.saves);
        f.network.drain();f.cache.drain();f.ui.drain();
        assertEquals(1, f.saves);
        assertEquals("latest", f.value);
        assertFalse(f.events.contains("fresh:new"));
    }
    @Test public void destructionDropsQueuedReadsFetchesWritesAndUiCallbacks() {
        Fixture f = new Fixture();
        f.load(false);f.cache.drain();f.network.one();f.loader.close();
        f.cache.drain();f.ui.drain();f.load(true);
        assertEquals(0, f.saves);
        assertTrue(f.events.isEmpty());
        assertTrue(f.cache.tasks.isEmpty());
    }
    @Test public void providerFailureDoesNotEraseCachedContent() {
        Fixture f = new Fixture();f.fail = true;
        f.load(false);f.cache.drain();f.ui.drain();f.network.drain();f.ui.drain();
        assertEquals(Arrays.asList("cache:stale", "error"), f.events);
        assertEquals("stale", f.value);
        assertFalse(f.loader.isRunning());
    }
    @Test public void rejectedIoTerminatesLoadingOnUi() {
        Fixture f = new Fixture();f.cache.reject = true;
        f.load(false);assertTrue(f.events.isEmpty());f.ui.drain();
        assertEquals(Arrays.asList("error"), f.events);
        assertFalse(f.loader.isRunning());
    }
    @Test public void anotherLoaderCanReadCacheWhileAProviderWaits() {
        Fixture f = new Fixture();f.load(false);f.cache.drain();
        HomeDataLoader<String,String> second = new HomeDataLoader<>(f.cache, f.network, f.ui);
        second.load(false,f,f);f.cache.drain();f.ui.drain();
        assertEquals(2,f.reads);
        assertEquals(0,f.calls);
        assertEquals(2,f.events.size());
    }

    @Test public void partialCardsReachUiBeforeFinalCacheWriteAndDoNotFinishTheRequest() {
        Fixture f = new Fixture();
        f.loader.load(false, new HomeDataLoader.Source<String, String>() {
            public String readCache() { return null; }
            public boolean shouldRefresh(String cached) { return true; }
            public String fetch(boolean force) { throw new AssertionError("progress path required"); }
            public String fetch(boolean force, java.util.function.Consumer<String> partial) {
                partial.accept("four cards"); return "all cards";
            }
            public void save(String value) { f.save(value); }
        }, f);
        f.cache.drain(); f.ui.drain(); f.network.one(); f.ui.drain();
        assertTrue(f.events.contains("fresh:four cards"));
        assertTrue(f.loader.isRunning()); assertEquals(0, f.saves);
        f.cache.drain(); f.ui.drain();
        assertEquals("all cards", f.value); assertEquals(1, f.saves); assertFalse(f.loader.isRunning());
    }

    @Test public void closingDuringPartialDeliveryDropsFinalSaveAndOldUi() {
        Fixture f = new Fixture();
        f.loader.load(false, new HomeDataLoader.Source<String, String>() {
            public String readCache() { return null; }
            public boolean shouldRefresh(String cached) { return true; }
            public String fetch(boolean force) { throw new AssertionError(); }
            public String fetch(boolean force, java.util.function.Consumer<String> partial) {
                partial.accept("old cards"); f.loader.close(); return "old final";
            }
            public void save(String value) { f.save(value); }
        }, f);
        f.cache.drain(); f.network.one(); f.cache.drain(); f.ui.drain();
        assertTrue(f.events.isEmpty()); assertEquals(0, f.saves);
    }
}
