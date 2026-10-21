package com.example.anime.network;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import okhttp3.HttpUrl;
import org.junit.Test;
import static org.junit.Assert.*;

public class KitsuDiscoveryClientTest {
    private static String batch(int offset, int count, boolean next) {
        JsonArray data = new JsonArray();
        for (int i = offset; i < offset + count; i++) {
            JsonObject item = new JsonObject(), attr = new JsonObject(), titles = new JsonObject();
            item.addProperty("type", "anime");
            titles.addProperty("en_jp", "Title " + i);
            attr.add("titles", titles);
            item.add("attributes", attr);
            data.add(item);
        }
        JsonObject root = new JsonObject(), links = new JsonObject();
        root.add("data", data);
        if (next) links.addProperty("next", "https://kitsu.app/api/edge/anime?page[offset]=" + (offset + count));
        root.add("links", links);
        return root.toString();
    }

    @Test public void popularTwentyFiveUsesTwentyPlusFiveWithoutSkippingOrRepeating() throws Exception {
        List<Integer> offsets = new ArrayList<>(), limits = new ArrayList<>();
        KitsuDiscoveryClient.Batch page = KitsuDiscoveryClient.fetch(null, null, 2, 25, (url, remaining) -> {
            int offset = Integer.parseInt(url.queryParameter("page[offset]"));
            int limit = Integer.parseInt(url.queryParameter("page[limit]"));
            assertTrue(remaining > 0 && remaining <= 8000);
            offsets.add(offset); limits.add(limit);
            return batch(offset, limit, true);
        });
        assertEquals(Arrays.asList(25, 45), offsets);
        assertEquals(Arrays.asList(20, 5), limits);
        assertEquals(25, page.items.size());
        assertEquals("Title 25", page.items.get(0).title);
        assertEquals("Title 49", page.items.get(24).title);
        assertTrue(page.hasNext);
    }

    @Test public void seasonKeepsActualFiltersAndHasOneRequestForSixteenItems() throws Exception {
        List<HttpUrl> calls = new ArrayList<>();
        KitsuDiscoveryClient.fetch(2024, "SPRING", 1, 16, (url, remaining) -> {
            calls.add(url);
            assertEquals("2024", url.queryParameter("filter[seasonYear]"));
            assertEquals("spring", url.queryParameter("filter[season]"));
            assertEquals("popularityRank", url.queryParameter("sort"));
            assertNull(url.queryParameter("filter[categories]"));
            return batch(0, 16, true);
        });
        assertEquals(1, calls.size());
    }

    @Test public void lastPageStopsAtActualEnd() throws Exception {
        List<String> calls = new ArrayList<>();
        KitsuDiscoveryClient.Batch page = KitsuDiscoveryClient.fetch(null, null, 1, 25, (url, remaining) -> {
            calls.add(url.toString()); return batch(0, 7, false);
        });
        assertEquals(1, calls.size());
        assertEquals(7, page.items.size());
        assertFalse(page.hasNext);
    }

    @Test public void emptyResponseWithNextLinkCannotLoop() throws Exception {
        KitsuDiscoveryClient.Batch page = KitsuDiscoveryClient.fetch(null, null, 1, 25,
                (url, remaining) -> batch(0, 0, true));
        assertTrue(page.items.isEmpty()); assertFalse(page.hasNext);
    }

    @Test public void partialNetworkFailureDoesNotReturnSuccessfulPartialPage() {
        assertThrows(IOException.class, () -> KitsuDiscoveryClient.fetch(null, null, 1, 25, (url, remaining) -> {
            if ("20".equals(url.queryParameter("page[offset]"))) throw new IOException("unavailable");
            return batch(0, 20, true);
        }));
    }

    @Test public void oversizedResponseCannotBleedIntoNextPage() {
        assertThrows(IOException.class, () -> KitsuDiscoveryClient.fetch(null, null, 1, 16,
                (url, remaining) -> batch(0, 20, true)));
    }

    @Test public void malformedAndErrorResponsesAreNotSuccessfulEmptyLists() {
        for (String body : Arrays.asList("<html>error</html>", "{\"errors\":[]}", "{\"data\":null}")) {
            assertThrows(IOException.class, () -> KitsuDiscoveryClient.parse(body));
        }
        assertThrows(IOException.class, () -> KitsuDiscoveryClient.url(2024, "invalid", 0, 16));
    }

    @Test public void missingTitlesAndMatureContentStillConsumeTheirRawWindowPositions() throws Exception {
        String body = "{\"data\":["
                + "{\"type\":\"anime\",\"attributes\":{\"titles\":{\"en_jp\":\"Romaji\"},\"canonicalTitle\":\"English\",\"nsfw\":null}},"
                + "{\"type\":\"anime\",\"attributes\":{\"canonicalTitle\":\"Adult\",\"nsfw\":true}},"
                + "{\"type\":\"anime\",\"attributes\":{}},"
                + "{\"type\":\"anime\",\"attributes\":{\"canonicalTitle\":\"Other\",\"ageRating\":\"R18\"}}"
                + "],\"links\":{\"next\":null}}";
        KitsuDiscoveryClient.Batch parsed = KitsuDiscoveryClient.parse(body);
        assertEquals(4, parsed.rawCount);
        assertEquals(1, parsed.items.size());
        assertEquals("Romaji", parsed.items.get(0).title);
        assertFalse(parsed.hasNext);
    }

    @Test public void featuredSeasonKeepsBannerSeparateAndNeverUsesItAsPoster() throws Exception {
        KitsuDiscoveryClient.Batch batch = KitsuDiscoveryClient.parse("{\"data\":[{\"type\":\"anime\",\"attributes\":{"
                + "\"canonicalTitle\":\"Anime\",\"coverImage\":{\"original\":\"https://image.test/cover\"},"
                + "\"synopsis\":\"Synopsis\"}}],\"links\":{}}");
        assertEquals("", batch.items.get(0).image);
        assertEquals("https://image.test/cover", batch.items.get(0).banner);
        assertEquals("Synopsis", batch.items.get(0).synopsis);
    }

    @Test public void portraitPosterWinsEvenWhenWideCoverIsPresent() throws Exception {
        KitsuDiscoveryClient.Batch batch = KitsuDiscoveryClient.parse("{\"data\":[{\"type\":\"anime\",\"attributes\":{"
                + "\"canonicalTitle\":\"Anime\",\"coverImage\":{\"original\":\"https://image.test/banner\"},"
                + "\"posterImage\":{\"original\":\"https://image.test/poster\"}}}],\"links\":{}}");
        assertEquals("https://image.test/poster", batch.items.get(0).image);
        assertEquals("https://image.test/banner", batch.items.get(0).banner);
    }
}
