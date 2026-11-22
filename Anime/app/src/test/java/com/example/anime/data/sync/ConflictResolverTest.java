package com.example.anime.data.sync;

import com.example.anime.data.local.entity.WatchHistoryEntity;
import com.example.anime.data.local.entity.WatchedEpisodeEntity;
import com.example.anime.data.local.entity.ContinueWatchingEntity;
import com.example.anime.data.local.entity.FavoriteAnimeEntity;

import org.junit.Test;

import static org.junit.Assert.*;

public class ConflictResolverTest {

    @Test public void newerReplayKeepsItsOwnProgressWhenSyncReceivesThePreviousReplay() {
        com.example.anime.data.models.ContinueWatchingEntry remote =
                new com.example.anime.data.models.ContinueWatchingEntry("a", "t", "img", "url", "src");
        remote.setReplayStartedAt(1000L);
        remote.setEpisodeNumber(5);
        remote.setProgressMs(200_000L);
        remote.setLastWatchedAt(5000L);
        ContinueWatchingEntity local = new ContinueWatchingEntity("a", "t", "img", "url", "src");
        local.setReplayStartedAt(3000L);
        local.setEpisodeNumber(5);
        local.setProgressMs(8000L);
        local.setLastWatchedAt(4000L);

        assertEquals(1000L, remote.toEntity().getReplayStartedAt());
        assertSame(local, ConflictResolver.resolveContinueWatching(local, remote.toEntity()).resolved);
    }

    @Test public void newerRevocationSurvivesOldCompletedFlagAndKeepsHigherProgress() {
        WatchHistoryEntity local = new WatchHistoryEntity("a", "Ao no Hako Season 2", "", "url", "animeav1");
        local.setCompleted(false); local.setCompletionUpdatedAt(2000); local.setEpisodeNumber(3);
        local.setCompletionEvidenceJson("revoked");
        WatchHistoryEntity cloud = new WatchHistoryEntity("a", "Ao no Hako Season 2", "", "url", "animeav1");
        cloud.setCompleted(true); cloud.setCompletionUpdatedAt(1000); cloud.setEpisodeNumber(4); cloud.setProgressMs(5000);
        cloud.setUpdatedAt(9000); // A later progress upload is not a new completion decision.
        ConflictResolver.MergeResult<WatchHistoryEntity> merged = ConflictResolver.resolveWatchHistory(local, cloud);
        assertFalse(merged.resolved.isCompleted()); assertEquals(2000, merged.resolved.getCompletionUpdatedAt());
        assertEquals("revoked", merged.resolved.getCompletionEvidenceJson());
        assertEquals(4, merged.resolved.getEpisodeNumber()); assertEquals(5000, merged.resolved.getProgressMs());
        assertTrue(merged.cloudWins); assertTrue(merged.localWins); // Apply composite locally and publish it.
    }

    @Test public void remoteRevocationBeatsLegacyLocalCompletionWithoutLosingLocalProgress() {
        WatchHistoryEntity local = new WatchHistoryEntity("a", "t", "", "url", "s");
        local.setCompleted(true); local.setEpisodeNumber(7); local.setProgressMs(8000);
        WatchHistoryEntity cloud = new WatchHistoryEntity("a", "t", "", "url", "s");
        cloud.setCompleted(false); cloud.setCompletionUpdatedAt(4000); cloud.setEpisodeNumber(3);
        WatchHistoryEntity result = ConflictResolver.resolveWatchHistory(local, cloud).resolved;
        assertFalse(result.isCompleted()); assertEquals(4000, result.getCompletionUpdatedAt());
        assertEquals(7, result.getEpisodeNumber()); assertEquals(8000, result.getProgressMs());
    }

    @Test public void laterValidatedCompletionCanFollowARevocation() {
        WatchHistoryEntity local = new WatchHistoryEntity("a", "t", "", "url", "s");
        local.setCompleted(false); local.setCompletionUpdatedAt(1000);
        WatchHistoryEntity cloud = new WatchHistoryEntity("a", "t", "", "url", "s");
        cloud.setCompleted(true); cloud.setCompletionUpdatedAt(2000);
        assertTrue(ConflictResolver.resolveWatchHistory(local, cloud).resolved.isCompleted());
    }

