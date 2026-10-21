package com.example.anime.data.sync;

import com.example.anime.data.local.entity.EpisodeHistoryEntity;
import org.junit.Test;
import static org.junit.Assert.*;

public class EpisodeHistoryMergeTest {
    private static EpisodeHistoryEntity episode(String url) {
        EpisodeHistoryEntity entry = new EpisodeHistoryEntity();
        entry.episodeUrl = url;
        entry.animeId = "anime-1";
        entry.visible = true;
        return entry;
    }

    @Test public void newerProgressAndPosterDoNotReplaceEpisodePreview() {
        EpisodeHistoryEntity local = episode("https://jkanime.net/show/1/");
        local.thumbnailUrl = "https://cdn.example.com/episode-1.jpg";
        local.thumbnailUpdatedAt = 100;
        local.progressMs = 5000;
        local.positionUpdatedAt = 100;
        local.updatedAt = 100;

        EpisodeHistoryEntity cloud = episode(local.episodeUrl);
        cloud.posterUrl = "https://cdn.example.com/poster.jpg";
        cloud.posterUpdatedAt = 200;
        cloud.progressMs = 9000;
        cloud.positionUpdatedAt = 200;
        cloud.updatedAt = 200;

        EpisodeHistoryEntity merged = EpisodeHistoryMerge.merge(local, cloud);
        assertEquals(local.thumbnailUrl, merged.thumbnailUrl);
        assertEquals(cloud.posterUrl, merged.posterUrl);
        assertEquals(9000, merged.progressMs);
    }

    @Test public void deletionSurvivesRemoteProgressAndJsonUnion() {
        EpisodeHistoryEntity removed = episode("https://jkanime.net/show/1/");
        removed.visible = false;
        removed.visibilityUpdatedAt = 300;
        removed.updatedAt = 300;
        EpisodeHistoryEntity remote = episode(removed.episodeUrl);
        remote.visible = true;
        remote.visibilityUpdatedAt = 100;
        remote.progressMs = 10000;
        remote.positionUpdatedAt = 400;
        remote.updatedAt = 400;
        EpisodeHistoryEntity other = episode("https://jkanime.net/show/2/");

        String json = EpisodeHistoryMerge.mergeJson(
                EpisodeHistoryMerge.encode(java.util.Arrays.asList(removed, other)),
                EpisodeHistoryMerge.encode(java.util.Collections.singletonList(remote)));
        java.util.List<EpisodeHistoryEntity> merged = EpisodeHistoryMerge.decode(json);
        assertEquals(2, merged.size());
        EpisodeHistoryEntity first = merged.get(0);
        assertFalse(first.visible);
        assertEquals(10000, first.progressMs);
    }

    @Test public void changingPosterDoesNotAgeThePreview() {
        EpisodeHistoryEntity local = episode("https://jkanime.net/show/1/");
        local.thumbnailUrl = "https://cdn.example.com/old-preview.jpg";
        local.thumbnailUpdatedAt = 100;
        local.posterUrl = "https://cdn.example.com/new-poster.jpg";
        local.posterUpdatedAt = 300;
        EpisodeHistoryEntity cloud = episode(local.episodeUrl);
        cloud.thumbnailUrl = "https://cdn.example.com/new-preview.jpg";
        cloud.thumbnailUpdatedAt = 200;
        EpisodeHistoryEntity merged = EpisodeHistoryMerge.merge(local, cloud);
        assertEquals(cloud.thumbnailUrl, merged.thumbnailUrl);
        assertEquals(local.posterUrl, merged.posterUrl);
    }
}
