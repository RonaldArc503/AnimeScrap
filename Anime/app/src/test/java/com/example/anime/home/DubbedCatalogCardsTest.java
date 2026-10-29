package com.example.anime.home;

import org.junit.Test;
import static org.junit.Assert.*;

public class DubbedCatalogCardsTest {
    @Test public void preservesExactDubbedRouteInsteadOfCanonicalTitle() {
        assertEquals("https://jkanime.net/bleach-latino/", DubbedCatalogCards.safeDetailUrl("https://jkanime.net/bleach-latino/"));
        assertEquals("https://animeav1.com/media/bleach", DubbedCatalogCards.legacyUrl("bleach", "animeav1"));
        assertEquals("", DubbedCatalogCards.legacyUrl("canon_bleach", "animeav1"));
        assertEquals("", DubbedCatalogCards.legacyUrl("bleach", "jkanime"));
    }
    @Test public void rejectsEpisodeLinksForeignHostsAndMalformedDestinations() {
        for (String input : new String[]{null, "", "https://animeav1.com/media/test/1", "https://jkanime.net/test/2/",
                "https://animeav1.com.evil.test/media/test", "https://evil.test/media/test", "http://animeav1.com/media/test",
                "https://user@animeav1.com/media/test", "https://animeav1.com:443/media/test", "https://animeav1.com/media/test?x=1",
                "https://animeav1.com/media/test#x", "not a url"}) assertEquals("", DubbedCatalogCards.safeDetailUrl(input));
    }
}
