package com.example.anime.data.sync;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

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
        SyncEngine syncEngine = SyncEngine.getInstance(context);

        try {
            syncEngine.processQueue();
            Log.d(TAG, "SyncWorker completado");
            return Result.success();
        } catch (Exception e) {
            Log.e(TAG, "SyncWorker falló: " + e.getMessage(), e);
            return Result.retry();
        }
    }
}