    @Test public void equalDecisionClockConservativelyKeepsRevocation() {
        WatchHistoryEntity local = new WatchHistoryEntity("a", "t", "", "url", "s");
        local.setCompleted(false); local.setCompletionUpdatedAt(2000);
        WatchHistoryEntity cloud = new WatchHistoryEntity("a", "t", "", "url", "s");
        cloud.setCompleted(true); cloud.setCompletionUpdatedAt(2000);
        assertFalse(ConflictResolver.resolveWatchHistory(local, cloud).resolved.isCompleted());
        assertFalse(ConflictResolver.resolveWatchHistory(cloud, local).resolved.isCompleted());
    }

    @Test public void remoteModelRetainsRevocationClockAndCatalogProof() {
        com.example.anime.data.models.WatchHistoryEntry remote = new com.example.anime.data.models.WatchHistoryEntry("a", "t", "", "url", "s");
        remote.setCompleted(false); remote.setCompletionUpdatedAt(3500); remote.setCompletionEvidenceJson("catalog");
        WatchHistoryEntity local = remote.toEntity();
        assertEquals(3500, local.getCompletionUpdatedAt()); assertEquals("catalog", local.getCompletionEvidenceJson());
        assertFalse(local.isCompleted());
    }

    @Test
    public void resolveWatchHistory_bothNull_returnsNull() {
        assertNull(ConflictResolver.resolveWatchHistory(null, null));
    }

    @Test
    public void resolveWatchHistory_localNull_cloudWins() {
        WatchHistoryEntity cloud = new WatchHistoryEntity("a1", "t", "img", "url", "src");
        ConflictResolver.MergeResult<WatchHistoryEntity> r = ConflictResolver.resolveWatchHistory(null, cloud);
        assertNotNull(r);
        assertTrue(r.cloudWins);
        assertFalse(r.localWins);
        assertEquals(cloud, r.resolved);
    }

    @Test
    public void resolveWatchHistory_cloudNull_localWins() {
        WatchHistoryEntity local = new WatchHistoryEntity("a1", "t", "img", "url", "src");
        ConflictResolver.MergeResult<WatchHistoryEntity> r = ConflictResolver.resolveWatchHistory(local, null);
        assertNotNull(r);
        assertTrue(r.localWins);
        assertFalse(r.cloudWins);
        assertEquals(local, r.resolved);
    }

    @Test
    public void resolveWatchHistory_higherVersion_wins() {
        WatchHistoryEntity local = new WatchHistoryEntity("a1", "t", "img", "url", "src");
        local.setVersion(1);
        WatchHistoryEntity cloud = new WatchHistoryEntity("a1", "t", "img", "url", "src");
        cloud.setVersion(3);
        ConflictResolver.MergeResult<WatchHistoryEntity> r = ConflictResolver.resolveWatchHistory(local, cloud);
        assertTrue(r.cloudWins);
        assertEquals(3, r.resolved.getVersion());
    }

    @Test
    public void resolveWatchHistory_sameVersion_higherEpisode_wins() {
        WatchHistoryEntity local = new WatchHistoryEntity("a1", "t", "img", "url", "src");
        local.setVersion(2);
        local.setEpisodeNumber(5);
        WatchHistoryEntity cloud = new WatchHistoryEntity("a1", "t", "img", "url", "src");
        cloud.setVersion(2);
        cloud.setEpisodeNumber(8);
        ConflictResolver.MergeResult<WatchHistoryEntity> r = ConflictResolver.resolveWatchHistory(local, cloud);
        assertTrue(r.cloudWins);
        assertEquals(8, r.resolved.getEpisodeNumber());
    }

