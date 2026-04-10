package com.example.anime.network;

import java.util.Arrays;
import java.util.List;

/**
 * Registro simple de fuentes de anime disponibles.
 */
public final class AnimeSourceRegistry {

    private AnimeSourceRegistry() {
    }

    public static List<AnimeSource> defaultSources() {
        return Arrays.asList(
                new AnimeAV1Scraper(),
                new JKAnimeScraper()
        );
    }
}
