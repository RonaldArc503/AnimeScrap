package com.example.anime.data.sync;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.example.anime.ContinueWatchingTracker;
import com.example.anime.data.local.LocalPersistenceManager;
import android.os.Handler;
import android.os.Looper;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public class SyncWorker extends Worker {

    private static final String TAG = "SyncWorker";
    private static long lastRestorationAt = 0L;
    private static final long RESTORATION_COOLDOWN_MS = 30_000L;

    public SyncWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        Log.d(TAG, "SyncWorker started...");

        Context context = getApplicationContext();
        SyncEngine syncEngine = SyncEngine.getInstance(context);

        try {
            syncEngine.processQueue();

            boolean playbackActive = ContinueWatchingTracker.isPlaybackSessionActive();
            if (playbackActive) {
                Log.d(TAG, "Playback active: skipping restore/tracker in periodic sync");
            }

            long now = System.currentTimeMillis();
            if (!playbackActive && now - lastRestorationAt >= RESTORATION_COOLDOWN_MS) {
                lastRestorationAt = now;
                SyncPreferencesRestorer.restoreFromRoom(context,
                        LocalPersistenceManager.getInstance(context));
                Log.d(TAG, "SharedPreferences restored from Room after periodic sync");
            }

            if (!playbackActive) {
                CountDownLatch trackingDone = new CountDownLatch(1);
                ContinueWatchingTracker.runTracking(context, false, trackingDone::countDown);
                if (!trackingDone.await(8, TimeUnit.MINUTES)) {
                    Log.w(TAG, "Tracker did not finish within the worker window");
                    return Result.retry();
                }
            }
            Log.d(TAG, "SyncWorker completed");
            // Notify UI listeners that sync is complete
            new Handler(Looper.getMainLooper()).post(() -> {
                try {
                    SyncManager.getInstance(context).notifySyncComplete();
                } catch (Exception ignored) {}
            });
            return Result.success();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            Log.w(TAG, "SyncWorker interrupted while waiting for tracker", e);
            return Result.retry();
        } catch (Exception e) {
            Log.e(TAG, "SyncWorker failed: " + e.getMessage(), e);
            return Result.retry();
        }
    }
}
