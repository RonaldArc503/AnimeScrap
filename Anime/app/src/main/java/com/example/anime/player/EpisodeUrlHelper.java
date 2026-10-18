package com.example.anime.player;

import android.net.Uri;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.anime.WatchedManager;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.Server;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Helper desacoplado para análisis, normalización, detección de fuentes y construcción de URLs de episodios:
 * - Detección de fuente (AnimeAV1, LatinoYT, AnimeV1, JKAnime).
 * - Parseo y descomposición de URLs de episodio (base, número, sufijo).
 * - Construcción de URLs de episodios siguiente/anterior.
 * - Preparación de URLs embed para autoplay.
 * - Headers HTTP para reproducción (Referer / Origin).
 * - Extracción de URLs directas de servidor.
 *
 * Extraído de EpisodeDetailActivity para modularización quirúrgica segura (Fase 5).
 */
public class EpisodeUrlHelper {

    private static final String TAG = "EpisodeUrlHelper";

    private static final Pattern PATTERN_AV1 = Pattern.compile(
            "^(https?://animeav1\\.com/media/[^/]+/)(\\d+)/?$",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern PATTERN_LATINO = Pattern.compile(
            "^(https?://[^/]+/anime/.+?-(?:capitulo|episodio)-)(\\d+)(/?)$",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern PATTERN_V1 = Pattern.compile(
            "^(https?://animev1\\.com/ver/.+-)([0-9]+)(/?)$",
            Pattern.CASE_INSENSITIVE
    );

    public static class ParsedEpisodeUrl {
        public final String baseUrl;
        public final int episodeNumber;
        public final String urlSuffix;

        public ParsedEpisodeUrl(String baseUrl, int episodeNumber, String urlSuffix) {
            this.baseUrl = baseUrl != null ? baseUrl : "";
            this.episodeNumber = episodeNumber;
            this.urlSuffix = urlSuffix != null ? urlSuffix : "/";
        }
    }

    @NonNull
    public static ParsedEpisodeUrl parseEpisodeUrl(@Nullable String url) {
        if (url == null) {
            return new ParsedEpisodeUrl("", -1, "/");
        }
        try {
            String cleanUrl = url.trim();
            int qIndex = cleanUrl.indexOf('?');
            if (qIndex >= 0) cleanUrl = cleanUrl.substring(0, qIndex);
            int hIndex = cleanUrl.indexOf('#');
            if (hIndex >= 0) cleanUrl = cleanUrl.substring(0, hIndex);
            if (!cleanUrl.endsWith("/")) cleanUrl += "/";

            // 1. AnimeAV1: /media/slug/number
            Matcher av1Matcher = PATTERN_AV1.matcher(cleanUrl);
            if (av1Matcher.find()) {
                String baseUrl = av1Matcher.group(1);
                int episodeNumber = Integer.parseInt(av1Matcher.group(2));
                return new ParsedEpisodeUrl(baseUrl, episodeNumber, "/");
            }

            // 2. LatinoYT: /anime/slug-(capitulo|episodio)-number/
            Matcher latinoMatcher = PATTERN_LATINO.matcher(cleanUrl);
            if (latinoMatcher.find()) {
                String baseUrl = latinoMatcher.group(1);
                int episodeNumber = Integer.parseInt(latinoMatcher.group(2));
                String suffix = latinoMatcher.group(3).isEmpty() ? "/" : latinoMatcher.group(3);
                return new ParsedEpisodeUrl(baseUrl, episodeNumber, suffix);
            }

            // 3. AnimeV1: /ver/slug-number/
            Matcher v1Matcher = PATTERN_V1.matcher(cleanUrl);
            if (v1Matcher.find()) {
                String baseUrl = v1Matcher.group(1);
                int episodeNumber = Integer.parseInt(v1Matcher.group(2));
                String suffix = v1Matcher.group(3).isEmpty() ? "/" : v1Matcher.group(3);
                return new ParsedEpisodeUrl(baseUrl, episodeNumber, suffix);
            }

            // 4. Fallback JKAnime: /slug/number/
            String trimmed = cleanUrl.endsWith("/") ? cleanUrl.substring(0, cleanUrl.length() - 1) : cleanUrl;
            int lastSlash = trimmed.lastIndexOf('/');
            String epStr = trimmed.substring(lastSlash + 1);
            int episodeNumber = Integer.parseInt(epStr);
            String baseUrl = trimmed.substring(0, lastSlash + 1);
            return new ParsedEpisodeUrl(baseUrl, episodeNumber, "/");
        } catch (Exception e) {
            Log.e(TAG, "No se pudo parsear URL de episodio: " + url, e);
            return new ParsedEpisodeUrl("", -1, "/");
        }
    }

    public static String buildEpisodeUrl(@Nullable String baseUrl, int episodeNumber, @Nullable String urlSuffix) {
        String base = baseUrl != null ? baseUrl : "";
        String suffix = urlSuffix != null ? urlSuffix : "/";
        return base + episodeNumber + suffix;
    }

    public static boolean isAnimeV1Source(@Nullable AnimeItem animeItem) {
        if (animeItem == null) return false;
        String fuente = animeItem.getFuente() != null ? animeItem.getFuente().toLowerCase().trim() : "";
        if ("animev1".equals(fuente)) return true;
        String url = animeItem.getDetailUrl();
        return url != null && url.contains("animev1.com");
    }

    public static boolean isAnimeAV1Source(@Nullable AnimeItem animeItem) {
        if (animeItem == null) return false;
        String fuente = animeItem.getFuente() != null ? animeItem.getFuente().toLowerCase().trim() : "";
        if ("animeav1".equals(fuente)) return true;
        String url = animeItem.getDetailUrl();
        return url != null && url.contains("animeav1.com");
    }

    public static boolean isLatinoYTSource(@Nullable AnimeItem animeItem) {
        if (animeItem == null) return false;
        String fuente = animeItem.getFuente() != null ? animeItem.getFuente().toLowerCase().trim() : "";
        if ("latinoyt".equals(fuente)) return true;
        String url = animeItem.getDetailUrl();
        return url != null && url.toLowerCase().contains("latinoyt.com");
    }

    public static boolean shouldTryAnimeAv1BeforeJk(@Nullable String episodeUrl, @Nullable AnimeItem animeItem) {
        if (episodeUrl == null || episodeUrl.trim().isEmpty()) return false;
        String lowerUrl = episodeUrl.toLowerCase();

        boolean isJkEpisode = lowerUrl.contains("jkanime.net")
                || lowerUrl.contains("jkdesu.com")
                || lowerUrl.contains("jkdesa.com")
                || lowerUrl.contains("jkplayers.com")
                || lowerUrl.contains("playmudos.com");

        if (!isJkEpisode) return false;

        if (animeItem == null) return true;
        String fuente = animeItem.getFuente() != null ? animeItem.getFuente().toLowerCase().trim() : "";
        return fuente.isEmpty() || "jkanime".equals(fuente);
    }

    public static String getAnimeBaseUrl(@Nullable String url) {
        return WatchedManager.getAnimeBaseUrl(url);
    }

    public static String prepareEmbedUrlForAutoplay(@Nullable String url) {
        if (url == null || url.trim().isEmpty()) return url != null ? url : "";
        try {
            String lower = url.toLowerCase();
            if (lower.contains("latinoyt.com/new/play/one.php")) return url;
            if (lower.contains("uns.bio") || lower.contains("upnshare")) return url;
            boolean moonLike = lower.contains("filemoon") || lower.contains("moonplayer") || lower.contains("f75s");
            boolean isVoe = lower.contains("voe") || lower.contains("jamesbornmain");
            Uri uri = Uri.parse(url);
            Uri.Builder b = uri.buildUpon()
                    .appendQueryParameter("autoplay", "1")
                    .appendQueryParameter("playsinline", "1")
                    .appendQueryParameter("autostart", "1");
            if (!moonLike && !isVoe) b.appendQueryParameter("muted", "1");
            return b.build().toString();
        } catch (Exception e) {
            return url;
        }
    }

    public static Map<String, String> buildPlaybackHeaders(@Nullable String detailUrl, @Nullable String embedUrl) {
        Map<String, String> headers = new HashMap<>();
        headers.put("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
        headers.put("Accept-Language", "es-419,es;q=0.9,en;q=0.8");
        String referer = "https://jkanime.net/";
        String origin = "https://jkanime.net";
        try {
            if (detailUrl != null && !detailUrl.isEmpty()) {
                Uri detailUri = Uri.parse(detailUrl);
                String host = detailUri.getHost();
                String scheme = detailUri.getScheme() == null ? "https" : detailUri.getScheme();
                if (host != null && !host.isEmpty()) {
                    origin = scheme + "://" + host;
                    referer = origin + "/";
                }
            }
        } catch (Exception ignored) {}
        if (embedUrl != null) {
            String lower = embedUrl.toLowerCase();
            if (lower.contains("latinoyt.com") || lower.contains("burstcloud")) {
                referer = "https://latinoyt.com/";
                origin = "https://latinoyt.com";
            } else if (lower.contains("animev1.com")) {
                referer = "https://animev1.com/";
                origin = "https://animev1.com";
            }
        }
        headers.put("Referer", referer);
        headers.put("Origin", origin);
        return headers;
    }

    public static String getCurrentServerDirectUrl(@Nullable Server server, boolean isLatinoSource) {
        if (server == null) return null;
        String embedUrl = server.getEmbedUrl();
        if (embedUrl == null || embedUrl.isEmpty()) return null;
        try {
            String lower = embedUrl.toLowerCase();
            if (lower.contains(".m3u8") || lower.contains(".mp4") || lower.contains(".webm")) return embedUrl;
            if (!isLatinoSource && (lower.contains("jkanime") || lower.contains("jkplayers") || lower.contains("playmudos") || lower.contains("jkdesu"))) {
                return embedUrl;
            }
            return embedUrl;
        } catch (Exception e) {
            return embedUrl;
        }
    }

    @NonNull
    public static String normalizeAnimeDetailUrl(@Nullable String episodeUrl, @Nullable String parsedBaseUrl) {
        if (parsedBaseUrl != null && !parsedBaseUrl.isEmpty()) return parsedBaseUrl;
        if (episodeUrl == null || episodeUrl.isEmpty()) return "";

        String normalized = episodeUrl.trim();
        if (!normalized.endsWith("/")) normalized += "/";

        if (normalized.contains("latinoyt.com/anime/")) {
            Pattern p = Pattern.compile("(https?://[^/]+/anime/)([^/]+)/?", Pattern.CASE_INSENSITIVE);
            Matcher m = p.matcher(normalized);
            if (m.find()) {
                String slug = m.group(2).replaceAll("-capitulo-[0-9]+$", "").replaceAll("-episodio-[0-9]+$", "");
                return m.group(1) + slug + "/";
            }
        }

        if (normalized.contains("animev1.com/ver/")) {
            Pattern p = Pattern.compile("https?://animev1\\.com/ver/(.+)-(\\d+)/?$", Pattern.CASE_INSENSITIVE);
            Matcher m = p.matcher(normalized);
            if (m.find()) return "https://animev1.com/" + m.group(1) + "/";
        }

        try {
            String trimmed = normalized.endsWith("/") ? normalized.substring(0, normalized.length() - 1) : normalized;
            int lastSlash = trimmed.lastIndexOf('/');
            if (lastSlash > 0) {
                String tail = trimmed.substring(lastSlash + 1);
                if (tail.matches("\\d+")) return trimmed.substring(0, lastSlash + 1);
            }
        } catch (Exception ignored) {}

        return normalized;
    }
}
