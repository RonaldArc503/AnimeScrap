package com.example.anime.calendar;

import com.example.anime.models.AnimeItem;
import com.example.anime.models.AnimeSchedule;
import com.example.anime.models.AnimeScheduleLink;
import com.google.gson.Gson;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class ScheduleCatalogResolverTest {
    private static final String FULL = "Kyouran Reijou Nia Liston: Byoujaku Reijou ni Tensei shita Kamigoroshi no Bujin no Karei Naru Musouroku";
    private static final String URL = "https://animeav1.com/media/kyouran-reijou-nia-liston-byoujaku-reijou-ni-tensei-shita-kamigoroshi-no-bujin-no-karei-naru-musouroku";

    private AnimeSchedule schedule() {
        AnimeSchedule result = new AnimeSchedule("Martes", "Kyouran Reijou Nia Liston", "", "https://anilist.co/anime/206949");
        result.anilistId = 206949; result.malId = 63382; result.titles.add("Nia Liston: The Merciless Maiden"); return result;
    }

    @Test public void extendedProviderTitleResolvesBySharedMalIdentity() throws Exception {
        AnimeSchedule show = schedule();
        assertFalse(ScheduleCatalogMatcher.matchesTitle(show, FULL));
        FakeSource source = new FakeSource(63382, item(FULL, URL));
        ScheduleCatalogResolver.Resolution result = ScheduleCatalogResolver.resolveFromSource(show, source);
        assertNotNull(result); assertEquals(URL, result.item.getDetailUrl()); assertEquals(63382, result.verifiedMalId);
        assertEquals(1, source.searches); assertEquals(1, source.lookups);
    }

    @Test public void similarTitleWithAnotherMalIdIsRejected() throws Exception {
        FakeSource source = new FakeSource(63383, item(FULL, URL));
        assertNull(ScheduleCatalogResolver.resolveFromSource(schedule(), source));
        assertEquals(1, source.lookups); // Do not refetch an already checked URL for another query alias.
    }

    @Test public void exactAliasesKeepTheFastPathWithoutLoadingProviderMetadata() throws Exception {
        FakeSource source = new FakeSource(0, item("Nia Liston: The Merciless Maiden", URL));
        assertNotNull(ScheduleCatalogResolver.resolveFromSource(schedule(), source));
        assertEquals(0, source.lookups);
    }

    @Test public void missingMalIdNeverFallsBackToUnverifiedPrefixMatching() throws Exception {
        AnimeSchedule show = schedule(); show.malId = 0;
        FakeSource source = new FakeSource(63382, item(FULL, URL));
        assertNull(ScheduleCatalogResolver.resolveFromSource(show, source)); assertEquals(0, source.lookups);
    }

    @Test public void metadataChecksAreBoundedAcrossQueriesAndExcludeForeignHosts() throws Exception {
        FakeSource source = new FakeSource(999, item("Unrelated 1", "https://animeav1.com/media/one"),
                item("Unrelated 2", "https://animeav1.com/media/two"), item("Unrelated 3", "https://animeav1.com/media/three"));
        assertNull(ScheduleCatalogResolver.resolveFromSource(schedule(), source));
        assertEquals(2, source.lookups); assertEquals(2, source.searches);
        FakeSource foreign = new FakeSource(63382, item(FULL, "https://evil.test/media/title"));
        assertNull(ScheduleCatalogResolver.resolveFromSource(schedule(), foreign)); assertEquals(0, foreign.lookups);
    }

    @Test public void verificationNetworkFailureIsReported() {
        ScheduleCatalogResolver.Source offline = new ScheduleCatalogResolver.Source() {
            @Override public List<AnimeItem> search(String title) { return Arrays.asList(item(FULL, URL)); }
            @Override public int malId(String url) throws IOException { throw new IOException("offline"); }
        };
        assertThrows(IOException.class, () -> ScheduleCatalogResolver.resolveFromSource(schedule(), offline));
    }

    @Test public void cachedProofRetainsIdentityAndRejectsAnotherAnimeOrSeason() {
        AnimeScheduleLink link = new AnimeScheduleLink();
        link.anilistId = 206949; link.malId = 63382; link.anime = item(FULL, URL);
        link = new Gson().fromJson(new Gson().toJson(link), AnimeScheduleLink.class);
        assertNotNull(ScheduleCatalogResolver.verifiedItem(schedule(), link));
        link.malId = 63383; assertNull(ScheduleCatalogResolver.verifiedItem(schedule(), link));
        link.malId = 63382; link.anilistId = 999; assertNull(ScheduleCatalogResolver.verifiedItem(schedule(), link));
    }

    private AnimeItem item(String title, String url) {
        AnimeItem item = new AnimeItem(); item.setTitulo(title); item.setDetailUrl(url); item.setFuente("animeav1"); return item;
    }

    private static class FakeSource implements ScheduleCatalogResolver.Source {
        final int id; final List<AnimeItem> items; int searches, lookups;
        FakeSource(int id, AnimeItem... items) { this.id = id; this.items = Arrays.asList(items); }
        @Override public List<AnimeItem> search(String title) { searches++; return items; }
        @Override public int malId(String url) { lookups++; return id; }
    }
}
