package com.example.anime.tracking;

import com.example.anime.data.local.entity.WatchTrackingEntity;
import com.example.anime.utils.GsonInstance;
import org.junit.Test;
import static org.junit.Assert.*;

public class WatchTrackingSnapshotTest {
    private static final long DETECTED_AT = 1_000_000L;

    private WatchTrackingEntity row(WatchTrackingState state) {
        WatchTrackingEntity row = new WatchTrackingEntity();
        row.animeId = "season-2";
        row.stateJson = GsonInstance.getInstance().toJson(state);
        return row;
    }

    private WatchTrackingState releasedEpisode() {
        WatchTrackingState state = new WatchTrackingState();
        state.sources.put("animeav1", "https://animeav1.com/media/season-2");
        state.sources.put("jkanime", "https://jkanime.net/season-2");
        WatchTrackingState.Novelty event = new WatchTrackingState.Novelty();
        event.detectedAt = DETECTED_AT;
        state.novelty.put(3, event);
        return state;
    }

    @Test public void identityReadsBothLinkedSourcesWithoutMixingSeasons() {
        WatchTrackingSnapshot snapshot = new WatchTrackingSnapshot(row(releasedEpisode()));
        assertTrue(snapshot.hasSource("https://animeav1.com/media/season-2"));
        assertTrue(snapshot.hasSource("https://jkanime.net/season-2"));
        assertFalse(snapshot.hasSource("https://jkanime.net/season-1"));
        assertFalse(snapshot.hasSource(""));
        assertFalse(snapshot.hasSource(null));
    }

    @Test public void cachedBadgeStillRespectsWatchedProgressExpiryAndClock() {
        WatchTrackingSnapshot snapshot = new WatchTrackingSnapshot(row(releasedEpisode()));
        assertTrue(snapshot.isNew(3, 0, false, DETECTED_AT));
        assertFalse(snapshot.isNew(3, 0, true, DETECTED_AT));
        assertFalse(snapshot.isNew(3, WatchTrackingState.MEANINGFUL_PROGRESS_MS, false, DETECTED_AT));
        assertFalse(snapshot.isNew(3, 0, false, DETECTED_AT + WatchTrackingState.BADGE_TTL_MS));
        assertFalse(snapshot.isNew(3, 0, false, DETECTED_AT - 1));
        assertFalse(snapshot.isNew(2, 0, false, DETECTED_AT));
    }

    @Test public void savedOrCloudConsumedStateReplacesTheCachedBadge() {
        WatchTrackingState state = releasedEpisode();
        WatchTrackingEntity row = row(state);
        WatchTrackingSnapshot before = new WatchTrackingSnapshot(row);
        state.consume(3, DETECTED_AT + 1);
        row.stateJson = GsonInstance.getInstance().toJson(state);
        WatchTrackingSnapshot after = new WatchTrackingSnapshot(row);
        assertTrue(before.isNew(3, 0, false, DETECTED_AT + 2));
        assertFalse(after.isNew(3, 0, false, DETECTED_AT + 2));
        assertNotEquals(before.stateJson, after.stateJson);
    }

    @Test public void mutableStateCopiesCannotConsumeThePublishedSnapshot() {
        WatchTrackingSnapshot snapshot = new WatchTrackingSnapshot(row(releasedEpisode()));
        WatchTrackingState copy = WatchTrackingRepository.decode(snapshot.stateJson);
        copy.consume(3, DETECTED_AT + 1);
        copy.sources.clear();
        assertTrue(snapshot.isNew(3, 0, false, DETECTED_AT + 2));
        assertTrue(snapshot.hasSource("https://jkanime.net/season-2"));
    }

    @Test public void malformedLegacyStateHasNoAliasesOrFalseNewBadge() {
        WatchTrackingEntity row = new WatchTrackingEntity();
        row.stateJson = "invalid JSON";
        WatchTrackingSnapshot snapshot = new WatchTrackingSnapshot(row);
        assertFalse(snapshot.hasSource("https://jkanime.net/season-2"));
        assertFalse(snapshot.isNew(3, 0, false, DETECTED_AT));
    }

    @Test public void activityDatesSurviveBadgeConsumptionAndExpiryWithoutBeingRenewedByReads() {
        WatchTrackingState state = releasedEpisode();
        state.lastPlayedAt = DETECTED_AT + 100;
        state.consume(3, DETECTED_AT + 100);
        WatchTrackingSnapshot snapshot = new WatchTrackingSnapshot(row(state));
        assertFalse(snapshot.isNew(3, 20_000, false, DETECTED_AT + 200));
        assertFalse(snapshot.isNew(3, 0, false, DETECTED_AT + WatchTrackingState.BADGE_TTL_MS));
        assertEquals(DETECTED_AT, snapshot.detectedAt(3));
        assertEquals(DETECTED_AT, snapshot.detectedAt(3));
        assertEquals(DETECTED_AT + 100, snapshot.lastPlayedAt());
        assertEquals(0, snapshot.detectedAt(4));
    }

    @Test public void olderCloudCardCanRecoverItsReleaseDateFromTrackingJson() {
        WatchTrackingEntity row = row(releasedEpisode());
        com.example.anime.data.models.ContinueWatchingEntry cloud = new com.example.anime.data.models.ContinueWatchingEntry();
        cloud.setTrackingStateJson(row.stateJson);
        cloud.setEpisodeNumber(3);
        assertEquals(0, cloud.toEntity().getNewEpisodeDetectedAt());
        row.stateJson = cloud.getTrackingStateJson();
        WatchTrackingSnapshot snapshot = new WatchTrackingSnapshot(row);
        assertEquals(DETECTED_AT, snapshot.detectedAt(cloud.getEpisodeNumber()));
        assertTrue(snapshot.isNew(3, 0, false, DETECTED_AT + 100));
    }
}
