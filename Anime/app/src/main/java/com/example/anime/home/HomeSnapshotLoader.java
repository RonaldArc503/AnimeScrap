package com.example.anime.home;

import java.util.concurrent.Executor;

/** UI-thread controller: one preparation plus one coalesced refresh, no hidden-view updates. */
public final class HomeSnapshotLoader<T> {
    public interface Source<T> { T prepare() throws Exception; }
    public interface View<T> {
        void apply(T value);
        void failed(Exception error);
    }
    private final Executor worker, ui;
    private final Source<T> source;
    private final View<T> view;
    private long generation;
    private boolean visible, dirty, running, closed;

    public HomeSnapshotLoader(Executor worker, Executor ui, Source<T> source, View<T> view) {
        this.worker = worker;
        this.ui = ui;
        this.source = source;
        this.view = view;
    }

    public void request() {
        if (closed) return;
        // Notifications refresh after this read; only explicit invalidation discards it.
        dirty = true;
        schedule();
    }

    public void setVisible(boolean value) {
        if (closed || visible == value) return;
        visible = value;
        if (!value && running) {
            generation++;
            dirty = true;
        }
        schedule();
    }

    private void schedule() {
        if (closed || !visible || !dirty || running) return;
        running = true;
        dirty = false;
        long request = generation;
        try {
            worker.execute(() -> {
                T value = null;
                Exception error = null;
                try { value = source.prepare(); }
                catch (Exception failure) { error = failure; }
                T result = value;
                Exception failure = error;
                ui.execute(() -> complete(request, result, failure));
            });
        } catch (RuntimeException error) {
            complete(request, null, error);
        }
    }

    private void complete(long request, T value, Exception error) {
        running = false;
        if (closed) return;
        if (visible && request == generation) {
            if (error == null) view.apply(value); else view.failed(error);
        }
        schedule();
    }

    /** Invalidates an in-flight snapshot before a local action changes the displayed cards. */
    public void invalidate() {
        if (closed) return;
        generation++;
        dirty = false;
    }

    public void close() {
        closed = true;
        generation++;
        dirty = false;
    }
}
