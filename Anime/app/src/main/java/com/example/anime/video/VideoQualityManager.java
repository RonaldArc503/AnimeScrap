package com.example.anime.video;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;

/**
 * Video Quality Manager
 * Gestiona la calidad de reproducción de video según:
 * - Preferencia del usuario (420p, 720p, 1080p, automático)
 * - Tipo de conexión (WiFi, 4G, 3G)
 * 
 * MEJORA: Preseleccionar calidad antes de descargar
 * Evita buffering constante y cambios de calidad en tiempo real
 */
public class VideoQualityManager {
    
    public enum Quality {
        QUALITY_420P(420, "420p", "~1.5 Mbps"),
        QUALITY_720P(720, "720p", "~3 Mbps"),
        QUALITY_1080P(1080, "1080p (Full HD)", "~5 Mbps"),
        QUALITY_AUTO(-1, "Automático", "Según conexión");
        
        public final int height;
        public final String label;
        public final String bitrate;
        
        Quality(int height, String label, String bitrate) {
            this.height = height;
            this.label = label;
            this.bitrate = bitrate;
        }
    }
    
    private static final String PREFS_NAME = "anime_settings";
    private static final String KEY_QUALITY = "selected_quality";
    private static final String KEY_PRELOAD = "enable_preload";
    private static final String KEY_PRELOAD_MB = "preload_mb";
    
    private final Context context;
    private final SharedPreferences prefs;
    private final ConnectivityManager connectivityManager;
    
    public VideoQualityManager(Context context) {
        this.context = context;
        this.prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        this.connectivityManager = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
    }
    
    /**
     * Obtiene la calidad seleccionada por el usuario
     */
    public Quality getSelectedQuality() {
        String qualityStr = prefs.getString(KEY_QUALITY, "auto");
        
        if (qualityStr.equalsIgnoreCase("auto")) {
            return Quality.QUALITY_AUTO;
        }
        if (qualityStr.equalsIgnoreCase("420p") || qualityStr.equalsIgnoreCase("QUALITY_420P")) {
            return Quality.QUALITY_420P;
        }
        if (qualityStr.equalsIgnoreCase("1080p") || qualityStr.equalsIgnoreCase("QUALITY_1080P")) {
            return Quality.QUALITY_1080P;
        }
        // Default: 720p
        return Quality.QUALITY_720P;
    }
    
    /**
     * Establece la calidad manualmente
     */
    public void setQuality(Quality quality) {
        String value;
        if (quality == Quality.QUALITY_AUTO) {
            value = "auto";
        } else if (quality == Quality.QUALITY_420P) {
            value = "420p";
        } else if (quality == Quality.QUALITY_1080P) {
            value = "1080p";
        } else {
            value = "720p";
        }
        prefs.edit().putString(KEY_QUALITY, value).apply();
    }
    
    /**
     * Obtiene la calidad FINAL a usar
     * Si es automático, detecta tipo de conexión
     */
    public Quality getFinalQuality() {
        Quality selected = getSelectedQuality();
        
        if (selected == Quality.QUALITY_AUTO) {
            return detectQualityByConnection();
        }
        
        return selected;
    }
    
    /**
     * Detecta la calidad según el tipo de conexión
     */
    public Quality detectQualityByConnection() {
        if (connectivityManager == null) {
            return Quality.QUALITY_720P;  // Default
        }
        
        NetworkInfo activeNetwork = connectivityManager.getActiveNetworkInfo();
        if (activeNetwork == null) {
            return Quality.QUALITY_420P;  // Sin conexión = baja calidad
        }
        
        if (activeNetwork.getType() == ConnectivityManager.TYPE_WIFI) {
            // WiFi: máxima calidad
            return Quality.QUALITY_1080P;
        }
        
        if (activeNetwork.getType() == ConnectivityManager.TYPE_MOBILE) {
            // Celular: verificar subtype
            int subtype = activeNetwork.getSubtype();
            
            // Verificar LTE o 5G
            if (subtype == android.telephony.TelephonyManager.NETWORK_TYPE_LTE ||
                subtype == 20) {  // NETWORK_TYPE_5G = 20 (API 29+)
                // 4G/5G: 720p
                return Quality.QUALITY_720P;
            }
            
            // 3G o inferior: 420p
            return Quality.QUALITY_420P;
        }
        
        return Quality.QUALITY_720P;  // Default
    }
    
    /**
     * Obtiene la URL del video en la calidad especificada
     * (Si la URL tiene placeholders %s para calidad)
     */
    public String getQualityUrl(String baseUrl, Quality quality) {
        if (quality == Quality.QUALITY_AUTO) {
            quality = getFinalQuality();
        }
        
        // Ejemplo: si baseUrl = "video_%s.mp4"
        // Devuelve "video_720p.mp4"
        return baseUrl.replace("%s", String.valueOf(quality.height));
    }
    
    /**
     * Habilita/Deshabilita preloading de video
     */
    public void setPreloadEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_PRELOAD, enabled).apply();
    }
    
    /**
     * Verificar si preloading está habilitado
     */
    public boolean isPreloadEnabled() {
        return prefs.getBoolean(KEY_PRELOAD, true);  // Habilitado por defecto
    }
    
    /**
     * Obtiene cantidad de MB a precargar
     */
    public int getPreloadMB() {
        return NativeBufferPolicy.clampMb(prefs.getInt(KEY_PRELOAD_MB, NativeBufferPolicy.DEFAULT_PRELOAD_MB));
    }
    
    /**
     * Establece cantidad de MB a precargar
     */
    public void setPreloadMB(int mb) {
        prefs.edit().putInt(KEY_PRELOAD_MB, NativeBufferPolicy.clampMb(mb)).apply();
    }

    public NativeBufferPolicy getNativeBufferPolicy() {
        return new NativeBufferPolicy(isPreloadEnabled(), getPreloadMB());
    }
}
