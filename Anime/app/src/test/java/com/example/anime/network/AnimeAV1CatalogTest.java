package com.example.anime.network;

import com.example.anime.models.AnimeItem;
import java.util.List;
import okhttp3.HttpUrl;
import org.jsoup.Jsoup;
import org.junit.Test;
import static org.junit.Assert.*;

public class AnimeAV1CatalogTest {
    @Test public void categoryFilterSurvivesPaginationWithoutBecomingAGenre() {
        for (String category : new String[]{"pelicula", "especial", "ona"}) {
            for (int page : new int[]{1, 2, 31}) {
                HttpUrl url = HttpUrl.get(AnimeAV1Scraper.catalogUrl(null, category, page));
                assertEquals("https", url.scheme());
                assertEquals("animeav1.com", url.host());
                assertEquals("/catalogo", url.encodedPath());
                assertEquals(category, url.queryParameter("category"));
                assertNull(url.queryParameter("genre"));
                assertEquals(page == 1 ? null : String.valueOf(page), url.queryParameter("page"));
            }
        }
    }

    @Test public void existingGenreAndUnfilteredCatalogUrlsRemainCompatible() {
        assertEquals("https://animeav1.com/catalogo?genre=romance",
                AnimeAV1Scraper.catalogUrl("romance", null, 1));
        assertEquals("https://animeav1.com/catalogo?genre=accion&page=2",
                AnimeAV1Scraper.catalogUrl("accion", null, 2));
        assertEquals("https://animeav1.com/catalogo", AnimeAV1Scraper.catalogUrl(null, null, 1));
        assertEquals("https://animeav1.com/catalogo?page=2", AnimeAV1Scraper.catalogUrl("", null, 2));
    }

    @Test public void filterValuesCannotInjectExtraQueryParameters() {
        HttpUrl url = HttpUrl.get(AnimeAV1Scraper.catalogUrl(null, "ona&genre=romance", 2));
        assertEquals("ona&genre=romance", url.queryParameter("category"));
        assertNull(url.queryParameter("genre"));
        assertEquals("2", url.queryParameter("page"));
    }

    @Test public void catalogParserSkipsInvalidCardsAndLimitsHomeRows() {
        StringBuilder html = new StringBuilder("<article class='group/item'><h3 class='line-clamp-2'>No link</h3></article>");
        html.append("<article class='group/item'><a class='absolute inset-0' href='/media/empty'></a></article>");
        for (int i = 0; i < 20; i++) {
            html.append("<article class='group/item'><a class='absolute inset-0' href='/media/movie-")
                    .append(i).append("'></a><img class='aspect-poster' data-src='https://img.test/")
                    .append(i).append(".jpg'><h3 class='line-clamp-2'>Movie ").append(i).append("</h3></article>");
        }
        List<AnimeItem> items = AnimeAV1Scraper.parseCatalogItems(
                Jsoup.parse(html.toString(), "https://animeav1.com/catalogo?category=pelicula"), 16);
        assertEquals(16, items.size());
        assertEquals("Movie 0", items.get(0).getTitulo());
        assertEquals("https://animeav1.com/media/movie-0", items.get(0).getDetailUrl());
        assertEquals("https://img.test/0.jpg", items.get(0).getImagenUrl());
        assertEquals("animeav1", items.get(0).getFuente());
        assertTrue(items.get(0).isAnime());
        assertEquals("Movie 15", items.get(15).getTitulo());
    }

    @Test public void readsCategoryPageCountAndHandlesSinglePageCatalogs() {
        assertEquals(31, AnimeAV1Scraper.parseTotalPages(Jsoup.parse(
                "<a href='/catalogo?category=pelicula&amp;page=2'>2</a>"
                        + "<a href='/catalogo?category=pelicula&amp;page=31'>31</a>"
                        + "<a href='/catalogo?category=pelicula&amp;page=oops'>bad</a>")));
        assertEquals(1, AnimeAV1Scraper.parseTotalPages(Jsoup.parse("<p>No pagination</p>")));
    }
}
