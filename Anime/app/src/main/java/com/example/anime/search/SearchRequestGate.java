package com.example.anime.search;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Future;

/** A view generation changes at the user's edit, before any debounce can run. */
public final class SearchRequestGate {
    private int generation;
    private boolean open;
    private final List<Runnable> cancellations = new ArrayList<>();
    public synchronized int open() { open = true; return invalidate(); }
    public synchronized int invalidate() {
        generation++;
        for (Runnable cancel : cancellations) cancel.run();
        cancellations.clear();
        return generation;
    }
    public synchronized void close() { open = false; invalidate(); }
    public synchronized boolean current(int token) { return open && generation == token; }
    public void track(int token, Future<?> future) { trackCancellation(token, () -> future.cancel(true)); }
    private synchronized void trackCancellation(int token, Runnable cancel) {
        if (current(token)) cancellations.add(cancel); else cancel.run();
    }
}
