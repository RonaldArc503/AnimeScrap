// =========================================
// EJEMPLO DE INTEGRACIÓN EN PLAYERACTIVITY
// =========================================
//
// Reemplaza el código de reproducción actual por:

package com.example.anime.activities;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.widget.ProgressBar;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;

import com.example.anime.R;
import com.example.anime.video.VideoPlaybackController;

/**
 * Ejemplo de PlayerActivity con VideoPlaybackController integrado
 * 
 * INSTRUCCIONES:
 * 1. Reemplaza tu código de reproducción actual
 * 2. Ajusta los IDs de layout (playerView, bufferProgress)
 * 3. Asegúrate que tengas ExoPlayer en build.gradle
 * 4. Prueba con diferentes conexiones (WiFi, 4G, 3G)
 */
public class PlayerActivityExample extends AppCompatActivity {
    
    private static final String TAG = "PlayerActivity";
    
    // Vista del reproductor
    private PlayerView playerView;
    private ProgressBar bufferProgress;
    
    // Sistema de reproducción inteligente
    private ExoPlayer exoPlayer;
    private VideoPlaybackController playbackController;
    
    // Datos del video
    private String videoUrl;
    private String videoTitle;
    
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_player);
        
        // Inicializar vistas
        playerView = findViewById(R.id.player_view);
        bufferProgress = findViewById(R.id.buffer_progress);
        
        // Obtener datos del Intent
        Intent intent = getIntent();
        videoUrl = intent.getStringExtra("video_url");
        videoTitle = intent.getStringExtra("video_title");
        
        if (videoUrl == null || videoUrl.isEmpty()) {
            Toast.makeText(this, "URL de video inválida", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        
        // Inicializar reproductor
        initializePlayer();
        
        // Iniciar reproducción
        playVideo();
    }
    
    /**
     * Inicializa ExoPlayer y el controlador inteligente
     */
    private void initializePlayer() {
        try {
            // Crear ExoPlayer
            exoPlayer = new ExoPlayer.Builder(this).build();
            playerView.setPlayer(exoPlayer);
            
            // Crear controlador inteligente
            playbackController = new VideoPlaybackController(this, exoPlayer);
            
            // Configurar callbacks
            playbackController.setPlaybackCallback(
                    new VideoPlaybackController.PlaybackCallback() {
                        
                        @Override
                        public void onQualityChanged(String quality) {
                            Log.d(TAG, "Calidad de video: " + quality);
                            Toast.makeText(PlayerActivityExample.this,
                                    "Reproduciendo en " + quality,
                                    Toast.LENGTH_SHORT).show();
                        }
                        
                        @Override
                        public void onPreloadStarted(String videoUrl) {
                            Log.d(TAG, "Preloading iniciado");
                            bufferProgress.setVisibility(android.view.View.VISIBLE);
                            bufferProgress.setProgress(0);
                        }
                        
                        @Override
                        public void onPreloadProgress(int percentComplete) {
                            Log.d(TAG, "Preload: " + percentComplete + "%");
                            bufferProgress.setProgress(percentComplete);
                        }
                        
                        @Override
                        public void onPreloadComplete() {
                            Log.d(TAG, "Preload completado");
                            bufferProgress.setVisibility(android.view.View.GONE);
                        }
                        
                        @Override
                        public void onPlaybackError(String errorMessage) {
                            Log.e(TAG, "Error: " + errorMessage);
                            Toast.makeText(PlayerActivityExample.this,
                                    "Error al reproducir: " + errorMessage,
                                    Toast.LENGTH_SHORT).show();
                        }
                    }
            );
            
            Log.d(TAG, "Reproductor inicializado");
            
        } catch (Exception e) {
            Log.e(TAG, "Error inicializando reproductor: " + e.getMessage());
            Toast.makeText(this, "Error al inicializar reproductor",
                    Toast.LENGTH_SHORT).show();
        }
    }
    
    /**
     * Inicia reproducción con sistema inteligente
     */
    private void playVideo() {
        try {
            Log.d(TAG, "Iniciando reproducción: " + videoTitle);
            
            // Usar el controlador inteligente
            // Este hace todo automáticamente:
            // - Detecta conexión (WiFi/4G/3G)
            // - Selecciona calidad apropiada
            // - Inicia preloading
            // - Configura ExoPlayer
            // - Monitorea cambios de red
            playbackController.playVideo(videoUrl);
            
        } catch (Exception e) {
            Log.e(TAG, "Error al reproducir: " + e.getMessage());
            Toast.makeText(this, "Error al reproducir video",
                    Toast.LENGTH_SHORT).show();
        }
    }
    
    /**
     * Cambiar calidad dinámicamente
     * 
     * EJEMPLO: Llamar esta función cuando usuario selecciona calidad en UI
     */
    public void changeQuality(int qualityOption) {
        try {
            com.example.anime.video.VideoQualityManager.Quality quality;
            
            switch (qualityOption) {
                case 1:
                    quality = com.example.anime.video.VideoQualityManager.Quality.QUALITY_420P;
                    break;
                case 2:
                    quality = com.example.anime.video.VideoQualityManager.Quality.QUALITY_720P;
                    break;
                case 3:
                    quality = com.example.anime.video.VideoQualityManager.Quality.QUALITY_1080P;
                    break;
                default:
                    quality = com.example.anime.video.VideoQualityManager.Quality.QUALITY_AUTO;
            }
            
            playbackController.changeQuality(quality);
            
        } catch (Exception e) {
            Log.e(TAG, "Error cambiando calidad: " + e.getMessage());
        }
    }
    
    /**
     * Obtiene información de estado
     */
    public void printDebugInfo() {
        Log.d(TAG, "========== DEMO INFO ==========");
        Log.d(TAG, "Reproduciendo: " + playbackController.isPlaying());
        Log.d(TAG, "Posición: " + playbackController.getCurrentPosition() + "ms");
        Log.d(TAG, "Duración: " + playbackController.getDuration() + "ms");
        Log.d(TAG, "Preload progress: " + playbackController.getPreloadProgress() + "%");
        Log.d(TAG, "Has cached: " + playbackController.hasCachedVideo());
        Log.d(TAG, "==============================");
    }
    
    // ======================== LIFECYCLE ========================
    
    @Override
    protected void onStart() {
        super.onStart();
        // En algunas versiones de ExoPlayer, reanudar aquí
    }
    
    @Override
    protected void onResume() {
        super.onResume();
        // Continuar reproducción
    }
    
    @Override
    protected void onPause() {
        super.onPause();
        // El reproductor pausa automáticamente
    }
    
    @Override
    protected void onStop() {
        super.onStop();
        // Parar si es necesario
    }
    
    @Override
    protected void onDestroy() {
        super.onDestroy();
        Log.d(TAG, "Destruyendo actividad...");
        
        // CRÍTICO: Limpiar recursos
        if (playbackController != null) {
            playbackController.stop();
            playbackController = null;
        }
        
        if (exoPlayer != null) {
            exoPlayer.release();
            exoPlayer = null;
        }
        
        playerView.setPlayer(null);
    }
}

