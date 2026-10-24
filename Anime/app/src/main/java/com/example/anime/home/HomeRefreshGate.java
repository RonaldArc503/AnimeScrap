package com.example.anime.home;

import java.util.concurrent.Executor;

/** Coalesces notifications and retains one dirty state while a Home view is hidden. UI thread only. */
public final class HomeRefreshGate {
    private final Executor ui;
    private final Runnable render;
    private boolean visible, dirty, queued, closed;
    public HomeRefreshGate(Executor ui, Runnable render) { this.ui = ui; this.render = render; }
    public void request() { if (!closed) { dirty = true; schedule(); } }
    public void setVisible(boolean value) { visible = value; schedule(); }
    private void schedule() {
        if (closed || !visible || !dirty || queued) return;
        queued = true;
        ui.execute(() -> {
            queued = false;
            if (closed || !visible || !dirty) return;
            dirty = false;
            render.run();
        });
    }
    public void close() { closed = true; dirty = false; }
}
