package com.example.anime;

import android.content.Context;
import android.content.SharedPreferences;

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
    }

    public static boolean isWatched(Context ctx, String url) {
        if (url == null || url.isEmpty()) return false;
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getStringSet(KEY, new HashSet<>())
                .contains(url);
    }
}
