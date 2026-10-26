package com.example.anime.video;

/** Immutable settings snapshot for one native playback session. Bytes are a target, not a memory cap. */
public final class NativeBufferPolicy {
    public static final int MIN_PRELOAD_MB = 5;
    public static final int MAX_PRELOAD_MB = 50;
    public static final int DEFAULT_PRELOAD_MB = 10;
    public static final int MIN_BUFFER_MS = 2500;
    public static final int PLAYBACK_MS = 1000;
    public static final int REBUFFER_MS = 2000;
    public static final int BACK_BUFFER_MS = 10000;
    public static final int PRELOAD_MAX_BUFFER_MS = 25000;

    public final boolean preloadEnabled;
    public final int preloadMb;
    public final int targetBufferBytes;
    public final int maxBufferMs;

    public NativeBufferPolicy(boolean enabled, int requestedMb) {
        preloadEnabled = enabled;
        preloadMb = clampMb(requestedMb);
        targetBufferBytes = enabled ? preloadMb * 1024 * 1024 : -1;
        maxBufferMs = enabled ? PRELOAD_MAX_BUFFER_MS : MIN_BUFFER_MS;
    }

    public static int clampMb(int value) {
        return Math.max(MIN_PRELOAD_MB, Math.min(MAX_PRELOAD_MB, value));
    }
}
