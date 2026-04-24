package com.example.anime.video;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.media3.common.MediaItem;
import androidx.media3.exoplayer.ExoPlayer;

/**
 * Controlador Integrado de Reproducción de Video
 * 
 * Coordina:
 * - Selección automática de calidad según conexión
 * - Preloading de segments del video
 * - Cambio dinámico de calidad
 * - Manejo de errores de red
 */
public class VideoPlaybackController {
    
    private static final String TAG = "VideoPlayback";
    
    private final Context context;
    private final ExoPlayer exoPlayer;
    private final VideoQualityManager qualityManager;
    private final VideoPreloadingManager preloadingManager;
    
    private String currentVideoUrl;
    private PlaybackCallback playbackCallback;
    private Handler networkCheckHandler;
    private Runnable networkCheckRunnable;
    
    /**
     * Callback para eventos de reproducción
     */
    public interface PlaybackCallback {
        void onQualityChanged(String quality);
        void onPreloadStarted(String videoUrl);
        void onPreloadProgress(int percentComplete);
        void onPreloadComplete();
        void onPlaybackError(String errorMessage);
    }
    
    public VideoPlaybackController(Context context, ExoPlayer exoPlayer) {
        this.context = context;
        this.exoPlayer = exoPlayer;
        this.qualityManager = new VideoQualityManager(context);
        this.preloadingManager = new VideoPreloadingManager(context);
        this.networkCheckHandler = new Handler(Looper.getMainLooper());
        
        setupPreloadCallback();
    }
    
    /**
     * Inicia reproducción de video con calidad automática
     */
    public void playVideo(String videoUrl) {
        try {
            this.currentVideoUrl = videoUrl;
            
            // Obtener calidad final (auto-detectada si es necesario)
            VideoQualityManager.Quality finalQuality = qualityManager.getFinalQuality();
            Log.d(TAG, "Playing video with quality: " + finalQuality.label);
            
            // Obtener URL con calidad
            String qualityUrl = qualityManager.getQualityUrl(videoUrl, finalQuality);
            
            // Reportar cambio de calidad
            if (playbackCallback != null) {
                playbackCallback.onQualityChanged(finalQuality.label);
            }
            
            // Iniciar preloading si está habilitado
            if (qualityManager.isPreloadEnabled()) {
                if (playbackCallback != null) {
                    playbackCallback.onPreloadStarted(videoUrl);
                }
                preloadingManager.preloadVideo(qualityUrl);
            }
            
            // Cargar en ExoPlayer
            MediaItem mediaItem = MediaItem.fromUri(qualityUrl);
            exoPlayer.setMediaItem(mediaItem);
            exoPlayer.prepare();
            exoPlayer.play();
            
            // Iniciar monitoreo de cambios de red
            startNetworkMonitoring();
            
        } catch (Exception e) {
            Log.e(TAG, "Error playing video: " + e.getMessage());
            if (playbackCallback != null) {
                playbackCallback.onPlaybackError(e.getMessage());
            }
        }
    }
    
    /**
     * Obtiene URL cacheada si está disponible
     */
    public String getCachedVideoUrl() {
        if (currentVideoUrl == null) return null;
        return preloadingManager.getCachedVideoPath(currentVideoUrl);
    }
    
    /**
     * Verifica si hay caché disponible
     */
    public boolean hasCachedVideo() {
        if (currentVideoUrl == null) return false;
        return preloadingManager.isVideoPreloaded(currentVideoUrl);
    }
    
    /**
     * Obtiene progreso de preloading (0-100)
     */
    public int getPreloadProgress() {
        if (currentVideoUrl == null) return 0;
        return preloadingManager.getPreloadProgress(currentVideoUrl);
    }
    
