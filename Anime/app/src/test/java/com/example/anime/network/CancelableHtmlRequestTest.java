package com.example.anime.network;

import static org.junit.Assert.*;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.ByteArrayOutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.GZIPOutputStream;
import org.jsoup.Jsoup;
import org.jsoup.UnsupportedMimeTypeException;
import org.jsoup.nodes.Document;
import org.junit.Test;

public class CancelableHtmlRequestTest {
    @Test public void scopedGetPreservesHeadersRedirectCookiesCharsetAndFinalBaseUrl() throws Exception {
        AtomicReference<String> headers = new AtomicReference<>();
        try (LocalServer server = new LocalServer((socket, path, received) -> {
            if (path.equals("/redirect")) {
                respond(socket, 302, "Location: /final/page\r\nSet-Cookie: session=redirect; Path=/\r\n", new byte[0]);
                return;
            }
            headers.set(received.get("user-agent") + "|" + received.get("referer") + "|" + received.get("cookie"));
            byte[] html = "<meta charset=ISO-8859-1><title>Español</title><a href='video.mp4'>Ver</a>"
                    .getBytes(StandardCharsets.ISO_8859_1);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (GZIPOutputStream gzip = new GZIPOutputStream(bytes)) { gzip.write(html); }
            respond(socket, 200, "Content-Type: text/html\r\nContent-Encoding: gzip\r\n", bytes.toByteArray());
        })) {
            String base = server.base("127.0.0.1");
            AtomicReference<Document> document = new AtomicReference<>();
            CancelableNetworkTask task = new CancelableNetworkTask(() -> {
                try {
                    document.set(HumanRequestExecutor.getDocument(base + "/redirect", () -> Jsoup.connect(base + "/redirect")
                            .userAgent("extractor-test").referrer("https://jkanime.net/").cookie("initial", "kept")));
                } catch (Exception error) { throw new RuntimeException(error); }
            });
            task.run(); task.get();
            assertEquals("Español", document.get().title());
            assertEquals(base + "/final/video.mp4", document.get().selectFirst("a").absUrl("href"));
            assertTrue(headers.get(), headers.get().startsWith("extractor-test|https://jkanime.net/|"));
            assertTrue(headers.get(), headers.get().contains("initial=kept"));
            assertTrue(headers.get(), headers.get().contains("session=redirect"));
        }
    }

    @Test public void scopedGetHonorsBodyLimitAndContentTypeOptOut() throws Exception {
        try (LocalServer server = new LocalServer((socket, path, received) -> {
            byte[] html = "<title>OK</title><p>12345678901234567890</p>".getBytes(StandardCharsets.UTF_8);
            respond(socket, 200, "Content-Type: application/octet-stream\r\n", html);
        })) {
            String url = server.base("localhost") + "/";
            AtomicReference<Exception> rejected = new AtomicReference<>();
            AtomicReference<Document> document = new AtomicReference<>();
            CancelableNetworkTask task = new CancelableNetworkTask(() -> {
                try { HumanRequestExecutor.getDocument(url, () -> Jsoup.connect(url)); }
                catch (Exception expected) { rejected.set(expected); }
                try { document.set(HumanRequestExecutor.getDocument(url,
                        () -> Jsoup.connect(url).ignoreContentType(true).maxBodySize(17))); }
                catch (Exception error) { throw new RuntimeException(error); }
            });
            task.run(); task.get();
            assertTrue(rejected.get() instanceof UnsupportedMimeTypeException);
            assertEquals("OK", document.get().title());
            assertTrue(document.get().select("p").isEmpty());
        }
    }

    @Test public void existingDirectGetsKeepTheirSingleAttemptPolicy() throws Exception {
        java.util.concurrent.atomic.AtomicInteger attempts = new java.util.concurrent.atomic.AtomicInteger();
        try (LocalServer server = new LocalServer((socket, path, received) -> {
            attempts.incrementAndGet();
            respond(socket, 503, "Content-Type: text/html\r\nRetry-After: 60\r\n",
                    "<title>Unavailable</title>".getBytes(StandardCharsets.UTF_8));
        })) {
            AtomicReference<Document> result = new AtomicReference<>();
            CancelableNetworkTask task = new CancelableNetworkTask(() -> {
                try { result.set(HumanRequestExecutor.getDocument(Jsoup.connect(server.base("127.0.0.1")).ignoreHttpErrors(true))); }
                catch (Exception error) { throw new RuntimeException(error); }
            });
            task.run(); task.get();
            assertEquals("Unavailable", result.get().title()); assertEquals(1, attempts.get());
        }
    }

    private static void respond(Socket socket, int status, String headers, byte[] body) throws Exception {
        socket.getOutputStream().write(("HTTP/1.1 " + status + " Test\r\n" + headers + "Content-Length: "
                + body.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        socket.getOutputStream().write(body); socket.getOutputStream().flush();
    }

    private interface Handler { void handle(Socket socket, String path, Map<String, String> headers) throws Exception; }
    private static final class LocalServer implements AutoCloseable {
        final ServerSocket listener = new ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"));
        final ExecutorService thread = Executors.newSingleThreadExecutor();
        final AtomicReference<Throwable> error = new AtomicReference<>();
        LocalServer(Handler handler) throws Exception {
            thread.submit(() -> {
                while (!listener.isClosed()) {
                    try (Socket socket = listener.accept()) {
                        socket.setSoTimeout(3000);
                        BufferedReader input = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                        String path = input.readLine().split(" ")[1], line;
                        Map<String, String> headers = new HashMap<>();
                        while ((line = input.readLine()) != null && !line.isEmpty()) {
                            int colon = line.indexOf(':');
                            headers.put(line.substring(0, colon).toLowerCase(java.util.Locale.ROOT), line.substring(colon + 1).trim());
                        }
                        handler.handle(socket, path, headers);
                    } catch (Exception failure) { if (!listener.isClosed()) error.set(failure); }
                }
            });
        }
        String base(String host) { return "http://" + host + ":" + listener.getLocalPort(); }
        @Override public void close() throws Exception {
            listener.close(); thread.shutdownNow(); assertTrue(thread.awaitTermination(3, TimeUnit.SECONDS));
            if (error.get() != null) throw new AssertionError(error.get());
        }
    }
}
