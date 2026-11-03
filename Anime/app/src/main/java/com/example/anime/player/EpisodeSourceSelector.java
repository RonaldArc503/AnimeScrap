package com.example.anime.player;

import com.example.anime.models.AnimeItem;
import com.example.anime.network.JKAnimeScraper;
import com.example.anime.network.CancelableNetworkTask;
import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import org.jsoup.HttpStatusException;

/** One routing rule for initial load, prefetch and recovery. Never changes episode identity. */
final class EpisodeSourceSelector {
    interface Backend {
        String resolveAv1(String url, AnimeItem item) throws Exception;
        String resolveJk(String url, AnimeItem item) throws Exception;
        JKAnimeScraper.EpisodeData av1(String url) throws Exception;
        JKAnimeScraper.EpisodeData jk(String url, boolean fresh) throws Exception;
    }
    private final Backend backend;
    private static final SourceAvailabilityPolicy SHARED_AVAILABILITY = new SourceAvailabilityPolicy();
    private static final ConcurrentHashMap<String, CompletableFuture<EpisodeDataLoader.EpisodeFetchResult>> IN_FLIGHT = new ConcurrentHashMap<>();
    private final SourceAvailabilityPolicy availability;

    EpisodeSourceSelector(Backend backend) { this(backend, SHARED_AVAILABILITY); }
    EpisodeSourceSelector(Backend backend, SourceAvailabilityPolicy availability) {
        this.backend = backend;
        this.availability = availability;
    }

    void playbackFailed(String url, boolean av1) { availability.failed(url, av1, false); }

    EpisodeDataLoader.EpisodeFetchResult fetch(String url, AnimeItem item, boolean fresh) throws Exception {
        String key = url.replaceAll("/+$", "") + "|fresh=" + fresh;
        CompletableFuture<EpisodeDataLoader.EpisodeFetchResult> pending = new CompletableFuture<>();
        CompletableFuture<EpisodeDataLoader.EpisodeFetchResult> existing = IN_FLIGHT.putIfAbsent(key, pending);
        if (existing != null) {
            try { return existing.get(); }
            catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); throw interrupted; }
            catch (ExecutionException failure) {
                if (failure.getCause() instanceof InterruptedException
                        || failure.getCause() instanceof java.util.concurrent.CancellationException) {
                    IN_FLIGHT.remove(key, existing);
                    return fetch(url, item, fresh);
                }
                throw new IOException("Episode sources unavailable", failure.getCause());
            }
        }
        try {
            EpisodeDataLoader.EpisodeFetchResult result = fetchOrdered(url, item, fresh);
            pending.complete(result);
            return result;
        } catch (Exception failure) {
            pending.completeExceptionally(CancelableNetworkTask.isCancellationRequested()
                    || failure instanceof InterruptedException
                    ? new InterruptedException("Episode load cancelled") : failure);
            throw failure;
        } finally { IN_FLIGHT.remove(key, pending); }
    }

    private EpisodeDataLoader.EpisodeFetchResult fetchOrdered(String url, AnimeItem item, boolean fresh) throws Exception {
        Exception primaryError;
        try {
            return new EpisodeDataLoader.EpisodeFetchResult(fetchSource(url, item, true, fresh), true);
        } catch (Exception error) { primaryError = error; }
        if (CancelableNetworkTask.isCancellationRequested()) throw new InterruptedException("Episode load cancelled");
        try {
            return new EpisodeDataLoader.EpisodeFetchResult(fetchSource(url, item, false, fresh), false);
        } catch (Exception error) {
            IOException unavailable = new IOException("Episode sources unavailable", error);
            unavailable.addSuppressed(primaryError);
            throw unavailable;
        }
    }

    JKAnimeScraper.EpisodeData fetchSource(String url, AnimeItem item, boolean av1, boolean fresh) throws Exception {
        if (CancelableNetworkTask.isCancellationRequested()) throw new InterruptedException("Episode load cancelled");
        if (!fresh && !availability.canAttempt(url, av1)) throw new IOException("Episode source cooling down");
        try {
            String resolved = av1 ? backend.resolveAv1(url, item) : backend.resolveJk(url, item);
            if (CancelableNetworkTask.isCancellationRequested()) throw new InterruptedException("Episode load cancelled");
            if (resolved == null || resolved.isEmpty()) throw new IOException("Episode match unavailable");
            JKAnimeScraper.EpisodeData data = av1 ? backend.av1(resolved) : backend.jk(resolved, fresh);
            if (data == null || data.servers == null || data.servers.isEmpty()) {
                throw new IOException("Episode servers unavailable");
            }
            availability.succeeded(url, av1);
            return data;
        } catch (Exception error) {
            if (error instanceof InterruptedException) Thread.currentThread().interrupt();
            if (CancelableNetworkTask.isCancellationRequested() || error instanceof InterruptedException) throw error;
            availability.failed(url, av1, error instanceof HttpStatusException
                    && ((HttpStatusException) error).getStatusCode() == 404);
            throw error;
        }
    }
}
