package com.example.anime.network;

import java.io.IOException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.junit.Test;
import static org.junit.Assert.*;

public class CatalogHttpTest {
    private final Request request = new Request.Builder().url("https://graphql.anilist.co").build();

    private static OkHttpClient client(AtomicInteger calls, int status, String body) {
        return new OkHttpClient.Builder().addInterceptor(chain -> {
            calls.incrementAndGet();
            return new Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                    .code(status).message("test").body(ResponseBody.create(MediaType.parse("application/json"), body)).build();
        }).build();
    }

    @Test public void outageReasonIsPreservedAndAllFollowingQueriesArePausedUntilRecovery() throws Exception {
        AtomicInteger calls = new AtomicInteger(); AtomicLong clock = new AtomicLong();
        CatalogHttp.Policy policy = new CatalogHttp.Policy("AniList", clock::get);
        OkHttpClient failed = client(calls, 403, "{\"errors\":[{\"message\":\"API temporarily disabled\"}]}");
        IOException first = assertThrows(IOException.class, () -> CatalogHttp.execute(failed, request, 8000, policy));
        assertTrue(first.getMessage().contains("API temporarily disabled"));
        IOException next = assertThrows(IOException.class, () -> CatalogHttp.execute(failed, request, 8000, policy));
        assertTrue(next.getMessage().contains("en pausa"));
        assertEquals(1, calls.get());
        clock.set(TimeUnit.SECONDS.toNanos(60));
        try (Response response = CatalogHttp.execute(client(calls, 200, "{}"), request, 8000, policy)) {
            assertEquals(200, response.code());
        }
        assertEquals(2, calls.get());
    }

    @Test public void oneProviderFailureDoesNotPauseTheOther() throws Exception {
        AtomicLong clock = new AtomicLong(); AtomicInteger calls = new AtomicInteger();
        CatalogHttp.Policy anilist = new CatalogHttp.Policy("AniList", clock::get);
        CatalogHttp.Policy kitsu = new CatalogHttp.Policy("Kitsu", clock::get);
        assertThrows(IOException.class, () -> CatalogHttp.execute(client(calls, 503, "{}"), request, 8000, anilist));
        try (Response response = CatalogHttp.execute(client(calls, 200, "{}"), request, 8000, kitsu)) {
            assertTrue(response.isSuccessful());
        }
    }

    @Test public void rateLimitResponseKeepsItsRetryAfterAcrossFollowingQueries() throws Exception {
        AtomicInteger calls = new AtomicInteger(); AtomicLong clock = new AtomicLong();
        CatalogHttp.Policy policy = new CatalogHttp.Policy("Kitsu", clock::get);
        OkHttpClient limited = new OkHttpClient.Builder().addInterceptor(chain -> {
            calls.incrementAndGet();
            return new Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                    .code(429).message("limited").header("Retry-After", "120")
                    .body(ResponseBody.create(MediaType.parse("application/json"), "{}")).build();
        }).build();
        assertThrows(IOException.class, () -> CatalogHttp.execute(limited, request, 8000, policy));
        clock.set(TimeUnit.SECONDS.toNanos(60));
        assertThrows(IOException.class, () -> CatalogHttp.execute(limited, request, 8000, policy));
        assertEquals(1, calls.get());
        clock.set(TimeUnit.SECONDS.toNanos(120));
        try (Response response = CatalogHttp.execute(client(calls, 200, "{}"), request, 8000, policy)) {
            assertTrue(response.isSuccessful());
        }
    }

    @Test public void retryAfterIsRespectedAndMalformedValuesAreBounded() {
        assertEquals(120000L, CatalogHttp.retryDelayMs("120", 60000));
        assertEquals(60000L, CatalogHttp.retryDelayMs("invalid", 60000));
        assertEquals(60000L, CatalogHttp.retryDelayMs("-5", 60000));
        assertEquals(60000L, CatalogHttp.retryDelayMs("999999999999999999999999", 60000));
        assertEquals(TimeUnit.DAYS.toMillis(1), CatalogHttp.retryDelayMs("99999999", 60000));
    }

    @Test public void validationErrorDoesNotDisableOtherQueries() throws Exception {
        AtomicInteger calls = new AtomicInteger(); CatalogHttp.Policy policy = new CatalogHttp.Policy("Kitsu", () -> 0L);
        assertThrows(IOException.class, () -> CatalogHttp.execute(client(calls, 400, "{}"), request, 8000, policy));
        try (Response response = CatalogHttp.execute(client(calls, 200, "{}"), request, 8000, policy)) {
            assertTrue(response.isSuccessful());
        }
        assertEquals(2, calls.get());
    }

    @Test public void invalidErrorsDoNotExposeHtmlOrCrashAndMessagesStayShort() {
        assertEquals("", CatalogHttp.errorDetail("<html>forbidden</html>"));
        assertEquals("", CatalogHttp.errorDetail("{\"errors\":null}"));
        assertEquals("detail", CatalogHttp.errorDetail("{\"errors\":[{\"detail\":\"detail\"}]}"));
        assertEquals(240, CatalogHttp.errorDetail("{\"message\":\"" + "x".repeat(400) + "\"}").length());
    }
}
