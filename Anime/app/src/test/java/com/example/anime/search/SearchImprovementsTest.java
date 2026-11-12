package com.example.anime.search;

import com.example.anime.models.AnimeItem;
import com.example.anime.utils.SmartSearchQueryResolver;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class SearchImprovementsTest {
    private AnimeItem item(String title, String url) { AnimeItem i = new AnimeItem(title, "", "", url, 0); i.setFuente("jkanime"); return i; }
    @Test public void englishQueryResolvesJapaneseTitleEvenWhenDirectSearchFindsWeakMatches() {
        List<String> calls = new ArrayList<>();
        SearchQueryEngine engine = new SearchQueryEngine((source, query) -> {
            calls.add(query);
            return Collections.singletonList(item(query.equals("kage no jitsuryokusha ni naritakute")
                    ? "Kage no Jitsuryokusha ni Naritakute" : "The Seven Deadly Sins", "https://jkanime.net/title/"));
        }, new SearchQueryEngine.Aliases() {
            public List<String> initial(String query) { return Collections.singletonList(query); }
            public List<String> dynamic(String query) { return Collections.singletonList("kage no jitsuryokusha ni naritakute"); }
        });
        List<AnimeItem> found = engine.run("the eminence in shadow", () -> true);
        assertEquals("Kage no Jitsuryokusha ni Naritakute", found.get(0).getTitulo());
        assertTrue(calls.contains("kage no jitsuryokusha ni naritakute"));
    }
    @Test public void confidentDirectMatchDoesNotNeedRemoteAliases() {
        SearchQueryEngine engine = new SearchQueryEngine((source, query) -> Collections.singletonList(item("Naruto Shippuden", "https://jkanime.net/naruto/")),
                new SearchQueryEngine.Aliases() {
                    public List<String> initial(String q) { return Collections.singletonList(q); }
                    public List<String> dynamic(String q) { throw new AssertionError("Unnecessary network lookup"); }
                });
        assertEquals(1, engine.run("naruto", () -> true).size());
    }
    @Test public void japaneseWritingSurvivesNormalizationAndUnrelatedAliasesAreRejected() {
        assertFalse(SmartSearchQueryResolver.normalizeText("進撃の巨人").isEmpty());
        assertTrue(SmartSearchQueryResolver.aliasesMatch("The Apothecary Diaries", Arrays.asList("Kusuriya no Hitorigoto", "The Apothecary Diaries")));
        assertFalse(SmartSearchQueryResolver.aliasesMatch("The Apothecary Diaries", Arrays.asList("Naruto", "The Seven Deadly Sins")));
        assertTrue(SmartSearchQueryResolver.resolveSearchCandidates("Attack on Titan").contains("shingeki no kyojin"));
    }
    @Test public void filtersIntersectYearFormatStatusGenreAndDoNotGuessUnknownFields() {
        SearchMetadata data = SearchMetadataParser.parse("jkanime", "https://jkanime.net/example/",
                "<div class='anime__details__widget'><ul><li><span>Tipo:</span>Película</li><li><span>Estreno:</span>12 de marzo de 2024</li>"
                + "<li><span>Estado:</span>Concluido</li><li><span>Género:</span><a href='/genero/accion/'>Acción</a></li></ul></div>", 1000);
        assertEquals(2024, data.year); assertEquals("MOVIE", data.format);
        assertEquals(SearchMetadata.Decision.MATCH, data.decide(2, "accion", 2024, "MOVIE"));
        assertEquals(SearchMetadata.Decision.REJECT, data.decide(2, "accion", 2023, "MOVIE"));
        assertEquals(SearchMetadata.Decision.REJECT, data.decide(2, "accion", 2024, "TV"));
        assertEquals(SearchMetadata.Decision.UNKNOWN, new SearchMetadata().decide(0, null, 2024, "MOVIE"));
    }
    @Test public void recommendationDatesAndTitleNumbersCannotSupplyYearOrFormat() {
        SearchMetadata data = SearchMetadataParser.parse("animeav1", "https://animeav1.com/media/example",
                "<header><h1>Tokyo 2024</h1></header><section><span>2024</span><span>OVA</span></section>", 1000);
        assertEquals(0, data.year); assertNull(data.format);
    }
    @Test public void providerHeaderSuppliesYearAndFormatAndSortPlacesUnknownYearsLast() {
        SearchMetadata data = SearchMetadataParser.parse("animeav1", "https://animeav1.com/media/example",
                "<header><h1>Example</h1><span>OVA</span><span>2024</span></header>", 1000);
        assertEquals(2024, data.year); assertEquals("OVA", data.format);
        AnimeItem unknown = item("Unknown", "https://jkanime.net/unknown/"), old = item("Old", "https://jkanime.net/old/"), recent = item("Recent", "https://jkanime.net/recent/");
        SearchMetadata older = new SearchMetadata(); older.year = 2000;
        Map<String,SearchMetadata> metadata = new HashMap<>(); metadata.put(SearchMetadata.key(old), older); metadata.put(SearchMetadata.key(recent), data);
        List<AnimeItem> items = new ArrayList<>(Arrays.asList(unknown, old, recent));
        SearchFilters.sort(items, metadata, 2); assertEquals(Arrays.asList(recent, old, unknown), items);
        SearchFilters.sort(items, metadata, 3); assertEquals(Arrays.asList(old, recent, unknown), items);
        SearchFilters.sort(items, metadata, 1); assertEquals(Arrays.asList(old, recent, unknown), items);
    }
}
