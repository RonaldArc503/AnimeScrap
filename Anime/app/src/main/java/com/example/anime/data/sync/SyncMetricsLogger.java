package com.example.anime.data.sync;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

public class SyncMetricsLogger {

    private static final String TAG = "SyncMetrics";
    private static final String PREFS_METRICS = "sync_metrics";
    private static final String KEY_TOTAL_SYNCED = "total_synced";
    private static final String KEY_TOTAL_FAILED = "total_failed";
    private static final String KEY_LAST_SYNC_AT = "last_sync_at_ms";
    private static final String KEY_SYNC_DURATION = "last_sync_duration_ms";

    private final SharedPreferences prefs;

    public SyncMetricsLogger(Context context) {
        this.prefs = context.getSharedPreferences(PREFS_METRICS, Context.MODE_PRIVATE);
    }

    public void logSuccess() {
        prefs.edit()
                .putLong(KEY_LAST_SYNC_AT, System.currentTimeMillis())
                .apply();
    }

    public void log(int itemsSynced, int itemsFailed, long durationMs) {
        int totalSynced = prefs.getInt(KEY_TOTAL_SYNCED, 0) + itemsSynced;
        int totalFailed = prefs.getInt(KEY_TOTAL_FAILED, 0) + itemsFailed;
        prefs.edit()
                .putInt(KEY_TOTAL_SYNCED, totalSynced)
                .putInt(KEY_TOTAL_FAILED, totalFailed)
                .putLong(KEY_LAST_SYNC_AT, System.currentTimeMillis())
                .putLong(KEY_SYNC_DURATION, durationMs)
                .apply();
        Log.d(TAG, "Sync: " + itemsSynced + " synced, " + itemsFailed + " failed, " + durationMs + "ms");
    }

    public long getLastSyncAt() {
        return prefs.getLong(KEY_LAST_SYNC_AT, 0L);
    }

    public int getTotalSynced() {
        return prefs.getInt(KEY_TOTAL_SYNCED, 0);
    }

    public int getTotalFailed() {
        return prefs.getInt(KEY_TOTAL_FAILED, 0);
    }

    public void reset() {
        prefs.edit().clear().apply();
    }
}
