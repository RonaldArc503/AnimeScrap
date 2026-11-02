package com.example.anime.home;

import com.example.anime.models.AnimeItem;
import com.example.anime.utils.LocalJsonCacheManager;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.LongSupplier;

/** Bounded, persistent cache shared by Home and "Ver todos" in this installation. Worker threads only. */
public final class DubbedCatalogRepository {
    public static final int PAGE_SIZE = 24;
    public static final long TTL_MS = 6 * 60 * 60 * 1000L;
    static final long MIN_REFRESH_MS = 15 * 60 * 1000L;
    private static volatile DubbedCatalogRepository instance;

    public static final class Page {
        public List<AnimeItem> items = new ArrayList<>();
        public String nextCursor = "";
        public boolean hasMore;
        public transient boolean stale;
        public Page() { }
        public Page(List<AnimeItem> items, String cursor, boolean more) {
            this.items = items; nextCursor = cursor; hasMore = more;
        }
    }

    static final class State {
        Page page;
        long freshUntil, nextAttemptAt;
        int failures;
    }
    interface Source { Page fetch(String after) throws Exception; }
    interface Cache {
        State read(String after);
        void write(String after, State state);
    }

    private final Source source;
    private final Cache cache;
    private final LongSupplier clock;
    private final LongSupplier jitter;

    public static DubbedCatalogRepository getInstance(LocalJsonCacheManager local) {
        if (instance == null) synchronized (DubbedCatalogRepository.class) {
            if (instance == null) {
                Random random = new Random();
                instance = new DubbedCatalogRepository(new FirebaseDubbedCatalogSource(local), new Cache() {
                    // v1 release payloads have obfuscated fields and lost item types; refetch them.
                    private String key(String after) { return "dubbed_catalog_v2_" + (after.isEmpty() ? "first" : "after_" + after); }
                    @Override public State read(String after) {
                        return local.parse(local.getEntry(key(after)), State.class);
                    }
                    @Override public void write(String after, State state) { local.put(key(after), state, TTL_MS); }
                }, System::currentTimeMillis, () -> random.nextInt(60 * 60 * 1000));
            }
        }
        return instance;
    }

    DubbedCatalogRepository(Source source, Cache cache, LongSupplier clock, LongSupplier jitter) {
        this.source = source; this.cache = cache; this.clock = clock; this.jitter = jitter;
    }

    public Page cachedPage(String after) {
        State state = cache.read(cursor(after));
        return state == null || state.page == null ? null : copy(state.page, clock.getAsLong() >= state.freshUntil);
    }

    /** Serializes requests, including retries/force refresh. A second caller reuses the first caller's cache. */
    public synchronized Page loadPage(String after, boolean force) throws Exception {
        String cursor = cursor(after);
        State state = cache.read(cursor);
        if (state == null) state = new State();
        long now = clock.getAsLong();
        // Do not let clock corrections or corrupt cache suppress queries indefinitely.
        if (state.nextAttemptAt > now + TTL_MS + 60 * 60 * 1000L) state.nextAttemptAt = 0;
        if (state.freshUntil > now + TTL_MS + 60 * 60 * 1000L) state.freshUntil = 0;
        if ((!force && now < state.freshUntil) || now < state.nextAttemptAt) {
            if (state.page != null) return copy(state.page, now >= state.freshUntil || state.failures > 0);
            throw new IOException("Doblajes no disponible temporalmente. Intenta más tarde.");
        }
        try {
            Page result = source.fetch(cursor);
            if (result == null) throw new IOException("Respuesta de doblajes incompleta");
            // A successful empty result is cached as well; it must not become a refresh loop.
            state.page = copy(result, false);
            now = clock.getAsLong();
            state.freshUntil = now + TTL_MS + Math.floorMod(jitter.getAsLong(), 60 * 60 * 1000L);
            state.nextAttemptAt = now + MIN_REFRESH_MS;
            state.failures = 0;
            cache.write(cursor, state);
            return copy(result, false);
        } catch (Exception failure) {
            state.failures = Math.min(state.failures + 1, 7);
            long backoff = Math.min(60 * 60 * 1000L, 60_000L << (state.failures - 1));
            state.nextAttemptAt = clock.getAsLong() + backoff + Math.floorMod(jitter.getAsLong(), 30_000L);
            state.freshUntil = 0;
            cache.write(cursor, state);
            if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
            if (state.page != null) return copy(state.page, true);
            throw failure;
        }
    }

    private static String cursor(String value) {
        String result = value == null ? "" : value.trim();
        if (result.length() > 200 || result.contains("/")) throw new IllegalArgumentException("Cursor inválido");
        return result;
    }

    private static Page copy(Page page, boolean stale) {
        Page result = new Page(HomeSectionsRepository.copyItems(page.items), page.nextCursor, page.hasMore);
        result.stale = stale;
        return result;
    }
}
