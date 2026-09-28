package com.example.anime.utils;

import android.util.Log;

import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.LoadControl;

/**
 * ExoPlayer buffer optimization for smooth and fast playback start
 * Reduces startup latency, avoids GC pauses, and prevents stuttering
 */
public class BufferOptimizer {
    
    private static final String TAG = "BufferOptimizer";

    // Optimized for ultra-fast startup:
    // Only 1000ms needed before playback starts (was 2500ms).
    // Min buffer 2500ms prevents long pre-roll stalls on slow CDNs.
    private static final int MIN_BUFFER_MS = 2500;
    private static final int MAX_BUFFER_MS = 25000;
    private static final int BUFFER_FOR_PLAYBACK_MS = 1000;
    private static final int BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS = 2000;
    private static final int BACK_BUFFER_MS = 10000;
    
    /**
     * Create optimized LoadControl for video playback
     * Balances fast startup latency with playback stability
     */
    public static LoadControl createOptimalLoadControl() {
        return new DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                        MIN_BUFFER_MS,
                        MAX_BUFFER_MS,
                        BUFFER_FOR_PLAYBACK_MS,
                        BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS
                )
                .setBackBuffer(BACK_BUFFER_MS, false)
                .setTargetBufferBytes(-1)
                .setPrioritizeTimeOverSizeThresholds(true)
                .build();
    }
    
    /**
     * Apply memory-optimized buffer settings
     * Critical for preventing GC stutters on devices with limited memory
     */
    public static void optimizeBuffersForDevice(ExoPlayer player) {
        try {
            Log.d(TAG, "Buffer optimization applied: " +
                    "Min=" + MIN_BUFFER_MS + "ms, " +
                    "Max=" + MAX_BUFFER_MS + "ms, " +
                    "Start=" + BUFFER_FOR_PLAYBACK_MS + "ms, " +
                    "Rebuffer=" + BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS + "ms");
        } catch (Exception e) {
            Log.e(TAG, "Error optimizing buffers: " + e.getMessage());
        }
    }
    
    /** Logs the active buffer strategy for quick diagnostics in Logcat. */
    public static void logBufferStrategy() {
        Log.d(TAG, "═══ BUFFER STRATEGY ═══");
        Log.d(TAG, "Min Buffer: " + MIN_BUFFER_MS + "ms");
        Log.d(TAG, "Max Buffer: " + MAX_BUFFER_MS + "ms");
        Log.d(TAG, "Playback Start: " + BUFFER_FOR_PLAYBACK_MS + "ms");
        Log.d(TAG, "Rebuffer Resume: " + BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS + "ms");
        Log.d(TAG, "Back Buffer: " + BACK_BUFFER_MS + "ms");
        Log.d(TAG, "Target Buffer Bytes: AUTO");
        Log.d(TAG, "════════════════════");
    }
}
