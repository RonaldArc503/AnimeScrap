package com.example.anime.network;

import java.util.UUID;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import okhttp3.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class HumanRequestExecutorTest {
    @Test public void retryAfterReleasesAllThreeSlotsForAnotherHostAndCancellationStopsRetries() throws Exception {
        ExecutorService workers = Executors.newFixedThreadPool(4);
        CountDownLatch responses = new CountDownLatch(3);
        AtomicInteger calls = new AtomicInteger();
        List<Future<?>> waiting = new ArrayList<>();
        String prefix = UUID.randomUUID().toString();
        OkHttpClient client = new OkHttpClient.Builder().addInterceptor(chain -> {
            boolean slow = chain.request().url().host().startsWith("slow");
            if (slow) { calls.incrementAndGet(); responses.countDown(); }
            return new Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                    .code(slow ? 503 : 200).message("test").header("Retry-After", "60")
                    .body(ResponseBody.create("test", MediaType.get("text/plain"))).build();
        }).build();
        try {
            for (int i = 0; i < 3; i++) {
                Request request = new Request.Builder().url("https://slow" + i + prefix + ".invalid/").build();
                waiting.add(workers.submit(() -> {
                    try (Response ignored = HumanRequestExecutor.executeOkHttp(client, request)) { }
                    return null;
                }));
            }
            assertTrue(responses.await(3, TimeUnit.SECONDS));
            Future<Integer> foreground = workers.submit(() -> {
                Request request = new Request.Builder().url("https://ready" + prefix + ".invalid/").build();
                try (Response response = HumanRequestExecutor.executeOkHttp(client, request)) { return response.code(); }
            });
            assertEquals(Integer.valueOf(200), foreground.get(3, TimeUnit.SECONDS));
        } finally {
            for (Future<?> request : waiting) request.cancel(true);
            workers.shutdownNow();
            assertTrue(workers.awaitTermination(3, TimeUnit.SECONDS));
            client.dispatcher().executorService().shutdownNow();
            client.connectionPool().evictAll();
        }
        assertEquals(3, calls.get());
    }
}
