package com.example.anime.auth;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.example.anime.DismissedContinueWatchingManager;
import com.example.anime.FavoritesManager;
import com.example.anime.WatchedManager;
import com.example.anime.data.local.LocalPersistenceManager;
import com.example.anime.data.sync.SyncEngine;
import com.example.anime.manga.managers.MangaFavoritesManager;
import com.example.anime.manga.managers.MangaProgressManager;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Owns the account boundary for the device's shared library. */
public final class LocalAccountData {
    private static final String PREFS = "local_account_data";
    private static final String OWNER = "owner";
    private static final String RESET_PENDING = "reset_pending";
    private static final String[] PERSONAL_PREFS = {
            "anime_completed", "watched_history", "watch_history",
            "continue_watching_new_episodes", "episode_progress", "episode_position",
            "watch_progress", "pending_next_episodes", "favoritos_prefs", "continue_watching",
            "sync_engine_delta_prefs", "watch_tracking_scheduler", "PendingWatchedPrefs",
            "anime_search_history_prefs"
    };
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final List<Runnable> readyCallbacks = new ArrayList<>();
    private static final Object LOCAL_WRITES = new Object();
    private static volatile FirebaseAuth auth;
    private static volatile String owner;
    private static volatile long generation;
    private static volatile boolean resetting;

    private LocalAccountData() {}

    public static void install(Context context) {
        Context app = context.getApplicationContext();
        auth = FirebaseAuth.getInstance();
        observeAccount(app);
        auth.addAuthStateListener(ignored -> observeAccount(app));
    }

    /** Called on the main thread before opening the private library or the next login. */
    public static void whenReady(Context context, Runnable action) {
        readyCallbacks.add(action);
        observeAccount(context.getApplicationContext());
    }

    public static long generation() {
        return generation;
    }

    public static boolean isCurrent(long expected) {
        return !resetting && expected == generation && Objects.equals(owner, authenticatedUid());
    }

    public static String currentUid() {
        String uid = authenticatedUid();
        return !resetting && Objects.equals(owner, uid) ? uid : null;
    }

    public static void runIfCurrent(long expected, Runnable write) {
        synchronized (LOCAL_WRITES) {
            if (isCurrent(expected)) write.run();
        }
    }

    private static String authenticatedUid() {
        FirebaseAuth service = auth;
        FirebaseUser user = service == null ? null : service.getCurrentUser();
        return user == null ? null : user.getUid();
    }

    private static void observeAccount(Context app) {
        if (resetting) return;
        String current = authenticatedUid();
        SharedPreferences prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String previous = prefs.getString(OWNER, null);
        boolean pending = prefs.getBoolean(RESET_PENDING, false);
        String nextOwner = current == null ? "" : current;
        if (!pending && (nextOwner.equals(previous)
                || current != null && (previous == null || previous.isEmpty()))) {
            if (!Objects.equals(owner, current)) generation++;
            owner = current;
            prefs.edit().putString(OWNER, current == null ? "" : current).apply();
            notifyReady();
            return;
        }

        resetting = true;
        generation++;
        owner = null;
        prefs.edit().putBoolean(RESET_PENDING, true).apply();
        SyncEngine engine = SyncEngine.getInstance(app);
        engine.clearSessionListeners();
        engine.afterSessionSync(() ->
                LocalPersistenceManager.getInstance(app).afterLocalWrites(() -> {
                    try {
                        synchronized (LOCAL_WRITES) {
                            LocalPersistenceManager.getInstance(app).clearAllUserData();
                            clearPreferences(app);
                        }
                        MAIN.post(() -> {
                            MangaFavoritesManager.getInstance(app).clearLocalAccountData();
                            MangaProgressManager.getInstance(app).clearLocalAccountData();
                            String next = authenticatedUid();
                            owner = next;
                            prefs.edit().putString(OWNER, next == null ? "" : next)
                                    .remove(RESET_PENDING).apply();
                            resetting = false;
                            notifyReady();
                        });
                    } catch (RuntimeException error) {
                        Log.e("LocalAccountData", "Could not clear private data", error);
                        MAIN.post(() -> {
                            resetting = false;
                            MAIN.postDelayed(() -> observeAccount(app), 1000L);
                        });
                    }
                }));
    }

    private static void clearPreferences(Context app) {
        FavoritesManager.clearLocalAccountData(app);
        WatchedManager.clearAllWatched(app);
        DismissedContinueWatchingManager.clearAll(app);
        for (String name : PERSONAL_PREFS) {
            app.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().apply();
        }
        SharedPreferences video = app.getSharedPreferences("video_progress", Context.MODE_PRIVATE);
        String language = video.getString("language_preference", null);
        SharedPreferences.Editor edit = video.edit().clear();
        if (language != null) edit.putString("language_preference", language);
        edit.apply();
    }

    private static void notifyReady() {
        List<Runnable> callbacks = new ArrayList<>(readyCallbacks);
        readyCallbacks.clear();
        for (Runnable callback : callbacks) callback.run();
    }
}
