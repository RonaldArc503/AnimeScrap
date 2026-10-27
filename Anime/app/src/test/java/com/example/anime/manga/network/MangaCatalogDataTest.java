package com.example.anime.manga.network;

import com.google.gson.JsonParser;
import com.example.anime.manga.models.MangaItem;
import org.junit.Test;
import java.util.Arrays;
import static org.junit.Assert.*;

public class MangaCatalogDataTest {
    @Test public void onlyFirstFiveGenresKeepApiOrderAndIdentity() {
        StringBuilder json = new StringBuilder("[");
        for (int i = 0; i < 9; i++) {
            if (i > 0) json.append(',');
            json.append("{\"id\":\"").append(i).append("\",\"attributes\":{\"group\":\"")
                    .append(i < 2 ? "theme" : "genre").append("\",\"name\":{\"en\":\"Genre ")
                    .append(i).append("\"}}}");
        }
        json.append(']');
        java.util.List<MangaCatalogData.Genre> genres = MangaCatalogData.firstGenres(JsonParser.parseString(json.toString()).getAsJsonArray());
        assertEquals(5, genres.size()); assertEquals("2", genres.get(0).id); assertEquals("6", genres.get(4).id);
    }
    @Test public void tagResponseSkipsDuplicatesAndTranslatesKnownGenres() {
        String tag = "{\"id\":\"x\",\"attributes\":{\"group\":\"genre\",\"name\":{\"en\":\"Action\"}}}";
        java.util.List<MangaCatalogData.Genre> result = MangaCatalogData.firstGenres(JsonParser.parseString("[{}," + tag + "," + tag + "]").getAsJsonArray());
        assertEquals(1, result.size()); assertEquals("Acción", result.get(0).name);
    }
    @Test public void catalogDoesNotRequireMangaDexReadingAvailability() {
        okhttp3.HttpUrl url = MangaCatalogData.listUrl("genre_x", "x", 20);
        assertEquals("x", url.queryParameter("includedTags[]"));
        assertEquals("20", url.queryParameter("offset"));
        assertNull(url.queryParameter("availableTranslatedLanguage[]"));
        assertNull(url.queryParameter("hasAvailableChapters"));
        assertEquals(Arrays.asList("safe", "suggestive"), url.queryParameterValues("contentRating[]"));
    }
    @Test public void ratingAndOngoingUseSupportedApiFilters() {
        assertEquals("desc", MangaCatalogData.listUrl("rated", null, 0).queryParameter("order[rating]"));
        assertEquals("ongoing", MangaCatalogData.listUrl("ongoing", null, 0).queryParameter("status[]"));
        assertNull(MangaCatalogData.listUrl("popular", null, 0).queryParameter("status[]"));
    }
    @Test public void overlappingPagesKeepFirstOccurrenceAndOrder() {
        MangaItem first = new MangaItem("a", "A", "", "");
        assertEquals(Arrays.asList(first), MangaCatalogData.unique(Arrays.asList(null, first, new MangaItem("a", "duplicate", "", ""), new MangaItem())));
    }
}
