package com.example.anime.manga.ui;

import java.util.LinkedHashMap;
import java.util.Map;

/** View generation and latest presentation per section. Repository callbacks run on main. */
public final class MangaLoadSession {
    private int generation;
    private boolean open, visible;
    private final Map<String,Runnable> pending = new LinkedHashMap<>();
    public void open() { open = true; visible = false; begin(); }
    public int begin() { pending.clear(); return ++generation; }
    public boolean current(int token) { return open && token == generation; }
    public boolean isVisible() { return open && visible; }
    public void publish(int token, String section, Runnable presentation) {
        if (!current(token)) return;
        if (visible) presentation.run(); else pending.put(section, presentation);
    }
    public void visible(boolean value) {
        visible = open && value;
        if (!visible) return;
        int token = generation;
        Map<String,Runnable> ready = new LinkedHashMap<>(pending); pending.clear();
        for (Runnable presentation : ready.values()) {
            if (!current(token) || !visible) break;
            presentation.run();
        }
    }
    public void close() { open = false; visible = false; begin(); }
}
