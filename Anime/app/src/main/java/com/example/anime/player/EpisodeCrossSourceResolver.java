package com.example.anime.player;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.anime.WatchedManager;
import com.example.anime.models.AnimeItem;
import com.example.anime.network.AnimeAV1Scraper;
import com.example.anime.network.JKAnimeScraper;
import com.example.anime.managers.AnimeSourceResolver;
import com.example.anime.utils.CanonicalAnimeUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * Gestor modular de resolución cruzada de fuentes y conmutación de respaldo entre
 * AnimeAV1 y JKAnime. Extraído de EpisodeDetailActivity para desacoplar la lógica
 * de búsqueda, matching de títulos y mapeo de datos de episodios.
 */
public class EpisodeCrossSourceResolver {

    private static final String TAG = "EpisodeCrossSourceResolver";

    private String resolvedAv1BaseUrlForCurrentJkAnime;
    private String resolvedJkBaseUrlForCurrentAv1Anime;
    private String animeKey;

    private void ensureAnime(String url) {
        String key = WatchedManager.getAnimeBaseUrl(url);
        if (!key.equals(animeKey)) {
            reset();
            animeKey = key;
        }
    }

    public EpisodeCrossSourceResolver() {}

    /**
     * Resuelve la URL equivalente en JKAnime para un episodio proveniente de AnimeAV1.
     * Utiliza título canónico, búsqueda y slugs para encontrar el respaldo correcto.
     */
    @Nullable
    public synchronized String resolveJkEpisodeUrlForAv1Episode(@Nullable String av1EpisodeUrl, @Nullable AnimeItem animeItem) {
        if (av1EpisodeUrl == null || av1EpisodeUrl.isEmpty()) return null;
        ensureAnime(av1EpisodeUrl);

        int episodeNumber = WatchedManager.extractEpisodeNumber(av1EpisodeUrl);
        if (episodeNumber <= 0 && animeItem != null) {
            episodeNumber = WatchedManager.extractEpisodeNumber(animeItem.getDetailUrl());
        }
        if (episodeNumber <= 0) return null;

        if (resolvedJkBaseUrlForCurrentAv1Anime != null && !resolvedJkBaseUrlForCurrentAv1Anime.isEmpty()) {
            return resolvedJkBaseUrlForCurrentAv1Anime + "/" + episodeNumber + "/";
        }

        String animeTitle = animeItem != null ? animeItem.getTitulo() : null;
        if (animeTitle != null && !animeTitle.trim().isEmpty()) {
            String cleanTitle = CanonicalAnimeUtil.normalizeAnimeTitle(animeTitle);
            try {
                List<AnimeItem> jkResults = JKAnimeScraper.searchAnime(cleanTitle);
                if (jkResults != null && !jkResults.isEmpty()) {
                    for (AnimeItem candidate : jkResults) {
                        if (candidate == null || candidate.getDetailUrl() == null) continue;
                        if (CanonicalAnimeUtil.isSameAnime(candidate.getTitulo(), candidate.getDetailUrl(), animeTitle, av1EpisodeUrl)) {
                            String baseUrl = WatchedManager.getAnimeBaseUrl(candidate.getDetailUrl());
                            if (baseUrl.endsWith("/")) baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
                            resolvedJkBaseUrlForCurrentAv1Anime = baseUrl;
                            return resolvedJkBaseUrlForCurrentAv1Anime + "/" + episodeNumber + "/";
                        }
                    }
                }
            } catch (Exception e) {
                Log.w(TAG, "Error buscando en JKAnime para fallback: " + e.getMessage());
            }
        }

        return null;
    }

    /**
     * Resuelve la URL equivalente en AnimeAV1 para un episodio proveniente de JKAnime.
     */
    @Nullable
    public synchronized String resolveAnimeAv1EpisodeUrlForJkEpisode(
            @Nullable String jkEpisodeUrl,
            @Nullable AnimeItem animeItem,
            @Nullable AnimeSourceResolver av1SourceResolver) {
        if (jkEpisodeUrl == null || jkEpisodeUrl.isEmpty() || av1SourceResolver == null) return null;
        ensureAnime(jkEpisodeUrl);

        int episodeNumber = WatchedManager.extractEpisodeNumber(jkEpisodeUrl);
        if (episodeNumber <= 0 && animeItem != null) {
            episodeNumber = WatchedManager.extractEpisodeNumber(animeItem.getDetailUrl());
        }
        if (episodeNumber <= 0) return null;

        if (resolvedAv1BaseUrlForCurrentJkAnime != null && !resolvedAv1BaseUrlForCurrentJkAnime.isEmpty()) {
            return resolvedAv1BaseUrlForCurrentJkAnime + "/" + episodeNumber;
        }

        String animeTitle = animeItem != null ? animeItem.getTitulo() : null;
        if (animeTitle == null || animeTitle.trim().isEmpty()) return null;

        AnimeItem resolved = av1SourceResolver.resolveAnimeAV1Only(animeTitle, true);
        if (resolved == null || resolved.getDetailUrl() == null || resolved.getDetailUrl().trim().isEmpty()) {
            return null;
        }

        String resolvedUrl = resolved.getDetailUrl().trim();
        String resolvedSource = resolved.getFuente() != null ? resolved.getFuente().toLowerCase().trim() : "";
        boolean looksAv1 = "animeav1".equals(resolvedSource) || resolvedUrl.contains("animeav1.com/media/");
        if (!looksAv1) return null;

        if (resolvedUrl.endsWith("/")) {
            resolvedUrl = resolvedUrl.substring(0, resolvedUrl.length() - 1);
        }
        resolvedAv1BaseUrlForCurrentJkAnime = resolvedUrl;
        return resolvedAv1BaseUrlForCurrentJkAnime + "/" + episodeNumber;
    }

    /**
     * Mapea y unifica el modelo de episodio de AnimeAV1 al modelo común de JKAnime.
     */
    @NonNull
    public static JKAnimeScraper.EpisodeData mapAnimeAV1EpisodeData(@Nullable AnimeAV1Scraper.EpisodeData source) {
        JKAnimeScraper.EpisodeData mapped = new JKAnimeScraper.EpisodeData();
        if (source == null) {
            mapped.servers = new ArrayList<>();
            mapped.availableLanguages = new ArrayList<>();
            return mapped;
        }

        mapped.titulo = source.titulo;
        mapped.servers = source.servers != null ? source.servers : new ArrayList<>();
        mapped.availableLanguages = source.availableLanguages != null ? source.availableLanguages : new ArrayList<>();
        return mapped;
    }

    /**
     * Reinicia el estado de resolución en memoria cuando se cambia de anime.
     */
    public synchronized void reset() {
        animeKey = null;
        resolvedAv1BaseUrlForCurrentJkAnime = null;
        resolvedJkBaseUrlForCurrentAv1Anime = null;
    }
}
