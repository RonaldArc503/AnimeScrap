package com.example.anime;

import com.example.anime.completion.CompletionEvidence;
import com.example.anime.data.local.entity.WatchHistoryEntity;
import com.example.anime.data.models.WatchHistoryEntry;
import org.junit.Test;
import static org.junit.Assert.*;

public class CompletedManagerTest {
    private CompletionEvidence proof(int count) {
        java.util.List<String> urls = new java.util.ArrayList<>();
        for (int ep = 1; ep <= count; ep++) urls.add("https://animeav1.com/media/anime-de-prueba/" + ep);
        return new CompletionEvidence("Finalizado", "animeav1", 1000L, count, true, urls);
    }

    private WatchHistoryEntity finished() {
        WatchHistoryEntity row = new WatchHistoryEntity("canon_anime_de_prueba", "Anime de prueba", "poster",
                "https://animeav1.com/media/anime-de-prueba", "animeav1");
        row.setCompleted(true);
        row.setCompletedAt(2000L);
        row.setCompletionUpdatedAt(2000L);
        row.setCompletionEvidenceJson(proof(2).toJson());
        return row;
    }

    @Test public void persistedCompletionSurvivesMissingLocalWatchedMarkersAndOldCatalog() {
        assertTrue(CompletedManager.hasValidatedCompletion(null, finished()));
    }

    @Test public void explicitRevocationAndLegacyFlagsDoNotCountAsValidatedCompletion() {
        WatchHistoryEntity row = finished();
        row.setCompleted(false);
        assertFalse(CompletedManager.hasValidatedCompletion(null, row));
        row.setCompleted(true);
        row.setCompletionEvidenceJson(null);
        assertFalse(CompletedManager.hasValidatedCompletion(null, row));
    }

    @Test public void firestoreDownloadRestoresCompletionWithoutDownloadingEveryWatchedEpisodeFirst() {
        WatchHistoryEntry remote = new WatchHistoryEntry("canon_anime_de_prueba", "Anime de prueba", "poster",
                "https://animeav1.com/media/anime-de-prueba", "animeav1");
        remote.setCompleted(true);
        remote.setCompletedAt(2000L);
        remote.setCompletionUpdatedAt(2000L);
        remote.setCompletionEvidenceJson(proof(2).toJson());
        WatchHistoryEntity restored = remote.toEntity();
        assertTrue(CompletedManager.hasValidatedCompletion(null, restored));
        assertEquals(2000L, restored.getCompletedAt());
        assertEquals(2000L, restored.getCompletionUpdatedAt());
        assertEquals(proof(2).toJson(), restored.getCompletionEvidenceJson());
    }

    @Test public void revalidationCannotRevokeTheSameFinishedCatalogWhenLocalMarkersAreMissing() {
        assertTrue(CompletedManager.shouldKeepValidatedCompletion(finished(), proof(2)));
        assertTrue(CompletedManager.shouldKeepValidatedCompletion(finished(), proof(1)));
    }

    @Test public void newEpisodesOrConfirmedAiringStatusCanRevokeCompletion() {
        assertFalse(CompletedManager.shouldKeepValidatedCompletion(finished(), proof(3)));
        CompletionEvidence airing = new CompletionEvidence("En emisión", "animeav1", 3000L, 2, true,
                proof(2).episodeUrls);
        assertFalse(CompletedManager.shouldKeepValidatedCompletion(finished(), airing));
    }

    @Test public void explicitUnwatchCannotBeOverriddenByStoredCatalog() {
        WatchHistoryEntity row = finished();
        row.setCompleted(false);
        row.setCompletionEvidenceJson(null);
        assertFalse(CompletedManager.shouldKeepValidatedCompletion(row, proof(2)));
        assertFalse(CompletedManager.isValidationCandidate(row));
    }

    @Test public void previouslyRejectedCompletionRemainsEligibleForAutomaticRepair() {
        WatchHistoryEntity row = finished();
        row.setCompleted(false);
        assertTrue(CompletedManager.isValidationCandidate(row));
        row.setCompletionEvidenceJson(new CompletionEvidence("Finalizado", "animeav1", 2000L, 12, false,
                proof(2).episodeUrls).toJson());
        assertTrue(CompletedManager.isValidationCandidate(row));
        row.setCompletionEvidenceJson("{}");
        assertFalse(CompletedManager.isValidationCandidate(row));
    }
}
