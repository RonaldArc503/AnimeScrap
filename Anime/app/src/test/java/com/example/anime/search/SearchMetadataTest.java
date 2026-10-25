package com.example.anime.search;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class SearchMetadataTest {
    @Test public void narutoFinishedIsExcludedFromAiringAndGenresUseActualFacts() {
        SearchMetadata data = SearchMetadataParser.parse("animeav1", "https://animeav1.com/media/naruto", "<header><h1>Naruto</h1><span>Finalizado</span><a href='/catalogo?genre=accion'>Acción</a></header>", 1000);
        assertEquals(SearchMetadata.Decision.REJECT, data.decide(1, null));
        assertEquals(SearchMetadata.Decision.MATCH, data.decide(2, "accion"));
        assertEquals(SearchMetadata.Decision.REJECT, data.decide(2, "romance"));
        assertEquals(SearchMetadata.Decision.MATCH, data.decide(0, null));
    }
    @Test public void titleAndRelatedMetadataCannotSupplyUnknownStateOrGenres() {
        SearchMetadata data = SearchMetadataParser.parse("animeav1", "https://animeav1.com/media/finalizado-romance", "<header><h1>Finalizado Romance</h1></header><section><span>Finalizado</span><a href='/catalogo?genre=romance'>Romance</a></section>", 1000);
        assertEquals(SearchMetadata.Decision.UNKNOWN, data.decide(2, "romance"));
    }
    @Test public void jkUsesLabelledFactsAndNormalizesGenreTaxonomy() {
        SearchMetadata data = SearchMetadataParser.parse("jkanime", "https://jkanime.net/naruto/", "<div class='anime__details__content'><ul><li><span>Estado:</span><div>Concluido</div></li><li><span>Generos:</span><a href='/genero/ciencia-ficcion/'>Ciencia Ficción</a></li></ul></div>", 1000);
        assertEquals(SearchMetadata.Status.FINISHED, data.status); assertTrue(data.genres.contains("sci-fi"));
    }
    @Test public void aKnownMismatchWinsOverAnotherUnknownField() {
        SearchMetadata data = new SearchMetadata(); data.status = SearchMetadata.Status.FINISHED;
        assertEquals(SearchMetadata.Decision.REJECT, data.decide(1, "romance"));
        assertEquals(SearchMetadata.Decision.UNKNOWN, data.decide(2, "romance"));
    }
    @Test public void metadataKeysKeepProvidersAndSeasonsSeparate() {
        assertEquals(SearchMetadata.key("animeav1", "https://animeav1.com/media/naruto/"), SearchMetadata.key("animeav1", "https://ANIMEAV1.COM/media/naruto?utm=x#anchor"));
        assertNotEquals(SearchMetadata.key("animeav1", "https://animeav1.com/media/naruto"), SearchMetadata.key("animeav1", "https://animeav1.com/media/naruto-2"));
        assertNotEquals(SearchMetadata.key("jkanime", "https://animeav1.com/media/naruto"), SearchMetadata.key("animeav1", "https://animeav1.com/media/naruto"));
    }
    @Test public void oldOrVersionlessDataIsNotVerifiedAndUpcomingIsExplicit() {
        SearchMetadata data = new SearchMetadata(); assertFalse(data.fresh(1000));
        data.observedAt = 100; data.version = 0; assertFalse(data.fresh(1000));
        data.version = 1; data.status = SearchMetadata.status("Próximamente");
        assertEquals(SearchMetadata.Decision.MATCH, data.decide(3, null)); assertTrue(data.fresh(1000));
    }
}
