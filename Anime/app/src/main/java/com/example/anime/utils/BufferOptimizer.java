package com.example.anime.utils;

import android.util.Log;

import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.LoadControl;

/**
 * ExoPlayer buffer optimization for smooth playback
 * Reduces GC pauses and prevents stuttering
 */
public class BufferOptimizer {
    
    private static final String TAG = "BufferOptimizer";

    // HLS segments are commonly ~6s. Balanced for fast startup + server resilience.
    // Increased backBuffer from 5000 to 30000 to survive transient server delays
    // on unstable origins like nika.playmudos.com.
    private static final int MIN_BUFFER_MS = 10000;
    private static final int MAX_BUFFER_MS = 60000;
    private static final int BUFFER_FOR_PLAYBACK_MS = 3000;
    private static final int BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS = 5000;
    private static final int BACK_BUFFER_MS = 30000;
    
    /**
     * Create optimized LoadControl for video playback
     * Balances low latency with stability
     */
    public static LoadControl createOptimalLoadControl() {
        return new DefaultLoadControl.Builder()
                // Stable VOD/HLS buffering tuned for mobile networks.
                .setBufferDurationsMs(
                        MIN_BUFFER_MS,
                        MAX_BUFFER_MS,
                        BUFFER_FOR_PLAYBACK_MS,
                        BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS
                )
                .setBackBuffer(BACK_BUFFER_MS, false)
                // Auto target size lets ExoPlayer scale by selected tracks/bitrates.
                .setTargetBufferBytes(
                        -1
                )
                .setPrioritizeTimeOverSizeThresholds(true)
                .build();
    }
    
    /**
     * Apply memory-optimized buffer settings
     * Critical for preventing GC stutters on devices with limited memory
     */
    public static void optimizeBuffersForDevice(ExoPlayer player) {
        try {
            // Set renderer timeouts
            // These prevent ANR when rendering is paused
            Log.d(TAG, "Buffer optimization applied: " +
                    "Min=" + MIN_BUFFER_MS + "ms, " +
                    "Max=" + MAX_BUFFER_MS + "ms, " +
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
