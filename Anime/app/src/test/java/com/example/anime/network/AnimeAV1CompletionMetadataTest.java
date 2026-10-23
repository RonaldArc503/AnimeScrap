package com.example.anime.network;

import com.example.anime.models.AnimeDetail;
import org.jsoup.Jsoup;
import org.junit.Test;
import static org.junit.Assert.*;

public class AnimeAV1CompletionMetadataTest {
    @Test public void anotherMediaSeasonCannotSupplyTheMainSeasonStatus() {
        String html = "<h1 class='text-2xl font-bold'>Ao no Hako Season 2</h1>"
                + "<script>other={media:{title:'Ao no Hako',status:1,episodesCount:25}};"
                + "main={media:{title:'Ao no Hako Season 2',slug:'ao-no-hako-season-2',status:2,episodesCount:3,episodes:[{number:1},{number:2},{number:3}]}}</script>";
        AnimeDetail detail = AnimeAV1Scraper.parseAnimeDetail(Jsoup.parse(html), "https://animeav1.com/media/ao-no-hako-season-2");
        assertEquals("En emisión", detail.getProviderStatus()); assertEquals(3, detail.getDeclaredEpisodeCount());
    }
    @Test public void ignoresUnrelatedStatusAndCountsOutsideMainMedia() {
        String html = "<h1 class='text-2xl font-bold'>Ao no Hako Season 2</h1>"
                + "<script>other={status:1,episodesCount:25};data={media:{title:'Ao no Hako Season 2',"
                + "status:2,episodesCount:3,episodes:[{number:1},{number:2},{number:3}],"
                + "relations:[{status:1,episodesCount:25}]}}</script>";
        AnimeDetail detail = AnimeAV1Scraper.parseAnimeDetail(Jsoup.parse(html, "https://animeav1.com"),
                "https://animeav1.com/media/ao-no-hako-season-2");
        assertEquals("En emisión", detail.getProviderStatus());
        assertEquals(3, detail.getDeclaredEpisodeCount()); assertEquals(3, detail.getTotalEpisodes());
        assertTrue(detail.getCatalogFetchedAt() > 0);
    }
    @Test public void unrelatedStatusWithoutMediaCannotCertifyCompletion() {
        AnimeDetail detail = AnimeAV1Scraper.parseAnimeDetail(Jsoup.parse("<script>other={status:1,episodesCount:25}</script>"),
                "https://animeav1.com/media/ao-no-hako-season-2");
        assertEquals("", detail.getProviderStatus()); assertEquals(0, detail.getDeclaredEpisodeCount());
    }
}
