package com.example.anime.offline;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import androidx.annotation.NonNull;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Local-only cleanup: it runs without an internet constraint. */
public final class OfflineCleanupWorker extends Worker {
    public OfflineCleanupWorker(@NonNull Context context, @NonNull WorkerParameters parameters) { super(context, parameters); }
    public static void install(Context context) {
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("offline-media-expiration",
                ExistingPeriodicWorkPolicy.KEEP, new PeriodicWorkRequest.Builder(OfflineCleanupWorker.class, 6, TimeUnit.HOURS).build());
    }
    @NonNull @Override public Result doWork() {
        CountDownLatch finished = new CountDownLatch(1);
        new Handler(Looper.getMainLooper()).post(() -> {
            OfflineDownloads downloads = OfflineDownloads.get(getApplicationContext());
            downloads.whenReady(() -> downloads.cleanupExpired(finished::countDown));
        });
        try { return finished.await(3, TimeUnit.MINUTES) ? Result.success() : Result.retry(); }
        catch (InterruptedException stopped) { Thread.currentThread().interrupt(); return Result.retry(); }
    }
}
