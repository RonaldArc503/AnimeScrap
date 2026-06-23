package com.example.anime.data.sync;

import com.example.anime.data.local.entity.WatchHistoryEntity;
import com.example.anime.data.local.entity.WatchedEpisodeEntity;
import com.example.anime.data.local.entity.ContinueWatchingEntity;
import com.example.anime.data.local.entity.FavoriteAnimeEntity;

import org.junit.Test;

import static org.junit.Assert.*;

public class ConflictResolverTest {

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
    public void resolveContinueWatching_higherVersion_wins() {
        ContinueWatchingEntity local = new ContinueWatchingEntity("a1", "t", "img", "url", "src");
        local.setVersion(1);
        local.setEpisodeNumber(3);
        ContinueWatchingEntity cloud = new ContinueWatchingEntity("a1", "t", "img", "url", "src");
        cloud.setVersion(5);
        cloud.setEpisodeNumber(6);
        ConflictResolver.MergeResult<ContinueWatchingEntity> r = ConflictResolver.resolveContinueWatching(local, cloud);
        assertTrue(r.cloudWins);
        assertEquals(6, r.resolved.getEpisodeNumber());
    }
}
