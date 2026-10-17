package com.example.anime.player;

import com.example.anime.models.Server;
import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import static org.junit.Assert.*;

public class EpisodeServerPriorityManagerTest {
    @Test public void savedServerWinsUntilItHasBeenAttempted() {
        List<Server> servers = Arrays.asList(server("HLS", "video.m3u8"), server("VOE Latino", "embed"));
        assertEquals(0, EpisodeServerPriorityManager.resolveBestServerIndex(servers, Collections.emptySet(), 0, true, "es", false));
        assertEquals(1, EpisodeServerPriorityManager.resolveBestServerIndex(servers, Collections.singleton(0), 0, true, "es", false));
    }
    @Test public void preferredLanguageWinsOverPriorityOfOtherLanguage() {
        List<Server> servers = Arrays.asList(server("HLS SUB", "video.m3u8"), server("VOE Latino", "embed"));
        assertEquals(1, EpisodeServerPriorityManager.resolveBestServerIndex(servers, Collections.emptySet(), -1, true, "es", false));
    }
    @Test public void nextAv1KeepsPriorityAndExcludesAttempts() {
        List<Server> servers = Arrays.asList(server("Mega", "mega"), server("VOE", "voe"), server("HLS", "video.m3u8"));
        assertEquals(2, EpisodeServerPriorityManager.resolveNextServerIndex(servers, Collections.emptySet(), true, false));
        assertEquals(1, EpisodeServerPriorityManager.resolveNextServerIndex(servers, Collections.singleton(2), true, false));
        assertEquals(-1, EpisodeServerPriorityManager.resolveNextServerIndex(servers, new java.util.HashSet<>(Arrays.asList(0,1,2)), true, false));
    }
    @Test public void emptyListsDoNotInventServer() {
        assertEquals(-1, EpisodeServerPriorityManager.resolveBestServerIndex(Collections.emptyList(), null, -1, false, "es", false));
        assertEquals(-1, EpisodeServerPriorityManager.resolveNextServerIndex(null, null, false, false));
    }
    @Test public void directVideoRulesExcludeAssetsAndZilla() {
        assertTrue(EpisodeServerPriorityManager.isDirectPlayableVideoUrl("https://example.test/video.mp4?token=x"));
        assertTrue(EpisodeServerPriorityManager.isDirectPlayableVideoUrl("https://example.test/master.m3u8"));
        assertFalse(EpisodeServerPriorityManager.isDirectPlayableVideoUrl("https://player.zilla-networks.com/video.m3u8"));
        assertFalse(EpisodeServerPriorityManager.isDirectPlayableVideoUrl("https://example.test/style.css"));
    }
    private static Server server(String name, String path) { return new Server(name, "https://example.test/" + path); }
}
