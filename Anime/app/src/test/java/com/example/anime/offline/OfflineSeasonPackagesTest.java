package com.example.anime.offline;

import com.example.anime.models.Episode;
import com.example.anime.models.Season;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class OfflineSeasonPackagesTest {
    private Season season(int size) {
        Season season = new Season("Temporada 1");
        for (int i = 1; i <= size; i++) {
            Episode episode = new Episode("Episodio " + i, String.valueOf(i), "https://jkanime.net/one-piece/" + i + "/", "");
            episode.setEpisodeNumberInt(i); season.getEpisodes().add(episode);
        }
        return season;
    }
    @Test public void normalSeasonsOfTwelveToFifteenEpisodesStayInOnePackage() {
        for (int size : new int[]{12, 13, 14, 15}) {
            List<OfflineSeasonPackages.Pack> packs = OfflineSeasonPackages.split(season(size));
            assertEquals(1, packs.size()); assertEquals(size, packs.get(0).episodes.size());
        }
    }
    @Test public void thousandEpisodeSeriesOffersTwelveEpisodeBlocksWithoutEnqueuingTheCatalog() {
        List<OfflineSeasonPackages.Pack> packs = OfflineSeasonPackages.split(season(1000));
        assertEquals(84, packs.size());
        Set<String> ids = new HashSet<>(); int count = 0;
        for (OfflineSeasonPackages.Pack pack : packs) {
            assertTrue(pack.episodes.size() <= 12); assertTrue(ids.add(pack.key)); count += pack.episodes.size();
        }
        assertEquals(1000, count);
        assertEquals("1", packs.get(0).episodes.get(0).getEpisodeNumber());
        assertEquals("13", packs.get(1).episodes.get(0).getEpisodeNumber());
        assertEquals(4, packs.get(83).episodes.size());
        assertEquals("1000", packs.get(83).episodes.get(3).getEpisodeNumber());
    }
    @Test public void aTwentyFiveEpisodeSeasonIsSplitIntoTwelveTwelveAndOne() {
        List<OfflineSeasonPackages.Pack> packs = OfflineSeasonPackages.split(season(25));
        assertEquals(3, packs.size()); assertEquals(12, packs.get(0).episodes.size());
        assertEquals(12, packs.get(1).episodes.size()); assertEquals(1, packs.get(2).episodes.size());
    }
    @Test public void actualCatalogEntriesAreSortedAndDeduplicatedWithoutInventingMissingEpisodes() {
        Season season = season(15); season.getEpisodes().remove(4);
        season.getEpisodes().add(season.getEpisodes().get(0)); season.getEpisodes().add(null);
        Collections.reverse(season.getEpisodes());
        List<OfflineSeasonPackages.Pack> packs = OfflineSeasonPackages.split(season);
        assertEquals(1, packs.size()); assertEquals(14, packs.get(0).episodes.size());
        assertEquals("1", packs.get(0).episodes.get(0).getEpisodeNumber());
        assertTrue(packs.get(0).episodes.stream().noneMatch(episode -> "5".equals(episode.getEpisodeNumber())));
    }
}
