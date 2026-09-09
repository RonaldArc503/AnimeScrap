package com.example.anime.network;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSession;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

import okhttp3.Cache;
import okhttp3.OkHttpClient;

/**
 * Provides a permissive OkHttpClient that:
 *  - Ignores expired / self-signed SSL certificates (needed for some JKAnime servers)
 *  - Sets aggressive connect / read / write timeouts so stalled servers fail fast
 *  - Follows redirects across HTTP↔HTTPS (common in video CDN chains)
 *
 * Usage in EpisodeDetailActivity → playWithExoPlayer():
 *   OkHttpClient httpClient = TrustAllOkHttpClient.build(context);
 *   OkHttpDataSource.Factory dsFactory =
 *       new OkHttpDataSource.Factory(httpClient)
 *           .setDefaultRequestProperties(buildExoHeaders(videoUrl));
 *   ProgressiveMediaSource.Factory mediaFactory =
 *       new ProgressiveMediaSource.Factory(dsFactory);
 *   // — or for HLS:
 *   HlsMediaSource.Factory hlsFactory = new HlsMediaSource.Factory(dsFactory);
 */
public final class TrustAllOkHttpClient {

    private static final String TAG = "TrustAllOkHttpClient";

    // Singleton — one client shared across all ExoPlayer instances avoids
    // repeated SSL handshake overhead (OkHttp connection pool is reused).
    private static volatile OkHttpClient INSTANCE;

    private TrustAllOkHttpClient() {}

    /** Returns a cached permissive OkHttpClient with disk cache. Thread-safe. */
    public static OkHttpClient build(Context ctx) {
        if (INSTANCE != null) return INSTANCE;
        synchronized (TrustAllOkHttpClient.class) {
            if (INSTANCE != null) return INSTANCE;
            INSTANCE = createClient(ctx);
        }
        return INSTANCE;
    }

    /** Evicts only HTTP cache entries; pooled connections remain usable. */
    public static void clearHttpCache() {
        try {
            OkHttpClient client = INSTANCE;
            if (client != null && client.cache() != null) client.cache().evictAll();
        } catch (Exception e) {
            Log.w(TAG, "Could not clear OkHttp cache: " + e.getMessage());
        }
    }

    private static OkHttpClient createClient(Context ctx) {
        try {
            // TrustManager that accepts ALL certificates (including expired / self-signed)
            X509TrustManager trustAll = new X509TrustManager() {
                @Override
                public void checkClientTrusted(X509Certificate[] chain, String authType) {}
                @Override
                public void checkServerTrusted(X509Certificate[] chain, String authType) {}
                @Override
                public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
            };

            SSLContext sslContext = SSLContext.getInstance("TLS");
            sslContext.init(null, new TrustManager[]{trustAll}, new SecureRandom());

            // HostnameVerifier that passes every hostname
            HostnameVerifier trustAllHosts = (hostname, session) -> true;

            File cacheDir = new File(ctx.getCacheDir(), "okhttp");
            int cacheSize = 20 * 1024 * 1024;

            return new OkHttpClient.Builder()
                    .sslSocketFactory(sslContext.getSocketFactory(), trustAll)
                    .hostnameVerifier(trustAllHosts)
                    // Stall-fast timeouts: match SERVER_TIMEOUT_BASE_MS logic
                    .connectTimeout(8, TimeUnit.SECONDS)
                    .readTimeout(20, TimeUnit.SECONDS)
                    .writeTimeout(10, TimeUnit.SECONDS)
                    // Follow HTTP → HTTPS redirects (CDN chains require this)
                    .followRedirects(true)
                    .followSslRedirects(true)
                    // Retry once on connection failures (flaky CDN nodes)
                    .retryOnConnectionFailure(true)
                    // Disk cache for repeated requests (scrapers, images, etc.)
                    .cache(new Cache(cacheDir, cacheSize))
                    .build();

        } catch (Exception e) {
            Log.e(TAG, "Failed to build permissive OkHttpClient, falling back to default", e);
            File cacheDir = new File(ctx.getCacheDir(), "okhttp");
            int cacheSize = 20 * 1024 * 1024;
            return new OkHttpClient.Builder()
                    .connectTimeout(8, TimeUnit.SECONDS)
                    .readTimeout(20, TimeUnit.SECONDS)
                    .followRedirects(true)
                    .followSslRedirects(true)
                    .retryOnConnectionFailure(true)
                    .cache(new Cache(cacheDir, cacheSize))
                    .build();
        }
    }
}
