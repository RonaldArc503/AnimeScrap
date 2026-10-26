package com.example.anime.utils;

import android.content.Context;
import android.util.Log;

import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.DefaultLoadControl;
import com.example.anime.video.NativeBufferPolicy;
import com.example.anime.video.VideoQualityManager;

/**
 * ExoPlayer buffer optimization for smooth and fast playback start
 * Reduces startup latency, avoids GC pauses, and prevents stuttering
 */
@UnstableApi
public class BufferOptimizer {
    
    private static final String TAG = "BufferOptimizer";

    /**
     * Create optimized LoadControl for video playback
     * Balances fast startup latency with playback stability
     */
    public static DefaultLoadControl createOptimalLoadControl(Context context) {
        NativeBufferPolicy policy = new VideoQualityManager(context).getNativeBufferPolicy();
        Log.d(TAG, "Native preload=" + policy.preloadEnabled
                + ", targetBytes=" + policy.targetBufferBytes + ", maxBufferMs=" + policy.maxBufferMs);
        return createLoadControl(policy);
    }

    public static DefaultLoadControl createLoadControl(NativeBufferPolicy policy) {
        return new DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                        NativeBufferPolicy.MIN_BUFFER_MS,
                        policy.maxBufferMs,
                        NativeBufferPolicy.PLAYBACK_MS,
                        NativeBufferPolicy.REBUFFER_MS
                )
                .setBackBuffer(NativeBufferPolicy.BACK_BUFFER_MS, false)
                .setTargetBufferBytes(policy.targetBufferBytes)
                // In Media3 1.3.1, bytes stop extra loading once the minimum time is covered.
                // Keeping time priority also preserves startup/rebuffer thresholds at high bitrates.
                .setPrioritizeTimeOverSizeThresholds(true)
                .build();
    }
}
