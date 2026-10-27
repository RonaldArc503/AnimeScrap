package com.example.anime.manga.network;
import org.junit.Test;
import java.util.concurrent.atomic.AtomicLong;
import static org.junit.Assert.*;
public class MangaSourceCacheTest {
    @Test public void sourceChaptersExpireAndCanBeReplaced() {
        AtomicLong clock = new AtomicLong(100);
        MangaSourceCache<String> cache = new MangaSourceCache<>(50, clock::get);
        cache.put("manga", "old"); assertEquals("old", cache.get("manga"));
        clock.set(150); assertNull(cache.get("manga"));
        cache.put("manga", "new"); assertEquals("new", cache.get("manga"));
        clock.set(99); assertFalse(cache.containsKey("manga"));
    }
}
