package com.example.anime.network;

import com.google.gson.JsonObject;
import org.junit.Test;
import java.io.IOException;
import static org.junit.Assert.*;

public class AniListDiscoveryClientTest {
    @Test public void popularPayloadUsesPopularityAndExcludesAdultContent() {
        JsonObject payload = AniListDiscoveryClient.payload(null, null, 2, 25);
        assertTrue(payload.get("query").getAsString().contains("sort: POPULARITY_DESC"));
        assertTrue(payload.get("query").getAsString().contains("isAdult: false"));
        JsonObject variables = payload.getAsJsonObject("variables");
        assertEquals(2, variables.get("page").getAsInt());
        assertEquals(25, variables.get("perPage").getAsInt());
        assertFalse(variables.has("year"));
        assertFalse(variables.has("season"));
    }

    @Test public void seasonPayloadKeepsYearAndSeasonInsteadOfUsingGenre() {
        JsonObject payload = AniListDiscoveryClient.payload(2024, "spring", 1, 16);
        assertEquals(2024, payload.getAsJsonObject("variables").get("year").getAsInt());
        assertEquals("SPRING", payload.getAsJsonObject("variables").get("season").getAsString());
        assertFalse(payload.get("query").getAsString().contains("genre"));
    }

    @Test public void pageAndSizeAreBounded() {
        JsonObject variables = AniListDiscoveryClient.payload(null, null, 0, 200).getAsJsonObject("variables");
        assertEquals(1, variables.get("page").getAsInt());
        assertEquals(25, variables.get("perPage").getAsInt());
    }

    @Test public void parsesTitlesAndRealNextPageFlag() throws Exception {
        AniListDiscoveryClient.TitlesPage page = AniListDiscoveryClient.parse(
                "{\"data\":{\"Page\":{\"pageInfo\":{\"hasNextPage\":true},\"media\":["
                + "{\"title\":{\"romaji\":\"Title A\",\"english\":\"English A\"}},"
                + "{\"title\":{\"romaji\":null,\"english\":\"Title B\"}}]}}}");
        assertEquals(2, page.titles.size());
        assertEquals("Title A", page.titles.get(0));
        assertEquals("Title B", page.titles.get(1));
        assertTrue(page.hasNextPage);
    }

    @Test public void emptyPageCanTerminatePagination() throws Exception {
        AniListDiscoveryClient.TitlesPage page = AniListDiscoveryClient.parse(
                "{\"data\":{\"Page\":{\"pageInfo\":{\"hasNextPage\":false},\"media\":[]}}}");
        assertTrue(page.titles.isEmpty());
        assertFalse(page.hasNextPage);
    }

    @Test public void graphqlErrorsDoNotBecomeSuccessfulEmptyCache() {
        assertThrows(IOException.class, () -> AniListDiscoveryClient.parse("{\"errors\":[{\"message\":\"rate limited\"}]}"));
    }

    @Test public void malformedBodyIsReportedAsFailure() {
        assertThrows(IOException.class, () -> AniListDiscoveryClient.parse("<html>unavailable</html>"));
        assertThrows(IOException.class, () -> AniListDiscoveryClient.parse("{\"data\":null}"));
    }
}
