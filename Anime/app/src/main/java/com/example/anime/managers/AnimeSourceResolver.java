package com.example.anime.managers;

import androidx.annotation.Nullable;

import com.example.anime.models.AnimeItem;
import com.example.anime.network.AnimeAV1Scraper;
import com.example.anime.network.JKAnimeScraper;
import com.example.anime.network.JikanApiClient;
import com.example.anime.utils.CanonicalAnimeUtil;
import com.example.anime.utils.SearchFuzzyMatcher;
import com.example.anime.utils.SourceResolutionCache;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Resuelve animes por titulo priorizando AnimeAV1 y usando JKAnime como fallback.
 */
public class AnimeSourceResolver {

    private static final int SOURCE_SEARCH_RESULT_LIMIT = 8;
    private static final SourceResolutionCache<AnimeItem> queryCache = new SourceResolutionCache<>();

    public List<AnimeItem> resolvePreferAnimeAV1(List<String> titles, int limit) {
        return resolvePreferAnimeAV1(titles, limit, items -> { });
    }

    public List<AnimeItem> resolvePreferAnimeAV1(List<String> titles, int limit,
            java.util.function.Consumer<List<AnimeItem>> partial) {
        List<AnimeItem> resolved = new ArrayList<>();
        if (titles == null || titles.isEmpty() || limit <= 0) return resolved;

        Set<String> seen = new HashSet<>();

        for (String title : titles) {
            if (Thread.currentThread().isInterrupted()) throw new java.util.concurrent.CancellationException();
            if (resolved.size() >= limit) break;
            AnimeItem item = resolvePreferAnimeAV1(title);
            if (item == null) continue;

            String dedupe = dedupeKey(item);
            if (dedupe.isEmpty() || seen.contains(dedupe)) continue;

            seen.add(dedupe);
            resolved.add(item);
            if (resolved.size() % 4 == 0) partial.accept(new ArrayList<>(resolved));
        }

        return resolved;
    }

    @Nullable
    public AnimeItem resolvePreferAnimeAV1(String title) {
        String query = title != null ? title.trim() : "";
        if (query.isEmpty()) return null;

        String cacheKey = "pref_" + normalize(query);
        SourceResolutionCache.Entry<AnimeItem> entry = queryCache.get(cacheKey);
        if (entry != null) {
            return entry.value == null ? null : cloneItem(entry.value);
        }

        AnimeItem fromAv1 = resolveAnimeAV1Only(title);
        if (fromAv1 != null) {
            queryCache.put(cacheKey, cloneItem(fromAv1), true);
            return fromAv1;
        }

        AnimeItem fromJk = findBestMatch(query, searchSafelyJk(query), "jkanime");
        if (fromJk != null) {
            queryCache.put(cacheKey, cloneItem(fromJk), false);
            return fromJk;
        }

        queryCache.put(cacheKey, null, false);
        return null;
    }

    @Nullable
    public AnimeItem resolveJKAnimeOnly(String title) {
        String query = title != null ? title.trim() : "";
        return query.isEmpty() ? null : findBestMatch(query, searchSafelyJk(query), "jkanime");
    }

    /**
     * Resuelve un anime exclusivamente contra AnimeAV1 con heurísticas de búsqueda flexibles
     * y sin fallback a JKAnime.
     */
    @Nullable
    public AnimeItem resolveAnimeAV1Only(String title) {
        return resolveAnimeAV1Only(title, false);
    }

