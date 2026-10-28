package com.example.anime.home;

import androidx.room.Room;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.anime.data.local.AppDatabase;
import com.example.anime.data.sync.SyncOperation;
import com.example.anime.data.sync.SyncQueue;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Starts the queue's prepared statements concurrently inside and outside an outer transaction. */
@RunWith(AndroidJUnit4.class)
public class SyncQueueConcurrencyDeviceTest {
    @Test public void firstConcurrentQueueWritesDoNotDeadlock() throws Exception {
        ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < 5; round++) {
                AppDatabase db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().getTargetContext(), AppDatabase.class).build();
                try {
                    SyncQueue queue = db.syncQueue();
                    queue.count(); // Open SQLite without initializing any cached write statement.
                    CyclicBarrier start = new CyclicBarrier(2);
                    Future<?> outer = threads.submit(() -> {
                        await(start);
                        db.runInTransaction(() -> write(queue, "inside"));
                    });
                    Future<?> plain = threads.submit(() -> { await(start); write(queue, "outside"); });
                    outer.get(10, TimeUnit.SECONDS);
                    plain.get(10, TimeUnit.SECONDS);
                    assertEquals(2, queue.count());
                } finally { db.close(); }
            }
        } finally { threads.shutdownNow(); }
    }

    private static void write(SyncQueue queue, String id) {
        for (int i = 0; i < 20; i++) {
            queue.deleteByDataTypeAndEntity(SyncOperation.TYPE_HISTORY, id);
            queue.enqueue(new SyncOperation(SyncOperation.TYPE_HISTORY, SyncOperation.ACTION_SET, id, null, 0));
        }
    }
    private static void await(CyclicBarrier barrier) {
        try { barrier.await(5, TimeUnit.SECONDS); }
        catch (Exception error) { throw new AssertionError(error); }
    }
}
