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
    public static final String KEY_AUTO_NEXT_AT_END = "auto_next_at_end";
    public static final String KEY_PICTURE_IN_PICTURE = "picture_in_picture_on_leave";

    private final SharedPreferences prefs;

    public VideoSettingsManager(@NonNull Context context) {
        this(context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE));
    }

    VideoSettingsManager(@NonNull SharedPreferences prefs) {
        this.prefs = prefs;
    }

    public boolean isAutoNext90sEnabled() {
        return prefs.getBoolean(KEY_AUTO_NEXT_90S, false);
    }

    public void setAutoNext90sEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_AUTO_NEXT_90S, enabled).apply();
    }

    public boolean isAutoNextAtEndEnabled() {
        return prefs.getBoolean(KEY_AUTO_NEXT_AT_END, true);
    }

    public void setAutoNextAtEndEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_AUTO_NEXT_AT_END, enabled).apply();
    }

    public boolean isPictureInPictureEnabled() {
        return prefs.getBoolean(KEY_PICTURE_IN_PICTURE, false);
    }

    public void setPictureInPictureEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_PICTURE_IN_PICTURE, enabled).apply();
    }
}
