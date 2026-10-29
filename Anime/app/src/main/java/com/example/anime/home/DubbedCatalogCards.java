package com.example.anime.home;

import java.net.URI;
import java.util.Locale;

/** Accept only existing provider detail routes, never a canonical title transformed into a URL. */
public final class DubbedCatalogCards {
    private DubbedCatalogCards() { }

    public static String safeDetailUrl(String input) {
        if (input == null) return "";
        try {
            URI url = URI.create(input.trim());
            if (!"https".equals(url.getScheme()) || url.getUserInfo() != null || url.getPort() != -1
                    || url.getQuery() != null || url.getFragment() != null) return "";
            String host = url.getHost();
            String path = url.getPath();
            if (("animeav1.com".equals(host) && path.matches("/media/[a-zA-Z0-9_-]+/?"))
                    || ("jkanime.net".equals(host) && path.matches("/[a-zA-Z0-9_-]+/?"))) return input.trim();
        } catch (IllegalArgumentException ignored) { }
        return "";
    }

    static String legacyUrl(String slug, String source) {
        if (slug == null || source == null || slug.startsWith("canon_") || !slug.matches("[a-z0-9]+(?:-[a-z0-9]+)*")) return "";
        switch (source.toLowerCase(Locale.ROOT)) {
            case "animeav1": return "https://animeav1.com/media/" + slug;
            // The old canonical slug removes '-latino'. JK's dubbed route cannot be inferred safely.
            default: return "";
        }
    }

    static String sourceFor(String url) { return url.contains("://jkanime.net/") ? "jkanime" : "animeav1"; }
}
