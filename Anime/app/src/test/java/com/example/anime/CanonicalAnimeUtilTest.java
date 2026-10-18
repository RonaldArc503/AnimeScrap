package com.example.anime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.anime.utils.CanonicalAnimeUtil;

import org.junit.Test;

public class CanonicalAnimeUtilTest {

    @Test
    public void testNormalizeAnimeTitle() {
        assertEquals("Shingeki no Kyojin", CanonicalAnimeUtil.normalizeAnimeTitle("Shingeki no Kyojin (Audio Latino)"));
        assertEquals("Shingeki no Kyojin", CanonicalAnimeUtil.normalizeAnimeTitle("Shingeki no Kyojin [Sub Español]"));
        assertEquals("Solo Leveling", CanonicalAnimeUtil.normalizeAnimeTitle("Solo Leveling - Latino"));
        assertEquals("Naruto Shippuden", CanonicalAnimeUtil.normalizeAnimeTitle("Naruto Shippuden (Latino)"));
        assertEquals("Jujutsu Kaisen", CanonicalAnimeUtil.normalizeAnimeTitle("Jujutsu Kaisen"));
    }

    @Test
    public void testExtractSlugFromUrl() {
        assertEquals("shingeki-no-kyojin",
                CanonicalAnimeUtil.extractSlugFromUrl("https://animeav1.com/media/shingeki-no-kyojin/4/"));
        assertEquals("shingeki-no-kyojin",
                CanonicalAnimeUtil.extractSlugFromUrl("https://jkanime.net/shingeki-no-kyojin/4/"));
        assertEquals("solo-leveling",
                CanonicalAnimeUtil.extractSlugFromUrl("https://animeav1.com/media/solo-leveling-audio-latino/1/"));
        assertEquals("solo-leveling",
                CanonicalAnimeUtil.extractSlugFromUrl("https://jkanime.net/solo-leveling/12/"));
    }

    @Test
    public void testIsSameAnimeCrossSource() {
        // Mismo título y slug entre AnimeAV1 y JKAnime
        assertTrue(CanonicalAnimeUtil.isSameAnime(
                "Shingeki no Kyojin",
                "https://animeav1.com/media/shingeki-no-kyojin/6/",
                "Shingeki no Kyojin",
                "https://jkanime.net/shingeki-no-kyojin/4/"
        ));

        // AnimeAV1 con sufijo Latino y JKAnime sin sufijo
        assertTrue(CanonicalAnimeUtil.isSameAnime(
                "Solo Leveling (Audio Latino)",
                "https://animeav1.com/media/solo-leveling/4/",
                "Solo Leveling",
                "https://jkanime.net/solo-leveling/1/"
        ));

        // Mismo slug pero títulos ligeramente variantes
        assertTrue(CanonicalAnimeUtil.isSameAnime(
                "Boku no Hero Academia Season 7",
                "https://animeav1.com/media/boku-no-hero-academia-7/2/",
                "Boku no Hero Academia 7th Season",
                "https://jkanime.net/boku-no-hero-academia-7/1/"
        ));

        // Animes diferentes
        assertFalse(CanonicalAnimeUtil.isSameAnime(
                "Naruto Shippuden",
                "https://animeav1.com/media/naruto-shippuden/10/",
                "Boruto: Naruto Next Generations",
                "https://jkanime.net/boruto-naruto-next-generations/10/"
        ));
    }

    @Test
    public void testCanonicalEpisodeKey() {
        String canonId = CanonicalAnimeUtil.getCanonicalAnimeId("Shingeki no Kyojin", "https://animeav1.com/media/shingeki-no-kyojin/4/");
        assertEquals("canon_shingeki_no_kyojin", canonId);

        String epKey = CanonicalAnimeUtil.getCanonicalEpisodeKey(canonId, 4);
        assertEquals("canon_shingeki_no_kyojin#ep_4", epKey);
    }

    @Test
    public void testConsolidateWatchHistory() {
        com.example.anime.data.local.entity.WatchHistoryEntity entry1 =
                new com.example.anime.data.local.entity.WatchHistoryEntity(
                        "animeav1_shingeki", "Shingeki no Kyojin", "img1", "https://animeav1.com/media/shingeki-no-kyojin/4/", "AnimeAV1"
                );
        entry1.setEpisodeNumber(4);
        entry1.setWatchedAt(1000L);

        com.example.anime.data.local.entity.WatchHistoryEntity entry2 =
                new com.example.anime.data.local.entity.WatchHistoryEntity(
                        "jkanime_shingeki", "Shingeki no Kyojin", "img2", "https://jkanime.net/shingeki-no-kyojin/5/", "JKAnime"
                );
        entry2.setEpisodeNumber(5);
        entry2.setWatchedAt(2000L);

        com.example.anime.data.local.entity.WatchHistoryEntity entry3 =
                new com.example.anime.data.local.entity.WatchHistoryEntity(
                        "naruto", "Naruto Shippuden", "img3", "https://animeav1.com/media/naruto-shippuden/10/", "AnimeAV1"
                );
        entry3.setEpisodeNumber(10);
        entry3.setWatchedAt(1500L);

        java.util.List<com.example.anime.data.local.entity.WatchHistoryEntity> raw =
                java.util.Arrays.asList(entry1, entry2, entry3);

        java.util.List<com.example.anime.data.local.entity.WatchHistoryEntity> consolidated =
                com.example.anime.data.local.LocalPersistenceManager.consolidateWatchHistory(raw);

        assertEquals(2, consolidated.size());
        assertEquals("jkanime_shingeki", consolidated.get(0).getAnimeId());
        assertEquals(5, consolidated.get(0).getEpisodeNumber());
        assertEquals("naruto", consolidated.get(1).getAnimeId());
    }
}
