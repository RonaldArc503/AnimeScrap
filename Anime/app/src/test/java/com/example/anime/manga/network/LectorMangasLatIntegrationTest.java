package com.example.anime.manga.network;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.example.anime.manga.models.MangaChapter;

import org.junit.Test;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

public class LectorMangasLatIntegrationTest {

    @Test
    public void testSourceConstant() {
        assertEquals("lectormangas_lat", MangaChapter.SOURCE_LECTORMANGAS_LAT);
        assertEquals("lectortmo", MangaChapter.SOURCE_LECTORTMO);
    }

    @Test
    public void testChapterNumberExtraction() throws Exception {
        Method method = LectorMangasLatClient.class.getDeclaredMethod("extractChapterNumber", String.class, String.class);
        method.setAccessible(true);

        assertEquals("43", method.invoke(null, "https://lector-mangas.lat/comics/koori-no-jouheki/capitulo-43", "Capítulo 43"));
        assertEquals("1", method.invoke(null, "https://lector-mangas.lat/comics/koori-no-jouheki/chapter-1", "Capítulo 1"));
        assertEquals("14.5", method.invoke(null, "https://lector-mangas.lat/comics/test/capitulo-14.5", "Capítulo 14.5"));
    }

    @Test
    public void testSlugExtractionAndTitleFormatting() throws Exception {
        Method formatMethod = LectorMangasLatClient.class.getDeclaredMethod("formatSlugToTitle", String.class);
        formatMethod.setAccessible(true);

        assertEquals("Koori No Jouheki", formatMethod.invoke(null, "koori-no-jouheki"));
        assertEquals("Sousou No Frieren", formatMethod.invoke(null, "sousou-no-frieren"));

        Method slugMethod = LectorMangasLatClient.class.getDeclaredMethod("extractComicSlug", String.class);
        slugMethod.setAccessible(true);

        assertEquals("koori-no-jouheki", slugMethod.invoke(null, "https://lector-mangas.lat/comics/koori-no-jouheki"));
        assertEquals("koori-no-jouheki", slugMethod.invoke(null, "/comics/koori-no-jouheki/capitulo-43"));
    }

    @Test
    public void testHybridChapterFusionKooriNoJouheki() throws Exception {
        Method fuseMethod = HybridMangaRepository.class.getDeclaredMethod("fuseChapters", List.class, List.class, List.class, List.class);
        fuseMethod.setAccessible(true);

        HybridMangaRepository repo = HybridMangaRepository.getInstance();

        // Simular los 43 capítulos en Español de LectorMangasLat
        List<MangaChapter> latChapters = new ArrayList<>();
        for (int i = 1; i <= 43; i++) {
            MangaChapter c = new MangaChapter();
            c.setId("lat_koori-no-jouheki_ch_" + i);
            c.setChapterNumber(String.valueOf(i));
            c.setTitle("Capítulo " + i);
            c.setSource(MangaChapter.SOURCE_LECTORMANGAS_LAT);
            c.setTranslatedLanguage("es");
            latChapters.add(c);
        }

        // MangaDex solo tiene el capítulo 1
        List<MangaChapter> dexChapters = new ArrayList<>();
        MangaChapter dex1 = new MangaChapter();
        dex1.setId("dex_koori_ch_1");
        dex1.setChapterNumber("1");
        dex1.setTitle("Capítulo 1 (MangaDex)");
        dex1.setSource(MangaChapter.SOURCE_MANGADEX);
        dexChapters.add(dex1);

        @SuppressWarnings("unchecked")
        List<MangaChapter> merged = (List<MangaChapter>) fuseMethod.invoke(repo, latChapters, null, dexChapters, null);

        assertNotNull(merged);
        // Debe tener los 43 capítulos completos
        assertEquals(43, merged.size());

        // El capítulo 1 debe ser de LectorMangasLat (prevaleciendo sobre el único cap de MangaDex)
        assertEquals("1", merged.get(0).getChapterNumber());
        assertEquals(MangaChapter.SOURCE_LECTORMANGAS_LAT, merged.get(0).getSource());

        // El capítulo 43 debe estar presente
        assertEquals("43", merged.get(42).getChapterNumber());
        assertEquals(MangaChapter.SOURCE_LECTORMANGAS_LAT, merged.get(42).getSource());
    }
}
