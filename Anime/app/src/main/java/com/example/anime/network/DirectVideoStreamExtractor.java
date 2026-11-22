package com.example.anime.network;

import android.util.Log;

import androidx.annotation.Nullable;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Extractor modular de enlaces de streaming de video directo (HLS .m3u8, MP4, etc.)
 * a partir de incrustaciones de servidores como Filemoon, Mp4Upload, StreamWish, VOE, Pixeldrain, etc.
 * Desacoplado de JKAnimeScraper para modularizar la capa de red y reproductores.
 */
public final class DirectVideoStreamExtractor {

    private static final String TAG = "DirectVideoExtractor";
    private static final String BASE_URL = "https://jkanime.net/";
    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36";
    private static final int TIMEOUT_MS = 5000;

    public static final Pattern PATTERN_M3U8_URL = Pattern.compile("((?:https?:)?//[^\"'\\s\\\\]+\\.m3u8[^\"'\\s\\\\]*)", Pattern.CASE_INSENSITIVE);
    public static final Pattern PATTERN_MP4_URL = Pattern.compile("(https?://[^\"'\\s\\\\]+\\.mp4[^\"'\\s\\\\]*)", Pattern.CASE_INSENSITIVE);
    public static final Pattern PATTERN_JS_MEDIA = Pattern.compile("(?:file|src|source|video_url)\\s*[=:]\\s*['\"]([^'\"]+\\.(?:m3u8|mp4|webm)[^'\"]*)['\"]", Pattern.CASE_INSENSITIVE);
    public static final Pattern PATTERN_FM_1 = Pattern.compile("sources:\\s*\\[\\{\\s*file:\\s*['\"]([^'\"]+)['\"]", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    public static final Pattern PATTERN_FM_2 = Pattern.compile("\"src\"\\s*:\\s*['\"]([^'\"]+(?:\\.m3u8|\\.mp4)[^'\"]*)['\"]", Pattern.CASE_INSENSITIVE);
    public static final Pattern PATTERN_FM_3 = Pattern.compile("file\\s*:\\s*['\"]([^'\"]+(?:\\.m3u8|\\.mp4)[^'\"]*)['\"]", Pattern.CASE_INSENSITIVE);
    public static final Pattern PATTERN_SW_VIDEO = Pattern.compile("video_url\\s*=\\s*['\"]([^'\"]+)['\"]", Pattern.CASE_INSENSITIVE);
    public static final Pattern PATTERN_VOE_VIDEO = Pattern.compile("sources?:\\s*\\[\\{src:\\s*['\"]([^'\"]+)['\"]", Pattern.CASE_INSENSITIVE);
    public static final Pattern PATTERN_PIXELDRAIN_ID = Pattern.compile("pixeldrain\\.com/u/([A-Za-z0-9]+)", Pattern.CASE_INSENSITIVE);

    private DirectVideoStreamExtractor() {
        // Utility class
    }

    @Nullable
    public static String extractDirectVideoUrl(@Nullable String embedUrl) {
        try {
            if (CancelableNetworkTask.isCancellationRequested()) return null;
            if (embedUrl != null) {
                String lower = embedUrl.toLowerCase();
                if ((lower.contains("filemoon") || lower.contains("moonplayer")) &&
                        (lower.contains("/d/") || lower.contains("/e/"))) {
                    try {
                        String directFromFileMoon = FileMoonVideoExtractor.extractVideoUrl(embedUrl);
                        if (directFromFileMoon != null && !directFromFileMoon.isEmpty()) {
                            String normalized = toPlayableVideoUrl(directFromFileMoon);
                            if (normalized != null) {
                                Log.d(TAG, "✓ Direct URL from FileMoonVideoExtractor: " + normalized);
                                return normalized;
                            }
                        }
                    } catch (Exception fmEx) {
                        if (CancelableNetworkTask.isCancellationRequested()) return null;
                        Log.w(TAG, "FileMoon dedicated extraction failed: " + fmEx.getMessage());
                    }
                }

                if (lower.contains("mp4upload")) {
                    try {
                        String ref = (lower.contains("animeav1") || (embedUrl != null && embedUrl.contains("animeav1")))
                                ? "https://animeav1.com/"
                                : "https://jkanime.net/";
                        String directUrl = Mp4UploadVideoExtractor.extractVideoUrl(embedUrl, ref);
                        if (directUrl != null && !directUrl.isEmpty()) {
                            String normalized = toPlayableVideoUrl(directUrl);
                            if (normalized != null) {
                                Log.d(TAG, "✓ Direct URL from Mp4UploadVideoExtractor: " + normalized);
                                return normalized;
                            }
                        }
                    } catch (Exception mpEx) {
                        if (CancelableNetworkTask.isCancellationRequested()) return null;
                        Log.w(TAG, "Mp4Upload dedicated extraction failed: " + mpEx.getMessage());
                    }
                }

                // Si la URL ya es un manifiesto HLS directo, retornarla sin scraping
                if (lower.contains("m3u8") || lower.contains("zilla-networks") || lower.contains("player.zilla")) {
                    String normalized = toPlayableVideoUrl(embedUrl);
                    if (normalized != null) {
                        Log.d(TAG, "✓ Direct HLS URL: " + normalized);
                        return normalized;
                    }
                }
            }

            Log.d(TAG, "Extrayendo video directo de: " + embedUrl);

            Document doc = HumanRequestExecutor.getDocument(embedUrl, () ->
                    HumanRequestExecutor.buildConnection(embedUrl, USER_AGENT, TIMEOUT_MS, BASE_URL)
                            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                            .header("Accept-Language", "es-ES,es;q=0.9,en;q=0.8")
                            .header("Origin", (embedUrl != null && (embedUrl.contains("animeav1") || embedUrl.contains("uns.bio") || embedUrl.contains("zilla"))) ? "https://animeav1.com" : "https://jkanime.net")
                            .timeout(TIMEOUT_MS)
                            .ignoreContentType(true));

            String html = doc.html();

            // PATRÓN 1: .m3u8
            Matcher matcher = PATTERN_M3U8_URL.matcher(html);
            if (matcher.find()) {
                String playable = toPlayableVideoUrl(matcher.group(1));
                if (playable != null) return playable;
            }

            // PATRÓN 2: .mp4
            matcher = PATTERN_MP4_URL.matcher(html);
            if (matcher.find()) {
                String playable = toPlayableVideoUrl(matcher.group(1));
                if (playable != null) return playable;
            }

            // PATRÓN 3: objetos JS
            matcher = PATTERN_JS_MEDIA.matcher(html);
            if (matcher.find()) {
                String playable = toPlayableVideoUrl(matcher.group(1));
                if (playable != null) return playable;
            }

            // PATRÓN 4: FileMoon específico
            if (embedUrl != null && (embedUrl.contains("filemoon") || embedUrl.contains("moonplayer"))) {
                Elements iframes = doc.select("iframe[src]");
                for (Element iframe : iframes) {
                    String src = iframe.attr("src");
                    if (src.contains("filemoon") || src.contains("moonplayer") || src.contains("embed")) {
                        String result = extractDirectVideoUrl(src);
                        if (result != null) return result;
                    }
                }

                matcher = PATTERN_FM_1.matcher(html);
                if (matcher.find()) {
                    String playable = toPlayableVideoUrl(matcher.group(1));
                    if (playable != null) return playable;
                }

                matcher = PATTERN_FM_2.matcher(html);
                if (matcher.find()) {
                    String url = matcher.group(1);
                    String playable = toPlayableVideoUrl(url);
                    if (playable != null) return playable;
                }

                matcher = PATTERN_FM_3.matcher(html);
                if (matcher.find()) {
                    String playable = toPlayableVideoUrl(matcher.group(1));
                    if (playable != null) return playable;
                }
            }

            // PATRÓN 5: StreamWish/StreamTape
            if (embedUrl != null && (embedUrl.contains("streamwish") || embedUrl.contains("streamtape") ||
                    embedUrl.contains("strtape") || embedUrl.contains("sfastwish"))) {
                matcher = PATTERN_SW_VIDEO.matcher(html);
                if (matcher.find()) {
                    String playable = toPlayableVideoUrl(matcher.group(1));
                    if (playable != null) return playable;
                }
            }

            // PATRÓN 6: VOE
            if (embedUrl != null && embedUrl.contains("voe")) {
                matcher = PATTERN_VOE_VIDEO.matcher(html);
                if (matcher.find()) {
                    String playable = toPlayableVideoUrl(matcher.group(1));
                    if (playable != null) return playable;
                }
            }

            // PATRÓN 7: atributos data-*
            Elements dataEls = doc.select("[data-src], [data-url], [data-video], [data-file]");
            for (Element el : dataEls) {
                String src = el.attr("data-src");
                if (src.isEmpty()) src = el.attr("data-url");
                if (src.isEmpty()) src = el.attr("data-video");
                if (src.isEmpty()) src = el.attr("data-file");
                if (!src.isEmpty()) {
                    String playable = toPlayableVideoUrl(src);
                    if (playable != null) return playable;
                }
            }

            // PATRÓN 8: meta tags
            Elements metas = doc.select("meta[property='og:video'], meta[name='twitter:player']");
            for (Element meta : metas) {
                String content = meta.attr("content");
                if (!content.isEmpty()) {
                    String playable = toPlayableVideoUrl(content);
                    if (playable != null) return playable;
                }
            }

        } catch (Exception e) {
            Log.e(TAG, "Error extrayendo URL directa de " + embedUrl, e);
        }
        return null;
    }

    @Nullable
    public static String toPlayableVideoUrl(@Nullable String rawUrl) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) return null;
        String normalized = normalizeUrl(cleanUrl(rawUrl));
        String lower = normalized.toLowerCase();

