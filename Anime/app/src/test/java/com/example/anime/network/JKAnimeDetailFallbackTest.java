package com.example.anime.network;

import com.example.anime.models.AnimeDetail;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.Episode;
import com.example.anime.models.Season;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class JKAnimeDetailFallbackTest {
    private static final String JK = "https://jkanime.net/otonari-no-tenshi-sama/";
    private static final String TITLE = "Otonari no Tenshi-sama ni Itsunomanika Dame Ningen ni Sareteita Ken";
    private static final String AV1 = "https://animeav1.com/media/otonari-no-tenshi-sama-ni-itsunomanika-dame-ningen-ni-sareteita-ken";

    @Test public void workingJkDoesNotSearchOrFetchAv1() throws Exception {
        Fake backend = new Fake(); backend.jk = detail();
        JKAnimeDetailFallback.Result result = JKAnimeDetailFallback.load(JK, TITLE, backend);
        assertSame(backend.jk, result.detail); assertEquals(JK, result.url);
        assertEquals("jkanime", result.source); assertEquals(0, backend.searches); assertEquals(0, backend.av1Loads);
    }

    @Test public void httpFailureOpensActualAv1UrlAndUsesItsEpisodes() throws Exception {
        Fake backend = new Fake();
        JKAnimeDetailFallback.Result result = JKAnimeDetailFallback.load(JK, TITLE, backend);
        assertEquals(AV1, result.url); assertEquals("animeav1", result.source);
        assertSame(backend.av1, result.detail); assertEquals(1, backend.searches); assertEquals(1, backend.av1Loads);
    }

    @Test public void emptyJkResponseAlsoTriggersFallback() throws Exception {
        Fake backend = new Fake(); backend.jk = new AnimeDetail();
        assertEquals(AV1, JKAnimeDetailFallback.load(JK, TITLE, backend).url);
        assertEquals(1, backend.av1Loads);
    }

    @Test public void similarSeasonIsNotSelected() {
        Fake backend = new Fake(); backend.items = Arrays.asList(item(TITLE + " 2nd Season", AV1 + "-2nd-season"));
        try { JKAnimeDetailFallback.load(JK, TITLE, backend); fail("Must reject another season"); }
        catch (Exception expected) { assertTrue(expected.getMessage().contains("coincidencia segura")); }
        assertEquals(2, backend.searches); assertEquals(0, backend.av1Loads);
    }

    @Test public void multipleMatchingSeriesAreAmbiguous() {
        assertNull(JKAnimeDetailFallback.find(JK, TITLE, Arrays.asList(item(TITLE, AV1), item(TITLE, AV1 + "-other"))));
    }

    @Test public void providerHostAndSeriesPathAreValidated() {
        assertFalse(JKAnimeDetailFallback.matches(JK, TITLE, item(TITLE, "https://evil.test/media/anime")));
        assertFalse(JKAnimeDetailFallback.matches(JK, TITLE, item(TITLE, AV1 + "/1")));
        assertFalse(JKAnimeDetailFallback.isJkUrl("https://jkanime.net.evil.test/anime"));
        assertTrue(JKAnimeDetailFallback.isJkUrl("http://www.jkanime.net/anime/"));
    }

    @Test public void exactSlugCanRecoverDifferentProviderTitleWithoutFuzzyMatching() throws Exception {
        Fake backend = new Fake(); backend.items = Arrays.asList(item("An official alternate title", "https://animeav1.com/media/otonari-no-tenshi-sama"));
        assertEquals("animeav1", JKAnimeDetailFallback.load(JK, "", backend).source);
        assertEquals(1, backend.searches);
    }

    @Test public void ordinalSeasonAndAudioTagsRemainEquivalentButOtherSeasonsDoNot() {
        String jk = "https://jkanime.net/hotel-inhumans-season-2/";
        AnimeItem correct = item("Hotel Inhumans Season 2", "https://animeav1.com/media/hotel-inhumans-2nd-season");
        assertTrue(JKAnimeDetailFallback.matches(jk, "Hotel Inhumans 2nd Season (Audio Latino)", correct));
        assertFalse(JKAnimeDetailFallback.matches(jk, "Hotel Inhumans 3rd Season", correct));
    }

    @Test public void invalidFallbackDoesNotMasqueradeAsSuccessfulDetail() {
        Fake backend = new Fake(); backend.av1 = new AnimeDetail();
        try { JKAnimeDetailFallback.load(JK, TITLE, backend); fail("Empty AV1 detail must fail"); }
        catch (Exception expected) {
            assertTrue(expected.getMessage().contains("JKAnime ni AnimeAV1"));
            assertEquals(1, expected.getSuppressed().length);
        }
    }

    @Test public void noMatchDoesNotInventProviderUrl() {
        Fake backend = new Fake(); backend.items = Collections.emptyList();
        try { JKAnimeDetailFallback.load(JK, TITLE, backend); fail("Missing match must fail"); }
        catch (Exception expected) { assertNotNull(expected.getCause()); }
        assertEquals(0, backend.av1Loads);
    }

    private static AnimeItem item(String title, String url) { return new AnimeItem(title, "", "", url, 0); }
    private static AnimeDetail detail() {
        AnimeDetail detail = new AnimeDetail(); detail.setTitle(TITLE);
        Season season = new Season("Episodios");
        season.getEpisodes().add(new Episode("Episodio 1", "1", AV1 + "/1", ""));
        detail.getSeasons().add(season); return detail;
    }

    private static final class Fake implements JKAnimeDetailFallback.Backend {
        AnimeDetail jk;
        AnimeDetail av1 = detail();
        List<AnimeItem> items = Arrays.asList(item(TITLE, AV1));
        int searches, av1Loads;
        public AnimeDetail jkDetail(String url) throws Exception {
            if (jk == null) throw new IOException("HTTP 403");
            return jk;
        }
        public List<AnimeItem> searchAv1(String query) { searches++; return items; }
        public AnimeDetail av1Detail(String url) { av1Loads++; assertTrue(url.startsWith("https://animeav1.com/media/")); return av1; }
    }
}
