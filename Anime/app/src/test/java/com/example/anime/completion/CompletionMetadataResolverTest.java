package com.example.anime.completion;

import com.example.anime.models.*;
import com.example.anime.network.AniListApiClient;
import java.io.IOException;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class CompletionMetadataResolverTest {
    private static final String TITLE = "Ao no Hako Season 2";
    private static final String URL = "https://animeav1.com/media/ao-no-hako-season-2";
    private static final long NOW = 100_000;

    private AnimeItem item(String url) { return new AnimeItem(TITLE, "", "", url, 0); }
    private static AnimeDetail detail(String status, int count) {
        AnimeDetail detail = new AnimeDetail(); detail.setTitle(TITLE);
        detail.setStatusText(status); detail.setProviderStatus(status);
        detail.setDeclaredEpisodeCount(count); detail.setCatalogFetchedAt(NOW);
        List<Episode> episodes = new ArrayList<>();
        for (int i = 1; i <= count; i++) { Episode ep = new Episode(); ep.setDetailUrl(URL + "/" + i); episodes.add(ep); }
        Season season = new Season("Episodios"); season.setEpisodes(episodes);
        detail.setSeasons(Collections.singletonList(season)); return detail;
    }
    private static class Fake implements CompletionMetadataResolver.Backend {
        AnimeDetail av1 = detail("En emisión", 3), original = detail("", 3);
        AniListApiClient.AniListAnimeMetadata fallback;
        List<AnimeItem> candidates = Collections.emptyList();
        int fallbackCalls, loads; String searched;
        public AnimeDetail av1Detail(String url) throws Exception { loads++; if (av1 == null) throw new IOException("offline"); return av1; }
        public List<AnimeItem> searchAv1(String title) { searched = title; return candidates; }
        public AnimeDetail originalDetail(String url) { return original; }
        public AniListApiClient.AniListAnimeMetadata aniList(String title) { fallbackCalls++; return fallback; }
        void fallback(String status, int total) { fallback = new AniListApiClient.AniListAnimeMetadata(); fallback.id = 189123; fallback.status = status; fallback.totalEpisodes = total; }
    }

    @Test public void av1AiringOverridesFallbackFinishedWithoutEvenRequestingIt() {
        Fake fake = new Fake(); fake.fallback("Finalizado", 25);
        CompletionEvidence evidence = new CompletionMetadataResolver(fake).resolve(item(URL), null, NOW);
        assertEquals("En emisión", evidence.status); assertEquals("animeav1", evidence.source);
        assertEquals(CompletionEvidence.Verdict.NOT_COMPLETE, evidence.evaluate(url -> true));
        assertEquals(0, fake.fallbackCalls);
    }
    @Test public void missingAv1StateUsesExactSeasonFallback() {
        Fake fake = new Fake(); fake.av1.setProviderStatus(""); fake.fallback("En emisión", 12);
        CompletionEvidence evidence = new CompletionMetadataResolver(fake).resolve(item(URL), null, NOW);
        assertEquals("anilist:189123", evidence.source); assertEquals(12, evidence.expectedEpisodes);
        assertEquals(CompletionEvidence.Verdict.NOT_COMPLETE, evidence.evaluate(url -> true));
    }
    @Test public void providerFailureAndMissingFallbackLeavesUnknown() {
        Fake fake = new Fake(); fake.av1 = null;
        assertNull(new CompletionMetadataResolver(fake).resolve(item(URL), null, NOW));
    }
    @Test public void fallbackFinishedWithOnlyAvailableSubsetCannotComplete() {
        Fake fake = new Fake(); fake.av1 = null; fake.fallback("Finalizado", 12);
        CompletionEvidence evidence = new CompletionMetadataResolver(fake).resolve(item(URL), null, NOW);
        assertEquals(CompletionEvidence.Verdict.UNKNOWN, evidence.evaluate(url -> true));
    }
    @Test public void sameFetchedCatalogUsesRawProviderStateDespiteEnrichment() {
        Fake fake = new Fake(); AnimeDetail observed = detail("En emisión", 3); observed.setStatusText("Finalizado");
        CompletionEvidence evidence = new CompletionMetadataResolver(fake).resolve(item(URL), observed, NOW);
        assertEquals("En emisión", evidence.status); assertEquals(0, fake.loads);
    }
    @Test public void originalSeasonIsRejectedDuringCrossProviderSearch() {
        Fake fake = new Fake(); fake.candidates = Collections.singletonList(new AnimeItem("Ao no Hako", "", "", "https://animeav1.com/media/ao-no-hako", 0));
        assertNull(new CompletionMetadataResolver(fake).resolve(item("https://jkanime.net/ao-no-hako-season-2/"), null, NOW));
        assertEquals(TITLE, fake.searched); assertEquals(0, fake.loads);
    }
    @Test public void finishedFullCatalogAllowsCompletionButNotWithMissingSeenEpisode() {
        Fake fake = new Fake(); fake.av1 = detail("Finalizado", 3);
        CompletionEvidence evidence = new CompletionMetadataResolver(fake).resolve(item(URL), null, NOW);
        assertEquals(CompletionEvidence.Verdict.COMPLETE, evidence.evaluate(url -> true));
        assertEquals(CompletionEvidence.Verdict.NOT_COMPLETE, evidence.evaluate(url -> !url.endsWith("/2")));
    }
    @Test public void pendingAdditionalSeasonDoesNotCertifyACompleteCatalog() {
        Fake fake = new Fake(); fake.av1 = detail("Finalizado", 3); fake.av1.addSeasonUrl(URL + "-extra");
        CompletionEvidence evidence = new CompletionMetadataResolver(fake).resolve(item(URL), null, NOW);
        assertEquals(CompletionEvidence.Verdict.UNKNOWN, evidence.evaluate(url -> true));
    }
}