        // Convert Pixeldrain share/embed URL to direct API endpoint.
        if (lower.contains("pixeldrain.com/u/")) {
            String fileId = extractPixeldrainFileId(normalized);
            if (fileId != null && !fileId.isEmpty()) {
                return "https://pixeldrain.com/api/file/" + fileId;
            }
        }

        // Pixeldrain direct endpoint (no file extension but serves media bytes)
        if (lower.contains("pixeldrain.com/api/file/")) {
            return normalized;
        }

        String base = lower;
        int q = base.indexOf('?');
        if (q >= 0) base = base.substring(0, q);
        int h = base.indexOf('#');
        if (h >= 0) base = base.substring(0, h);

        if (base.endsWith(".css") || base.endsWith(".js") || base.endsWith(".json") ||
                base.endsWith(".png") || base.endsWith(".jpg") || base.endsWith(".jpeg") ||
                base.endsWith(".gif") || base.endsWith(".svg") || base.endsWith(".ico") ||
                base.endsWith(".woff") || base.endsWith(".woff2") || base.endsWith(".ttf") ||
                base.endsWith(".otf") || base.endsWith(".vtt") || base.endsWith(".srt")) {
            return null;
        }

        if (base.matches(".*\\.(m3u8|mp4|webm|mkv|mpd)$") ||
                lower.contains("master.m3u8") || lower.contains("index.m3u8") || lower.contains("/hls/") || lower.contains("/m3u8/")) {
            return normalized;
        }

        return null;
    }

    @Nullable
    public static String extractPixeldrainFileId(@Nullable String url) {
        if (url == null || url.trim().isEmpty()) return null;
        Matcher matcher = PATTERN_PIXELDRAIN_ID.matcher(url);
        if (matcher.find()) {
            return matcher.group(1);
        }
        return null;
    }

    public static String cleanUrl(String url) {
        if (url == null) return "";
        return url.replace("\\", "")
                .replace("&amp;", "&")
                .replace("amp;", "")
                .replace("&#x2F;", "/")
                .replace("&#47;", "/")
                .replace("&#x3D;", "=")
                .replace("&#61;", "=")
                .replace("&#x3A;", ":")
                .replace("&#58;", ":")
                .replace("&quot;", "\"")
                .replace("&#34;", "\"")
                .replace("&apos;", "'")
                .replace("&#39;", "'")
                .trim();
    }

    public static String normalizeUrl(String url) {
        if (url == null || url.isEmpty()) return "";
        url = url.trim();
        if (url.startsWith("//")) return "https:" + url;
        if (!url.startsWith("http")) return "https://" + url;
        return url;
    }
}