    /** A new playback may recheck a temporary search failure without discarding valid matches. */
    @Nullable
    public AnimeItem resolveAnimeAV1Only(String title, boolean retryTransient) {
        String query = title != null ? title.trim() : "";
        if (query.isEmpty()) return null;

        String cacheKey = "av1_" + normalize(query);
        if (retryTransient) queryCache.removeTransient(cacheKey);
        SourceResolutionCache.Entry<AnimeItem> entry = queryCache.get(cacheKey);
        if (entry != null) {
            return entry.value == null ? null : cloneItem(entry.value);
        }

        List<String> queriesToTry = new ArrayList<>();
        queriesToTry.add(query);

        // 1. Quitar notas entre paréntesis como "(2024)", "(TV)", "(Audio Latino)", etc.
        String noParens = query.replaceAll("\\s*\\([^)]*\\)", "").trim();
        if (!noParens.isEmpty() && !queriesToTry.contains(noParens)) {
            queriesToTry.add(noParens);
        }

        // 2. Probar prefijo antes de ':' o '-' si es lo suficientemente representativo
        if (query.contains(":")) {
            String prefix = query.substring(0, query.indexOf(':')).trim();
            if (prefix.length() >= 3 && !queriesToTry.contains(prefix)) {
                queriesToTry.add(prefix);
            }
        }
        if (query.contains("-")) {
            String prefix = query.substring(0, query.indexOf('-')).trim();
            if (prefix.length() >= 3 && !queriesToTry.contains(prefix)) {
                queriesToTry.add(prefix);
            }
        }

        AnimeItem matched = null;
        for (String q : queriesToTry) {
            List<AnimeItem> av1Results = searchSafelyAv1(q);
            matched = findBestMatch(query, av1Results, "animeav1");
            if (matched == null && !q.equalsIgnoreCase(query)) {
                matched = findBestMatch(q, av1Results, "animeav1");
            }
            if (matched != null) break;
        }

        // 3. Si no hubo match, consultar aliases en AniList (Romaji vs English vs Sinónimos)
        if (matched == null) {
            try {
                com.example.anime.network.AniListApiClient.TitleAliases aliases =
                        com.example.anime.network.AniListApiClient.fetchTitleAliases(query);
                if (aliases != null) {
                    List<String> altTitles = aliases.getAllTitles();
                    for (String alt : altTitles) {
                        if (alt == null || alt.trim().isEmpty() || queriesToTry.contains(alt)) continue;
                        queriesToTry.add(alt);
                        List<AnimeItem> av1Results = searchSafelyAv1(alt);
                        matched = findBestMatch(alt, av1Results, "animeav1");
                        if (matched == null) {
                            matched = findBestMatch(query, av1Results, "animeav1");
                        }
                        if (matched != null) break;
                    }
                }
            } catch (Exception e) {
                android.util.Log.w("AnimeSourceResolver", "Error resolving aliases from AniList: " + e.getMessage());
            }
        }

        if (matched != null && "animeav1".equalsIgnoreCase(matched.getFuente())
                && matched.getDetailUrl() != null && matched.getDetailUrl().contains("animeav1.com")) {
            queryCache.put(cacheKey, cloneItem(matched), true);
            return matched;
        }

        queryCache.put(cacheKey, null, false);
        return null;
    }

    @Nullable
    public AnimeItem resolveAniListToAnimeAV1(com.example.anime.network.AniListApiClient.AniListMedia media) {
        if (media == null) return null;

        List<String> queriesToTry = new ArrayList<>();
        if (media.titleRomaji != null && !media.titleRomaji.trim().isEmpty()) {
            queriesToTry.add(media.titleRomaji.trim());
        }
        if (media.titleEnglish != null && !media.titleEnglish.trim().isEmpty() && !queriesToTry.contains(media.titleEnglish.trim())) {
            queriesToTry.add(media.titleEnglish.trim());
        }

        String preferred = media.getPreferredTitle();
        if (preferred.contains(":")) {
            String prefix = preferred.substring(0, preferred.indexOf(':')).trim();
            if (prefix.length() >= 3 && !queriesToTry.contains(prefix)) queriesToTry.add(prefix);
        }
        if (preferred.contains("-")) {
            String prefix = preferred.substring(0, preferred.indexOf('-')).trim();
            if (prefix.length() >= 3 && !queriesToTry.contains(prefix)) queriesToTry.add(prefix);
        }

        AnimeItem matched = null;
        for (String q : queriesToTry) {
            List<AnimeItem> av1Results = searchSafelyAv1(q);
            matched = com.example.anime.home.CarouselMetadataIdentity.unique(av1Results,
                    java.util.Arrays.asList(media.titleRomaji, media.titleEnglish), "animeav1");
            if (matched != null) break;
        }

        if (matched == null) {
            for (String q : queriesToTry) {
                List<AnimeItem> jkResults = searchSafelyJk(q);
                matched = com.example.anime.home.CarouselMetadataIdentity.unique(jkResults,
                        java.util.Arrays.asList(media.titleRomaji, media.titleEnglish), "jkanime");
                if (matched != null) break;
            }
        }

        if (matched == null) return null;

        AnimeItem item = cloneItem(matched);
        if (item == null) return null;

        if (!com.example.anime.home.CarouselMetadataIdentity.enrich(item,
                java.util.Arrays.asList(media.titleRomaji, media.titleEnglish), "anilist:" + media.id,
                media.getBestCarouselImage(), media.bannerImage, media.synopsis)) return null;

        return item;
    }

