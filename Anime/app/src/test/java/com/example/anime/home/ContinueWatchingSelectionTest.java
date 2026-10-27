package com.example.anime.home;

import com.example.anime.ContinueWatchingManager;
import com.example.anime.models.AnimeItem;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

public class ContinueWatchingSelectionTest {
    private final Map<String, AnimeItem> selected = new LinkedHashMap<>();
    private AnimeItem episode(int number, long progress, long at) {
        AnimeItem item = new AnimeItem("Serie", "Episodio " + number, "poster",
                "https://jkanime.net/serie/" + number + "/", 0);
        item.setProgressMs(progress); item.setLastWatchedAt(at);
        return item;
    }
    private void add(AnimeItem item) { ContinueWatchingSelection.add(selected, "serie", item, 1000); }

    @Test public void partiallyWatchedEpisodeBeatsUnstartedSuccessorInEitherOrder() {
        AnimeItem current = episode(5, ContinueWatchingManager.MIN_CONTINUE_PROGRESS_MS, 100);
        AnimeItem next = episode(6, 0, 200);
        add(current); add(next); assertSame(current, selected.get("serie"));
        selected.clear(); add(next); add(current); assertSame(current, selected.get("serie"));
    }

    @Test public void recentPlaybackCanReturnToEarlierEpisode() {
        AnimeItem older = episode(6, 0, 100), latest = episode(5, 0, 200);
        add(older); add(latest); assertSame(latest, selected.get("serie"));
    }

    @Test public void equalTimestampsChooseSuccessor() {
        add(episode(5, 0, 100)); add(episode(6, 0, 100));
        assertTrue(selected.get("serie").getDetailUrl().contains("/6/"));
    }

    @Test public void duplicateAcrossProvidersKeepsResumeDurationAndArtwork() {
        AnimeItem room = episode(5, 10000, 100);
        room.setDurationMs(1400000); room.setPosterUrl("room-poster"); room.setPreviewUrl("room-preview");
        AnimeItem legacy = episode(5, 20000, 100);
        legacy.setDetailUrl("https://animeav1.com/media/serie/5/");
        add(room); add(legacy);
        AnimeItem chosen = selected.get("serie");
        assertSame(legacy, chosen); assertEquals(20000, chosen.getProgressMs());
        assertEquals(1400000, chosen.getDurationMs()); assertEquals("room-preview", chosen.getEffectiveImageUrl());
    }

    @Test public void nextEpisodeDoesNotInheritPreviousEpisodeProgress() {
        AnimeItem older = episode(5, 0, 100); older.setDurationMs(1400000);
        AnimeItem next = episode(6, 0, 200); next.setNewEpisode(true);
        add(older); add(next);
        assertEquals(0, next.getDurationMs()); assertEquals(0, next.getProgressMs());
        assertEquals(1000, next.getNewEpisodeDetectedAt());
    }
}
