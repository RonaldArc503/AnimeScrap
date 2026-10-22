package com.example.anime.utils;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.Locale;
import okhttp3.HttpUrl;

/** Signed artwork is a short-lived download address, not a permanent image identifier. */
public final class ArtworkUrls {
    private static final DateTimeFormatter SIGNED_DATE = DateTimeFormatter
            .ofPattern("uuuuMMdd'T'HHmmss'Z'", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);
    private static final long REFRESH_MARGIN_MS = 30_000L;

    private ArtworkUrls() { }

    public static boolean isTemporary(String value) {
        HttpUrl url = parse(value);
        return url != null && signedPrefix(url) != null;
    }

    public static boolean isUsable(String value) {
        return isUsable(value, System.currentTimeMillis());
    }

    public static boolean isUsable(String value, long nowMs) {
        HttpUrl url = parse(value);
        if (url == null) return false;
        String prefix = signedPrefix(url);
        if (prefix == null) return true;
        try {
            long start = LocalDateTime.parse(parameter(url, prefix + "Date"), SIGNED_DATE)
                    .toInstant(ZoneOffset.UTC).toEpochMilli();
            long seconds = Long.parseLong(parameter(url, prefix + "Expires"));
            if (seconds <= 0L) return false;
            long expiry = Math.addExact(start, Math.multiplyExact(seconds, 1000L));
            return nowMs < expiry - REFRESH_MARGIN_MS;
        } catch (RuntimeException malformedSignature) {
            return false;
        }
    }

    /** Keep the exact Kitsu entry, including its season, when replacing a signed URL. */
    public static String kitsuAnimeId(String value) {
        HttpUrl url = parse(value);
        if (url == null) return "";
        String host = url.host();
        if (!(host.equals("kitsu.app") || host.endsWith(".kitsu.app")
                || host.equals("kitsu.io") || host.endsWith(".kitsu.io")
                || host.equals("kitsu-production-media.s3.us-west-002.backblazeb2.com"))) return "";
        java.util.List<String> path = url.pathSegments();
        for (int i = 0; i + 2 < path.size(); i++) {
            if (path.get(i).equals("anime") && path.get(i + 1).matches("[0-9]+")
                    && path.get(i + 2).equals("poster_image")) return path.get(i + 1);
        }
        return "";
    }

    public static String permanentOrEmpty(String value) {
        return isUsable(value) && !isTemporary(value) ? value.trim() : "";
    }

    public static String firstUsable(String... values) {
        for (String value : values) if (isUsable(value)) return value.trim();
        return "";
    }

    /** Small source covers are a temporary fallback, not completed catalog artwork. */
    public static boolean isProviderThumbnail(String value) {
        HttpUrl url = parse(value);
        return url != null && (url.host().equals("cdn.animeav1.com") || url.host().equals("animeav1.com"))
                && url.encodedPath().startsWith("/covers/");
    }

    public static boolean needsPermanentReplacement(String existing, String incoming) {
        return permanentOrEmpty(existing).isEmpty() && !permanentOrEmpty(incoming).isEmpty();
    }

    private static String signedPrefix(HttpUrl url) {
        for (String name : url.queryParameterNames()) {
            if (name.regionMatches(true, 0, "X-Amz-", 0, 6)) return "X-Amz-";
            if (name.regionMatches(true, 0, "X-Goog-", 0, 7)) return "X-Goog-";
        }
        return null;
    }

    private static String parameter(HttpUrl url, String key) {
        for (String name : url.queryParameterNames()) {
            if (key.equalsIgnoreCase(name)) return url.queryParameter(name);
        }
        return null;
    }

    private static HttpUrl parse(String value) {
        return value == null ? null : HttpUrl.parse(value.trim());
    }
}
