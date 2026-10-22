package com.example.anime.network;

import com.example.anime.models.AnimeItem;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class PosterRecoveryTest {
    private static final String EXPIRED = "https://media.kitsu.app/anime/50021/poster_image/a.jpg"
            + "?X-Amz-Date=20261021T172108Z&X-Amz-Expires=900&X-Amz-Signature=a";

    @Test public void renewalUsesExactSeasonAndSourceFailureStillKeepsTheRenewedPoster() {
        AnimeItem item = new AnimeItem("Kusuriya 3rd Season", "", EXPIRED, "https://anime.test/season3", 0);
        List<String> result = PosterRecovery.candidates(item, EXPIRED, new PosterRecovery.Sources() {
            @Override public String renewKitsu(String id) { assertEquals("50021", id); return "https://image.test/new.jpg"; }
            @Override public String sourcePoster(AnimeItem exact) throws Exception {
                assertSame(item, exact); throw new Exception("offline");
            }
        });
        assertEquals(Arrays.asList("https://image.test/new.jpg"), result);
    }

    @Test public void expiredApiResponseFallsBackToTheSameSourcePage() {
        AnimeItem item = new AnimeItem(); item.setKitsuAnimeId("50021");
        List<String> result = PosterRecovery.candidates(item, "", new PosterRecovery.Sources() {
            @Override public String renewKitsu(String id) { return EXPIRED; }
            @Override public String sourcePoster(AnimeItem exact) { return "https://image.test/source.jpg"; }
        });
        assertEquals(Arrays.asList("https://image.test/source.jpg"), result);
    }

    @Test public void parsingSkipsAnExpiredOriginalAndKeepsAnAvailableSize() {
        String body = "{\"data\":{\"attributes\":{\"posterImage\":{\"original\":\"" + EXPIRED
                + "\",\"large\":\"https://image.test/large.jpg\"}}}}";
        assertEquals("https://image.test/large.jpg", PosterRecovery.parseKitsuPoster(body));
        assertEquals("", PosterRecovery.parseKitsuPoster("{\"errors\":[]}"));
    }
}
