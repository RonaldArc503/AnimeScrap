package com.example.anime.search;
import org.junit.Test;
import com.example.anime.models.AnimeItem;
import static org.junit.Assert.*;
public class SearchFiltersTest {
    private AnimeItem item() { return new AnimeItem("Naruto", "", "", "https://animeav1.com/media/naruto", 0); }
    @Test public void audioStatusAndGenreAreAnIntersectionOfVerifiedMatches() {
        AnimeItem item = item(); item.setDublado(true);
        SearchMetadata data = new SearchMetadata(); data.status = SearchMetadata.Status.FINISHED; data.genresKnown = true; data.genres.add("accion");
        assertEquals(SearchMetadata.Decision.MATCH, SearchFilters.decide(item, data, true, 2, "accion"));
        assertEquals(SearchMetadata.Decision.REJECT, SearchFilters.decide(item, data, true, 1, "accion"));
        assertEquals(SearchMetadata.Decision.REJECT, SearchFilters.decide(item, data, true, 2, "romance"));
        item.setDublado(false); assertEquals(SearchMetadata.Decision.REJECT, SearchFilters.decide(item, data, true, 2, "accion"));
    }
    @Test public void audioTagsAreExplicitAndAllRestoresUnknownMetadata() {
        AnimeItem item = item(); item.setTitulo("Naruto Latino");
        assertEquals(SearchMetadata.Decision.UNKNOWN, SearchFilters.decide(item, null, true, 2, null));
        assertEquals(SearchMetadata.Decision.MATCH, SearchFilters.decide(item, null, false, 0, null));
        assertEquals(SearchMetadata.Decision.MATCH, SearchFilters.decide(item, null, true, 0, null));
        item.setTitulo("Naruto"); assertEquals(SearchMetadata.Decision.REJECT, SearchFilters.decide(item, null, true, 2, "romance"));
    }
}
