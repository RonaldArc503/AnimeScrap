package com.example.anime.utils;

/**
 * Central location for all magic numbers and constants
 */
public class PlaybackConstants {
    // WebView timing constants (in milliseconds)
    public static final int JS_CLEANUP_INTERVAL = 500;
    public static final int INITIAL_INJECTION_DELAY_1 = 300;
    public static final int INITIAL_INJECTION_DELAY_2 = 800;
    public static final int INITIAL_INJECTION_DELAY_3 = 1500;
    public static final int INITIAL_INJECTION_DELAY_4 = 3000;
    public static final int INITIAL_INJECTION_DELAY_5 = 6000;
    public static final int INITIAL_INJECTION_DELAY_6 = 10000;
    public static final int JS_CLEANUP_ITERATIONS = 40;
    public static final int PROGRESS_MONITOR_INTERVAL = 500;
    public static final int PROGRESS_MONITOR_INITIAL_DELAY = 1000;
    public static final int WEBVIEW_END_DETECTOR_DELAY = 10000;
    public static final int REINJECTION_DELAY = 2000;
    public static final int RETRY_DELAY = 3000;
    public static final int SAVED_TIME_LOAD_DELAY = 1500;

    // Z-Index constants
    public static final int ZINDEX_THRESHOLD_HIGH = 999;
    public static final int ZINDEX_THRESHOLD_MEDIUM = 10;

    // Controls timing constants
    public static final int CONTROLS_HIDE_DELAY = 3000;
    public static final int SEEK_BACKWARD_MS = 10000;
    public static final int SEEK_FORWARD_MS = 10000;
    public static final int SKIP_OPENING_MS = 87000;

    // Video time detecting constants
    public static final int NEXT_EPISODE_TRIGGER_SECONDS = 100;
    public static final int NEXT_EPISODE_AUTOPLAY_SECONDS = 2;
    public static final float NEXT_EPISODE_TRIGGER_PERCENTAGE = 0.92f;
    public static final float WATCHED_TRIGGER_PERCENTAGE = 0.90f;
    public static final float MANUAL_NEXT_PENDING_PERCENTAGE = 0.85f;

    // UIConstants
    public static final int CONTROLS_VISIBILITY_DURATION = 3000;
    public static final int SEEKBAR_PRECISION = 1000;

    // Server timeout
    public static final long SERVER_TIMEOUT_MS = 20000L;
    public static final long SERVER_EXTRACTION_TIMEOUT_MS = 8000L;

    // Episode parsing
    public static final int PREFETCH_NEXT_EPISODE_DELAY = 0;
}
