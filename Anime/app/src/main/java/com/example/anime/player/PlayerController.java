package com.example.anime.player;

import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;

/**
 * Player Controller
 * Maneja la lógica de reproducción de ExoPlayer
 * 
 * REFACTOR FASE 2: Separar PlayerActivity (1000+ líneas)
 * 
 * Problemas en PlayerActivity:
 * - Gestión de ExoPlayer + WebView + Ads todo mezclado
 * - onDestroy() muy complejo con múltiples limpieza
 * - Difícil de testear y mantener
 * - Violación de SRP (Single Responsibility Principle)
 * 
 * SOLUTION: Separar responsabilidades:
 * - PlayerController: lógica de reproducción
 * - WebViewPlayer: gestión de WebView fallback
 * - AdManager: gestión de ads
 * - PlayerActivity: coordinación de componentes
 */
public class PlayerController {
    
    private final ExoPlayer exoPlayer;
    private final PlayerView playerView;
    private boolean isPlaying = false;
    private long currentPosition = 0;
    
    public PlayerController(ExoPlayer exoPlayer, PlayerView playerView) {
        this.exoPlayer = exoPlayer;
        this.playerView = playerView;
        setupPlayer();
    }
    
    /**
     * Inicializa la configuración del player
     */
    private void setupPlayer() {
        if (playerView != null) {
            playerView.setPlayer(exoPlayer);
            playerView.setUseController(true);
            playerView.setControllerShowTimeoutMs(5000);
            // Note: Media3 PlayerView no tiene setControllerHideTimeoutMs
            // El controlador se oculta automáticamente después de la duración especificada
        }
    }
    
    /**
     * Inicia reproducción desde una URL
     */
    public void play(String mediaUrl) {
        if (exoPlayer == null || mediaUrl == null) return;
        
        try {
            // Media source setup sería aquí
            exoPlayer.play();
            isPlaying = true;
        } catch (Exception e) {
            android.util.Log.e("PlayerController", "Play error: " + e.getMessage());
        }
    }
    
    /**
     * Pausa la reproducción
     */
    public void pause() {
        if (exoPlayer != null) {
            exoPlayer.pause();
            isPlaying = false;
        }
    }
    
    /**
     * Para y libera el player
     */
    public void stop() {
        if (exoPlayer != null) {
            exoPlayer.stop();
            isPlaying = false;
        }
    }
    
    /**
     * Libera recursos del player
     * Llamar en onDestroy()
     */
    public void release() {
        if (exoPlayer != null) {
            exoPlayer.release();
        }
    }
    
    /**
     * Obtiene la posición actual de reproducción (ms)
     */
    public long getCurrentPosition() {
        return exoPlayer != null ? exoPlayer.getCurrentPosition() : 0;
    }
    
    /**
     * Establece la posición de reproducción
     */
    public void seekTo(long positionMs) {
        if (exoPlayer != null) {
            exoPlayer.seekTo(positionMs);
        }
    }
    
    /**
     * Obtiene la duración total (ms)
     */
    public long getDuration() {
        return exoPlayer != null ? exoPlayer.getDuration() : 0;
    }
    
    /**
     * Verifica si está reproduciendo
     */
    public boolean isPlaying() {
        return isPlaying && (exoPlayer != null && exoPlayer.isPlaying());
    }
    
    /**
     * Obtiene el ExoPlayer (para acceso directo desde Activity si es necesario)
     */
    public ExoPlayer getExoPlayer() {
        return exoPlayer;
    }
}