    @Nullable
    public AnimeItem resolveJikanToAnimeAV1(JikanApiClient.JikanSeasonAnime jikan) {
        if (jikan == null) return null;

        List<String> queriesToTry = new ArrayList<>();
        if (jikan.title != null && !jikan.title.trim().isEmpty()) {
            queriesToTry.add(jikan.title.trim());
        }
        if (jikan.titleEnglish != null && !jikan.titleEnglish.trim().isEmpty() && !queriesToTry.contains(jikan.titleEnglish.trim())) {
            queriesToTry.add(jikan.titleEnglish.trim());
        }
        if (jikan.allTitles != null) {
            for (String alt : jikan.allTitles) {
                if (alt != null && !alt.trim().isEmpty() && !queriesToTry.contains(alt.trim())) {
                    queriesToTry.add(alt.trim());
                }
            }
        }

        // Si el título tiene ':' o '-', extraer el prefijo para búsqueda más flexible en AnimeAV1
        if (jikan.title != null) {
            if (jikan.title.contains(":")) {
                String prefix = jikan.title.substring(0, jikan.title.indexOf(':')).trim();
                if (prefix.length() >= 3 && !queriesToTry.contains(prefix)) {
                    queriesToTry.add(prefix);
                }
            }
            if (jikan.title.contains("-")) {
                String prefix = jikan.title.substring(0, jikan.title.indexOf('-')).trim();
                if (prefix.length() >= 3 && !queriesToTry.contains(prefix)) {
                    queriesToTry.add(prefix);
                }
            }
        }

        AnimeItem matched = null;
        for (String q : queriesToTry) {
            List<AnimeItem> av1Results = searchSafelyAv1(q);
            matched = findBestMatch(jikan.title, av1Results, "animeav1");
            if (matched == null && jikan.titleEnglish != null && !jikan.titleEnglish.isEmpty()) {
                matched = findBestMatch(jikan.titleEnglish, av1Results, "animeav1");
            }
            if (matched != null) break;
        }

        if (matched == null) {
            return null;
        }

        AnimeItem item = cloneItem(matched);
        if (item == null) return null;

        // Priorizar arte oficial en Ultra HD desde AniList GraphQL (1000x1500 / 1080p)
        com.example.anime.network.AniListApiClient.Artwork art =
                com.example.anime.network.AniListApiClient.fetchArtwork(jikan.malId, jikan.title);
        if (art != null && !art.getBestCarouselImage().isEmpty()) {
            item.setImagenUrl(art.getBestCarouselImage());
        } else {
            // Metadatos y calidad de Jikan (fallback)
            String jikanImg = jikan.getBestImageUrl();
            if (jikanImg != null && !jikanImg.trim().isEmpty()) {
                item.setImagenUrl(jikanImg.trim());
            } else if (matched.getImagenUrl() != null && !matched.getImagenUrl().trim().isEmpty()) {
                item.setImagenUrl(matched.getImagenUrl().trim());
            }
        }

        // Sanitizar: nunca usar URLs de dominios muertos (pandrama.online o animev1.com)
        if (item.getImagenUrl() != null && (item.getImagenUrl().contains("pandrama.online") || item.getImagenUrl().contains("animev1.com"))) {
            if (matched.getImagenUrl() != null && !matched.getImagenUrl().contains("pandrama.online") && !matched.getImagenUrl().contains("animev1.com")) {
                item.setImagenUrl(matched.getImagenUrl().trim());
            } else {
                item.setImagenUrl("");
            }
        }
        if (jikan.synopsis != null && !jikan.synopsis.trim().isEmpty()) {
            item.setSinopsis(jikan.synopsis.trim());
        }
        if (jikan.title != null && !jikan.title.trim().isEmpty()) {
            item.setTitulo(jikan.title.trim());
        }

        // Badge: "★ 8.7 • ACCIÓN" o primer género
        StringBuilder badge = new StringBuilder();
        if (jikan.score > 0) {
            badge.append(String.format(Locale.US, "★ %.1f", jikan.score));
        }
        if (jikan.genres != null && !jikan.genres.isEmpty()) {
            if (badge.length() > 0) badge.append(" • ");
            badge.append(jikan.genres.get(0).toUpperCase(Locale.ROOT));
            if (jikan.genres.size() > 1 && badge.length() < 22) {
                badge.append(" / ").append(jikan.genres.get(1).toUpperCase(Locale.ROOT));
            }
        }
        if (badge.length() > 0) {
            item.setEpisodio(badge.toString());
        }

        item.setAnime(true);
        item.setFuente("animeav1");
        return item;
    }

