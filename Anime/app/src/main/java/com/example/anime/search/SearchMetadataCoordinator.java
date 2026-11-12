package com.example.anime.search;

import com.example.anime.models.AnimeItem;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.*;

/** At most two workers, one deadline for the whole enrichment, and cancellable HTTP calls. */
public final class SearchMetadataCoordinator implements AutoCloseable {
    public interface Loader {
        SearchMetadata cached(AnimeItem item);
        SearchMetadata fetch(AnimeItem item, int timeoutMs, BooleanSupplier current, Consumer<Runnable> cancel) throws Exception;
    }
    public static final class Update {
        public final Map<String,SearchMetadata> metadata;
        public final Set<String> errors;
        public final int pending;
        public final boolean done;
        Update(Map<String,SearchMetadata> data, Set<String> errors, int pending, boolean done) {
            metadata = new HashMap<>(data); this.errors = new HashSet<>(errors); this.pending = pending; this.done = done;
        }
    }
    private final ExecutorService workers = Executors.newFixedThreadPool(2);
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor();
    private final Executor publish; private final Loader loader;
    private final long budgetMs;
    private Session session;
    public SearchMetadataCoordinator(Loader loader, Executor publish) { this(loader, publish, 12_000L); }
    SearchMetadataCoordinator(Loader loader, Executor publish, long budgetMs) { this.loader = loader; this.publish = publish; this.budgetMs = budgetMs; }
    public void start(List<AnimeItem> items, int status, String genre, BooleanSupplier current, Consumer<Update> listener) {
        start(items, status, genre, 0, null, false, current, listener);
    }
    public void start(List<AnimeItem> items, int status, String genre, int year, String format, boolean yearOrder,
            BooleanSupplier current, Consumer<Update> listener) {
        cancel(); session = new Session(new ArrayList<>(items), status, genre, year, format, yearOrder, current, listener);
        session.start();
    }
    public void cancel() { if (session != null) { session.cancel(); session = null; } }
    @Override public void close() { cancel(); workers.shutdownNow(); timer.shutdownNow(); }
    private final class Session {
        final List<AnimeItem> items; final int status; final String genre;
        final int year; final String format; final boolean yearOrder;
        final BooleanSupplier current; final Consumer<Update> listener;
        final List<Runnable> cancellations = new ArrayList<>();
        final Map<String,SearchMetadata> data = new HashMap<>(); final Set<String> errors = new HashSet<>();
        final AtomicInteger next = new AtomicInteger();
        final long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(budgetMs);
        boolean active = true; int completed;
        Session(List<AnimeItem> items, int status, String genre, int year, String format, boolean yearOrder, BooleanSupplier current, Consumer<Update> listener) {
            this.items = items; this.status = status; this.genre = genre; this.current = current; this.listener = listener;
            this.year = year; this.format = format; this.yearOrder = yearOrder;
        }
        synchronized boolean current() { return active && current.getAsBoolean(); }
        synchronized void track(Runnable cancel) { if (current()) cancellations.add(cancel); else cancel.run(); }
        void start() {
            ScheduledFuture<?> timeout = timer.schedule(this::finish, budgetMs, TimeUnit.MILLISECONDS); track(() -> timeout.cancel(false));
            if (items.isEmpty()) { finish(); return; }
            for (int i = 0; i < 2; i++) {
                FutureTask<Void> task = new FutureTask<>(() -> { run(); return null; }); track(() -> task.cancel(true)); workers.execute(task);
            }
        }
        void run() {
            while (current()) {
                int index = next.getAndIncrement(); if (index >= items.size()) return;
                AnimeItem item = items.get(index); SearchMetadata metadata = null; boolean failed = false;
                try {
                    metadata = loader.cached(item);
                    if (metadata == null || metadata.decide(status, genre, year, format) == SearchMetadata.Decision.UNKNOWN || yearOrder && metadata.year == 0) {
                        long remaining = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
                        if (!current() || remaining <= 0) return;
                        metadata = loader.fetch(item, (int)Math.max(1, Math.min(5000, remaining)), this::current, this::track);
                    }
                } catch (Exception error) { failed = true; }
                synchronized (this) {
                    if (!current()) return;
                    String key = SearchMetadata.key(item); if (metadata != null) data.put(key, metadata);
                    if (failed) errors.add(key); completed++;
                    if (completed == items.size()) { finish(); return; }
                    emit(false);
                }
            }
        }
        synchronized void emit(boolean done) {
            Update update = new Update(data, errors, items.size() - completed, done);
            publish.execute(() -> { if (current.getAsBoolean()) listener.accept(update); });
        }
        synchronized void finish() { if (active) { emit(true); cancel(); } }
        synchronized void cancel() {
            active = false; for (Runnable cancel : cancellations) cancel.run(); cancellations.clear();
        }
    }
}
