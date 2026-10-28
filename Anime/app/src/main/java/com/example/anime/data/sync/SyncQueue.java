package com.example.anime.data.sync;

import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Transaction;

import java.util.List;

@Dao
public interface SyncQueue {

    @Transaction
    default void enqueue(SyncOperation operation) { insertOperationStatement(operation); }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertOperationStatement(SyncOperation operation);

    @Transaction
    default void enqueueAll(List<SyncOperation> operations) { insertOperationsStatement(operations); }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertOperationsStatement(List<SyncOperation> operations);

    @Delete
    void dequeue(SyncOperation operation);

    @Query("DELETE FROM sync_queue WHERE id = :id")
    void dequeueById(String id);

    @Query("SELECT * FROM sync_queue ORDER BY priority DESC, createdAt ASC LIMIT 1")
    SyncOperation peekNext();

    @Query("SELECT * FROM sync_queue WHERE dataType = :dataType ORDER BY createdAt ASC LIMIT 1")
    SyncOperation peekNextByType(String dataType);

    @Query("SELECT * FROM sync_queue WHERE nextRetryAt <= :now AND retryCount < 10 ORDER BY priority DESC, createdAt ASC LIMIT 50")
    List<SyncOperation> getReady(long now);

    @Query("SELECT * FROM sync_queue ORDER BY priority DESC, createdAt ASC")
    List<SyncOperation> getAll();

    @Query("SELECT * FROM sync_queue WHERE dataType = 'playback_reset'")
    List<SyncOperation> getPendingPlaybackResets();

    @Query("SELECT COUNT(*) FROM sync_queue")
    int count();

    @Query("DELETE FROM sync_queue WHERE dataType = :dataType AND action = :action AND entityId = :entityId")
    void deleteByEntity(String dataType, String action, String entityId);

    /**
     * Only the newest desired state for an entity is useful. Keeping a previous SET
     * together with a later DELETE (or the inverse) causes avoidable cloud writes.
     */
    // Acquire the database transaction before Room lazily compiles the shared statement.
    // Otherwise a first concurrent call can hold that lazy-init monitor while waiting
    // for a writer whose release() is waiting for the same monitor (Room 2.6).
    @Transaction
    default void deleteByDataTypeAndEntity(String dataType, String entityId) {
        deleteEntityStatement(dataType, entityId);
    }

    @Query("DELETE FROM sync_queue WHERE dataType = :dataType AND entityId = :entityId")
    void deleteEntityStatement(String dataType, String entityId);

    @Query("DELETE FROM sync_queue WHERE dataType IN ('history', 'watched', 'continue')")
    void deletePlaybackOperations();

    @Query("SELECT COUNT(*) FROM sync_queue WHERE id = :id")
    int countById(String id);

    @Query("SELECT COUNT(*) FROM sync_queue WHERE dataType = :dataType")
    int countByType(String dataType);

    @Query("SELECT COUNT(*) FROM sync_queue WHERE dataType = :dataType AND action = :action AND entityId = :entityId")
    int countByEntity(String dataType, String action, String entityId);

    @Query("SELECT COUNT(*) FROM sync_queue WHERE retryCount > 0")
    int countFailed();

    @Query("SELECT lastError FROM sync_queue WHERE lastError IS NOT NULL AND lastError != '' ORDER BY createdAt DESC LIMIT 1")
    String getLastError();

    @Query("DELETE FROM sync_queue")
    void clear();

    @Query("UPDATE sync_queue SET retryCount = retryCount + 1, lastError = :error, nextRetryAt = :nextRetryAt WHERE id = :id")
    void markFailed(String id, String error, long nextRetryAt);

    @Query("UPDATE sync_queue SET retryCount = 0, lastError = :error, nextRetryAt = :nextRetryAt WHERE id = :id")
    void markPlaybackResetRetry(String id, String error, long nextRetryAt);
}
