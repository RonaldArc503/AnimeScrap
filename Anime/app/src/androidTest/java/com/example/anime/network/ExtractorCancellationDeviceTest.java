package com.example.anime.network;

import static org.junit.Assert.*;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class ExtractorCancellationDeviceTest {
    @Test public void changingExtractionClosesTheOldSocketAndTheSameWorkerResolvesTheNewVideo() throws Exception {
        ExecutorService worker = Executors.newSingleThreadExecutor();
        try (VideoServer stalled = new VideoServer(true); VideoServer ready = new VideoServer(false)) {
            CountDownLatch finished = new CountDownLatch(1);
            CancelableNetworkTask old = new CancelableNetworkTask(() -> {
                try { DirectVideoStreamExtractor.extractDirectVideoUrl(stalled.url()); }
                finally { finished.countDown(); }
            });
            try {
                worker.execute(old);
                assertTrue(stalled.started.await(4, TimeUnit.SECONDS));
                old.cancel(true);
                assertTrue("Extractor must exit before its 15s timeout", finished.await(3, TimeUnit.SECONDS));
                assertTrue("The old socket must close", stalled.closed.await(3, TimeUnit.SECONDS));
                AtomicReference<String> result = new AtomicReference<>();
                CancelableNetworkTask next = new CancelableNetworkTask(() ->
                        result.set(DirectVideoStreamExtractor.extractDirectVideoUrl(ready.url())));
                worker.execute(next); next.get(5, TimeUnit.SECONDS);
                assertEquals("https://qa.invalid/test.mp4", result.get());
                assertEquals("https://jkanime.net/", ready.referer.get());
            } finally { old.cancel(true); }
        } finally { worker.shutdownNow(); assertTrue(worker.awaitTermination(3, TimeUnit.SECONDS)); }
    }

    private static final class VideoServer implements AutoCloseable {
        final ServerSocket listener = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
        final ExecutorService thread = Executors.newSingleThreadExecutor();
        final CountDownLatch started = new CountDownLatch(1), closed = new CountDownLatch(1);
        final AtomicReference<String> referer = new AtomicReference<>();
        volatile Socket socket;
        VideoServer(boolean stalled) throws Exception {
            thread.submit(() -> {
                try (Socket accepted = listener.accept()) {
                    socket = accepted; accepted.setSoTimeout(10000);
                    BufferedReader input = new BufferedReader(new InputStreamReader(accepted.getInputStream(), StandardCharsets.UTF_8));
                    String line;
                    while ((line = input.readLine()) != null && !line.isEmpty()) {
                        if (line.toLowerCase(java.util.Locale.ROOT).startsWith("referer:")) referer.set(line.substring(8).trim());
                    }
                    started.countDown();
                    if (stalled) { if (accepted.getInputStream().read() == -1) closed.countDown(); }
                    else {
                        byte[] html = "<script>player.src({src:\"https://qa.invalid/test.mp4\"})</script>".getBytes(StandardCharsets.UTF_8);
                        accepted.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Type: text/html\r\nContent-Length: "
                                + html.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
                        accepted.getOutputStream().write(html); accepted.getOutputStream().flush();
                    }
                } catch (Exception ignored) { }
            });
        }
        String url() { return "http://127.0.0.1:" + listener.getLocalPort() + "/mp4upload/embed-qa.html"; }
        @Override public void close() throws Exception {
            listener.close(); if (socket != null) socket.close();
            thread.shutdownNow(); assertTrue(thread.awaitTermination(3, TimeUnit.SECONDS));
        }
    }
}
