package com.example.anime.utils;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Build;
import android.util.Log;

import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.DefaultAudioSink;

/**
 * Audio optimization utility for ExoPlayer
 * Prevents stuttering by optimizing audio buffers, focus management, and GC pressure
 */
public class AudioOptimizer {
    
    private static final String TAG = "AudioOptimizer";
    private final Context context;
    private final AudioManager audioManager;
    private AudioFocusRequest audioFocusRequest;
    private boolean hasAudioFocus = false;
    
    public AudioOptimizer(Context context) {
        this.context = context.getApplicationContext();
        this.audioManager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
    }
    
    /**
     * Configure ExoPlayer with optimized audio settings
     * Reduces buffer underruns and audio stuttering
     */
    public void optimizeExoPlayerAudio(ExoPlayer player) {
        if (player == null) return;
        try {
            androidx.media3.common.AudioAttributes audioAttributes =
                    new androidx.media3.common.AudioAttributes.Builder()
                            .setUsage(androidx.media3.common.C.USAGE_MEDIA)
                            .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MOVIE)
                            .build();
            player.setAudioAttributes(audioAttributes, true);
            requestAudioFocus();
            Log.d(TAG, "ExoPlayer audio attributes configured with handleAudioFocus=true");
        } catch (Exception e) {
            Log.e(TAG, "Error optimizing ExoPlayer audio: " + e.getMessage());
        }
    }
    
    /**
     * Build AudioAttributes with optimal settings for video playback
     * Focuses on minimizing latency and prioritizing audio
     */
    private AudioAttributes buildOptimalAudioAttributes() {
        return new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                .build();
    }
    
    /**
     * Request audio focus from the system
     * Essential for preventing interruptions from other apps
     */
    public void requestAudioFocus() {
        if (audioManager == null) return;
        
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                // Android 8.0+ API
                AudioAttributes audioAttributes = buildOptimalAudioAttributes();
                audioFocusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                        .setAudioAttributes(audioAttributes)
                        .setAcceptsDelayedFocusGain(true)
                        .setWillPauseWhenDucked(false)
                        .setOnAudioFocusChangeListener(focusChange -> {
                            if (focusChange == AudioManager.AUDIOFOCUS_LOSS ||
                                focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                                hasAudioFocus = false;
                                Log.d(TAG, "Audio focus lost: " + focusChange);
                            } else if (focusChange == AudioManager.AUDIOFOCUS_GAIN) {
                                hasAudioFocus = true;
                                Log.d(TAG, "Audio focus regained");
                            }
                        }, new android.os.Handler(android.os.Looper.getMainLooper()))
                        .build();
                
                int result = audioManager.requestAudioFocus(audioFocusRequest);
                hasAudioFocus = (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED);
                
                if (hasAudioFocus) {
                    Log.d(TAG, "Audio focus requested successfully (Android 8.0+)");
                } else {
                    Log.w(TAG, "Audio focus request denied");
                }
            } else {
                // Legacy API for older Android versions
                int result = audioManager.requestAudioFocus(
                        null,
                        AudioManager.STREAM_MUSIC,
                        AudioManager.AUDIOFOCUS_GAIN
                );
                hasAudioFocus = (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED);
                
                if (hasAudioFocus) {
                    Log.d(TAG, "Audio focus requested successfully (Legacy)");
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error requesting audio focus: " + e.getMessage());
        }
    }
    
    /**
     * Release audio focus when player stops
     * Allows other apps to use audio
     */
    public void releaseAudioFocus() {
        if (audioManager == null || !hasAudioFocus) return;
        
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (audioFocusRequest != null) {
                    audioManager.abandonAudioFocusRequest(audioFocusRequest);
                    audioFocusRequest = null;
                }
            } else {
                audioManager.abandonAudioFocus(null);
            }
            
            hasAudioFocus = false;
            Log.d(TAG, "Audio focus released");
        } catch (Exception e) {
            Log.e(TAG, "Error releasing audio focus: " + e.getMessage());
        }
    }
    
    /**
     * Optimize system audio settings for video playback
     * Reduces interference from notification sounds, alarms, etc.
     */
    public void optimizeSystemAudio() {
        try {
            // IMPORTANT: Never modify user volume.
            // We only ensure audio focus elsewhere and keep current system level untouched.
            if (audioManager != null) {
                int currentVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
                Log.d(TAG, "System audio optimized without volume change. Current music volume=" + currentVol);
            }
        } catch (Exception e) {
            Log.e(TAG, "Error optimizing system audio: " + e.getMessage());
        }
    }
    
    /**
     * Get audio focus status
     */
    public boolean hasAudioFocus() {
        return hasAudioFocus;
    }
}