    @Test
    public void resolveWatchHistory_sameVersionEpisode_higherProgress_wins() {
        WatchHistoryEntity local = new WatchHistoryEntity("a1", "t", "img", "url", "src");
        local.setVersion(2);
        local.setEpisodeNumber(5);
        local.setProgressPercent(40);
        WatchHistoryEntity cloud = new WatchHistoryEntity("a1", "t", "img", "url", "src");
        cloud.setVersion(2);
        cloud.setEpisodeNumber(5);
        cloud.setProgressPercent(70);
        ConflictResolver.MergeResult<WatchHistoryEntity> r = ConflictResolver.resolveWatchHistory(local, cloud);
        assertTrue(r.cloudWins);
        assertEquals(70, r.resolved.getProgressPercent());
    }

    @Test
    public void resolveWatchHistory_allEqual_latestWatchedAt_wins() {
        WatchHistoryEntity local = new WatchHistoryEntity("a1", "t", "img", "url", "src");
        local.setVersion(1);
        local.setEpisodeNumber(5);
        local.setProgressPercent(50);
        local.setWatchedAt(1000);
        WatchHistoryEntity cloud = new WatchHistoryEntity("a1", "t", "img", "url", "src");
        cloud.setVersion(1);
        cloud.setEpisodeNumber(5);
        cloud.setProgressPercent(50);
        cloud.setWatchedAt(2000);
        ConflictResolver.MergeResult<WatchHistoryEntity> r = ConflictResolver.resolveWatchHistory(local, cloud);
        assertTrue(r.cloudWins);
    }

    @Test
    public void resolveWatchedEpisode_completedWins() {
        WatchedEpisodeEntity local = new WatchedEpisodeEntity("url", "detail", 1, "u1", "title", "img", 0, 0, false);
        local.setVersion(1);
        WatchedEpisodeEntity cloud = new WatchedEpisodeEntity("url", "detail", 1, "u1", "title", "img", 0, 0, true);
        cloud.setVersion(1);
        ConflictResolver.MergeResult<WatchedEpisodeEntity> r = ConflictResolver.resolveWatchedEpisode(local, cloud);
        assertTrue(r.cloudWins);
        assertTrue(r.resolved.isCompleted());
    }

    @Test
    public void resolveWatchedEpisode_higherProgressMs_wins() {
        WatchedEpisodeEntity local = new WatchedEpisodeEntity("url", "detail", 1, "u1", "title", "img", 50000, 120000, false);
        local.setVersion(1);
        WatchedEpisodeEntity cloud = new WatchedEpisodeEntity("url", "detail", 1, "u1", "title", "img", 100000, 120000, false);
        cloud.setVersion(1);
        ConflictResolver.MergeResult<WatchedEpisodeEntity> r = ConflictResolver.resolveWatchedEpisode(local, cloud);
        assertTrue(r.cloudWins);
        assertEquals(100000, r.resolved.getProgressMs());
    }

    @Test
    public void resolveFavorite_higherVersion_wins() {
        FavoriteAnimeEntity local = new FavoriteAnimeEntity("a1", "t", "img", "url", "5", "desc");
        local.setVersion(1);
        FavoriteAnimeEntity cloud = new FavoriteAnimeEntity("a1", "t", "img", "url", "5", "desc");
        cloud.setVersion(4);
        ConflictResolver.MergeResult<FavoriteAnimeEntity> r = ConflictResolver.resolveFavorite(local, cloud);
        assertTrue(r.cloudWins);
    }

    @Test
    public void resolveContinueWatching_differentEpisodes_recentWatchedAt_wins() {
        ContinueWatchingEntity local = new ContinueWatchingEntity("a1", "t", "img", "url", "src");
        local.setVersion(1);
        local.setEpisodeNumber(3);
        local.setLastWatchedAt(1000);
        ContinueWatchingEntity cloud = new ContinueWatchingEntity("a1", "t", "img", "url", "src");
        cloud.setVersion(1);
        cloud.setEpisodeNumber(6);
        cloud.setLastWatchedAt(5000);
        ConflictResolver.MergeResult<ContinueWatchingEntity> r = ConflictResolver.resolveContinueWatching(local, cloud);
        assertTrue("Cloud should win (more recent lastWatchedAt)", r.cloudWins);
        assertEquals(6, r.resolved.getEpisodeNumber());
    }

