package com.example.anime.home;

import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.function.Consumer;

/** One cache-first request. Cache IO never waits behind slow provider requests. */
public final class HomeDataLoader<C, T> {
    public interface Source<C, T> {
        C readCache() throws Exception;
        boolean shouldRefresh(C cached);
        T fetch(boolean force) throws Exception;
        default T fetch(boolean force, Consumer<T> partial) throws Exception { return fetch(force); }
        void save(T value) throws Exception;
    }
    public interface View<C, T> {
        void cached(C value);
        void fresh(T value);
        default void partial(T value) { fresh(value); }
        void failed(Exception error);
    }
    private final Executor cacheIo, network, ui;
    private long generation;
    private boolean closed, running;
    private final java.util.Set<FutureTask<Void>> tasks = new java.util.HashSet<>();

    public HomeDataLoader(Executor cacheIo, Executor network, Executor ui) {
        this.cacheIo = cacheIo;
        this.network = network;
        this.ui = ui;
    }

    /** A forced reload supersedes in-flight work; ordinary duplicate loads coalesce. */
    public void load(boolean force, Source<C, T> source, View<C, T> view) {
        final long request;
        synchronized (this) {
            if (closed || (running && !force)) return;
            cancelTasks();
            running = true;
            request = ++generation;
        }
        submit(cacheIo, request, view, () -> {
            C cached = source.readCache();
            if (!current(request)) return;
            ui.execute(() -> { if (current(request)) view.cached(cached); });
            if (!force && !source.shouldRefresh(cached)) {
                ui.execute(() -> finish(request));
                return;
            }
            submit(network, request, view, () -> {
                T value = source.fetch(force, partial -> {
                    if (!current(request)) throw new java.util.concurrent.CancellationException();
                    ui.execute(() -> { if (current(request)) view.partial(partial); });
                });
                submit(cacheIo, request, view, () -> {
                    source.save(value);
                    ui.execute(() -> {
                        if (!current(request)) return;
                        finish(request);
                        view.fresh(value);
                    });
                });
            });
        });
    }

    private interface Work { void run() throws Exception; }
    private void submit(Executor worker, long request, View<C, T> view, Work work) {
        try {
            FutureTask<Void> task = new FutureTask<Void>(() -> {
                if (!current(request)) return;
                try { work.run(); }
                catch (Exception error) { fail(request, view, error); }
            }, null) {
                @Override protected void done() { synchronized (HomeDataLoader.this) { tasks.remove(this); } }
            };
            synchronized (this) {
                if (!current(request)) return;
                tasks.add(task);
            }
            worker.execute(task);
        } catch (RuntimeException error) { fail(request, view, error); }
    }

    private void fail(long request, View<C, T> view, Exception error) {
        ui.execute(() -> {
            if (!current(request)) return;
            finish(request);
            view.failed(error);
        });
    }
    private synchronized boolean current(long request) { return !closed && request == generation; }
    private synchronized void finish(long request) { if (request == generation) running = false; }
    public synchronized boolean isRunning() { return running; }
    private void cancelTasks() {
        for (FutureTask<Void> task : new java.util.ArrayList<>(tasks)) task.cancel(true);
    }
    public synchronized void close() { closed = true; running = false; generation++; cancelTasks(); }
}
