package com.example.anime.home;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.anime.models.AnimeItem;
import com.example.anime.utils.LocalJsonCacheManager;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.UUID;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Separate preference files; no user's history, account, or production catalog is changed. */
@RunWith(AndroidJUnit4.class)
public class HomeRecentsPersistenceDeviceTest {
    @Test public void releaseSurvivesProcessMemoryLossAndAnOlderDownloadWithoutRenewingTheFeed() throws Exception {
        try (Fixture fixture = new Fixture()) {
            long now = System.currentTimeMillis(), old = now - 30 * 60_000L;
            fixture.repository.saveSnapshot(Arrays.asList(episode(5)), old);
            assertFalse(fixture.repository.readCache().fresh());
            assertTrue(fixture.repository.addPublished(Arrays.asList(episode(6)), now));
            assertEquals(old, fixture.cache.getEntry(LocalJsonCacheManager.KEY_HOME_RECENTS).savedAtMs);
            fixture.memory.set(null, null);
            HomeRecentsRepository.Cached restored = fixture.repository.readCache();
            assertFalse(restored.fresh());
            assertEquals("Episodio 6", restored.items.get(0).getEpisodio());
            fixture.repository.saveSnapshot(Arrays.asList(episode(5)), now);
            assertTrue(fixture.repository.readCache().fresh());
            assertEquals("Episodio 6", fixture.repository.readCache().items.get(0).getEpisodio());
        }
    }

    @Test public void olderRemoteCatalogCannotOverwriteANewerLocalFeed() throws Exception {
        try (Fixture fixture = new Fixture()) {
            long now = System.currentTimeMillis();
            fixture.repository.saveSnapshot(Arrays.asList(episode(7)), now);
            fixture.repository.saveSnapshot(Arrays.asList(episode(5)), now - 30 * 60_000L);
            assertEquals("Episodio 7", fixture.repository.readCache().items.get(0).getEpisodio());
            assertEquals(now, fixture.cache.getEntry(LocalJsonCacheManager.KEY_HOME_RECENTS).savedAtMs);
        }
    }

    @Test public void futureCacheTimestampCannotBlockRecoveryAfterClockCorrection() throws Exception {
        try (Fixture fixture = new Fixture()) {
            long now = System.currentTimeMillis();
            assertTrue(fixture.cache.putAnimeItemListAt(LocalJsonCacheManager.KEY_HOME_RECENTS,
                    Arrays.asList(episode(5)), 20 * 60_000L, now + 86_400_000L));
            fixture.repository.saveSnapshot(Arrays.asList(episode(7)), now);
            assertEquals("Episodio 7", fixture.repository.readCache().items.get(0).getEpisodio());
            assertTrue(fixture.repository.readCache().fresh());
        }
    }

    private static AnimeItem episode(int number) {
        AnimeItem item = new AnimeItem("QA Release", "Episodio " + number, "https://example.invalid/poster.jpg",
                "https://animeav1.com/media/qa-release/" + number, 0);
        item.setFuente("animeav1");
        return item;
    }

    private static final class Fixture implements AutoCloseable {
        final Context target = InstrumentationRegistry.getInstrumentation().getTargetContext();
        final String prefix = "recents-persistence-" + UUID.randomUUID() + "-";
        final Field memory = HomeRecentsRepository.class.getDeclaredField("memory");
        final Object previous;
        final LocalJsonCacheManager cache;
        final HomeRecentsRepository repository;

        Fixture() throws Exception {
            Context isolated = new ContextWrapper(target) {
                @Override public Context getApplicationContext() { return this; }
                @Override public SharedPreferences getSharedPreferences(String name, int mode) {
                    return target.getSharedPreferences(prefix + name, mode);
                }
            };
            Constructor<LocalJsonCacheManager> constructor = LocalJsonCacheManager.class.getDeclaredConstructor(Context.class);
            constructor.setAccessible(true);
            cache = constructor.newInstance(isolated);
            memory.setAccessible(true);
            previous = memory.get(null);
            memory.set(null, null);
            repository = new HomeRecentsRepository(isolated, cache);
        }

        @Override public void close() throws Exception {
            memory.set(null, previous);
            target.deleteSharedPreferences(prefix + "local_json_cache");
            target.deleteSharedPreferences(prefix + "watch_history");
        }
    }
}
