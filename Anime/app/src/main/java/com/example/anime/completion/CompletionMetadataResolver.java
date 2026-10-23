package com.example.anime.completion;

import com.example.anime.models.AnimeDetail;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.Episode;
import com.example.anime.models.Season;
import com.example.anime.network.AnimeAV1Scraper;
import com.example.anime.network.AnimeAV1ScheduleIdentity;
import com.example.anime.network.AnimeV1Scraper;
import com.example.anime.network.JKAnimeScraper;
import com.example.anime.network.AniListApiClient;
import java.util.ArrayList;
import java.util.List;

/** AnimeAV1 is authoritative. AniList is used only when the exact season has no provider status. */
public final class CompletionMetadataResolver {
    public interface Backend {
        AnimeDetail av1Detail(String url) throws Exception;
        List<AnimeItem> searchAv1(String title) throws Exception;
        AnimeDetail originalDetail(String url) throws Exception;
        AniListApiClient.AniListAnimeMetadata aniList(String title) throws Exception;
    }

    private final Backend backend;

    public CompletionMetadataResolver() {
        this(new Backend() {
            public AnimeDetail av1Detail(String url) throws Exception { return AnimeAV1Scraper.getAnimeDetail(url); }
            public List<AnimeItem> searchAv1(String title) throws Exception { return AnimeAV1Scraper.searchAnime(title); }
            public AnimeDetail originalDetail(String url) throws Exception {
                if (url != null && url.contains("animev1.com/")) return AnimeV1Scraper.getAnimeDetail(url);
                if (com.example.anime.network.JKAnimeDetailFallback.isJkUrl(url)) return JKAnimeScraper.getAnimeDetail(url);
                return null;
            }
            public AniListApiClient.AniListAnimeMetadata aniList(String title) { return AniListApiClient.fetchAnimeMetadata(title); }
        });
    }

    public CompletionMetadataResolver(Backend backend) { this.backend = backend; }

    public CompletionEvidence resolve(AnimeItem item, AnimeDetail observed, long now) {
        String title = AnimeSeasonIdentity.searchTitle(item.getTitulo());
        if (title.isEmpty()) return null;
        AnimeDetail primary = null;
        try {
            if (AnimeAV1ScheduleIdentity.isSeriesUrl(item.getDetailUrl())) {
                if (observed != null && observed.getCatalogFetchedAt() > 0
                        && now - observed.getCatalogFetchedAt() < 300_000L) primary = observed;
                else primary = backend.av1Detail(item.getDetailUrl());
            } else {
                AnimeItem match = null;
                List<AnimeItem> candidates = backend.searchAv1(title);
                if (candidates != null) for (AnimeItem candidate : candidates) {
                    if (candidate == null || !AnimeAV1ScheduleIdentity.isSeriesUrl(candidate.getDetailUrl())
                            || !AnimeSeasonIdentity.matches(title, candidate.getTitulo())) continue;
                    if (match != null && !match.getDetailUrl().equals(candidate.getDetailUrl())) return null;
                    match = candidate;
                }
                if (match != null) primary = backend.av1Detail(match.getDetailUrl());
            }
        } catch (Exception unavailable) { /* Exact AniList fallback below. */ }
        if (primary != null && !AnimeSeasonIdentity.matches(title, primary.getTitle())) primary = null;
        if (primary != null && !CompletionEvidence.normalizeStatus(primary.getProviderStatus()).isEmpty()) {
            return evidence(primary, primary.getProviderStatus(), "animeav1", primary.getDeclaredEpisodeCount(), now);
        }

        try {
            AniListApiClient.AniListAnimeMetadata fallback = backend.aniList(title);
            if (fallback == null || fallback.id <= 0 || CompletionEvidence.normalizeStatus(fallback.status).isEmpty()) return null;
            AnimeDetail catalog = primary != null ? primary : observed;
            if (catalog == null || !AnimeSeasonIdentity.matches(title, catalog.getTitle())) catalog = backend.originalDetail(item.getDetailUrl());
            if (catalog != null && !AnimeSeasonIdentity.matches(title, catalog.getTitle())) catalog = null;
            return evidence(catalog, fallback.status, "anilist:" + fallback.id, fallback.totalEpisodes, now);
        } catch (Exception unavailable) { return null; }
    }

    private static CompletionEvidence evidence(AnimeDetail catalog, String status, String source, int expected, long now) {
        List<String> urls = new ArrayList<>();
        boolean complete = catalog != null && (catalog.getSeasonUrls() == null || catalog.getSeasonUrls().isEmpty());
        if (catalog != null && catalog.getSeasons() != null) {
            for (Season season : catalog.getSeasons()) {
                if (season == null || season.getEpisodes() == null || season.getEpisodes().isEmpty()) { complete = false; continue; }
                for (Episode episode : season.getEpisodes()) {
                    if (episode == null || episode.getDetailUrl() == null || episode.getDetailUrl().trim().isEmpty()) {
                        complete = false;
                    } else urls.add(episode.getDetailUrl());
                }
            }
        }
        return new CompletionEvidence(status, source, now, expected, complete, urls);
    }
}
