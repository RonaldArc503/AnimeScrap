package com.example.anime.network;

import static org.junit.Assert.*;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;

public class CancelableNetworkTaskTest {
    @Test public void cancelClosesAStalledBodyAndFreesTheOnlyWorkerWithoutRetry() throws Exception {
        try (StalledServer server = new StalledServer(true)) {
            ExecutorService worker = Executors.newSingleThreadExecutor();
            CountDownLatch finished = new CountDownLatch(1);
            AtomicReference<Throwable> error = new AtomicReference<>();
            CancelableNetworkTask task = new CancelableNetworkTask(() -> {
                try { HumanRequestExecutor.getDocument(server.url(), "test", 30000); }
                catch (Exception expected) { error.set(expected); }
                finally { finished.countDown(); }
            });
            try {
                worker.execute(task);
                assertTrue(server.started.await(3, TimeUnit.SECONDS));
                assertTrue(task.cancel(true));
                assertTrue("The worker must exit before the 30s read timeout", finished.await(2, TimeUnit.SECONDS));
                assertTrue("Cancellation must close the socket", server.closed.await(2, TimeUnit.SECONDS));
                assertNotNull(error.get());
                assertEquals(Integer.valueOf(7), worker.submit(() -> 7).get(1, TimeUnit.SECONDS));
                assertEquals(1, server.requests.get());
            } finally {
                task.cancel(true); worker.shutdownNow();
                assertTrue(worker.awaitTermination(3, TimeUnit.SECONDS));
            }
        }
    }

    @Test public void cancelClosesAStalledHeaderWithoutInterruptingOtherTasks() throws Exception {
        try (StalledServer abandoned = new StalledServer(false); StalledServer active = new StalledServer(false)) {
            ExecutorService workers = Executors.newFixedThreadPool(2);
            CountDownLatch abandonedFinished = new CountDownLatch(1);
            AtomicReference<String> title = new AtomicReference<>();
            CancelableNetworkTask old = new CancelableNetworkTask(() -> {
                try { HumanRequestExecutor.getDocument(abandoned.url(), "test", 30000); }
                catch (Exception expected) { }
                finally { abandonedFinished.countDown(); }
            });
            CancelableNetworkTask current = new CancelableNetworkTask(() -> {
                try { title.set(HumanRequestExecutor.getDocument(active.url("localhost"), "test", 30000).title()); }
                catch (Exception error) { throw new RuntimeException(error); }
            });
            try {
                workers.execute(old); workers.execute(current);
                assertTrue(abandoned.started.await(3, TimeUnit.SECONDS));
                assertTrue(active.started.await(3, TimeUnit.SECONDS));
                old.cancel(false); // Socket cancellation must work even without thread interruption.
                assertTrue(abandonedFinished.await(2, TimeUnit.SECONDS));
                assertTrue(abandoned.closed.await(2, TimeUnit.SECONDS));
                assertFalse(current.isDone());
                active.complete(); current.get(3, TimeUnit.SECONDS);
                assertEquals("vigente", title.get());
                assertEquals(1, active.requests.get());
            } finally {
                old.cancel(true); current.cancel(true); workers.shutdownNow();
                assertTrue(workers.awaitTermination(3, TimeUnit.SECONDS));
            }
        }
    }

    @Test public void canceledBeforeExecutionNeverStartsANetworkRequest() {
        AtomicInteger work = new AtomicInteger();
        CancelableNetworkTask task = new CancelableNetworkTask(work::incrementAndGet);
        assertTrue(task.cancel(true)); task.run();
        assertEquals(0, work.get());
    }

    private static final class StalledServer implements AutoCloseable {
        final ServerSocket listener = new ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"));
        final CountDownLatch started = new CountDownLatch(1), closed = new CountDownLatch(1);
        final AtomicInteger requests = new AtomicInteger();
        final ExecutorService thread = Executors.newSingleThreadExecutor();
        volatile Socket socket;
        final boolean body;

        StalledServer(boolean body) throws Exception {
            this.body = body;
            thread.submit(() -> {
                try (Socket accepted = listener.accept()) {
                    socket = accepted; accepted.setSoTimeout(10000);
                    BufferedReader input = new BufferedReader(new InputStreamReader(accepted.getInputStream(), StandardCharsets.UTF_8));
                    String line;
                    while ((line = input.readLine()) != null && !line.isEmpty()) { }
                    requests.incrementAndGet();
                    if (body) accepted.getOutputStream().write(
                            "HTTP/1.1 200 OK\r\nContent-Type: text/html\r\nContent-Length: 10000\r\n\r\n<html>".getBytes(StandardCharsets.UTF_8));
                    accepted.getOutputStream().flush(); started.countDown();
                    if (accepted.getInputStream().read() == -1) closed.countDown();
                } catch (Exception ignored) { }
            });
        }

        String url() { return url("127.0.0.1"); }
        String url(String host) { return "http://" + host + ":" + listener.getLocalPort() + "/"; }
        void complete() throws Exception {
            byte[] html = "<html><title>vigente</title></html>".getBytes(StandardCharsets.UTF_8);
            socket.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Type: text/html\r\nContent-Length: "
                    + html.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            socket.getOutputStream().write(html); socket.getOutputStream().flush();
        }
        @Override public void close() throws Exception {
            listener.close(); if (socket != null) socket.close();
            thread.shutdownNow(); assertTrue(thread.awaitTermination(3, TimeUnit.SECONDS));
        }
    }
}
