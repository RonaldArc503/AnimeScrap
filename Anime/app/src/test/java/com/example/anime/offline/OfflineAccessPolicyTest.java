package com.example.anime.offline;

import org.junit.Test;
import static org.junit.Assert.*;

public class OfflineAccessPolicyTest {
    @Test public void partialFailedOrMissingDownloadsDoNotUnlockOfflineAccess() {
        for (int state : new int[]{0, 1, 2, 4, 5, 7}) {
            assertFalse(OfflineAccessPolicy.openDownloads(false, OfflineAccessPolicy.canPlay(state, true, true)));
        }
        assertFalse(OfflineAccessPolicy.canPlay(3, true, false));
        assertFalse(OfflineAccessPolicy.canPlay(3, false, true));
        assertTrue(OfflineAccessPolicy.openDownloads(false, OfflineAccessPolicy.canPlay(3, true, true)));
        assertFalse(OfflineAccessPolicy.openDownloads(true, true));
    }

    @Test public void providerStreamsAreAcceptedButWebPagesAndBrowserObjectsAreNot() {
        assertTrue(OfflineAccessPolicy.supportedUrl("https://player.zilla-networks.com/m3u8/episode"));
        assertTrue(OfflineAccessPolicy.supportedUrl("https://nika.playmudos.com/episode.m3u8?st=signature&e=123"));
        assertTrue(OfflineAccessPolicy.supportedUrl("https://cdn.example.org/video.mp4?expires=123"));
        assertTrue(OfflineAccessPolicy.supportedUrl("https://pixeldrain.com/api/file/ABC123"));
        assertFalse(OfflineAccessPolicy.supportedUrl("https://jkanime.net/jkplayer/um?e=encoded"));
        assertFalse(OfflineAccessPolicy.supportedUrl("https://www.mp4upload.com/embed-abc.html"));
        assertFalse(OfflineAccessPolicy.supportedUrl("blob:https://jkanime.net/123"));
        assertFalse(OfflineAccessPolicy.supportedUrl("file:///sdcard/video.mp4"));
        assertFalse(OfflineAccessPolicy.supportedUrl("https://user:password@cdn.example.org/video.mp4"));
    }

    @Test public void downloadIdentityDoesNotDependOnTemporaryStreamTokens() {
        String original = OfflineAccessPolicy.id("user1", "https://animeav1.com/media/serie/1", "ja", 720);
        assertEquals(original, OfflineAccessPolicy.id("user1", "https://animeav1.com/media/serie/1", "ja", 720));
        assertNotEquals(original, OfflineAccessPolicy.id("user2", "https://animeav1.com/media/serie/1", "ja", 720));
        assertNotEquals(original, OfflineAccessPolicy.id("user1", "https://animeav1.com/media/serie/1", "es", 720));
        assertNotEquals(original, OfflineAccessPolicy.id("user1", "https://animeav1.com/media/serie/2", "ja", 720));
    }
}
