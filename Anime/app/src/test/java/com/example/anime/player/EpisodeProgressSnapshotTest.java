package com.example.anime.player;

import com.example.anime.models.AnimeItem;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.example.anime.player.EpisodeProgressSyncCoordinatorTest.item;

public class EpisodeProgressSnapshotTest {
    @Test public void captureDoesNotKeepMutableAnimeItemReference() {
        AnimeItem item = item(4); item.setProgressMs(123_000); item.setNewEpisode(true);
        item.setReplayStartedAt(123L);
        EpisodeProgressSnapshot snapshot = new EpisodeProgressSnapshot(item, 4, 240_000);
        item.setTitulo("modified"); item.setDetailUrl("other"); item.setProgressMs(0);
        assertEquals("Serie 4", snapshot.title); assertEquals(123_000, snapshot.itemProgressMs);
        assertTrue(snapshot.newEpisode); assertEquals(123L, snapshot.replayStartedAt);
        AnimeItem copy = snapshot.toAnimeItem(); copy.setTitulo("modified again");
        assertEquals("Serie 4", snapshot.toAnimeItem().getTitulo());
    }
    @Test public void actualRoomRecordsKeepIdentityFieldsAndProgress() {
        AnimeItem item = item(4); item.setNewEpisode(true);
        EpisodeProgressSnapshot snapshot = new EpisodeProgressSnapshot(item, 4, 240_000);
        EpisodeProgressSnapshot.Records rows = snapshot.records("canon", 120_000, 240_000, 999);
        assertEquals("canon", rows.history.getAnimeId()); assertEquals("canon", rows.continuing.getAnimeId());
        assertEquals(snapshot.url, rows.history.getLastEpisodeUrl()); assertEquals(snapshot.url, rows.continuing.getEpisodeUrl());
        assertEquals(4, rows.history.getLastEpisodeNumber()); assertEquals(4, rows.continuing.getEpisodeNumber());
        assertEquals("Serie 4", rows.history.getTitulo()); assertEquals("poster4", rows.continuing.getImagenUrl());
        assertEquals("jkanime", rows.history.getFuente()); assertEquals(120_000, rows.history.getProgressMs());
        assertEquals(240_000, rows.continuing.getDurationMs()); assertEquals(50, rows.continuing.getProgressPercent());
        assertTrue(rows.continuing.isHasNewEpisode()); assertEquals(999, rows.history.getWatchedAt());
    }
    @Test public void unknownDurationKeepsDefaultPercentAndNoInventedDuration() {
        EpisodeProgressSnapshot snapshot = new EpisodeProgressSnapshot(item(1), 1, 0);
        EpisodeProgressSnapshot.Records rows = snapshot.records("canon", 60_000, 0, 999);
        assertEquals(0, rows.history.getDurationMs()); assertEquals(0, rows.continuing.getProgressPercent());
    }
    @Test public void progressPercentageKeepsHundredPercentCap() {
        EpisodeProgressSnapshot snapshot = new EpisodeProgressSnapshot(item(1), 1, 100_000);
        assertEquals(100, snapshot.records("canon", 110_000, 100_000, 999).continuing.getProgressPercent());
    }
    @Test public void preferenceKeysKeepNormalizationAndPrefixes() {
        assertEquals("progress_ms_https://jkanime.net/serie/4", EpisodePlaybackStorageHelper.getProgressMsKey("https://jkanime.net/serie/4/?x=1#t"));
        assertEquals("progress_sec_https://jkanime.net/serie/4", EpisodePlaybackStorageHelper.getProgressSecKey("https://jkanime.net/serie/4/"));
        assertNull(EpisodePlaybackStorageHelper.getProgressMsKey(null));
    }

    @Test public void savingProgressMovesActivityWithoutRenewingOrDroppingTheReleaseDate() {
        AnimeItem item = item(4); item.setNewEpisodeDetectedAt(100);
        EpisodeProgressSnapshot snapshot = new EpisodeProgressSnapshot(item, 4, 240_000);
        item.setNewEpisodeDetectedAt(500);
        EpisodeProgressSnapshot.Records rows = snapshot.records("canon", 20_000, 240_000, 900);
        assertEquals(100, snapshot.toAnimeItem().getNewEpisodeDetectedAt());
        assertEquals(100, rows.continuing.getNewEpisodeDetectedAt());
        assertEquals(900, rows.continuing.getLastWatchedAt());
    }
}
