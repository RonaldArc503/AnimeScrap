package com.example.anime.completion;

import org.junit.Test;
import static org.junit.Assert.*;

public class AnimeSeasonIdentityTest {
    @Test public void searchPreservesSecondSeason() {
        assertEquals("Ao no Hako Season 2", AnimeSeasonIdentity.searchTitle("Ao no Hako Season 2 (Audio Latino)"));
    }
    @Test public void originalSeasonIsNeverTheSecondSeason() {
        assertFalse(AnimeSeasonIdentity.matches("Ao no Hako Season 2", "Ao no Hako"));
        assertFalse(AnimeSeasonIdentity.matches("Ao no Hako Season 2", "Ao no Hako Season 3"));
    }
    @Test public void ordinalAndSpanishSeasonNamesRemainEquivalent() {
        assertTrue(AnimeSeasonIdentity.matches("Ao no Hako Season 2", "Ao no Hako 2nd Season"));
        assertTrue(AnimeSeasonIdentity.matches("Ao no Hako Season 2", "Ao no Hako Temporada 2"));
        assertTrue(AnimeSeasonIdentity.matches("Ao no Hako Season 2", "Ao no Hako Season2"));
    }
    @Test public void partsAndRebootYearsAreNotDiscarded() {
        assertFalse(AnimeSeasonIdentity.matches("Bleach Part 2", "Bleach Part 1"));
        assertEquals("Ranma (2024)", AnimeSeasonIdentity.searchTitle("Ranma (2024)"));
        assertFalse(AnimeSeasonIdentity.matches("Ranma (2024)", "Ranma"));
    }
}
