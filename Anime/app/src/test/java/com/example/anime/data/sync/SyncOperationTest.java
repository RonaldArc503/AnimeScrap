package com.example.anime.data.sync;

import org.junit.Test;

import static org.junit.Assert.*;

public class SyncOperationTest {

    @Test
    public void shouldRetry_initial_returnsTrue() {
        SyncOperation op = new SyncOperation(
                SyncOperation.TYPE_WATCHED, SyncOperation.ACTION_SET,
                "ep1", null, 0);
        assertTrue(op.shouldRetry());
    }

    @Test
    public void shouldRetry_afterMaxRetries_returnsFalse() {
        SyncOperation op = new SyncOperation(
                SyncOperation.TYPE_WATCHED, SyncOperation.ACTION_SET,
                "ep1", null, 0);
        for (int i = 0; i < 10; i++) {
            op.setRetryCount(i + 1);
            op.setNextRetryAt(0);
        }
        assertFalse(op.shouldRetry());
    }

    @Test
    public void shouldRetry_beforeNextRetryTime_returnsFalse() {
        SyncOperation op = new SyncOperation(
                SyncOperation.TYPE_WATCHED, SyncOperation.ACTION_SET,
                "ep1", null, 0);
        op.setRetryCount(1);
        op.setNextRetryAt(System.currentTimeMillis() + 60_000);
        assertFalse(op.shouldRetry());
    }

    @Test
    public void computeNextRetry_returnsFutureTimestamp() {
        SyncOperation op = new SyncOperation(
                SyncOperation.TYPE_FAVORITE, SyncOperation.ACTION_SET,
                "anime1", null, 0);
        long retryTime = op.computeNextRetry();
        assertTrue(retryTime > System.currentTimeMillis());
    }

    @Test
    public void computeNextRetry_firstRetry_5sDelay() {
        SyncOperation op = new SyncOperation(
                SyncOperation.TYPE_FAVORITE, SyncOperation.ACTION_SET,
                "anime1", null, 0);
        long retryTime = op.computeNextRetry();
        long delay = retryTime - System.currentTimeMillis();
        assertTrue(delay >= 4500 && delay <= 5500);
    }

    @Test
    public void defaultRetryCount_isZero() {
        SyncOperation op = new SyncOperation(
                SyncOperation.TYPE_WATCHED, SyncOperation.ACTION_DELETE,
                "ep1", null, 0);
        assertEquals(0, op.getRetryCount());
    }

    @Test
    public void constructorSetsFieldsCorrectly() {
        SyncOperation op = new SyncOperation(
                SyncOperation.TYPE_PROFILE, SyncOperation.ACTION_SET,
                "user1", null, 5);
        assertEquals(SyncOperation.TYPE_PROFILE, op.getDataType());
        assertEquals(SyncOperation.ACTION_SET, op.getAction());
        assertEquals("user1", op.getEntityId());
        assertEquals(5, op.getPriority());
        assertNotNull(op.getId());
        assertTrue(op.getCreatedAt() > 0);
    }
}
