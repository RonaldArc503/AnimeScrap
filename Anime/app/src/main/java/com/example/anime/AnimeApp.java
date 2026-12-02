package com.example.anime;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;

import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleObserver;
import androidx.lifecycle.OnLifecycleEvent;
import androidx.lifecycle.ProcessLifecycleOwner;

import com.example.anime.activities.BootstrapLoadingActivity;
import com.example.anime.activities.AccountRestrictedActivity;
import com.example.anime.activities.NoInternetActivity;
import com.example.anime.activities.SplashActivity;
import com.example.anime.activities.TermsPrivacyActivity;
import com.example.anime.data.sync.SyncEngine;
import com.example.anime.data.sync.SyncWorker;
import com.example.anime.repository.CacheRepository;
import com.example.anime.data.local.LocalPersistenceManager;
import com.example.anime.utils.NetworkUtils;
import com.google.firebase.firestore.FirebaseFirestore;

import java.io.File;
import java.lang.ref.WeakReference;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * App-level bootstrap:
 * - installs HTTP response cache
 * - configures Cloud Firestore
 * - trims expired Room cache entries in background
 */
public class AnimeApp extends Application {

    private static final String TAG = "AnimeApp";
    private static final long HTTP_CACHE_SIZE = 20L * 1024 * 1024; // 20 MB
    private static final long OFFLINE_DEBOUNCE_MS = 600L;

    public static final ExecutorService APP_IO = Executors.newFixedThreadPool(4);
    private static final ScheduledExecutorService APP_SCHEDULER = Executors.newSingleThreadScheduledExecutor();

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private WeakReference<Activity> currentActivityRef = new WeakReference<>(null);
    private final Runnable checkOfflineRunnable = this::showNoInternetIfOffline;

    @Override
    public void onCreate() {
        super.onCreate();
        configureFirestore();
        com.example.anime.auth.LocalAccountData.install(this);
        com.example.anime.offline.OfflineDownloads.get(this).observe(() ->
                mainHandler.post(checkOfflineRunnable));
        com.example.anime.maintenance.MaintenanceMonitor.install(this);
        com.example.anime.auth.AccountModerationMonitor.install(this);
        SyncEngine.getInstance(this).init();
        com.example.anime.ui.notifications.EpisodePushRegistration.install(this);
        observeAppLifecycle();
        registerGlobalOfflineMonitor();
        // Let the first Splash frame draw before starting disk/cache/periodic housekeeping.
        // Access and maintenance monitors above remain installed before any activity starts.
        android.view.Choreographer.getInstance().postFrameCallback(frameTime ->
                mainHandler.post(() -> APP_IO.execute(() -> {
                    installHttpCache();
                    schedulePeriodicSync();
                    // Legacy preferences remain available until their idempotent import completes.
                    LocalPersistenceManager.getInstance(this).migrateLegacyUserDataAsync();
                    clearExpiredPersistentCache();
                })));
    }

    private void registerGlobalOfflineMonitor() {
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            @Override
            public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle savedInstanceState) {}

            @Override
            public void onActivityStarted(@NonNull Activity activity) {}

            @Override
            public void onActivityResumed(@NonNull Activity activity) {
                currentActivityRef = new WeakReference<>(activity);
                com.example.anime.offline.OfflineDownloads.get(AnimeApp.this).cleanupExpired(null);
                if (!(activity instanceof NoInternetActivity) && !(activity instanceof AccountRestrictedActivity)
                        && !(activity instanceof com.example.anime.maintenance.MaintenanceActivity)
                        && !(activity instanceof TermsPrivacyActivity)
                        && !(activity instanceof com.example.anime.updates.AppUpdateActivity)
                        && !NetworkUtils.isInternetAvailable(activity)) {
                    showNoInternetIfOffline();
                }
            }

            @Override
            public void onActivityPaused(@NonNull Activity activity) {
                if (currentActivityRef.get() == activity) {
                    currentActivityRef.clear();
                }
            }

            @Override
            public void onActivityStopped(@NonNull Activity activity) {}

