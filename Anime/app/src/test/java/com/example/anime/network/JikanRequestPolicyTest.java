package com.example.anime.network;

import org.junit.Test;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.SocketTimeoutException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import static org.junit.Assert.*;

public class JikanRequestPolicyTest {
    @Test public void retryAfterExtendsCooldownWithoutBlockingTheThread() throws Exception {
        AtomicLong clock = new AtomicLong();
        JikanRequestPolicy policy = new JikanRequestPolicy(100, 0, 30000, clock::get);
        assertThrows(IOException.class, () -> policy.execute(remaining -> {
            policy.respectRetryAfter("120");
            throw new IOException("HTTP 429");
        }));
        clock.set(TimeUnit.SECONDS.toNanos(60));
        assertThrows(IOException.class, () -> policy.execute(remaining -> "must not run"));
        clock.set(TimeUnit.SECONDS.toNanos(120));
        assertEquals("recovered", policy.execute(remaining -> "recovered"));
    }

    @Test public void invalidRetryAfterCannotCrashOrBlockRequests() throws Exception {
        JikanRequestPolicy policy = new JikanRequestPolicy(100, 0, 30, () -> 0L);
        policy.respectRetryAfter("invalid");
        policy.respectRetryAfter("9999999999999999999999999");
        policy.respectRetryAfter("-5");
        assertEquals("ok", policy.execute(remaining -> "ok"));
    }

    @Test public void successfulRequestReceivesRemainingTotalBudget() throws Exception {
        JikanRequestPolicy policy = new JikanRequestPolicy(100, 0, 30, () -> 0L);
        assertEquals("ok", policy.execute(remaining -> {
            assertEquals(100L, remaining);
            return "ok";
        }));
    }

    @Test public void failureIsNotRetriedAndActivatesCooldown() {
        AtomicLong clock = new AtomicLong();
        AtomicInteger calls = new AtomicInteger();
        JikanRequestPolicy policy = new JikanRequestPolicy(100, 0, 30000, clock::get);
        assertThrows(SocketTimeoutException.class, () -> policy.execute(remaining -> {
            calls.incrementAndGet();
            throw new SocketTimeoutException("unreachable");
        }));
        assertThrows(IOException.class, () -> policy.execute(remaining -> { calls.incrementAndGet(); return "bad"; }));
        assertEquals(1, calls.get());
    }

    @Test public void cooldownExpiresAndReleasesRequestSlot() throws Exception {
        AtomicLong clock = new AtomicLong();
        JikanRequestPolicy policy = new JikanRequestPolicy(100, 0, 30, clock::get);
        assertThrows(IOException.class, () -> policy.execute(remaining -> { throw new IOException("HTTP 503"); }));
        clock.set(TimeUnit.MILLISECONDS.toNanos(30));
        assertEquals("recovered", policy.execute(remaining -> "recovered"));
    }

    @Test public void rateGapCannotExtendTotalBudget() throws Exception {
        JikanRequestPolicy policy = new JikanRequestPolicy(10, 1000, 30, () -> 0L);
        assertEquals("first", policy.execute(remaining -> "first"));
        assertThrows(SocketTimeoutException.class, () -> policy.execute(remaining -> "must not start"));
    }

    @Test public void waitingForAnotherRequestIsAlsoBounded() throws Exception {
        JikanRequestPolicy policy = new JikanRequestPolicy(30, 0, 30, System::nanoTime);
        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        FutureTask<String> first = new FutureTask<>(() -> policy.execute(remaining -> {
            entered.countDown();
            try {
                if (!release.await(5, TimeUnit.SECONDS)) throw new IOException("test release timeout");
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                throw new InterruptedIOException();
            }
            return "first";
        }));
        Thread thread = new Thread(first, "jikan-policy-test");
        thread.setDaemon(true);
        thread.start();
        try {
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            assertThrows(SocketTimeoutException.class, () -> policy.execute(remaining -> "must not start"));
        } finally {
            release.countDown();
        }
        assertEquals("first", first.get(5, TimeUnit.SECONDS));
        assertEquals("next", policy.execute(remaining -> "next"));
    }

    @Test public void interruptionDoesNotLeakPermitAndPreservesFlag() throws Exception {
        JikanRequestPolicy policy = new JikanRequestPolicy(100, 0, 30, System::nanoTime);
        try {
            Thread.currentThread().interrupt();
            assertThrows(InterruptedIOException.class, () -> policy.execute(remaining -> "must not start"));
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
        assertEquals("ok", policy.execute(remaining -> "ok"));
    }
}
