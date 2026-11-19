package com.example.anime.home;

import com.example.anime.models.AnimeItem;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.*;

public class HomeRecentsRepositoryTest {
    private static final long NOW = 1_800_000_000_000L;

    @Test public void publishedReleaseSurvivesAnOlderProviderResponse() {
        AnimeItem old = episode(5, "jkanime", 0), release = episode(6, "animeav1", NOW);
        List<AnimeItem> merged = HomeRecentsRepository.merge(Arrays.asList(old), Arrays.asList(release), NOW);
        assertEquals(2, merged.size());
        assertEquals(release.getDetailUrl(), merged.get(0).getDetailUrl());
        assertEquals("animeav1", merged.get(0).getFuente());
        assertEquals(0, old.getNewEpisodeDetectedAt());
    }

    @Test public void providerCatchingUpDeduplicatesTheSameEpisodeAcrossSources() {
        AnimeItem provider = episode(6, "jkanime", 0), release = episode(6, "animeav1", NOW);
        List<AnimeItem> merged = HomeRecentsRepository.merge(Arrays.asList(provider), Arrays.asList(release), NOW);
        assertEquals(1, merged.size());
        assertEquals(provider.getDetailUrl(), merged.get(0).getDetailUrl());
    }

    @Test public void delayedBatchesAreSortedByDetectionAndThenEpisode() {
        List<AnimeItem> updates = HomeRecentsRepository.mergePublished(Arrays.asList(episode(8, "animeav1", NOW)),
                Arrays.asList(episode(6, "animeav1", NOW - 100), episode(7, "animeav1", NOW - 100)), NOW, NOW);
        assertEquals("Episodio 8", updates.get(0).getEpisodio());
        assertEquals("Episodio 7", updates.get(1).getEpisodio());
        assertEquals("Episodio 6", updates.get(2).getEpisodio());
    }

    @Test public void duplicateDoesNotRenewItsDetectionTimeOrShareMutableModels() {
        AnimeItem original = episode(6, "animeav1", NOW - 100);
        List<AnimeItem> updates = HomeRecentsRepository.mergePublished(Arrays.asList(original),
                Arrays.asList(episode(6, "animeav1", NOW)), NOW, NOW);
        assertEquals(1, updates.size());
        assertEquals(NOW - 100, updates.get(0).getNewEpisodeDetectedAt());
        updates.get(0).setTitulo("Changed");
        assertEquals("QA Series", original.getTitulo());
    }

    @Test public void expiredAndFutureDeltasDoNotReplaceUsableProviderData() {
        AnimeItem base = episode(5, "jkanime", 0);
        List<AnimeItem> merged = HomeRecentsRepository.merge(Arrays.asList(base), Arrays.asList(
                episode(6, "animeav1", NOW - 86_400_000L), episode(7, "animeav1", NOW + 1)), NOW);
        assertEquals(1, merged.size());
        assertEquals(base.getDetailUrl(), merged.get(0).getDetailUrl());
    }

    @Test public void combinedDeltasStayBoundedAndKeepTheLatestReleases() {
        List<AnimeItem> existing = new ArrayList<>(), incoming = new ArrayList<>();
        for (int i = 1; i <= 30; i++) existing.add(episode(i, "animeav1", NOW - 100));
        for (int i = 31; i <= 40; i++) incoming.add(episode(i, "animeav1", NOW));
        List<AnimeItem> updates = HomeRecentsRepository.mergePublished(existing, incoming, NOW, NOW);
        assertEquals(30, updates.size());
        assertEquals("Episodio 40", updates.get(0).getEpisodio());
        assertEquals("Episodio 11", updates.get(29).getEpisodio());
        assertEquals(30, existing.size());
    }

    @Test public void localReleaseWithoutTimestampUsesTheObservationTime() {
        List<AnimeItem> updates = HomeRecentsRepository.mergePublished(Collections.emptyList(),
                Arrays.asList(episode(6, "animeav1", 0)), NOW, NOW);
        assertEquals(NOW, updates.get(0).getNewEpisodeDetectedAt());
    }

    private static AnimeItem episode(int number, String source, long at) {
        String base = "animeav1".equals(source) ? "https://animeav1.com/media/qa-series/" : "https://jkanime.net/qa-series/";
        AnimeItem item = new AnimeItem("QA Series", "Episodio " + number, "https://example.invalid/poster.jpg", base + number, 0);
        item.setFuente(source);
        item.setNewEpisodeDetectedAt(at);
        return item;
    }

    @Test public void legacyEntriesPreserveSourceAndIgnoreMalformedRows() {
        List<AnimeItem> items = HomeRecentsRepository.parseLegacy("broken||Naruto|1|poster|https://example/1@@jkanime||Other|2|art|https://example/2");
        assertEquals(2, items.size()); assertEquals("jkanime", items.get(0).getFuente());
        assertEquals("https://example/2", items.get(1).getDetailUrl());
    }
    @Test public void snapshotDoesNotShareMutableModelsAndHasBoundedSize() {
        AnimeItem a = new AnimeItem("Original", "1", "poster", "https://example/1", 0);
        a.setSeasonUrls(new ArrayList<>(Arrays.asList("season1")));
        List<AnimeItem> source = new ArrayList<>(); for (int i = 0; i < 45; i++) source.add(a);
        List<AnimeItem> copy = HomeRecentsRepository.copy(source);
        a.setTitulo("Changed"); a.getSeasonUrls().add("season2");
        assertEquals(30, copy.size()); assertEquals("Original", copy.get(0).getTitulo());
        assertEquals(1, copy.get(0).getSeasonUrls().size());
    }
    @Test public void carouselAndSectionsSnapshotsDoNotShareSeasonUrls() {
        AnimeItem item = new AnimeItem("Original", "", "poster", "https://example/anime", 0);
        item.setSeasonUrls(new ArrayList<>(Arrays.asList("season1")));
        List<AnimeItem> carousel = HomeCarouselRepository.copyItems(Arrays.asList(item));
        List<AnimeItem> sections = HomeSectionsRepository.copyItems(Arrays.asList(item));
        item.getSeasonUrls().add("season2");
        assertEquals(Arrays.asList("season1"), carousel.get(0).getSeasonUrls());
        assertEquals(Arrays.asList("season1"), sections.get(0).getSeasonUrls());
    }
}
