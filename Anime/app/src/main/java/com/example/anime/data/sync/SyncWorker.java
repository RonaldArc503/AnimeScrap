package com.example.anime.data.sync;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

/**
 * Worker de WorkManager para sincronización periódica en background.
 * Se ejecuta en intervalos regulares para subir datos pendientes a Firestore
 * y procesar la cola de reintentos.
 */
public class SyncWorker extends Worker {

    private static final String TAG = "SyncWorker";

    public SyncWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        Log.d(TAG, "SyncWorker iniciado...");

        Context context = getApplicationContext();
        SyncManager syncManager = SyncManager.getInstance(context);
        RetryQueue retryQueue = RetryQueue.getInstance(context);

        try {
            // 1. Procesar cola de reintentos
            retryQueue.processRetryQueue();

            // 2. Si hay datos pendientes, forzar sync
            if (syncManager.hasPendingSync()) {
                Log.d(TAG, "SyncWorker: Hay datos pendientes, forzando sync...");
                syncManager.forceSyncAll();
            } else {
                Log.d(TAG, "SyncWorker: No hay datos pendientes");
            }

            return Result.success();
        } catch (Exception e) {
            Log.e(TAG, "SyncWorker falló: " + e.getMessage(), e);
            return Result.retry();
        }
    }
}