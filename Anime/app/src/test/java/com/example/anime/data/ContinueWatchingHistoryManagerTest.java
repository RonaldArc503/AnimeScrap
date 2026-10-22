package com.example.anime.data;

import com.example.anime.models.AnimeItem;
import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class ContinueWatchingHistoryManagerTest {
    private static final String CURRENT = "Serie|Episodio 5|poster|https://jkanime.net/serie/5/@@jkanime";
    private static final String NEXT = "Serie|Episodio 6|poster|https://jkanime.net/serie/6/@@jkanime";
    private static final String OTHER = "Otra|Episodio 1|poster|https://jkanime.net/otra/1/@@jkanime";

    private AnimeItem current() {
        return new AnimeItem("Serie", "Episodio 5", "poster", "https://jkanime.net/serie/5/", 0);
    }

    @Test public void outgoingEpisodeCleanupPreservesValidatedSuccessorAndOtherSeries() {
        List<String> retained = ContinueWatchingHistoryManager.retainedHistoryEntries(
                NEXT + "||" + OTHER, current(), true);
        assertEquals(java.util.Arrays.asList(NEXT, OTHER), retained);
    }

    @Test public void automaticCleanupRemovesOnlyTheWatchedEpisode() {
        List<String> retained = ContinueWatchingHistoryManager.retainedHistoryEntries(
                CURRENT + "||" + NEXT + "||" + OTHER, current(), true);
        assertEquals(java.util.Arrays.asList(NEXT, OTHER), retained);
    }

    @Test public void episodeCleanupNormalizesQueryHashAndTrailingSlash() {
        AnimeItem item = current();
        item.setDetailUrl("https://jkanime.net/serie/5?server=1#player");
        assertTrue(ContinueWatchingHistoryManager.retainedHistoryEntries(CURRENT, item, true).isEmpty());
    }

    @Test public void automaticCleanupPreservesSuccessorFromAnotherProvider() {
        String nextAv1 = "Serie|Episodio 6|poster|https://animeav1.com/media/serie/6@@animeav1";
        assertEquals(java.util.Collections.singletonList(nextAv1),
                ContinueWatchingHistoryManager.retainedHistoryEntries(nextAv1, current(), true));
    }

    @Test public void explicitSeriesRemovalStillRemovesTheSuccessor() {
        assertEquals(java.util.Collections.singletonList(OTHER),
                ContinueWatchingHistoryManager.retainedHistoryEntries(NEXT + "||" + OTHER, current(), false));
    }
}
