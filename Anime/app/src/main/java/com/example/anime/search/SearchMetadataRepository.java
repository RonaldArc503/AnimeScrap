package com.example.anime.search;

import android.content.Context;
import com.example.anime.database.entities.CachedAnimeDetail;
import com.example.anime.models.AnimeDetail;
import com.example.anime.models.AnimeItem;
import com.example.anime.network.AniListApiClient;
import com.example.anime.repository.CacheRepository;
import com.example.anime.utils.GsonInstance;
import com.example.anime.utils.LocalJsonCacheManager;
import okhttp3.*;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Disk/Room reads and bounded detail requests run on metadata workers, never the UI thread. */
public final class SearchMetadataRepository implements SearchMetadataCoordinator.Loader {
    private static final OkHttpClient HTTP = new OkHttpClient.Builder().build();
    private final Context context;
    private final LocalJsonCacheManager cache;
    public SearchMetadataRepository(Context context) { this.context = context.getApplicationContext(); cache = LocalJsonCacheManager.getInstance(this.context); }
    private String cacheKey(String key) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(); for (byte b : digest) hex.append(String.format(java.util.Locale.ROOT, "%02x", b));
            return "search_metadata_v1_" + hex;
        } catch (Exception impossible) { throw new IllegalStateException(impossible); }
    }
    @Override public SearchMetadata cached(AnimeItem item) {
        String key = SearchMetadata.key(item); if (key.isEmpty()) return null;
        SearchMetadata saved = cache.get(cacheKey(key), SearchMetadata.class);
        if (saved != null && key.equals(saved.key) && saved.fresh(System.currentTimeMillis())) return saved;
        CachedAnimeDetail entry = CacheRepository.getInstance(context).getAnimeDetail(item.getDetailUrl());
        if (entry == null || entry.source == null || !entry.source.equalsIgnoreCase(item.getFuente())) return null;
        try {
            AnimeDetail detail = GsonInstance.getInstance().fromJson(entry.jsonData, AnimeDetail.class);
            if (detail == null) return null;
            SearchMetadata metadata = new SearchMetadata(); metadata.key = key;
            metadata.status = SearchMetadata.status(detail.getProviderStatus());
            // Legacy detail genres may have been enriched by a fuzzy external lookup without provenance.
            // Reuse the explicit provider status; obtain genres from the provider header when requested.
            metadata.observedAt = entry.cachedAt;
            metadata.origin = item.getFuente() + ":cached-detail";
            return metadata.fresh(System.currentTimeMillis()) ? metadata : null;
        } catch (RuntimeException invalid) { return null; }
    }
    @Override public SearchMetadata fetch(AnimeItem item, int timeoutMs, BooleanSupplier current, Consumer<Runnable> cancel) throws Exception {
        String source = item.getFuente(), url = item.getDetailUrl(); URI uri = new URI(url);
        String host = uri.getHost();
        if (!("animeav1".equals(source) && "animeav1.com".equalsIgnoreCase(host)
                || "jkanime".equals(source) && "jkanime.net".equalsIgnoreCase(host))) throw new IOException("Unsupported catalog source");
        Request request = new Request.Builder().url(url).header("User-Agent", "Mozilla/5.0").build();
        Call call = HTTP.newCall(request); call.timeout().timeout(timeoutMs, TimeUnit.MILLISECONDS); cancel.accept(call::cancel);
        if (!current.getAsBoolean()) throw new IOException("Obsolete search");
        try (Response response = call.execute()) {
            if (!response.isSuccessful() || response.body() == null) throw new IOException("Catalog HTTP " + response.code());
            if (!SearchMetadata.key(source, url).equals(SearchMetadata.key(source, response.request().url().toString()))) throw new IOException("Catalog redirected to another detail");
            SearchMetadata result = SearchMetadataParser.parse(source, url, response.body().string(), System.currentTimeMillis());
            if (current.getAsBoolean()) cache.put(cacheKey(result.key), result, 86_400_000L);
            return result;
        }
    }
}
