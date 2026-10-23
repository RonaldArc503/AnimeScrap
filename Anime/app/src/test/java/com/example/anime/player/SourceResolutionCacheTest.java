package com.example.anime.player;

import com.example.anime.utils.SourceResolutionCache;
import org.junit.Test;
import static org.junit.Assert.*;

public class SourceResolutionCacheTest {
    @Test public void temporaryFailureAndBackupExpireButPrimaryMatchRemains() {
        long[] now = {0}; SourceResolutionCache<String> cache = new SourceResolutionCache<>(() -> now[0]);
        cache.put("miss", null, false); cache.put("backup", "jk", false); cache.put("match", "av1", true);
        assertNotNull(cache.get("miss")); now[0] = 30_000;
        assertNull(cache.get("miss")); assertNull(cache.get("backup")); assertEquals("av1", cache.get("match").value);
    }
    @Test public void newPlaybackCanRecheckMissWithoutDroppingValidMapping() {
        SourceResolutionCache<String> cache = new SourceResolutionCache<>();
        cache.put("miss", null, false); cache.put("match", "av1", true);
        cache.removeTransient("miss"); cache.removeTransient("match");
        assertNull(cache.get("miss")); assertEquals("av1", cache.get("match").value);
    }
}
