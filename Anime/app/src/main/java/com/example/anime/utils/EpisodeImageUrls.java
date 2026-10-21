package com.example.anime.utils;

import java.net.URI;

/** Normalizes only fetchable image URLs before persisting them locally or remotely. */
public final class EpisodeImageUrls {
    private EpisodeImageUrls() {}

    public static String normalize(String value, String pageUrl) {
        if (value == null) return "";
        String url = value.trim();
        if (url.isEmpty() || "null".equalsIgnoreCase(url)
                || "undefined".equalsIgnoreCase(url)) return "";
        if (url.startsWith("//")) url = "https:" + url;
        try {
            URI parsed = new URI(url);
            if (!parsed.isAbsolute()) {
                if (pageUrl == null || pageUrl.isEmpty()) return "";
                url = new URI(pageUrl).resolve(parsed).toString();
                parsed = new URI(url);
            }
            String scheme = parsed.getScheme();
            return ("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme))
                    && parsed.getHost() != null ? url : "";
        } catch (Exception ignored) {
            return "";
        }
    }
}
