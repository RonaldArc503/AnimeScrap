package com.example.anime.offline;

import com.example.anime.models.AnimeItem;
import org.junit.Test;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.*;

public class OfflineEpisodeTest {
    @Test public void originalEpisodeIdentityAndVariantSurvivePersistence() {
        OfflineEpisode original = new OfflineEpisode();
        original.item = new AnimeItem("Serie", "Episodio 2", "https://cdn.example/cover.jpg", "https://jkanime.net/serie/2/", 0);
        original.owner = "account1";
        original.serverUrl = "https://jkanime.net/jkplayer/um?e=episode";
        original.serverName = "Desu";
        original.language = "ja";
        original.maxHeight = 720;
        original.automatic = true;
        original.packageId = "serie#from:1";
        original.packageLabel = "Temporada 1";
        original.isolatedCache = true;
        original.candidates = java.util.Arrays.asList(new com.example.anime.models.Server("Desu", original.serverUrl),
                new com.example.anime.models.Server("Magi", "https://jkanime.net/jkplayer/umv?e=episode"));
        original.serverIndex = 1;
        OfflineEpisode restored = OfflineEpisode.decode(original.encode());
        assertNotNull(restored);
        assertEquals(original.item.getDetailUrl(), restored.item.getDetailUrl());
        assertEquals("account1", restored.owner);
        assertEquals("ja", restored.language);
        assertEquals(720, restored.maxHeight);
        assertEquals(original.serverUrl, restored.serverUrl);
        assertTrue(restored.automatic);
        assertEquals(original.packageId, restored.packageId);
        assertEquals(original.packageLabel, restored.packageLabel);
        assertTrue(restored.isolatedCache);
        assertEquals(1, restored.serverIndex);
        assertEquals(2, restored.candidates.size());
        assertEquals("ja", restored.candidates.get(1).getLanguage().getCode());
    }
    @Test public void corruptOrIncompleteMetadataCannotBecomeAnOfflineEpisode() {
        assertNull(OfflineEpisode.decode("{broken".getBytes(StandardCharsets.UTF_8)));
        assertNull(OfflineEpisode.decode("{}".getBytes(StandardCharsets.UTF_8)));
        assertNull(OfflineEpisode.decode("null".getBytes(StandardCharsets.UTF_8)));
    }
}
