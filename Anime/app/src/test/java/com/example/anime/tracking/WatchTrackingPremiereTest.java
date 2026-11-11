package com.example.anime.tracking;

import com.google.gson.Gson;
import org.junit.Test;
import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import static org.junit.Assert.*;

public class WatchTrackingPremiereTest {
    private static final long NOW = 1_000_000L;

    private static Set<Integer> set(Integer... episodes) {
        return new TreeSet<>(Arrays.asList(episodes));
    }

    private WatchTrackingState latestOnly() {
        WatchTrackingState state = new WatchTrackingState();
        state.observe("jk", set(1, 2, 3, 4, 5), set(5), 0, NOW, false);
        return state;
    }

    private WatchTrackingState released() {
        WatchTrackingState state = latestOnly();
        state.observe("jk", set(1, 2, 3, 4, 5, 6), set(5), 6, NOW + 1, false);
        return state;
    }

    @Test public void latestWatchedWithoutFavoritesFollowsVerifiedPremiereAndKeepsEarlierMarks() {
        WatchTrackingState state = latestOnly();
        Set<Integer> watched = set(5);
        assertEquals(set(6), state.observe("jk", set(1, 2, 3, 4, 5, 6), watched, 6, NOW + 1, false));
        assertEquals(6, state.selectContinueEpisode(watched, 0));
        assertTrue(state.isNew(6, 0, false, NOW + 2));
        assertEquals(set(5), watched);
        for (int episode = 1; episode <= 4; episode++) assertFalse(state.novelty.containsKey(episode));
    }

    @Test public void unavailableSuccessorIsNeverInvented() {
        WatchTrackingState state = latestOnly();
        assertFalse(state.available.contains(6));
        assertFalse(state.isNew(6, 0, false, NOW));
        assertEquals(1, state.selectContinueEpisode(set(5), 0));
    }

    @Test public void existingBacklogStillSelectsEarlierGap() {
        WatchTrackingState state = new WatchTrackingState();
        state.observe("jk", set(1, 2, 3, 4, 5, 6), set(5), 0, NOW, false);
        assertEquals(1, state.selectContinueEpisode(set(5), 0));
        assertFalse(state.isNew(6, 0, false, NOW));
    }

    @Test public void missingIntermediateEpisodeKeepsItsCurrentPriorityWithoutPremiereEvidence() {
        WatchTrackingState state = new WatchTrackingState();
        state.observe("jk", set(1, 2, 3, 4, 5), set(1, 3, 4, 5), 5, NOW, false);
        assertEquals(2, state.selectContinueEpisode(set(1, 3, 4, 5), 0));
    }

    @Test public void notAtLatestKnownReleaseDoesNotCreateForwardPriority() {
        WatchTrackingState state = new WatchTrackingState();
        state.observe("jk", set(1, 2, 3, 4, 5, 6), set(5), 0, NOW, false);
        assertTrue(state.observe("jk", set(7), set(5), 6, NOW + 1, false).isEmpty());
        assertFalse(state.isNew(7, 0, false, NOW + 2));
        assertEquals(1, state.selectContinueEpisode(set(5), 0));
    }

    @Test public void earlierPartialEpisodeWinsOverPremiere() {
        WatchTrackingState state = released();
        assertEquals(3, state.selectContinueEpisode(set(5), 3));
        assertEquals(6, state.selectContinueEpisode(set(5), 6));
        assertEquals(6, state.selectContinueEpisode(set(5), 5));
    }

    @Test public void batchReleaseOffersSixBeforeSevenAndAdvancesAfterSixIsWatched() {
        WatchTrackingState state = latestOnly();
        assertEquals(set(6, 7), state.observe("jk", set(6, 7), set(5), 5, NOW + 1, false));
        assertEquals(6, state.selectContinueEpisode(set(5), 0));
        state.consume(6, NOW + 2);
        assertEquals(7, state.selectContinueEpisode(set(5, 6), 0));
        assertFalse(state.isNew(6, 0, true, NOW + 3));
    }

    @Test public void pushBatchKeepsResumeAndDoesNotRefreshTheDetailTtlOrRenewItsBadge() {
        WatchTrackingState state = latestOnly();
        state.observePublished(set(6, 7), set(5), 5, NOW + 1);
        assertEquals(3, state.selectContinueEpisode(set(5), 3));
        assertEquals(6, state.selectContinueEpisode(set(5), 0));
        assertEquals(7, state.selectContinueEpisode(set(5, 6), 0));
        assertTrue(state.isNew(6, 0, false, NOW + 2));
        state.observePublished(set(6, 7), set(5), 5, NOW + 50);
        assertEquals(NOW + 1, state.novelty.get(6).detectedAt);
        assertEquals(Long.valueOf(NOW), state.checkedAt.get("jk"));
    }