/**
 * ==========================================================
 * PASOS DE INTEGRACIÓN EN TU PLAYERACTIVITY ACTUAL:
 * ==========================================================
 * 
 * 1. Agregar imports:
 *    import com.example.anime.video.VideoPlaybackController;
 *    import androidx.media3.exoplayer.ExoPlayer;
 *    import androidx.media3.ui.PlayerView;
 * 
 * 2. Reemplazar fields antiguos:
 *    - En lugar de createMediaSource()
 *    - En lugar de ExoPlayer manual initialization
 *    - Usar VideoPlaybackController como coordinador
 * 
 * 3. En onCreate():
 *    - Inicializar ExoPlayer
 *    - Crear VideoPlaybackController
 *    - Configurar callbacks
 *    - Llamar playVideo(url)
 * 
 * 4. En onDestroy():
 *    - Llamar playbackController.stop()
 *    - Liberar exoPlayer
 * 
 * 5. (Opcional) Agregar menu item en MainActivity:
 *    <item android:id="@+id/menu_settings" ... />
 *    Intent to SettingsActivity
 * 
 * ========== FLUJO AUTOMÁTICO ==========
 * 
 * Usuario abre video:
 *   ↓
 * playbackController.playVideo(url)
 *   ↓
 * Sistema detecta conexión (WiFi/4G/3G)
 *   ↓
 * Auto-selecciona calidad apropiada
 *   ↓
 * Carga en ExoPlayer
 *   ↓
 * Inicia preloading en background
 *   ↓
 * Monitorea red cada 10s
 *   ↓
 * Ajusta calidad si es necesario
 *   ↓
 * Reproducción fluida sin buffering ✅
 * 
 * ==========================================================
 */