    /**
     * Cambia dinámicamente la calidad durante reproducción
     */
    public void changeQuality(VideoQualityManager.Quality newQuality) {
        try {
            if (currentVideoUrl == null) return;
            
            long currentPosition = exoPlayer.getCurrentPosition();
            
            String newUrl = qualityManager.getQualityUrl(currentVideoUrl, newQuality);
            
            // Parar preloading anterior
            preloadingManager.clearCache(currentVideoUrl);
            
            // Cargar nueva calidad
            MediaItem mediaItem = MediaItem.fromUri(newUrl);
            exoPlayer.setMediaItem(mediaItem);
            exoPlayer.seekTo(currentPosition);
            exoPlayer.prepare();
            exoPlayer.play();
            
            if (playbackCallback != null) {
                playbackCallback.onQualityChanged(newQuality.label);
            }
            
            Log.d(TAG, "Quality changed to: " + newQuality.label);
            
        } catch (Exception e) {
            Log.e(TAG, "Error changing quality: " + e.getMessage());
        }
    }
    
    /**
     * Limpia recursos al detener
     */
    public void stop() {
        stopNetworkMonitoring();
        preloadingManager.clearCache(currentVideoUrl);
        exoPlayer.stop();
    }
    
    /**
     * Configura callback de preloading
     */
    private void setupPreloadCallback() {
        preloadingManager.setPreloadCallback(new VideoPreloadingManager.PreloadCallback() {
            @Override
            public void onPreloadProgress(String videoUrl, int percentComplete) {
                if (playbackCallback != null) {
                    playbackCallback.onPreloadProgress(percentComplete);
                }
            }
            
            @Override
            public void onPreloadComplete(String videoUrl, String cacheFilePath) {
                Log.d(TAG, "Preload complete: " + cacheFilePath);
                if (playbackCallback != null) {
                    playbackCallback.onPreloadComplete();
                }
            }
            
            @Override
            public void onPreloadError(String videoUrl, String errorMessage) {
                Log.e(TAG, "Preload error: " + errorMessage);
                // Continuar con reproducción aunque falle preload
            }
        });
    }
    
    /**
     * Inicia monitoreo de cambios de red para ajustar calidad automáticamente
     */
    private void startNetworkMonitoring() {
        networkCheckRunnable = new Runnable() {
            @Override
            public void run() {
                checkAndAdjustQuality();
                // Revisar cada 10 segundos
                networkCheckHandler.postDelayed(this, 10000);
            }
        };
        networkCheckHandler.postDelayed(networkCheckRunnable, 10000);
    }
    
    /**
     * Detiene monitoreo de red
     */
    private void stopNetworkMonitoring() {
        if (networkCheckRunnable != null) {
            networkCheckHandler.removeCallbacks(networkCheckRunnable);
        }
    }
    
    /**
     * Revisa si la calidad necesita ajustarse según cambios de red
     */
    private void checkAndAdjustQuality() {
        try {
            String selectedQuality = 
                    context.getSharedPreferences("anime_settings", Context.MODE_PRIVATE)
                    .getString("selected_quality", "auto");
            
            // Solo ajustar si está en modo automático
            if (!selectedQuality.equalsIgnoreCase("auto")) {
                return;
            }
            
            VideoQualityManager.Quality currentQuality = 
                    qualityManager.detectQualityByConnection();
            
            // TODO: Comparar con actual y cambiar si es diferente
            // Esto requeriría mantener track de calidad actual
            
        } catch (Exception e) {
            Log.e(TAG, "Error checking quality: " + e.getMessage());
        }
    }
    
    /**
     * Obtiene tipo de conexión actual
     */
    private String getCurrentConnectionType() {
        ConnectivityManager connectivityManager = 
                (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        
        if (connectivityManager == null) return "unknown";
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            android.net.Network network = connectivityManager.getActiveNetwork();
            if (network == null) return "none";
            
            NetworkCapabilities capabilities = connectivityManager.getNetworkCapabilities(network);
            if (capabilities == null) return "unknown";
            
            if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                return "wifi";
            } else if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                return "cellular";
            }
        }
        
        return "unknown";
    }
    
    /**
     * Establece callback para eventos
     */
    public void setPlaybackCallback(PlaybackCallback callback) {
        this.playbackCallback = callback;
    }
    
    /**
     * Obtiene estado actual
     */
    public boolean isPlaying() {
        return exoPlayer.isPlaying();
    }
    
    public long getCurrentPosition() {
        return exoPlayer.getCurrentPosition();
    }
    
    public long getDuration() {
        return exoPlayer.getDuration();
    }
}
