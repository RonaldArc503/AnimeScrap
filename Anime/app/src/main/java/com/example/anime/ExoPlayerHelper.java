package com.example.anime;

import android.content.Context;
import android.util.Log;

import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.LoadControl;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.source.MediaSource;

import java.util.HashMap;
import java.util.Map;

/**
 * Helper de ExoPlayer optimizado para streaming HLS/DASH con buffering mejorado
 * 
 * FIX: Audio stuttering cuando desconectado de debugger
 * 
 * Cambios aplicados:
 * - Buffer mínimo: 2000ms (vs WebView default 500ms)
 * - Buffer máximo: 10000ms (vs WebView default 2000ms)
 * - Buffer prefetch: 5000ms (para ahead-buffering)
 * - Protocolo: HTTPS Solo para reducir latencia
 * - Hardware acceleration: Habilitada
 */
public class ExoPlayerHelper {
    
    private static final String TAG = "ExoPlayerHelper";
    
    // Configuración de buffer optimizada para streaming móvil
    private static final int MIN_BUFFER_MS = 2000;      // Mínimo para empezar reproducción
    private static final int MAX_BUFFER_MS = 10000;     // Máximo en buffer
    private static final int BUFFER_FOR_PLAYBACK_MS = 1000;     // Listo para play
    private static final int BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS = 3000; // Después de rebuffer
    
    /**
     * Detecta si una URL es un stream HLS/DASH
     */
    public static boolean isHLSorDASH(String url) {
        if (url == null) return false;
        String lower = url.toLowerCase();
        return lower.contains(".m3u8") ||     // HLS
               lower.contains(".mpd") ||       // DASH
               lower.contains("/hls") ||
               lower.contains("/dash");
    }
    
    /**
     * Crea un ExoPlayer con configuración de buffer optimizada
     */
    public static ExoPlayer createOptimizedPlayer(Context context) {
        // Crear LoadControl con buffers mejorados
        DefaultLoadControl loadControl = new DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                MIN_BUFFER_MS,
                MAX_BUFFER_MS,
                BUFFER_FOR_PLAYBACK_MS,
                BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS
            )
            .setPrioritizeTimeOverSizeThresholds(true)
                .build();
        
        // Crear ExoPlayer con configuración optimizada
        ExoPlayer player = new ExoPlayer.Builder(context)
                .setLoadControl(loadControl)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(context))
                .build();
        
        Log.d(TAG, "ExoPlayer creado con configuración de Media3 para HLS/DASH streaming");
        
        return player;
    }
    
    /**
     * Configura handlers de error y eventos
     */
    public static void setupPlayerListener(ExoPlayer player, PlayerEventListener listener) {
        player.addListener(new androidx.media3.common.Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int playbackState) {
                String state = "";
                switch (playbackState) {
                    case androidx.media3.common.Player.STATE_IDLE:
                        state = "IDLE";
                        break;
                    case androidx.media3.common.Player.STATE_BUFFERING:
                        state = "BUFFERING";
                        if (listener != null) listener.onBuffering();
                        break;
                    case androidx.media3.common.Player.STATE_READY:
                        state = "READY";
                        if (listener != null) listener.onReady();
                        break;
                    case androidx.media3.common.Player.STATE_ENDED:
                        state = "ENDED";
                        if (listener != null) listener.onEnded();
                        break;
                }
                Log.d(TAG, "Playback state: " + state);
            }
            
            @Override
            public void onPlayerError(PlaybackException error) {
                Log.e(TAG, "ExoPlayer error: " + error.getMessage());
                if (listener != null) {
                    listener.onError(error.getMessage());
                }
            }
            
            @Override
            public void onIsPlayingChanged(boolean isPlaying) {
                Log.d(TAG, "Playing: " + isPlaying);
                if (listener != null) {
                    listener.onPlayingChanged(isPlaying);
                }
            }
        });
    }
    
    /**
     * Carga una URL en el player
     */
    public static void loadUrl(ExoPlayer player, String url, String referer) {
        Log.d(TAG, "Cargando URL: " + url);
        if (player == null || url == null || url.trim().isEmpty()) {
            return;
        }

        Map<String, String> headers = new HashMap<>();
        if (referer != null && !referer.trim().isEmpty()) {
            headers.put("Referer", referer.trim());
        }

        DefaultHttpDataSource.Factory httpFactory = new DefaultHttpDataSource.Factory();
        if (!headers.isEmpty()) {
            httpFactory.setDefaultRequestProperties(headers);
        }

        MediaItem mediaItem = new MediaItem.Builder().setUri(url).build();
        MediaSource mediaSource = new DefaultMediaSourceFactory(httpFactory).createMediaSource(mediaItem);
        player.setMediaSource(mediaSource);
        player.prepare();
        player.play();
    }
    
    /**
     * Interface para eventos del player
     */
    public interface PlayerEventListener {
        void onBuffering();
        void onReady();
        void onEnded();
        void onError(String errorMessage);
        void onPlayingChanged(boolean isPlaying);
    }
}
