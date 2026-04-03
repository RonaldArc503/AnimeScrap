package com.example.anime.video;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.URL;
import java.net.URLConnection;
import java.util.HashMap;
import java.util.Map;

/**
 * Video Preloading Manager
 * Precarga videos para reproducción fluida sin buffering
 * 
 * MEJORA: En lugar de cargar de la URL en tiempo real, precargar
 * bloques del video para que la reproducción sea fluida
 */
public class VideoPreloadingManager {
    
    private static final String TAG = "VideoPreloading";
    private static final int BUFFER_SIZE = 1024 * 1024;  // 1 MB chunks
    
    private final Context context;
    private final VideoQualityManager qualityManager;
    private final Map<String, PreloadProgress> preloadMap = new HashMap<>();
    private PreloadCallback preloadCallback;
    
    /**
     * Callback para reportar progreso de preloading
     */
    public interface PreloadCallback {
        void onPreloadProgress(String videoUrl, int percentComplete);
        void onPreloadComplete(String videoUrl, String cacheFilePath);
        void onPreloadError(String videoUrl, String errorMessage);
    }
    
    /**
     * Inner class para tracking de progreso
     */
    private static class PreloadProgress {
        String videoUrl;
        File cacheFile;
        long bytesDownloaded;
        long totalBytes;
        boolean isComplete;
        
        PreloadProgress(String url) {
            this.videoUrl = url;
            this.bytesDownloaded = 0;
            this.totalBytes = 0;
            this.isComplete = false;
        }
    }
    
    public VideoPreloadingManager(Context context) {
        this.context = context;
        this.qualityManager = new VideoQualityManager(context);
    }
    
    /**
     * Establece callback para reportar progreso
     */
    public void setPreloadCallback(PreloadCallback callback) {
        this.preloadCallback = callback;
    }
    
    /**
     * Inicia preloading de video
     * Descargar de forma asincrónica sin bloquear UI
     */
    public void preloadVideo(String videoUrl) {
        if (!qualityManager.isPreloadEnabled()) {
            return;
        }
        
        // Ejecutar en background thread
        new Thread(() -> {
            try {
                downloadAndCache(videoUrl);
            } catch (Exception e) {
                Log.e(TAG, "Preload error: " + e.getMessage());
                reportError(videoUrl, e.getMessage());
            }
        }).start();
    }
    
    /**
     * Descarga el video y lo cachea localmente
     */
    private void downloadAndCache(String videoUrl) {
        try {
            PreloadProgress progress = new PreloadProgress(videoUrl);
            preloadMap.put(videoUrl, progress);
            
            // Crear archivo de caché
            File cacheDir = context.getCacheDir();
            File videoFile = new File(cacheDir, generateCacheFileName(videoUrl));
            progress.cacheFile = videoFile;
            
            // Abrir conexión
            URL url = new URL(videoUrl);
            URLConnection connection = url.openConnection();
            connection.setConnectTimeout(10000);  // 10 segundos timeout
            connection.setReadTimeout(10000);
            
            // Obtener tamaño total
            progress.totalBytes = connection.getContentLength();
            if (progress.totalBytes <= 0) {
                progress.totalBytes = qualityManager.getPreloadMB() * 1024 * 1024;
            }
            
            // Descargar
            try (InputStream input = new BufferedInputStream(connection.getInputStream());
                 FileOutputStream output = new FileOutputStream(videoFile)) {
                
                byte[] buffer = new byte[BUFFER_SIZE];
                int bytesRead;
                
                while ((bytesRead = input.read(buffer)) != -1) {
                    output.write(buffer, 0, bytesRead);
                    progress.bytesDownloaded += bytesRead;
                    
                    // Reportar progreso
                    int percentComplete = (int) ((progress.bytesDownloaded * 100) / progress.totalBytes);
                    reportProgress(videoUrl, percentComplete);
                    
                    // Si ya descargó lo necesario, parar
                    if (progress.bytesDownloaded >= qualityManager.getPreloadMB() * 1024 * 1024) {
                        break;
                    }
                }
            }
            
            progress.isComplete = true;
            reportComplete(videoUrl, videoFile.getAbsolutePath());
            Log.d(TAG, "Preload complete: " + videoUrl);
            
        } catch (Exception e) {
            Log.e(TAG, "Download error: " + e.getMessage());
            reportError(videoUrl, e.getMessage());
        }
    }
    
    /**
     * Obtiene la ruta del archivo cacheado
     */
    public String getCachedVideoPath(String videoUrl) {
        PreloadProgress progress = preloadMap.get(videoUrl);
        if (progress != null && progress.isComplete && progress.cacheFile.exists()) {
            return progress.cacheFile.getAbsolutePath();
        }
        return null;
    }
    
    /**
     * Verifica si un video está completamente descargado
     */
    public boolean isVideoPreloaded(String videoUrl) {
        PreloadProgress progress = preloadMap.get(videoUrl);
        return progress != null && progress.isComplete;
    }
    
    /**
     * Obtiene progreso de preloading
     */
    public int getPreloadProgress(String videoUrl) {
        PreloadProgress progress = preloadMap.get(videoUrl);
        if (progress == null || progress.totalBytes == 0) return 0;
        return (int) ((progress.bytesDownloaded * 100) / progress.totalBytes);
    }
    
    /**
     * Limpia caché de video
     */
    public void clearCache(String videoUrl) {
        PreloadProgress progress = preloadMap.get(videoUrl);
        if (progress != null && progress.cacheFile != null && progress.cacheFile.exists()) {
            progress.cacheFile.delete();
            preloadMap.remove(videoUrl);
            Log.d(TAG, "Cache cleared: " + videoUrl);
        }
    }
    
    /**
     * Limpia todo el caché
     */
    public void clearAllCache() {
        for (PreloadProgress progress : preloadMap.values()) {
            if (progress.cacheFile != null && progress.cacheFile.exists()) {
                progress.cacheFile.delete();
            }
        }
        preloadMap.clear();
        Log.d(TAG, "All cache cleared");
    }
    
    // ============= Métodos Privados de Reportes =============
    
    private void reportProgress(String videoUrl, int percentComplete) {
        if (preloadCallback != null) {
            new Handler(Looper.getMainLooper()).post(() -> 
                preloadCallback.onPreloadProgress(videoUrl, percentComplete)
            );
        }
    }
    
    private void reportComplete(String videoUrl, String cacheFile) {
        if (preloadCallback != null) {
            new Handler(Looper.getMainLooper()).post(() -> 
                preloadCallback.onPreloadComplete(videoUrl, cacheFile)
            );
        }
    }
    
    private void reportError(String videoUrl, String error) {
        if (preloadCallback != null) {
            new Handler(Looper.getMainLooper()).post(() -> 
                preloadCallback.onPreloadError(videoUrl, error)
            );
        }
    }
    
    /**
     * Genera nombre único para archivo cacheado
     */
    private String generateCacheFileName(String videoUrl) {
        return "video_" + Math.abs(videoUrl.hashCode()) + ".mp4";
    }
}
