package com.example.anime.offline;

import com.example.anime.models.Server;
import com.example.anime.player.PlayerLanguageManager;
import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import static org.junit.Assert.*;

public class OfflineServerSelectionTest {
    @Test public void spanishNeverFallsBackToJapaneseAndKeepsServerPriority() {
        Server sub = new Server("HLS Sub", "https://cdn.example/sub.m3u8");
        Server dub1 = new Server("HLS Latino", "https://cdn.example/dub.m3u8");
        Server dub2 = new Server("MP4 Español Latino", "https://cdn.example/dub.mp4");
        List<Server> selected = OfflineServerSelection.select(Arrays.asList(sub, dub1, dub2), "es");
        assertEquals(Arrays.asList(dub1, dub2), selected);
        assertEquals(Collections.singletonList(sub), OfflineServerSelection.select(Arrays.asList(dub1, sub), "ja"));
        assertTrue(OfflineServerSelection.select(Collections.singletonList(sub), "es").isEmpty());
    }
    @Test public void explicitLanguageAndSignedUrlsArePreservedAndDuplicatesSkipped() {
        Server first = new Server("CDN", "https://cdn.example/file.m3u8?st=first", PlayerLanguageManager.createSpanish());
        Server second = new Server("CDN", "https://cdn.example/file.m3u8?st=second", PlayerLanguageManager.createSpanish());
        assertEquals(Arrays.asList(first, second), OfflineServerSelection.select(Arrays.asList(first, first, null, second), "es"));
        assertTrue(OfflineServerSelection.select(Arrays.asList(first, second), "ja").isEmpty());
    }
    @Test public void separateJkDubbedPagesKeepSpanishWithoutMutatingTheScraperCache() {
        Server internal = new Server("Desu", "https://jkanime.net/jkplayer/um?e=episode");
        List<Server> dubbed = OfflineEpisodeSources.forJkPage(Collections.singletonList(internal), true);
        assertEquals(1, OfflineServerSelection.select(dubbed, "es").size());
        assertTrue(OfflineServerSelection.select(dubbed, "ja").isEmpty());
        assertEquals("ja", internal.getLanguage().getCode());
        assertEquals(internal.getEmbedUrl(), dubbed.get(0).getEmbedUrl());
    }
}
