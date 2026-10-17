package com.example.anime.player;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class EpisodeUrlHelperTest {
    @Test
    public void buildsNextAndPreviousJkEpisodes() {
        assertNavigation("https://jkanime.net/serie-2026/4/", "https://jkanime.net/serie-2026/");
    }

    @Test
    public void buildsNextAndPreviousAnimeAv1Episodes() {
        assertNavigation("https://animeav1.com/media/serie-2026/4", "https://animeav1.com/media/serie-2026/");
    }

    @Test
    public void buildsNextAndPreviousAnimeV1Episodes() {
        assertNavigation("https://animev1.com/ver/serie-2026-4", "https://animev1.com/ver/serie-2026-");
    }

    @Test
    public void buildsNextAndPreviousLatinoEpisodes() {
        assertNavigation("https://latinoyt.com/anime/serie-2026-capitulo-4/", "https://latinoyt.com/anime/serie-2026-capitulo-");
        assertNavigation("https://latinoyt.com/anime/serie-2026-episodio-4", "https://latinoyt.com/anime/serie-2026-episodio-");
    }

    @Test
    public void stripsQueryAndFragmentBeforeBuildingEpisodeUrls() {
        assertNavigation(" https://jkanime.net/serie-2026/4/?autoplay=1#player ", "https://jkanime.net/serie-2026/");
    }

    @Test
    public void nullUrlHasNoCurrentEpisode() {
        EpisodeUrlHelper.ParsedEpisodeUrl parsed = EpisodeUrlHelper.parseEpisodeUrl(null);
        assertEquals("", parsed.baseUrl);
        assertEquals(-1, parsed.episodeNumber);
        assertEquals("/", parsed.urlSuffix);
    }

    private static void assertNavigation(String url, String expectedBase) {
        EpisodeUrlHelper.ParsedEpisodeUrl parsed = EpisodeUrlHelper.parseEpisodeUrl(url);
        assertEquals(expectedBase, parsed.baseUrl);
        assertEquals(4, parsed.episodeNumber);
        assertEquals(expectedBase + "5/", EpisodeUrlHelper.buildEpisodeUrl(parsed.baseUrl, 5, parsed.urlSuffix));
        assertEquals(expectedBase + "3/", EpisodeUrlHelper.buildEpisodeUrl(parsed.baseUrl, 3, parsed.urlSuffix));
        assertEquals(expectedBase + "1/", EpisodeUrlHelper.buildEpisodeUrl(parsed.baseUrl, 1, parsed.urlSuffix));
    }
}
