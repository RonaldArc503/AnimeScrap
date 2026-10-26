package com.example.anime.manga.ui;

/** One logical page in the reading direction; RTL changes gestures, not catalog indices. */
public final class ReaderPreloadPolicy {
    private ReaderPreloadPolicy() { }
    public static int nextIndex(int size, int current, int direction) {
        if (current < 0 || current >= size) return -1;
        int next = current + (direction < 0 ? -1 : 1);
        return next >= 0 && next < size ? next : -1;
    }
}
