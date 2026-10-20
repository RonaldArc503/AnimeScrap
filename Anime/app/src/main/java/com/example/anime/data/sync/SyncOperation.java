package com.example.anime.data.sync;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.PrimaryKey;

import java.util.UUID;

@Entity(tableName = "sync_queue")
public class SyncOperation {

    @PrimaryKey
    @NonNull
    private String id;

    @NonNull
    private String dataType;

    @NonNull
    private String action;

    @NonNull
    private String entityId;

    private String jsonPayload;
    private int priority;
    private long createdAt;
    private int retryCount;
    private String lastError;
    private long nextRetryAt;

    public SyncOperation() {
        this.id = UUID.randomUUID().toString();
        this.createdAt = System.currentTimeMillis();
        this.retryCount = 0;
        this.priority = 0;
        this.nextRetryAt = 0;
    }

    @Ignore
    public SyncOperation(@NonNull String dataType, @NonNull String action,
                          @NonNull String entityId, String jsonPayload, int priority) {
        this();
        this.dataType = dataType;
        this.action = action;
        this.entityId = entityId;
        this.jsonPayload = jsonPayload;
        this.priority = priority;
    }

    @NonNull
    public String getId() { return id; }
    public void setId(@NonNull String id) { this.id = id; }

    @NonNull
    public String getDataType() { return dataType; }
    public void setDataType(@NonNull String dataType) { this.dataType = dataType; }

    @NonNull
    public String getAction() { return action; }
    public void setAction(@NonNull String action) { this.action = action; }

    @NonNull
    public String getEntityId() { return entityId; }
    public void setEntityId(@NonNull String entityId) { this.entityId = entityId; }

    public String getJsonPayload() { return jsonPayload; }
    public void setJsonPayload(String jsonPayload) { this.jsonPayload = jsonPayload; }

    public int getPriority() { return priority; }
    public void setPriority(int priority) { this.priority = priority; }

    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }

    public int getRetryCount() { return retryCount; }
    public void setRetryCount(int retryCount) { this.retryCount = retryCount; }

    public String getLastError() { return lastError; }
    public void setLastError(String lastError) { this.lastError = lastError; }

    public long getNextRetryAt() { return nextRetryAt; }
    public void setNextRetryAt(long nextRetryAt) { this.nextRetryAt = nextRetryAt; }

    public static final String TYPE_FAVORITE = "favorite";
    public static final String TYPE_HISTORY = "history";
    public static final String TYPE_WATCHED = "watched";
    public static final String TYPE_CONTINUE = "continue";
    public static final String TYPE_PROFILE = "profile";
    public static final String TYPE_PLAYBACK_RESET = "playback_reset";

    public static final String ACTION_SET = "SET";
    public static final String ACTION_DELETE = "DELETE";

    public long computeNextRetry() {
        long[] delays = {5000, 25000, 120000, 600000, 1800000, 3600000};
        int idx = Math.min(retryCount, delays.length - 1);
        return System.currentTimeMillis() + delays[idx];
    }

    public boolean shouldRetry() {
        return retryCount < 10 && System.currentTimeMillis() >= nextRetryAt;
    }
}
