package com.example.anime.home;

import com.example.anime.ContinueWatchingManager;
import com.example.anime.models.AnimeItem;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.ArrayList;
import java.util.Arrays;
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
    private void add(AnimeItem item) { ContinueWatchingSelection.add(selected, "serie", item); }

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
        assertEquals(0, next.getNewEpisodeDetectedAt());
    }

    @Test public void releasesAndPlaybackTakeTurnsAtTheFrontWithoutPinningNewBadges() {
        AnimeItem a = episode(1, 0, 100), b = episode(2, 20_000, 150), c = episode(3, 20_000, 140);
        a.setNewEpisode(true); a.setNewEpisodeDetectedAt(200);
        List<AnimeItem> items = new ArrayList<>(Arrays.asList(b, c, a));
        assertOrder(items, a, b, c);
        b.setLastWatchedAt(300);
        assertOrder(items, b, a, c);
        AnimeItem d = episode(4, 0, 50);
        d.setNewEpisode(true); d.setNewEpisodeDetectedAt(400); items.add(d);
        assertOrder(items, d, b, a, c);
        a.setLastWatchedAt(500);
        assertOrder(items, a, d, b, c);
        a.setNewEpisode(false);
        assertOrder(items, a, d, b, c);
        c.setLastWatchedAt(600);
        assertOrder(items, c, a, d, b);
        d.setNewEpisode(false);
        assertOrder(items, c, a, d, b);
    }

    @Test public void preparingUnknownOrKnownReleaseDatesDoesNotInventAnActivity() {
        AnimeItem unknown = episode(6, 0, 100); unknown.setNewEpisode(true);
        add(unknown);
        assertEquals(0, unknown.getNewEpisodeDetectedAt());
        selected.clear();
        AnimeItem release = episode(6, 0, 100);
        release.setNewEpisode(true); release.setNewEpisodeDetectedAt(200);
        add(release); add(release);
        assertEquals(200, release.getNewEpisodeDetectedAt());
    }

    @Test public void successorNeverInheritsThePreviousEpisodesReleaseDate() {
        AnimeItem previous = episode(5, 0, 100); previous.setNewEpisodeDetectedAt(150);
        AnimeItem next = episode(6, 0, 200); next.setNewEpisode(true);
        add(previous); add(next);
        assertSame(next, selected.get("serie"));
        assertEquals(0, next.getNewEpisodeDetectedAt());
    }

    @Test public void duplicateOfTheSameEpisodeKeepsItsOriginalReleaseDate() {
        AnimeItem original = episode(5, 0, 100); original.setNewEpisodeDetectedAt(150);
        AnimeItem played = episode(5, 20_000, 200);
        add(original); add(played);
        assertSame(played, selected.get("serie"));
        assertEquals(150, played.getNewEpisodeDetectedAt());
        assertEquals(200, played.getLastWatchedAt());
    }

    private static void assertOrder(List<AnimeItem> items, AnimeItem... expected) {
        items.sort(ContinueWatchingSelection::compareActivity);
        assertEquals(Arrays.asList(expected), items);
    }
}
