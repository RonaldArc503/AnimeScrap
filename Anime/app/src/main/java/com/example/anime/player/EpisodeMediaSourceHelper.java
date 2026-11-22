package com.example.anime.player;

import android.content.Context;
import android.net.Uri;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.datasource.HttpDataSource;
import androidx.media3.datasource.okhttp.OkHttpDataSource;
import androidx.media3.exoplayer.hls.HlsMediaSource;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;

import com.example.anime.models.AnimeItem;
import com.example.anime.network.TrustAllOkHttpClient;
import com.example.anime.video.VideoQualityManager;

import java.util.HashMap;
import java.util.Map;

import okhttp3.OkHttpClient;

/**
 * Helper desacoplado para configuración y construcción de fuentes ExoPlayer (Fase 18):
 * - Generación de cabeceras HTTP específicas por servidor (User-Agent, Referer, Origin, Cookies).
 * - Detección y ensamblado de fuentes MediaSource (HLS vs Progresivo) con OkHttpDataSource seguro.
 * - Mapeo de resolución y bitrate según preferencias de calidad del usuario (VideoQualityManager).
 * - Detección de errores HTTP y evaluación de fallback hacia WebView.
 */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public final class EpisodeMediaSourceHelper {

    private static final String TAG = "EpisodeMediaSource";

    public static final int EXO_AUTO_MAX_BITRATE_KBPS = 3000;
    public static final String DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/120.0.6099.230 Mobile Safari/537.36";

    private EpisodeMediaSourceHelper() {
        // Utility class
    }

    public static boolean isHls(@Nullable String videoUrl) {
        if (videoUrl == null) return false;
        String lowerUrl = videoUrl.toLowerCase();
        return lowerUrl.contains("m3u8") || lowerUrl.contains("/hls");
    }

    @NonNull
    public static Map<String, String> buildExoPlayerHeaders(
            @Nullable String videoUrl,
            @Nullable AnimeItem animeItem,
            @Nullable String userAgent) {
        Map<String, String> headers = new HashMap<>();
        headers.put("User-Agent", (userAgent != null && !userAgent.isEmpty()) ? userAgent : DEFAULT_USER_AGENT);
        headers.put("Accept", "*/*");
        headers.put("Accept-Language", "es-419,es;q=0.9,en;q=0.8");
        headers.put("Connection", "keep-alive");

        String referer = "https://jkanime.net/";
        String origin = "https://jkanime.net";

        try {
            if (animeItem != null && animeItem.getDetailUrl() != null && !animeItem.getDetailUrl().isEmpty()) {
                Uri detailUri = Uri.parse(animeItem.getDetailUrl());
                String host = detailUri.getHost();
                String scheme = detailUri.getScheme() == null ? "https" : detailUri.getScheme();
                if (host != null && !host.isEmpty()) {
                    origin = scheme + "://" + host;
                    referer = origin + "/";
                }
            }
        } catch (Exception ignored) {}

        try {
            if (videoUrl != null) {
                String lower = videoUrl.toLowerCase();
                if (lower.contains("latinoyt.com") || lower.contains("burstcloud")) {
                    referer = "https://latinoyt.com/";
                    origin = "https://latinoyt.com";
                } else if (lower.contains("animev1.com")) {
                    referer = "https://animev1.com/";
                    origin = "https://animev1.com";
                } else if (lower.contains("animeav1.com") || lower.contains("zilla-networks") || lower.contains("player.zilla")) {
                    referer = "https://animeav1.com/";
                    origin = "https://animeav1.com";
                } else if (lower.contains("pixeldrain.com")) {
                    referer = "https://pixeldrain.com/";
                    origin = "https://pixeldrain.com";
                } else if (lower.contains("mp4upload")) {
                    referer = "https://www.mp4upload.com/";
                    origin = "https://www.mp4upload.com";
                } else if (lower.contains("filemoon") || lower.contains("f75s.com")) {
                    referer = "https://filemoon.sx/";
                    origin = "https://filemoon.sx";
                } else if (lower.contains("streamwish") || lower.contains("sfastwish")) {
                    referer = "https://streamwish.com/";
                    origin = "https://streamwish.com";
                } else if (lower.contains("voe.")) {
                    referer = "https://voe.sx/";
                    origin = "https://voe.sx";
                } else if (lower.contains("jkdesu") || lower.contains("jkmagi") || lower.contains("jkplayer")) {
                    referer = "https://jkanime.net/";
                    origin = "https://jkanime.net";
                }
            }
        } catch (Exception ignored) {}

        headers.put("Referer", referer);
        headers.put("Origin", origin);

        try {
            if (videoUrl != null) {
                String cookie = android.webkit.CookieManager.getInstance().getCookie(videoUrl);
                if (cookie != null && !cookie.trim().isEmpty()) {
                    headers.put("Cookie", cookie);
                }
            }
        } catch (Exception e) {
            Log.d(TAG, "No se pudo adjuntar cookie para ExoPlayer: " + e.getMessage());
        }

        return headers;
    }

    @NonNull
    public static MediaSource buildMediaSource(
            @NonNull Context context,
            @NonNull String videoUrl,
            @Nullable AnimeItem animeItem) {
        return buildMediaSource(context, videoUrl, animeItem, DEFAULT_USER_AGENT);
    }

    @NonNull
    public static MediaSource buildMediaSource(
            @NonNull Context context,
            @NonNull String videoUrl,
            @Nullable AnimeItem animeItem,
            @Nullable String userAgent) {
        if (com.example.anime.offline.OfflineDownloads.isOfflineUri(videoUrl)) {
            return com.example.anime.offline.OfflineDownloads.get(context).mediaSource(videoUrl.substring("offline:".length()));
        }
        OkHttpClient httpClient = TrustAllOkHttpClient.buildMediaClient(context);
        Map<String, String> exoHeaders = buildExoPlayerHeaders(videoUrl, animeItem, userAgent);
        OkHttpDataSource.Factory okHttpDataSourceFactory =
                new OkHttpDataSource.Factory(httpClient).setDefaultRequestProperties(exoHeaders);

        boolean isHlsStream = isHls(videoUrl);
        MediaItem mediaItem = new MediaItem.Builder().setUri(Uri.parse(videoUrl)).build();

        if (isHlsStream) {
            Log.d(TAG, "ExoPlayer HLS: " + videoUrl);
            return new HlsMediaSource.Factory(okHttpDataSourceFactory).createMediaSource(mediaItem);
        } else {
            Log.d(TAG, "ExoPlayer Progressive: " + videoUrl);
            return new ProgressiveMediaSource.Factory(okHttpDataSourceFactory).createMediaSource(mediaItem);
        }
    }

    public static void configureTrackSelectorQuality(
            @NonNull DefaultTrackSelector trackSelector,
            @NonNull Context context,
            @Nullable String preferredLang) {
        VideoQualityManager qualityManager = new VideoQualityManager(context);
        VideoQualityManager.Quality selectedQuality = qualityManager.getSelectedQuality();
        VideoQualityManager.Quality finalQuality = qualityManager.getFinalQuality();
        Log.d(TAG, "VIDEO QUALITY: User selected: " + selectedQuality + " | Will use: " + finalQuality);

        int maxBitrateKbps;
        int maxWidth;
        int maxHeight;

        if (selectedQuality == VideoQualityManager.Quality.QUALITY_AUTO) {
            maxBitrateKbps = EXO_AUTO_MAX_BITRATE_KBPS;
            maxWidth = 1280;
            maxHeight = 720;
            Log.d(TAG, "QUALITY LIMIT: Auto estable (max " + EXO_AUTO_MAX_BITRATE_KBPS + " kbps, <=720p)");
        } else {
            switch (finalQuality) {
                case QUALITY_420P:
                    maxBitrateKbps = 1200;
                    maxWidth = 854;
                    maxHeight = 480;
                    Log.d(TAG, "QUALITY LIMIT: 420p (max 1200 kbps)");
                    break;
                case QUALITY_720P:
                    maxBitrateKbps = 2200;
                    maxWidth = 1280;
                    maxHeight = 720;
                    Log.d(TAG, "QUALITY LIMIT: 720p (max 2200 kbps)");
                    break;
                case QUALITY_1080P:
                    maxBitrateKbps = 3500;
                    maxWidth = 1920;
                    maxHeight = 1080;
                    Log.d(TAG, "QUALITY LIMIT: 1080p (max 3500 kbps)");
                    break;
                default:
                    maxBitrateKbps = EXO_AUTO_MAX_BITRATE_KBPS;
                    maxWidth = 1280;
                    maxHeight = 720;
                    Log.d(TAG, "QUALITY LIMIT: fallback auto estable (max " + EXO_AUTO_MAX_BITRATE_KBPS + " kbps)");
                    break;
            }
        }

        String preferredCode = PlayerLanguageManager.LANG_SPANISH.equals(preferredLang) ? "es" : "ja";
        trackSelector.setParameters(trackSelector.buildUponParameters()
                .setPreferredAudioLanguage(preferredCode)
                .setPreferredAudioMimeTypes("audio/aac", "audio/mp4")
                .setForceHighestSupportedBitrate(false)
                .setForceLowestBitrate(false)
                .setMinVideoBitrate(0)
                .setMaxVideoBitrate(maxBitrateKbps * 1000)
                .setMaxVideoSize(maxWidth, maxHeight));
    }

    public static int extractHttpResponseCode(@Nullable Throwable throwable) {
        Throwable cursor = throwable;
        while (cursor != null) {
            if (cursor instanceof HttpDataSource.InvalidResponseCodeException) {
                return ((HttpDataSource.InvalidResponseCodeException) cursor).responseCode;
            }
            cursor = cursor.getCause();
        }
        return -1;
    }

    public static boolean shouldFallbackToWebViewOnExoError(
            @Nullable PlaybackException error,
            boolean isLatinoYTSource,
            boolean isCurrentEpisodeAv1Playback,
            @Nullable String currentServerEmbedUrl) {
        if (error == null) return false;

        int responseCode = extractHttpResponseCode(error);
        if (responseCode != 401 && responseCode != 403 && responseCode != 429) {
            return false;
        }

        if (isLatinoYTSource) return true;
        if (isCurrentEpisodeAv1Playback) return true;

        if (currentServerEmbedUrl == null || currentServerEmbedUrl.trim().isEmpty()) {
            return false;
        }

        String currentUrl = currentServerEmbedUrl.toLowerCase();
        return currentUrl.contains("zilla-networks")
                || currentUrl.contains("player.zilla")
                || currentUrl.contains("mp4upload")
                || currentUrl.contains("streamwish")
                || currentUrl.contains("filemoon")
                || currentUrl.contains("voe.");
    }
}
