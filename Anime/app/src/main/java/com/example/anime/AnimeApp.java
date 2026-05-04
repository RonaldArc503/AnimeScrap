package com.example.anime;

import android.app.Application;
import android.util.Log;

import com.example.anime.repository.CacheRepository;
import com.google.firebase.database.DatabaseException;
import com.google.firebase.database.FirebaseDatabase;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * App-level bootstrap:
 * - installs HTTP response cache
 * - enables Firebase Realtime offline persistence
 * - trims expired Room cache entries in background
 */
public class AnimeApp extends Application {

    private static final String TAG = "AnimeApp";
    private static final long HTTP_CACHE_SIZE = 20L * 1024 * 1024; // 20 MB

    private static final ExecutorService APP_IO = Executors.newSingleThreadExecutor();
    private static volatile boolean firebasePersistenceConfigured = false;

    @Override
    public void onCreate() {
        super.onCreate();
        installHttpCache();
        configureFirebasePersistence();
        clearExpiredPersistentCache();
    }

    private void installHttpCache() {
        try {
            File cacheDir = new File(getCacheDir(), "http");
            android.net.http.HttpResponseCache existing =
                    android.net.http.HttpResponseCache.getInstalled();
            if (existing == null) {
                android.net.http.HttpResponseCache.install(cacheDir, HTTP_CACHE_SIZE);
                Log.i(TAG, "HttpResponseCache installed: " + cacheDir.getAbsolutePath()
                        + " (" + (HTTP_CACHE_SIZE / 1024 / 1024) + " MB)");
            }
        } catch (Exception e) {
            Log.w(TAG, "HttpResponseCache install skipped: " + e.getMessage());
        }
    }

    private void configureFirebasePersistence() {
        if (firebasePersistenceConfigured) return;
        synchronized (AnimeApp.class) {
            if (firebasePersistenceConfigured) return;
            try {
                FirebaseDatabase.getInstance().setPersistenceEnabled(true);
                firebasePersistenceConfigured = true;
                Log.i(TAG, "Firebase Realtime persistence enabled");
            } catch (DatabaseException e) {
                // Happens if Firebase was initialized before this point.
                Log.w(TAG, "Firebase persistence not configured: " + e.getMessage());
            } catch (Exception e) {
                Log.w(TAG, "Unexpected Firebase persistence error: " + e.getMessage());
            }
        }
    }

    private void clearExpiredPersistentCache() {
        APP_IO.execute(() -> {
            try {
                CacheRepository.getInstance(getApplicationContext()).clearExpiredCache();
            } catch (Exception e) {
                Log.w(TAG, "Failed to clear expired cache on startup: " + e.getMessage());
            }
        });
    }
}
