package com.example.anime.manga.network;

import com.example.anime.manga.models.*;
import org.junit.Assume;
import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

/** Explicit opt-in diagnostic; normal unit tests never depend on third-party availability. */
public class MangaSourcesLiveProbeTest {
    private void enabled() { Assume.assumeTrue("1".equals(System.getenv("MANGA_LIVE_PROBE"))); }
    private void image(List<String> pages, String referer) throws Exception {
        okhttp3.OkHttpClient client = new okhttp3.OkHttpClient.Builder()
                .callTimeout(20, java.util.concurrent.TimeUnit.SECONDS).build();
        okhttp3.Request request = new okhttp3.Request.Builder().url(pages.get(0))
                .header("Referer", referer).header("Range", "bytes=0-31")
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36").build();
        try (okhttp3.Response response = client.newCall(request).execute()) {
            assertTrue("image HTTP " + response.code(), response.isSuccessful());
            assertTrue("image content type", response.header("Content-Type", "").startsWith("image/"));
            assertNotNull(response.body()); assertTrue(response.body().byteStream().read() >= 0);
        }
    }
    @Test public void onfPublicSearchDetailChaptersAndPages() throws Exception {
        enabled();
        List<MangaItem> items = OnfMangasClient.searchManga("Koori no Jouheki");
        MangaItem match = ExternalMangaMatcher.unambiguous("Koori no Jouheki", null, items);
        assertNotNull("ONF exact title", match);
        assertNotNull(OnfMangasClient.getMangaDetail(match.getId()));
        List<MangaChapter> chapters = OnfMangasClient.fetchChapters(match.getId()); assertFalse("ONF chapters", chapters.isEmpty());
        List<String> pages = OnfMangasClient.fetchChapterPages(chapters.get(0).getExternalUrl()); assertFalse("ONF pages", pages.isEmpty());
        image(pages, "https://onfmangas.com/");
        System.out.println("ONF: results=" + items.size() + " chapters=" + chapters.size() + " pages=" + pages.size());
    }
    @Test public void tmoPublicSearchDetailChaptersAndPages() throws Exception {
        enabled();
        List<MangaItem> items = LectorTmoClient.searchManga("Sousou no Frieren");
        MangaItem match = ExternalMangaMatcher.unambiguous("Sousou no Frieren", null, items);
        assertNotNull("TMO exact title", match);
        assertNotNull(LectorTmoClient.getMangaDetail(match.getId()));
        List<MangaChapter> chapters = LectorTmoClient.fetchChapters(match.getId()); assertFalse("TMO chapters", chapters.isEmpty());
        List<String> pages = LectorTmoClient.fetchChapterPages(chapters.get(0).getExternalUrl()); assertFalse("TMO pages", pages.isEmpty());
        image(pages, "https://lectortmo.vip/");
        System.out.println("TMO: results=" + items.size() + " chapters=" + chapters.size() + " pages=" + pages.size());
    }
    @Test public void latPublicSearchDetailChaptersAndPages() throws Exception {
        enabled();
        List<MangaItem> items = LectorMangasLatClient.searchManga("Koori no Jouheki");
        MangaItem match = ExternalMangaMatcher.unambiguous("Koori no Jouheki", null, items);
        assertNotNull("LAT exact title", match);
        assertNotNull(LectorMangasLatClient.getMangaDetail(match.getId()));
        List<MangaChapter> chapters = LectorMangasLatClient.fetchChapters(match.getId()); assertFalse("LAT chapters", chapters.isEmpty());
        List<String> pages = LectorMangasLatClient.fetchChapterPages(chapters.get(0).getExternalUrl()); assertFalse("LAT pages", pages.isEmpty());
        image(pages, "https://lector-mangas.lat/");
        System.out.println("LAT: results=" + items.size() + " chapters=" + chapters.size() + " pages=" + pages.size());
    }
}
