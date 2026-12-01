package com.example.anime.player;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class EpisodePosterTest {
    @Test public void resolvesTheExactSeriesPageForEachEpisodeProvider() {
        assertEquals("https://jkanime.net/anime-2/",
                EpisodePoster.seriesUrl("https://jkanime.net/anime-2/8/?source=home"));
        assertEquals("https://animeav1.com/media/anime-2/",
                EpisodePoster.seriesUrl("https://animeav1.com/media/anime-2/8"));
        assertEquals("https://animev1.com/anime-2/",
                EpisodePoster.seriesUrl("https://animev1.com/ver/anime-2-8"));
        assertEquals("https://latinoyt.com/anime/anime-2/",
                EpisodePoster.seriesUrl("https://latinoyt.com/anime/anime-2-capitulo-8/"));
    }

    @Test public void skipsPosterLookupsForUnrecognizedEpisodeHosts() {
        assertEquals("", EpisodePoster.seriesUrl("https://jkanime.net.example.org/anime/8/"));
        assertEquals("", EpisodePoster.seriesUrl(null));
    }
}
