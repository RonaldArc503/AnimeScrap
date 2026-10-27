package com.example.anime.manga.network;

import com.example.anime.manga.models.*;
import org.junit.*;
import java.util.*;
import static org.junit.Assert.*;

/** Opt-in end-to-end source diagnostic; never a dependency of normal offline unit tests. */
public class MangaFireLiveProbeTest {
    @Test public void ninaSearchAllChapterPagesAndEnglishImages() throws Exception {
        probe("d02a12f4-aa9d-48eb-8d4d-0ff476df2d12", "Hoshi Furu Oukoku no Nina", "77");
    }
    @Test public void frierenSearchChaptersAndEnglishImages() throws Exception { probe(null, "Sousou no Frieren", null); }
    @Test public void kooriSearchChaptersAndEnglishImages() throws Exception { probe(null, "Koori no Jouheki", null); }
    private void probe(String md, String title, String expectedLast) throws Exception {
        Assume.assumeTrue("1".equals(System.getenv("MANGA_LIVE_PROBE")));
        MangaFireClient.Title found = MangaFireClient.findTitle(md, title, null); assertNotNull(title + " identity", found);
        List<MangaChapter> chapters = MangaFireClient.chapters(found.hid); assertFalse(title + " chapters", chapters.isEmpty());
        MangaChapter last = chapters.get(chapters.size()-1);
        if (expectedLast != null) {
            assertEquals(expectedLast, last.getChapterNumber());
            Set<String> available = new HashSet<>(); for (MangaChapter chapter : chapters) available.add(chapter.getChapterNumber());
            for (int i = 31; i <= 77; i++) assertTrue("Nina missing " + i, available.contains("" + i));
            assertTrue("The last pagination page must also be read", available.contains("1"));
        }
        List<String> pages = MangaFireClient.pages(last.getId()); assertFalse(title + " images", pages.isEmpty());
        okhttp3.Request request = new okhttp3.Request.Builder().url(pages.get(0))
                .header("Referer", MangaFireClient.BASE_URL + "/").header("User-Agent", MangaFireClient.USER_AGENT)
                .header("Range", "bytes=0-31").build();
        okhttp3.OkHttpClient client = new okhttp3.OkHttpClient.Builder().callTimeout(20, java.util.concurrent.TimeUnit.SECONDS).build();
        try (okhttp3.Response response = client.newCall(request).execute()) {
            assertTrue("image HTTP " + response.code(), response.isSuccessful());
            assertTrue(response.header("Content-Type", "").startsWith("image/"));
            assertNotNull(response.body()); assertTrue(response.body().byteStream().read() >= 0);
        }
        System.out.println(title + ": hid=" + found.hid + " unique=" + chapters.size() + " last=" + last.getChapterNumber() + " pages=" + pages.size());
    }
}
