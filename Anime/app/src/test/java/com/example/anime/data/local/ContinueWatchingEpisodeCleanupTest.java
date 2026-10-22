package com.example.anime.data.local;

import com.example.anime.data.local.entity.ContinueWatchingEntity;
import org.junit.Test;
import static org.junit.Assert.*;

public class ContinueWatchingEpisodeCleanupTest {
    private ContinueWatchingEntity entry(String url) {
        ContinueWatchingEntity entry = new ContinueWatchingEntity("serie", "Serie", "poster", url, "jkanime");
        entry.setEpisodeUrl(url);
        return entry;
    }

    @Test public void cleanupForEpisodeFiveCannotDeleteEpisodeSixWithSameAnimeId() {
        assertFalse(LocalPersistenceManager.isContinueWatchingEpisode(
                entry("https://jkanime.net/serie/6/"), "https://jkanime.net/serie/5/"));
    }

    @Test public void sameEpisodeMatchesDespiteUrlDecoration() {
        assertTrue(LocalPersistenceManager.isContinueWatchingEpisode(
                entry("https://jkanime.net/serie/5/"), "https://jkanime.net/serie/5?server=1#player"));
    }

    @Test public void legacyEntryFallsBackToDetailUrl() {
        ContinueWatchingEntity entry = entry("https://jkanime.net/serie/5/");
        entry.setEpisodeUrl("");
        assertTrue(LocalPersistenceManager.isContinueWatchingEpisode(entry, "https://jkanime.net/serie/5/"));
    }

    @Test public void missingEntryOrUrlCannotRequestDeletion() {
        assertFalse(LocalPersistenceManager.isContinueWatchingEpisode(null, "https://jkanime.net/serie/5/"));
        assertFalse(LocalPersistenceManager.isContinueWatchingEpisode(entry(""), ""));
    }
}
