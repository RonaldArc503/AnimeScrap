package com.example.anime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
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

    @Test public void consolidationKeepsCompletionWhenNewerDuplicateOnlyHasPlayback() {
        com.example.anime.data.local.entity.WatchHistoryEntity finished = history("canonical", true, 3000L, 1000L);
        com.example.anime.data.local.entity.WatchHistoryEntity duplicate = history("legacy", false, 0L, 2000L);
        duplicate.setEpisodeNumber(13);
        for (java.util.List<com.example.anime.data.local.entity.WatchHistoryEntity> rows : java.util.Arrays.asList(
                java.util.Arrays.asList(finished, duplicate), java.util.Arrays.asList(duplicate, finished))) {
            java.util.List<com.example.anime.data.local.entity.WatchHistoryEntity> result =
                    com.example.anime.data.local.LocalPersistenceManager.consolidateWatchHistory(rows);
            assertEquals(1, result.size());
            assertTrue(result.get(0).isCompleted());
            assertEquals(3000L, result.get(0).getCompletionUpdatedAt());
            assertEquals("proof", result.get(0).getCompletionEvidenceJson());
            assertEquals(13, result.get(0).getEpisodeNumber());
        }
    }

    @Test public void consolidationKeepsNewerRevocationEvenWithOlderPlayback() {
        com.example.anime.data.local.entity.WatchHistoryEntity finished = history("canonical", true, 3000L, 5000L);
        com.example.anime.data.local.entity.WatchHistoryEntity revoked = history("legacy", false, 4000L, 1000L);
        revoked.setCompletionEvidenceJson(null);
        for (java.util.List<com.example.anime.data.local.entity.WatchHistoryEntity> rows : java.util.Arrays.asList(
                java.util.Arrays.asList(finished, revoked), java.util.Arrays.asList(revoked, finished))) {
            com.example.anime.data.local.entity.WatchHistoryEntity result =
                    com.example.anime.data.local.LocalPersistenceManager.consolidateWatchHistory(rows).get(0);
            assertFalse(result.isCompleted());
            assertEquals(4000L, result.getCompletionUpdatedAt());
            assertNull(result.getCompletionEvidenceJson());
            assertEquals(5000L, result.getWatchedAt());
        }
    }

    private com.example.anime.data.local.entity.WatchHistoryEntity history(
            String id, boolean completed, long decisionAt, long watchedAt) {
        com.example.anime.data.local.entity.WatchHistoryEntity row =
                new com.example.anime.data.local.entity.WatchHistoryEntity(id, "Anime de prueba", "poster",
                        "https://animeav1.com/media/anime-de-prueba", "animeav1");
        row.setEpisodeNumber(12);
        row.setCompleted(completed);
        row.setCompletedAt(completed ? decisionAt : 0L);
        row.setCompletionUpdatedAt(decisionAt);
        row.setCompletionEvidenceJson(completed ? "proof" : null);
        row.setWatchedAt(watchedAt);
        return row;
    }
}