            @Override
            public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle outState) {}

            @Override
            public void onActivityDestroyed(@NonNull Activity activity) {}
        });

        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return;

            ConnectivityManager.NetworkCallback callback = new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(@NonNull Network network) {
                    if (NetworkUtils.isInternetAvailable(AnimeApp.this)) {
                        mainHandler.removeCallbacks(checkOfflineRunnable);
                    }
                }

                @Override
                public void onCapabilitiesChanged(@NonNull Network network, @NonNull NetworkCapabilities caps) {
                    boolean validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                            && (Build.VERSION.SDK_INT < Build.VERSION_CODES.M
                                || caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED));
                    if (validated) {
                        mainHandler.removeCallbacks(checkOfflineRunnable);
                        mainHandler.post(com.example.anime.auth.AccountModerationMonitor::onNetworkAvailable);
                    } else {
                        scheduleOfflineCheck();
                    }
                }

                @Override
                public void onLost(@NonNull Network network) {
                    scheduleOfflineCheck();
                }
            };

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                cm.registerDefaultNetworkCallback(callback);
            } else {
                NetworkRequest request = new NetworkRequest.Builder()
                        .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                        .build();
                cm.registerNetworkCallback(request, callback);
            }
        } catch (Exception e) {
            Log.w(TAG, "Failed to register global network callback: " + e.getMessage());
        }
    }

    private void scheduleOfflineCheck() {
        mainHandler.removeCallbacks(checkOfflineRunnable);
        mainHandler.postDelayed(checkOfflineRunnable, OFFLINE_DEBOUNCE_MS);
    }

    @androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
    private void showNoInternetIfOffline() {
        Activity activity = currentActivityRef.get();
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        if (activity instanceof NoInternetActivity || activity instanceof AccountRestrictedActivity
                || activity instanceof com.example.anime.maintenance.MaintenanceActivity
                || activity instanceof TermsPrivacyActivity
                || activity instanceof com.example.anime.updates.AppUpdateActivity) return;

        com.example.anime.offline.OfflineDownloads downloads = com.example.anime.offline.OfflineDownloads.get(this);
        boolean online = NetworkUtils.isInternetAvailable(this);
        if (downloads.isReady() && activity instanceof com.example.anime.activities.EpisodeDetailActivity
                && ((com.example.anime.activities.EpisodeDetailActivity) activity).isOfflinePlayback()) {
            String id = activity.getIntent().getStringExtra(com.example.anime.offline.OfflineDownloads.EXTRA_DOWNLOAD_ID);
            if (downloads.playable(id) == null) {
                android.widget.Toast.makeText(activity, downloads.expired(id) ? R.string.offline_expired_playback
                        : R.string.offline_playback_error, android.widget.Toast.LENGTH_LONG).show();
                activity.startActivity(new Intent(activity, online || downloads.hasPlayable()
                        ? com.example.anime.offline.DownloadsActivity.class : NoInternetActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
                activity.finish();
                return;
            }
        }
        if (online) return;
        if (!downloads.isReady()) {
            downloads.whenReady(() -> mainHandler.post(checkOfflineRunnable));
            return;
        }
        boolean playable = downloads.hasPlayable();
        if (playable && activity instanceof com.example.anime.offline.DownloadsActivity) return;
        if (playable && activity instanceof com.example.anime.activities.EpisodeDetailActivity
                && ((com.example.anime.activities.EpisodeDetailActivity) activity).isOfflinePlayback()
                && downloads.playable(activity.getIntent().getStringExtra(
                        com.example.anime.offline.OfflineDownloads.EXTRA_DOWNLOAD_ID)) != null) return;
        Intent intent = new Intent(activity, playable
                ? com.example.anime.offline.DownloadsActivity.class : NoInternetActivity.class);
        if (activity instanceof SplashActivity || activity instanceof BootstrapLoadingActivity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            activity.startActivity(intent);
            activity.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            activity.finish();
        } else {
            intent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
            activity.startActivity(intent);
            activity.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        }
    }

    private void observeAppLifecycle() {
        try {
            ProcessLifecycleOwner.get().getLifecycle().addObserver(new LifecycleObserver() {
                @OnLifecycleEvent(Lifecycle.Event.ON_START)
                void onAppForeground() {
                    Log.d(TAG, "App returned to foreground, checking if followed anime tracking is expired...");
                    if (ContinueWatchingTracker.isSyncExpired()) {
                        ContinueWatchingTracker.runTracking(AnimeApp.this, false, null);
                    }
                }

                @OnLifecycleEvent(Lifecycle.Event.ON_STOP)
                void onAppBackground() {
                    Log.d(TAG, "App went to background, flushing sync queue...");
                    SyncEngine.getInstance(AnimeApp.this).processQueue();
                    com.example.anime.ui.notifications.EpisodePushRegistration.schedule(AnimeApp.this);
                }
            });
        } catch (Exception e) {
            Log.w(TAG, "Failed to observe app lifecycle: " + e.getMessage());
        }
    }

    /**
     * Configura persistencia offline de Firestore (habilitada por defecto en Android).
     */
    private void configureFirestore() {
        try {
            FirebaseFirestore firestore = FirebaseFirestore.getInstance();
            Log.i(TAG, "Firestore configured successfully");
        } catch (Exception e) {
            Log.w(TAG, "Firestore configuration error: " + e.getMessage());
        }
    }

    /**
     * Programa el SyncWorker periódico para sincronización en background.
     * Se ejecuta cada 15 minutos cuando hay conexión WiFi o datos móviles.
     */
    private void schedulePeriodicSync() {
        try {
            Constraints constraints = new Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build();

            PeriodicWorkRequest syncRequest = new PeriodicWorkRequest.Builder(
                    SyncWorker.class,
                    15, TimeUnit.MINUTES
            )
                    .setConstraints(constraints)
                    .addTag("periodic_sync")
                    .build();

            WorkManager.getInstance(this)
                    .enqueueUniquePeriodicWork(
                            "periodic_sync",
                            ExistingPeriodicWorkPolicy.KEEP,
                            syncRequest
                    );

            Log.i(TAG, "Periodic sync scheduled every 15 minutes");
        } catch (Exception e) {
            Log.w(TAG, "Failed to schedule periodic sync: " + e.getMessage());
        }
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

    private void clearExpiredPersistentCache() {
        APP_IO.execute(() -> {
            try {
                CacheRepository.getInstance(getApplicationContext()).clearExpiredCache();
            } catch (Exception e) {
                Log.w(TAG, "Failed to clear expired cache on startup: " + e.getMessage());
            }
        });

        // Leave six hours between completed cleanups; do not catch up missed runs after process freezing.
        APP_SCHEDULER.scheduleWithFixedDelay(() -> {
            try {
                CacheRepository.getInstance(getApplicationContext()).clearExpiredCache();
                Log.d(TAG, "Periodic cache cleanup finished");
            } catch (Exception e) {
                Log.w(TAG, "Periodic cache cleanup failed: " + e.getMessage());
            }
        }, 6, 6, TimeUnit.HOURS);
    }
}
