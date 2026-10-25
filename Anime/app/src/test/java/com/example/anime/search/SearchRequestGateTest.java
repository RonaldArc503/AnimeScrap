package com.example.anime.search;
import org.junit.Test;
import java.util.*;
import java.util.concurrent.*;
import com.example.anime.models.AnimeItem;
import static org.junit.Assert.*;

public class SearchRequestGateTest {
    @Test public void editingInvalidatesBeforeTheNextDebounceAndCancelsItsFuture() {
        SearchRequestGate gate = new SearchRequestGate(); int a = gate.open();
        FutureTask<Void> future = new FutureTask<>(() -> null); gate.track(a, future);
        int b = gate.invalidate(); assertFalse(gate.current(a)); assertTrue(gate.current(b)); assertTrue(future.isCancelled());
    }
    @Test public void clearingDestroyingAndRecreatingNeverAcceptOldCallbacks() {
        SearchRequestGate gate = new SearchRequestGate(); int original = gate.open();
        gate.invalidate(); gate.close(); int recreated = gate.open();
        assertFalse(gate.current(original)); assertTrue(gate.current(recreated));
        FutureTask<Void> late = new FutureTask<>(() -> null); gate.track(original, late); assertTrue(late.isCancelled());
    }
    @Test public void obsoleteProviderResponseStopsBeforeAliasesOrFallback() throws Exception {
        SearchRequestGate gate = new SearchRequestGate(); int token = gate.open();
        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        List<String> calls = Collections.synchronizedList(new ArrayList<>());
        SearchQueryEngine engine = new SearchQueryEngine((source, query) -> {
            calls.add(source + query); entered.countDown();
            try { assertTrue(release.await(3, TimeUnit.SECONDS)); } catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
            return Collections.emptyList();
        }, aliases());
        ExecutorService worker = Executors.newSingleThreadExecutor();
        try {
            Future<?> work = worker.submit(() -> engine.run("naruto", () -> gate.current(token)));
            assertTrue(entered.await(3, TimeUnit.SECONDS)); gate.invalidate(); release.countDown();
            try { work.get(3, TimeUnit.SECONDS); fail(); } catch (ExecutionException expected) { assertTrue(expected.getCause() instanceof CancellationException); }
            assertEquals(1, calls.size());
        } finally { release.countDown(); worker.shutdownNow(); }
    }
    @Test public void currentSearchPreservesProviderFallbackAndRelevance() {
        List<String> calls = new ArrayList<>();
        SearchQueryEngine engine = new SearchQueryEngine((source, query) -> {
            calls.add(source); if (!source.equals("jkanime")) return Collections.emptyList();
            return Arrays.asList(new AnimeItem("Naruto", "", "", "https://jkanime.net/naruto/", 0), new AnimeItem("Unrelated", "", "", "other", 0));
        }, aliases());
        List<AnimeItem> result = engine.run("naruto", () -> true);
        assertEquals(1, result.size()); assertEquals("jkanime", result.get(0).getFuente()); assertEquals(3, calls.size());
    }
    private SearchQueryEngine.Aliases aliases() { return new SearchQueryEngine.Aliases() {
        public List<String> initial(String query) { return Arrays.asList(query, "other alias"); }
        public List<String> dynamic(String query) { throw new AssertionError("Unexpected dynamic aliases"); }
    }; }
}
