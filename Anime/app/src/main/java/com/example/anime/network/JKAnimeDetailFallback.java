package com.example.anime.network;

import android.content.Context;
import com.example.anime.models.AnimeDetail;
import com.example.anime.models.AnimeItem;
import com.example.anime.utils.CanonicalAnimeUtil;
import com.example.anime.utils.LocalJsonCacheManager;
import java.io.IOException;
import java.net.URI;
import java.text.Normalizer;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Resolves a failed JKAnime detail to an actual AnimeAV1 catalog entry. */
public final class JKAnimeDetailFallback {
    private static final long LINK_TTL_MS = 7L * 24 * 60 * 60 * 1000;

    interface Backend {
        AnimeDetail jkDetail(String url) throws Exception;
        List<AnimeItem> searchAv1(String title) throws Exception;
        AnimeDetail av1Detail(String url) throws Exception;
    }

    public static final class Result {
        public final AnimeDetail detail;
        public final String url;
        public final String source;
        private final AnimeItem matched;

        private Result(AnimeDetail detail, String url, String source, AnimeItem matched) {
            this.detail = detail;
            this.url = url;
            this.source = source;
            this.matched = matched;
        }
    }

    private JKAnimeDetailFallback() { }

    public static boolean isJkUrl(String url) {
        try {
            URI uri = URI.create(url);
            return ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                    && ("jkanime.net".equalsIgnoreCase(uri.getHost()) || "www.jkanime.net".equalsIgnoreCase(uri.getHost()));
        } catch (RuntimeException invalid) { return false; }
    }

    public static Result load(String url, String title) throws Exception {
        return load(url, title, new Backend() {
            public AnimeDetail jkDetail(String link) throws Exception { return JKAnimeScraper.getAnimeDetail(link); }
            public List<AnimeItem> searchAv1(String query) throws Exception { return AnimeAV1Scraper.searchAnime(query); }
            public AnimeDetail av1Detail(String link) throws Exception { return AnimeAV1Scraper.getAnimeDetail(link); }
        });
    }

    static Result load(String url, String title, Backend backend) throws Exception {
        if (!isJkUrl(url)) throw new IOException("URL de JKAnime inválida");
        Exception primaryError;
        try {
            AnimeDetail detail = backend.jkDetail(url);
            if (usable(detail)) return new Result(detail, url, "jkanime", null);
            primaryError = new IOException("JKAnime no devolvió episodios válidos");
        } catch (Exception error) { primaryError = error; }

        Set<String> queries = new LinkedHashSet<>();
        if (title != null && !title.trim().isEmpty()) queries.add(CanonicalAnimeUtil.normalizeAnimeTitle(title));
        String slugTitle = CanonicalAnimeUtil.extractSlugFromUrl(url).replace('-', ' ').trim();
        if (!slugTitle.isEmpty()) queries.add(slugTitle);
        try {
            for (String query : queries) {
                AnimeItem match = find(url, title, backend.searchAv1(query));
                if (match == null) continue;
                AnimeDetail detail = backend.av1Detail(match.getDetailUrl());
                if (!usable(detail)) throw new IOException("AnimeAV1 no devolvió episodios válidos");
                return new Result(detail, match.getDetailUrl(), "animeav1", match);
            }
        } catch (Exception fallbackError) {
            IOException failure = new IOException("No se pudo cargar el detalle en JKAnime ni AnimeAV1", fallbackError);
            failure.addSuppressed(primaryError);
            throw failure;
        }
        throw new IOException("JKAnime falló y no se encontró una coincidencia segura en AnimeAV1", primaryError);
    }

    private static boolean usable(AnimeDetail detail) {
        return detail != null && detail.getTitle() != null && !detail.getTitle().trim().isEmpty()
                && detail.getTotalEpisodes() > 0;
    }

    static AnimeItem find(String originalUrl, String title, List<AnimeItem> candidates) {
        AnimeItem found = null;
        if (candidates == null) return null;
        for (AnimeItem item : candidates) {
            if (!matches(originalUrl, title, item)) continue;
            if (found != null && !found.getDetailUrl().replaceAll("/+$", "")
                    .equalsIgnoreCase(item.getDetailUrl().replaceAll("/+$", ""))) return null;
            found = item;
        }
        return found;
    }

    static boolean matches(String originalUrl, String title, AnimeItem candidate) {
        if (!isJkUrl(originalUrl) || candidate == null || !AnimeAV1ScheduleIdentity.isSeriesUrl(candidate.getDetailUrl())) return false;
        String wanted = normalize(title);
        String actual = normalize(candidate.getTitulo());
        if (!wanted.isEmpty() && wanted.equals(actual)) return true;
        String slug = CanonicalAnimeUtil.extractSlugFromUrl(originalUrl);
        return !slug.isEmpty() && slug.equalsIgnoreCase(CanonicalAnimeUtil.extractSlugFromUrl(candidate.getDetailUrl()));
    }

    private static String normalize(String title) {
        String clean = CanonicalAnimeUtil.normalizeAnimeTitle(title).toLowerCase(Locale.ROOT);
        clean = Normalizer.normalize(clean, Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                .replaceAll("(\\d+)(?:st|nd|rd|th)\\s+season", "season $1")
                .replaceAll("(?:season|temporada)\\s*(\\d+)", "s$1")
                .replaceAll("(?:part|parte)\\s*(\\d+)", "p$1");
        return clean.replaceAll("[^\\p{L}\\p{N}]", "");
    }

    private static String key(String url) {
        return "detail_av1_fallback_" + com.example.anime.WatchedManager.getAnimeBaseUrl(url).toLowerCase(Locale.ROOT);
    }

    /** Call on the detail worker before reading the resolved source's own detail cache. */
    public static AnimeItem cached(Context context, String url, String title) {
        if (!isJkUrl(url)) return null;
        AnimeItem item = LocalJsonCacheManager.getInstance(context).get(key(url), AnimeItem.class);
        return matches(url, title, item) ? item : null;
    }

    /** Remember only links whose detail has actually loaded, without rewriting user favorites. */
    public static void remember(Context context, String originalUrl, Result result) {
        if (result.matched != null && "animeav1".equals(result.source)) {
            LocalJsonCacheManager.getInstance(context).put(key(originalUrl), result.matched, LINK_TTL_MS);
        }
    }
}