    @Test
    public void resolveContinueWatching_sameEpisode_higherProgressMs_wins() {
        ContinueWatchingEntity local = new ContinueWatchingEntity("a1", "t", "img", "url", "src");
        local.setVersion(1);
        local.setEpisodeNumber(5);
        local.setProgressMs(30000);
        ContinueWatchingEntity cloud = new ContinueWatchingEntity("a1", "t", "img", "url", "src");
        cloud.setVersion(1);
        cloud.setEpisodeNumber(5);
        cloud.setProgressMs(90000);
        ConflictResolver.MergeResult<ContinueWatchingEntity> r = ConflictResolver.resolveContinueWatching(local, cloud);
        assertTrue("Cloud should win (higher progress)", r.cloudWins);
        assertEquals(90000, r.resolved.getProgressMs());
    }

    @Test
    public void resolveContinueWatching_tie_higherVersion_wins() {
        ContinueWatchingEntity local = new ContinueWatchingEntity("a1", "t", "img", "url", "src");
        local.setVersion(1);
        local.setEpisodeNumber(5);
        local.setProgressMs(50000);
        local.setLastWatchedAt(1000);
        ContinueWatchingEntity cloud = new ContinueWatchingEntity("a1", "t", "img", "url", "src");
        cloud.setVersion(3);
        cloud.setEpisodeNumber(5);
        cloud.setProgressMs(50000);
        cloud.setLastWatchedAt(1000);
        ConflictResolver.MergeResult<ContinueWatchingEntity> r = ConflictResolver.resolveContinueWatching(local, cloud);
        assertTrue("Cloud should win (higher version when tied)", r.cloudWins);
        assertEquals(3, r.resolved.getVersion());
    }

    @Test public void olderCloudFormatKeepsTheOriginalDateForTheSameEpisode() {
        ContinueWatchingEntity local = new ContinueWatchingEntity("a1", "t", "img", "url", "src");
        local.setEpisodeNumber(5); local.setProgressMs(30_000); local.setNewEpisodeDetectedAt(100);
        ContinueWatchingEntity cloud = new ContinueWatchingEntity("a1", "t", "img", "url", "src");
        cloud.setEpisodeNumber(5); cloud.setProgressMs(90_000);
        ConflictResolver.MergeResult<ContinueWatchingEntity> result = ConflictResolver.resolveContinueWatching(local, cloud);
        assertTrue(result.cloudWins);
        assertEquals(100, result.resolved.getNewEpisodeDetectedAt());
    }

    @Test public void syncingTheSameReleaseCannotRenewItsOriginalDate() {
        ContinueWatchingEntity local = new ContinueWatchingEntity("a1", "t", "img", "url", "src");
        local.setEpisodeNumber(5); local.setProgressMs(30_000); local.setNewEpisodeDetectedAt(100);
        ContinueWatchingEntity cloud = new ContinueWatchingEntity("a1", "t", "img", "url", "src");
        cloud.setEpisodeNumber(5); cloud.setProgressMs(90_000); cloud.setNewEpisodeDetectedAt(500);
        assertEquals(100, ConflictResolver.resolveContinueWatching(local, cloud).resolved.getNewEpisodeDetectedAt());
    }

    @Test public void differentEpisodesNeverShareTheirReleaseDates() {
        ContinueWatchingEntity local = new ContinueWatchingEntity("a1", "t", "img", "url", "src");
        local.setEpisodeNumber(5); local.setLastWatchedAt(100); local.setNewEpisodeDetectedAt(150);
        ContinueWatchingEntity cloud = new ContinueWatchingEntity("a1", "t", "img", "url", "src");
        cloud.setEpisodeNumber(6); cloud.setLastWatchedAt(200);
        ConflictResolver.MergeResult<ContinueWatchingEntity> result = ConflictResolver.resolveContinueWatching(local, cloud);
        assertTrue(result.cloudWins);
        assertEquals(0, result.resolved.getNewEpisodeDetectedAt());
    }
}
