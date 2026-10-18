package com.example.anime.player;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

/**
 * Gestor de configuraciones y preferencias de reproducción de video.
 * Persiste los ajustes del usuario en SharedPreferences.
 */
public class VideoSettingsManager {

    private static final String PREFS_NAME = "anime_settings";
    public static final String KEY_AUTO_NEXT_90S = "auto_next_at_90s";

    private final SharedPreferences prefs;

    public VideoSettingsManager(@NonNull Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public boolean isAutoNext90sEnabled() {
        return prefs.getBoolean(KEY_AUTO_NEXT_90S, false);
    }

    public void setAutoNext90sEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_AUTO_NEXT_90S, enabled).apply();
    }
}
