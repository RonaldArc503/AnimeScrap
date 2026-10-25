package com.example.anime.home;
import com.example.anime.models.AnimeItem;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class CarouselMetadataIdentityTest {
    private AnimeItem item(String title, String slug) { return new AnimeItem(title, "", "provider-poster", "https://animeav1.com/media/" + slug, 0); }
    @Test public void fiaSynopsisCannotBeMergedIntoEf() {
        AnimeItem ef = item("ef: A Tale of Melodies.", "ef-a-tale-of-melodies");
        assertFalse(CarouselMetadataIdentity.enrich(ef, Arrays.asList("A Tale of the Secret Saint", "Tensei Shita Daiseijo"), "anilist:fia", "fia-poster", "fia-banner", "Fia always dreamed of becoming a knight"));
        assertEquals("provider-poster", ef.getImagenUrl()); assertNull(ef.getSinopsis());
    }
    @Test public void seasonPartsAndRemakeYearsAreNeverCollapsed() {
        assertFalse(CarouselMetadataIdentity.matches(item("Anime Season 2", "anime-season-2"), Arrays.asList("Anime")));
        assertFalse(CarouselMetadataIdentity.matches(item("Anime Part 2", "anime-part-2"), Arrays.asList("Anime Part 1")));
        assertFalse(CarouselMetadataIdentity.matches(item("Anime (2024)", "anime-2024"), Arrays.asList("Anime (1999)")));
    }
    @Test public void translatedAliasesMayJoinOneExactProviderIdentity() {
        AnimeItem item = item("Shingeki no Kyojin", "shingeki-no-kyojin");
        assertTrue(CarouselMetadataIdentity.enrich(item, Arrays.asList("Attack on Titan", "Shingeki no Kyojin"), "anilist:16498", "verified-poster", "verified-banner", "verified-synopsis"));
        assertEquals("anilist:16498", item.getCatalogMetadataSource()); assertEquals("verified-poster", item.getImagenUrl());
        assertEquals("anilist:16498", HomeCarouselRepository.copyItems(Arrays.asList(item)).get(0).getCatalogMetadataSource());
    }
    @Test public void titleAloneCannotOverrideConflictingUrlAndAmbiguityIsRejected() {
        assertFalse(CarouselMetadataIdentity.matches(item("Naruto", "bleach"), Arrays.asList("Naruto")));
        AnimeItem a = item("Naruto", "naruto"), b = item("Naruto Latino", "naruto-latino");
        assertNull(CarouselMetadataIdentity.unique(Arrays.asList(a,b), Arrays.asList("Naruto"), "animeav1"));
        assertNotNull(CarouselMetadataIdentity.unique(Arrays.asList(a,a), Arrays.asList("Naruto"), "animeav1"));
    }
}
