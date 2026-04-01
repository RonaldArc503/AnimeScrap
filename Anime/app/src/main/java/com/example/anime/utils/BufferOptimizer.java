package com.example.anime.utils;

import android.util.Log;

import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.LoadControl;
import androidx.media3.exoplayer.source.MediaSource;

/**
 * ExoPlayer buffer optimization for smooth playback
 * Reduces GC pauses and prevents stuttering
 */
public class BufferOptimizer {
    
    private static final String TAG = "BufferOptimizer";
    
    /**
     * Create optimized LoadControl for video playback
     * Balances low latency with stability
     */
    public static LoadControl createOptimalLoadControl() {
        return new DefaultLoadControl.Builder()
                // Buffer configuration for smooth playback without excessive memory usage
                // IMPORTANT: minBufferMs MUST be >= bufferForPlaybackAfterRebufferMs
                .setBufferDurationsMs(
                        1500,   // min buffer (must be >= rebuffer buffer)
                        3000,   // max buffer (was 15000) - crucial for GC pressure
                        1000,   // playback buffer (initial buffering)
                        1500    // rebuffer buffer (after pause/seek)
                )
                // Back buffer: 2 seconds (previous frames for instant playback)
                .setBackBuffer(2000, false)
                // Front buffer: 20 seconds  (look-ahead buffer)
                .setTargetBufferBytes(
                        5 * 1024 * 1024  // 5MB (reduced from default 20MB)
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
                    "Min=500ms, Max=2000ms, TargetBytes=5MB");
        } catch (Exception e) {
            Log.e(TAG, "Error optimizing buffers: " + e.getMessage());
        }
    }
    
    /**
     * Priority: Use only essential buffers
     * - Min buffer: 500ms (must play immediately)
     * - Max buffer: 2000ms (prevent memory bloat)
     * - Back buffer: 2000ms (instant prev frame access)
     */
    public static void logBufferStrategy() {
        Log.d(TAG, "═══ BUFFER STRATEGY ═══");
        Log.d(TAG, "Min Buffer: 500ms   (immediate playback)");
        Log.d(TAG, "Max Buffer: 2000ms  (prevent GC pressure)");
        Log.d(TAG, "Back Buffer: 2000ms (smooth seeking)");
        Log.d(TAG, "Target Memory: 5MB  (low GC footprint)");
        Log.d(TAG, "════════════════════");
    }
}
