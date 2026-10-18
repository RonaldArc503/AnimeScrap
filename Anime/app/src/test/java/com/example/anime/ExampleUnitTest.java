package com.example.anime;

import org.junit.Test;

import static org.junit.Assert.*;

import com.example.anime.managers.AnimeSourceResolver;
import com.example.anime.models.AnimeItem;
import com.example.anime.network.AnimeAV1Scraper;
import com.example.anime.utils.CanonicalAnimeUtil;

public class ExampleUnitTest {
    @Test
    public void testAniListEnrichment() throws Exception {
        com.example.anime.network.AniListApiClient.AniListAnimeMetadata meta =
                com.example.anime.network.AniListApiClient.fetchAnimeMetadata("Solo Leveling");
        assertNotNull(meta);
        assertTrue(meta.score >= 7.0f);
        assertEquals("A-1 Pictures", meta.studio);
        assertEquals("Finalizado", meta.status);
        assertNotNull(meta.genres);
        assertFalse(meta.genres.isEmpty());

        boolean hasAccion = false;
        for (com.example.anime.network.AniListApiClient.GenreTag g : meta.genres) {
            if ("Acción".equalsIgnoreCase(g.displayName) && "accion".equalsIgnoreCase(g.slug)) {
                hasAccion = true;
                break;
            }
        }
        assertTrue("Debe contener el género Acción", hasAccion);
    }

    @Test
    public void testDandadanResolution() {
        AnimeSourceResolver resolver = new AnimeSourceResolver();
        AnimeItem item = resolver.resolveAnimeAV1Only("Dandadan");
        assertNotNull(item);
        AnimeAV1Scraper.AudioProbeResult probe = AnimeAV1Scraper.probeAudioForAnime(item.getDetailUrl());
        assertEquals("Dob | Sub", probe.badgeText);
    }
}