    @Test public void pushDoesNotPromoteABacklogAsAPremiere() {
        WatchTrackingState state = latestOnly();
        state.observePublished(set(6), set(4), 5, NOW + 1);
        assertFalse(state.isNew(6, 0, false, NOW + 2));
        assertEquals(1, state.selectContinueEpisode(set(4), 0));
    }

    @Test public void separatePushMessagesKeepSuccessivePremieresAheadOfOldGaps() {
        WatchTrackingState state = latestOnly();
        state.observePublished(set(6), set(5), 5, NOW + 1);
        state.observePublished(set(7), set(5), 5, NOW + 2);
        assertEquals(6, state.selectContinueEpisode(set(5), 0));
        assertEquals(7, state.selectContinueEpisode(set(5, 6), 0));
    }

    @Test public void outOfOrderPushWaitsForAVerifiedPredecessor() {
        WatchTrackingState state = latestOnly();
        assertFalse(state.observePublished(set(7), set(5), 5, NOW + 1));
        assertFalse(state.available.contains(7));
        assertTrue(state.observePublished(set(6, 7), set(5), 5, NOW + 2));
        assertEquals(6, state.selectContinueEpisode(set(5), 0));
    }

    @Test public void expiredBadgeDoesNotLosePremierePriorityAfterReload() {
        Gson gson = new Gson();
        WatchTrackingState state = gson.fromJson(gson.toJson(released()), WatchTrackingState.class);
        state.sanitize();
        assertFalse(state.isNew(6, 0, false, NOW + 1 + WatchTrackingState.BADGE_TTL_MS));
        assertEquals(6, state.selectContinueEpisode(set(5), 0));
    }

    @Test public void playbackConsumesBadgeWithoutLosingResumeSelection() {
        WatchTrackingState state = released();
        state.consume(6, NOW + 2);
        assertFalse(state.isNew(6, 15_000, false, NOW + 3));
        assertEquals(6, state.selectContinueEpisode(set(5), 6));
        assertEquals(6, state.selectContinueEpisode(set(5), 0));
    }

    @Test public void repeatedOrOtherSourceObservationDoesNotRenewPremiere() {
        WatchTrackingState state = released();
        assertTrue(state.observe("av1", set(6), set(5), 6, NOW + 10, false).isEmpty());
        assertTrue(state.observe("jk", set(6), set(5), 6, NOW + 20, false).isEmpty());
        assertEquals(NOW + 1, state.novelty.get(6).detectedAt);
        assertEquals(6, state.selectContinueEpisode(set(5), 0));
    }

    @Test public void legacyBaselineCanEstablishVerifiedGrowthButZeroBaselineCannot() {
        WatchTrackingState state = new WatchTrackingState();
        state.observe("jk", set(1, 2, 3, 4, 5, 6), set(5), 5, NOW, false);
        assertTrue(state.isNew(6, 0, false, NOW));
        assertEquals(6, state.selectContinueEpisode(set(5), 0));
    }

    @Test public void verifiedPendingReleaseWorksWithoutAnEarlierCatalogObservation() {
        WatchTrackingState state = new WatchTrackingState();
        state.observe("jk", set(6), set(5), 0, NOW, true);
        assertTrue(state.isNew(6, 0, false, NOW));
        assertEquals(6, state.selectContinueEpisode(set(5), 0));
    }

    @Test public void staleObservationCannotInventPremiereWithEarlierGaps() {
        WatchTrackingState state = latestOnly();
        assertTrue(state.observe("jk", set(6), set(5), 5, NOW - 1, false).isEmpty());
        assertFalse(state.available.contains(6));
        assertEquals(1, state.selectContinueEpisode(set(5), 0));
    }

    @Test public void finishedBacklogDoesNotUseLatestOnlyPremiereException() {
        WatchTrackingState state = latestOnly();
        state.finished = true;
        assertTrue(state.observe("jk", set(6), set(5), 5, NOW + 1, false).isEmpty());
        assertEquals(1, state.selectContinueEpisode(set(5), 0));
    }

    @Test public void cloudMergeKeepsPremierePriorityAndConsumption() {
        WatchTrackingState local = latestOnly(), remote = released();
        remote.consume(6, NOW + 2);
        local.merge(remote);
        assertEquals(6, local.selectContinueEpisode(set(5), 0));
        assertFalse(local.isNew(6, 0, false, NOW + 3));
    }

    @Test public void consumedWatchedMarkerAloneIsNotPremiereEvidence() {
        WatchTrackingState state = latestOnly();
        state.available.add(6);
        state.consume(6, NOW + 1);
        assertEquals(1, state.selectContinueEpisode(set(5), 0));
    }

    @Test public void futurePremiereDoesNotSkipAnUnavailableImmediateSuccessor() {
        WatchTrackingState state = latestOnly();
        state.observe("jk", set(7), set(5), 5, NOW + 1, false);
        assertFalse(state.available.contains(6));
        assertEquals(1, state.selectContinueEpisode(set(5), 0));
    }
}