    private List<AnimeItem> searchSafelyAv1(String query) {
        try {
            List<AnimeItem> list = AnimeAV1Scraper.searchAnime(query);
            if (list == null) return Collections.emptyList();
            return list.subList(0, Math.min(SOURCE_SEARCH_RESULT_LIMIT, list.size()));
        } catch (Exception ignored) {
            return Collections.emptyList();
        }
    }

    private List<AnimeItem> searchSafelyJk(String query) {
        try {
            List<AnimeItem> list = JKAnimeScraper.searchAnime(query);
            if (list == null) return Collections.emptyList();
            return list.subList(0, Math.min(SOURCE_SEARCH_RESULT_LIMIT, list.size()));
        } catch (Exception ignored) {
            return Collections.emptyList();
        }
    }

    @Nullable
    private AnimeItem findBestMatch(String query, List<AnimeItem> options, String source) {
        if (options == null || options.isEmpty()) return null;

        String normalizedQuery = normalize(query);
        AnimeItem best = null;
        float bestScore = -1f;

        for (AnimeItem candidate : options) {
            if (candidate == null || candidate.getTitulo() == null) continue;
            String normalizedTitle = normalize(candidate.getTitulo());
            if (normalizedTitle.isEmpty()) continue;

            float score = score(normalizedQuery, normalizedTitle);
            if (score > bestScore) {
                bestScore = score;
                best = candidate;
            }
        }

        if (best == null || bestScore < 40f) return null;

        AnimeItem picked = cloneItem(best);
        picked.setAnime(true);
        picked.setFuente(source);
        boolean isExplicitLatino = (best != null && best.isDublado())
                || CanonicalAnimeUtil.hasExplicitLatinoAudioTag(best != null ? best.getTitulo() : null)
                || CanonicalAnimeUtil.hasExplicitLatinoAudioTag(best != null ? best.getDetailUrl() : null);
        picked.setDublado(isExplicitLatino);
        return picked;
    }

    private float score(String query, String title) {
        if (query.equals(title)) return 1000f;
        if (title.startsWith(query)) return 900f;
        if (title.contains(query)) return 800f;

        float similarity = SearchFuzzyMatcher.getSimilarity(query, title);
        if (query.length() > 5 && title.length() > 5 && title.contains(query.substring(0, 5))) {
            similarity += 10f;
        }
        return similarity;
    }

    private String dedupeKey(AnimeItem item) {
        if (item == null) return "";
        if (item.getDetailUrl() != null && !item.getDetailUrl().trim().isEmpty()) {
            return item.getDetailUrl().trim().toLowerCase(Locale.ROOT);
        }
        return normalize(item.getTitulo());
    }

    private String normalize(String value) {
        if (value == null) return "";
        return value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    @Nullable
    private AnimeItem cloneItem(@Nullable AnimeItem source) {
        if (source == null) return null;
        AnimeItem copy = new AnimeItem(
                source.getTitulo(),
                source.getEpisodio(),
                source.getImagenUrl(),
                source.getDetailUrl(),
                source.getDayOfWeek()
        );
        copy.setAnime(source.isAnime());
        copy.setHasLatino(source.isHasLatino());
        copy.setDublado(source.isDublado());
        copy.setFuente(source.getFuente());
        copy.setSinopsis(source.getSinopsis());
        copy.setCatalogMetadataSource(source.getCatalogMetadataSource());
        copy.setAnimePosterUrl(source.getAnimePosterUrl());
        copy.setAnimeBannerUrl(source.getAnimeBannerUrl());
        copy.setEpisodeThumbnailUrl(source.getEpisodeThumbnailUrl());
        copy.setSeasonUrls(source.getSeasonUrls());
        return copy;
    }
}
