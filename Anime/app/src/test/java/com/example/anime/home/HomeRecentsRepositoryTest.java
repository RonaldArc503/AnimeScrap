package com.example.anime.home;

import com.example.anime.models.AnimeItem;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class HomeRecentsRepositoryTest {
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
