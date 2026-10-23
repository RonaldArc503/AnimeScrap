package com.example.anime.player;

import com.example.anime.managers.AnimeSourceResolver;
import com.example.anime.models.AnimeItem;
import org.junit.Test;
import static org.junit.Assert.*;

public class EpisodeCrossSourceResolverTest {
    @Test public void failedAv1SearchCanRecoverOnNextEpisodeAndRetainEpisodeNumber() {
        EpisodeCrossSourceResolver resolver = new EpisodeCrossSourceResolver();
        boolean[] available = {false};
        AnimeSourceResolver catalog = new AnimeSourceResolver() {
            @Override public AnimeItem resolveAnimeAV1Only(String title, boolean retryTransient) {
                assertTrue(retryTransient);
                return available[0] ? new AnimeItem("Serie", "", "", "https://animeav1.com/media/serie", 0) : null;
            }
        };
        AnimeItem item = new AnimeItem("Serie", "", "", "https://jkanime.net/serie/1/", 0);
        assertNull(resolver.resolveAnimeAv1EpisodeUrlForJkEpisode(item.getDetailUrl(), item, catalog));
        available[0] = true;
        assertEquals("https://animeav1.com/media/serie/2",
                resolver.resolveAnimeAv1EpisodeUrlForJkEpisode("https://jkanime.net/serie/2/", item, catalog));
    }
}
