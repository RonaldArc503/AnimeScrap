package com.example.anime.completion;

import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import static org.junit.Assert.*;
import static com.example.anime.completion.CompletionEvidence.Verdict.*;

public class CompletionEvidenceTest {
    private CompletionEvidence proof(String status, int total, boolean full, String... urls) {
        return new CompletionEvidence(status, "animeav1", 1000, total, full, Arrays.asList(urls));
    }

    @Test public void airingWithAllThreeAvailableEpisodesSeenIsNotComplete() {
        assertEquals(NOT_COMPLETE, proof("En emisión", 3, true, "1", "2", "3").evaluate(url -> true));
    }
    @Test public void finishedRequiresEveryEpisodeSeen() {
        assertEquals(COMPLETE, proof("Finalizado", 3, true, "1", "2", "3").evaluate(url -> true));
        assertEquals(NOT_COMPLETE, proof("Finalizado", 3, true, "1", "2", "3").evaluate(url -> !url.equals("2")));
    }
    @Test public void seenAvailableSubsetDoesNotCompleteFinalSeason() {
        assertEquals(UNKNOWN, proof("Finalizado", 12, true, "1", "2", "3").evaluate(url -> true));
    }
    @Test public void partialCatalogCannotComplete() {
        assertEquals(UNKNOWN, proof("Finalizado", 3, false, "1", "2", "3").evaluate(url -> true));
    }
    @Test public void partialCatalogCannotRevokeCompletionWhenWatchedMarkersAreMissing() {
        assertEquals(UNKNOWN, proof("Finalizado", 3, false, "1", "2").evaluate(url -> false));
        assertEquals(UNKNOWN, proof("Finalizado", 12, true, "1", "2", "3").evaluate(url -> false));
        assertEquals(UNKNOWN, proof("Finalizado", 0, true, "1").evaluate(url -> false));
    }
    @Test public void malformedCatalogIsUnknownBeforeCheckingWatchedMarkers() {
        assertEquals(UNKNOWN, proof("Finalizado", 2, true, "1", "").evaluate(url -> false));
        assertEquals(UNKNOWN, proof("Finalizado", 2, true, "1", "1").evaluate(url -> false));
    }
    @Test public void emptyOrUnknownCatalogCannotComplete() {
        assertEquals(UNKNOWN, proof("Finalizado", 0, true).evaluate(url -> true));
        assertEquals(UNKNOWN, proof("", 1, true, "1").evaluate(url -> true));
        assertEquals(UNKNOWN, proof("No finalizado", 1, true, "1").evaluate(url -> true));
    }
    @Test public void malformedOrDuplicateEpisodesCannotCertifyCompletion() {
        assertEquals(UNKNOWN, proof("Finalizado", 1, true, "").evaluate(url -> true));
        assertEquals(UNKNOWN, proof("Finalizado", 1, true, "1", "1").evaluate(url -> true));
    }
    @Test public void untrustedLegacyFlagIsNotEvidence() {
        CompletionEvidence legacy = new CompletionEvidence("Finalizado", "legacy", 1000, 1, true, Collections.singletonList("1"));
        assertEquals(UNKNOWN, legacy.evaluate(url -> true));
        assertNull(CompletionEvidence.fromJson("{}"));
    }
    @Test public void serializationRetainsCatalogAndCanBeReevaluatedAfterUnwatch() {
        CompletionEvidence restored = CompletionEvidence.fromJson(proof("Finalizado", 2, true, "1", "2").toJson());
        assertNotNull(restored);
        assertEquals(COMPLETE, restored.evaluate(url -> true));
        assertEquals(NOT_COMPLETE, restored.evaluate(url -> !url.equals("1")));
    }
}
