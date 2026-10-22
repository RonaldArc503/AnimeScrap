package com.example.anime.network;

import org.junit.Test;
import static org.junit.Assert.*;

public class AnimeAV1ScheduleIdentityTest {
    private final String url = "https://animeav1.com/media/kyouran-reijou-nia-liston-long-subtitle";

    @Test public void extractsOnlyTheMalIdImmediatelyAssociatedWithTheRequestedSlug() {
        String html = "<script>data={genres:[{slug:\"fantasia\",malId:10}],"
                + "slug:\"kyouran-reijou-nia-liston-long-subtitle\",malId:63382,seasons:null,"
                + "category:{slug:\"tv-anime\",malId:\"TV\"},relations:[{slug:\"other\",malId:999}]};</script>";
        assertEquals(63382, AnimeAV1ScheduleIdentity.parseMalId(html, url));
    }

    @Test public void alsoSupportsQuotedJsonKeysAndIds() {
        assertEquals(63382, AnimeAV1ScheduleIdentity.parseMalId("<script>{\"slug\":\"kyouran-reijou-nia-liston-long-subtitle\",\"malId\":\"63382\"}</script>", url));
    }

    @Test public void ignoresIdsInOtherShowsGenresAndVisibleText() {
        assertEquals(0, AnimeAV1ScheduleIdentity.parseMalId("<script>{slug:\"other-show\",malId:63382}</script>", url));
        assertEquals(0, AnimeAV1ScheduleIdentity.parseMalId("<div>slug:\"kyouran-reijou-nia-liston-long-subtitle\",malId:63382,</div>", url));
        assertEquals(0, AnimeAV1ScheduleIdentity.parseMalId("<script>{genres:[{malId:10}]}</script>", url));
    }

    @Test public void conflictingOrInvalidIdsDoNotVerifyTheLink() {
        assertEquals(0, AnimeAV1ScheduleIdentity.parseMalId("<script>{slug:\"kyouran-reijou-nia-liston-long-subtitle\",malId:63382},"
                + "{slug:\"kyouran-reijou-nia-liston-long-subtitle\",malId:63383}</script>", url));
        assertEquals(0, AnimeAV1ScheduleIdentity.parseMalId("<script>{slug:\"kyouran-reijou-nia-liston-long-subtitle\",malId:0}</script>", url));
    }

    @Test public void onlyAcceptsActualSeriesUrlsOnTheProvider() {
        assertTrue(AnimeAV1ScheduleIdentity.isSeriesUrl(url));
        assertFalse(AnimeAV1ScheduleIdentity.isSeriesUrl(url + "/3"));
        assertFalse(AnimeAV1ScheduleIdentity.isSeriesUrl("https://animeav1.com.evil.test/media/title"));
        assertFalse(AnimeAV1ScheduleIdentity.isSeriesUrl("https://evil.test/animeav1.com/media/title"));
        assertEquals(0, AnimeAV1ScheduleIdentity.parseMalId("<script>malId:63382</script>", "https://anilist.co/anime/206949"));
    }
}
