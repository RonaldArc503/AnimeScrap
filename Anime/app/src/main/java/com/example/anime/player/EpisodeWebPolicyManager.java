package com.example.anime.player;

import android.net.Uri;
import android.util.Log;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.ByteArrayInputStream;

/**
 * Gestor desacoplado de directivas de navegación web y bloqueo de publicidad (Fase 19):
 * - Evaluación y filtrado de navegación (shouldOverrideUrlLoading) bloqueando esquemas externos y dominios publicitarios.
 * - Intercepción de solicitudes HTTP en WebView (shouldInterceptRequest) bloqueando SDKs de video-ads, trackers y popups.
 * - Inyección coordinada de scripts de bloqueo y estilos de servidores específicos.
 */
public final class EpisodeWebPolicyManager {

    private static final String TAG = "EpisodeWebPolicy";

    public static final class NavigationResult {
        public final boolean shouldOverride;
        @Nullable public final String updatedPlaybackHost;

        private NavigationResult(boolean shouldOverride, @Nullable String updatedPlaybackHost) {
            this.shouldOverride = shouldOverride;
            this.updatedPlaybackHost = updatedPlaybackHost;
        }

        public static NavigationResult block() {
            return new NavigationResult(true, null);
        }

        public static NavigationResult allow() {
            return new NavigationResult(false, null);
        }

        public static NavigationResult allowWithUpdatedHost(@NonNull String newHost) {
            return new NavigationResult(false, newHost);
        }
    }

    private EpisodeWebPolicyManager() {
        // Utility class
    }

    public static boolean isFileMoonLikeHost(@Nullable String host) {
        if (host == null || host.isEmpty()) return false;
        String h = host.toLowerCase();
        return h.contains("filemoon") || h.contains("moonplayer") || h.contains("f75s.com");
    }

    public static boolean isDomainAllowed(@Nullable String host) {
        return WebPlayerScriptProvider.isDomainAllowed(host);
    }

    public static boolean isAdDomain(@Nullable String host) {
        return WebPlayerScriptProvider.isAdDomain(host);
    }

    public static boolean isHardAdUrl(@Nullable String lowerUrl) {
        return WebPlayerScriptProvider.isHardAdUrl(lowerUrl);
    }

    public static void injectJKAnimePopupBlockOnly(@Nullable WebView view) {
        WebPlayerScriptProvider.injectJKAnimePopupBlockOnly(view);
    }

    public static void injectAggressiveAdBlock(@Nullable WebView view, @Nullable String pageUrl) {
        WebPlayerScriptProvider.injectAggressiveAdBlock(view, pageUrl);
    }

    public static void injectJavaScriptToKillMessages(@Nullable WebView view) {
        WebPlayerScriptProvider.injectJavaScriptToKillMessages(view);
    }

    public static void injectByseEmbedMode(@Nullable WebView view) {
        WebPlayerScriptProvider.injectByseEmbedMode(view);
    }

    public static void injectServerSpecificStyles(@Nullable WebView view, @Nullable String embedUrl) {
        WebPlayerScriptProvider.injectServerSpecificStyles(view, embedUrl);
    }

    @NonNull
    public static NavigationResult evaluateNavigation(
            @Nullable Uri uri,
            @NonNull String currentPlaybackHost,
            boolean isVoeServer) {
        if (uri == null) {
            return NavigationResult.block();
        }

        String url = uri.toString();
        String host = uri.getHost();
        String scheme = uri.getScheme();

        if (scheme != null && !scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https") && !scheme.equalsIgnoreCase("about")) {
            Log.d(TAG, "Blocked external scheme navigation: " + url);
            return NavigationResult.block();
        }

        if (url.startsWith("blob:") || url.startsWith("data:")) {
            return NavigationResult.allow();
        }
        if (url.contains(".m3u8") || url.contains(".mp4") || url.contains(".ts")) {
            return NavigationResult.allow();
        }
        if (host == null) {
            return NavigationResult.block();
        }

        if (isAdDomain(host)) {
            return NavigationResult.block();
        }

        if (JkExternalPlayerPolicy.isPlayerRedirect(currentPlaybackHost, url)) {
            return NavigationResult.allowWithUpdatedHost(host.toLowerCase(java.util.Locale.ROOT));
        }

        if (isDomainAllowed(host)) {
            return NavigationResult.allow();
        }

        if (!currentPlaybackHost.isEmpty() && (host.equalsIgnoreCase(currentPlaybackHost) || host.endsWith("." + currentPlaybackHost))) {
            return NavigationResult.allow();
        }

        String h = host.toLowerCase();
        boolean isVoeTarget = isVoeServer || currentPlaybackHost.contains("voe") || currentPlaybackHost.contains("jamesbornmain");
        if (isVoeTarget && (url.contains("/e/") || url.contains("/download/") || url.contains("/hls/") || url.contains(".m3u8") || url.contains(".mp4"))) {
            return NavigationResult.allowWithUpdatedHost(h);
        }

        if (h.contains("filemoon") || h.contains("moonplayer") || h.contains("f75s.com") || h.contains("voe") || h.contains("jamesbornmain") || h.contains("uns.bio") || h.contains("upnshare") || h.contains("byse") || h.contains("byselapuix") || h.contains("n1mwq.org")) {
            return NavigationResult.allow();
        }

        Log.d(TAG, "Navigation blocked (unauthorized ad domain): " + host + " -> " + url);
        return NavigationResult.block();
    }

    @Nullable
    public static WebResourceResponse shouldInterceptRequest(
            @Nullable Uri uri,
            boolean isCurrentServerMoonLike) {
        if (uri == null) return null;

        String url = uri.toString();
        String lower = url.toLowerCase();
        String host = uri.getHost();
        boolean fileMoonLike = isFileMoonLikeHost(host);
        boolean isVoeOrUpnOrByse = host != null && (host.contains("voe") || host.contains("jamesbornmain") || host.contains("uns.bio") || host.contains("upnshare") || host.contains("byse") || host.contains("byselapuix"));

        if (lower.startsWith("blob:") || lower.startsWith("data:")) return null;
        if (lower.contains(".m3u8") || lower.contains(".mp4") || lower.contains(".ts") || lower.contains("/hls") || lower.contains("/video")) return null;
        if (lower.contains("f75s.com/player") || lower.contains("provider.hlsjs") || lower.contains("jw8_26")) return null;

        // Bloquear SDKs de publicidad de video (Google IMA), rastreadores y popups
        if (lower.contains("imasdk.googleapis.com") || lower.contains("/ima3.js") ||
                lower.contains("phruk.org") || lower.contains("ads-twitter.com") ||
                lower.contains("doubleclick.net") || lower.contains("googlesyndication.com")) {
            return new WebResourceResponse("application/javascript", "UTF-8", new ByteArrayInputStream("/* blocked ad */".getBytes()));
        }

        if (host != null && isAdDomain(host)) {
            return new WebResourceResponse("text/plain", "UTF-8", new ByteArrayInputStream("".getBytes()));
        }

        if (isHardAdUrl(lower)) {
            return new WebResourceResponse("application/javascript", "UTF-8", new ByteArrayInputStream("/* blocked */".getBytes()));
        }

        if (isVoeOrUpnOrByse && (lower.contains("fingerprint") || lower.contains("datadome") || lower.contains("perimeterx") || lower.contains("engine") || lower.contains("loader") || lower.contains("app.js") || lower.contains("index-") || lower.contains("assets/") || lower.contains("/api/videos/"))) {
            return null;
        }

        if (!isCurrentServerMoonLike && !fileMoonLike) return null;

        return null;
    }
}
