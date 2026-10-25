package com.example.anime.search;
import com.example.anime.models.AnimeItem;
import org.junit.Test;
import java.io.ObjectInputStream;
import static org.junit.Assert.*;
public class SearchNavigationCompatibilityTest {
    @Test public void serializedItemFromPreviousVersionKeepsItsUrlAndProgress() throws Exception {
        try (ObjectInputStream stream = new ObjectInputStream(getClass().getResourceAsStream("/search/anime-item-before-provenance.ser"))) {
            AnimeItem item = (AnimeItem) stream.readObject();
            assertEquals("Naruto", item.getTitulo()); assertEquals("https://animeav1.com/media/naruto", item.getDetailUrl());
            assertEquals(186_000L, item.getProgressMs()); assertEquals("", item.getCatalogMetadataSource());
        }
    }
}
