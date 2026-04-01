package com.example.anime;

import android.content.Context;
import android.content.SharedPreferences;

import com.example.anime.auth.FirebaseAuthService;

import java.util.HashSet;
import java.util.Set;

/** Guarda qué episodios han sido reproducidos (por URL) usando SharedPreferences. */
public class WatchedManager {

    private static final String PREFS = "watched_episodes";
    private static final String KEY   = "watched_urls";

    private WatchedManager() {}

    public static void markWatched(Context ctx, String url) {
        if (url == null || url.isEmpty()) return;
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Set<String> watched = new HashSet<>(prefs.getStringSet(KEY, new HashSet<>()));
        watched.add(url);
        prefs.edit().putStringSet(KEY, watched).apply();

        try {
            FirebaseAuthService.getInstance(ctx).syncAppDataFromLocal();
        } catch (Exception ignored) {}
    }

    public static boolean isWatched(Context ctx, String url) {
        if (url == null || url.isEmpty()) return false;
        return getWatchedUrls(ctx).contains(url);
    }

    /** Obtiene el set local de episodios vistos. */
    public static Set<String> getWatchedUrls(Context ctx) {
        return new HashSet<>(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getStringSet(KEY, new HashSet<>()));
    }

    /** Reemplaza el set de episodios vistos con datos remotos. */
    public static void replaceWatchedUrls(Context ctx, Set<String> watchedUrls) {
        Set<String> safeSet = watchedUrls == null ? new HashSet<>() : new HashSet<>(watchedUrls);
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putStringSet(KEY, safeSet)
                .apply();
    }
}
