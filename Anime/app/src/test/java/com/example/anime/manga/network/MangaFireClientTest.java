package com.example.anime.manga.network;

import com.example.anime.manga.models.MangaChapter;
import com.google.gson.JsonParser;
import okhttp3.HttpUrl;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class MangaFireClientTest {
    private static final String NINA_ID = "d02a12f4-aa9d-48eb-8d4d-0ff476df2d12";
    @Test public void requestSigningMatchesTheWorkingTitleRequest() {
        assertEquals("8sK3xtqdFds2EdR_9Q", MangaFireRequestSigner.sign("/titles/l3wj3"));
    }
    @Test public void signingCanonicalizesParametersAndArrayIndices() {
        HttpUrl first = HttpUrl.get("https://mangafire.to/api/titles?page=1&languages[]=en&keyword=Nina&languages[]=es&vrf=old");
        HttpUrl second = HttpUrl.get("https://mangafire.to/api/titles?keyword=Nina&languages[]=en&languages[]=es&page=1");
        assertEquals(MangaFireRequestSigner.signed(first), MangaFireRequestSigner.signed(second));
        assertEquals(1, MangaFireRequestSigner.signed(first).queryParameterValues("vrf").size());
        assertEquals(MangaFireRequestSigner.sign("/titles?keyword=Nina&languages[0]=en&languages[1]=es&page=1"),
                MangaFireRequestSigner.signed(first).queryParameter("vrf"));
    }
    @Test public void catalogIdentifierOverridesSimilarTitles() throws Exception {
        MangaFireClient.Title nina = MangaFireClient.parseTitle(JsonParser.parseString("{\"hid\":\"l3wj3\",\"title\":\"Nina the Starry Bride\",\"links\":{\"md\":\"https://mangadex.org/title/" + NINA_ID + "/\"}}").getAsJsonObject());
        assertTrue(MangaFireClient.matches(nina, NINA_ID, "Other language", null));
        assertFalse(MangaFireClient.matches(nina, "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa", "Nina the Starry Bride", null));
    }
    @Test public void missingIdentifierRequiresExactTitleOrAlias() {
        MangaFireClient.Title nina = new MangaFireClient.Title("l3wj3", "Nina the Starry Bride", "", Arrays.asList("Hoshi Furu Oukoku no Nina"));
        assertTrue(MangaFireClient.matches(nina, null, "Hoshi Furu Oukoku no Nina", null));
        assertFalse(MangaFireClient.matches(nina, null, "Nina", null));
    }
    @Test public void chapterMappingRejectsOtherLanguagesAndPrefersCompleteOfficialEdition() {
        String chapters = "[{\"id\":1,\"number\":31.0,\"language\":\"en\",\"type\":\"fan\"},{\"id\":2,\"number\":31,\"language\":\"en\",\"type\":\"official\"},{\"id\":3,\"number\":32,\"language\":\"ja\"}]";
        List<MangaChapter> list = MangaFireClient.deduplicate(MangaFireClient.parseChapters("l3wj3", JsonParser.parseString(chapters).getAsJsonArray()));
        assertEquals(1, list.size()); assertEquals("31", list.get(0).getChapterNumber());
        assertEquals("mf_l3wj3_ch_2", list.get(0).getId());
        assertEquals(MangaChapter.SOURCE_MANGAFIRE, list.get(0).getSource());
        assertEquals("en", list.get(0).getTranslatedLanguage()); assertTrue(list.get(0).isFallbackEnglish());
    }
    @Test public void pageParsingKeepsOrderDropsDuplicateAndUnsafeUrls() throws Exception {
        assertEquals(Arrays.asList("https://cdn.example/1.jpg", "https://cdn.example/2.jpg"), MangaFireClient.parsePages(
                JsonParser.parseString("{\"pages\":[{\"url\":\"https://cdn.example/1.jpg\"},{\"url\":\"javascript:bad\"},{\"url\":\"http://cdn.example/unsafe.jpg\"},{\"url\":\"https://cdn.example/1.jpg\"},{\"url\":\"https://cdn.example/2.jpg\"}]}").getAsJsonObject()));
    }
    @Test(expected = java.io.IOException.class) public void emptyPagesAreAnErrorNotAReadableChapter() throws Exception {
        MangaFireClient.parsePages(JsonParser.parseString("{\"pages\":[]}").getAsJsonObject());
    }
    @Test(expected = java.io.InterruptedIOException.class) public void cancelledSearchNeverStartsNetwork() throws Exception {
        MangaFireClient.findTitle(NINA_ID, "Nina", null, () -> false);
    }
    @Test(expected = java.io.InterruptedIOException.class) public void cancelledChapterPaginationNeverStartsNetwork() throws Exception {
        MangaFireClient.chapters("l3wj3", () -> false);
    }
}
