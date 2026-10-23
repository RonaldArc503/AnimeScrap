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

public class LectorTmoIntegrationTest {

    @Test
    public void testSourceConstant() {
        assertEquals("lectortmo", MangaChapter.SOURCE_LECTORTMO);
    }

    @Test
    public void testChapterNumberExtraction() throws Exception {
        Method method = LectorTmoClient.class.getDeclaredMethod("extractChapterNumber", String.class, String.class);
        method.setAccessible(true);

        assertEquals("1", method.invoke(null, "Capítulo 1", "https://lectortmo.vip/manga-chapter/frieren-capitulo-1/"));
        assertEquals("851", method.invoke(null, "Cap. 851", "https://lectortmo.vip/manga-chapter/one-piece-cap-851/"));
        assertEquals("14.5", method.invoke(null, "Capítulo 14.5", "https://lectortmo.vip/manga-chapter/frieren-capitulo-14-5/"));
        assertEquals("146", method.invoke(null, "", "https://lectortmo.vip/manga-chapter/frieren-capitulo-146/"));
    }

    @Test
    public void testSlugExtractionAndTitleFormatting() throws Exception {
        Method formatMethod = LectorTmoClient.class.getDeclaredMethod("formatSlugToTitle", String.class);
        formatMethod.setAccessible(true);

        assertEquals("Sousou No Frieren", formatMethod.invoke(null, "sousou-no-frieren"));
        assertEquals("One Piece", formatMethod.invoke(null, "one-piece"));
        assertEquals("Chainsaw Man", formatMethod.invoke(null, "chainsaw-man"));
    }

    @Test
    public void testHybridChapterFusionPrecedence() throws Exception {
        Method fuseMethod = HybridMangaRepository.class.getDeclaredMethod("fuseChapters", List.class, List.class, List.class, List.class);
        fuseMethod.setAccessible(true);

        HybridMangaRepository repo = HybridMangaRepository.getInstance();

        // 1. LectorTmo (Capítulo 1 y 2 en Español)
        List<MangaChapter> tmoChapters = new ArrayList<>();
        MangaChapter c1 = new MangaChapter();
        c1.setId("tmo_frieren_ch_1");
        c1.setChapterNumber("1");
        c1.setTitle("Capítulo 1 (LectorTmo)");
        c1.setSource(MangaChapter.SOURCE_LECTORTMO);
        c1.setTranslatedLanguage("es");
        tmoChapters.add(c1);

        MangaChapter c2 = new MangaChapter();
        c2.setId("tmo_frieren_ch_2");
        c2.setChapterNumber("2");
        c2.setTitle("Capítulo 2 (LectorTmo)");
        c2.setSource(MangaChapter.SOURCE_LECTORTMO);
        c2.setTranslatedLanguage("es");
        tmoChapters.add(c2);

        // 2. MangaDex (Capítulo 2 y 3 en Español)
        List<MangaChapter> dexChapters = new ArrayList<>();
        MangaChapter dex2 = new MangaChapter();
        dex2.setId("dex_frieren_ch_2");
        dex2.setChapterNumber("2");
        dex2.setTitle("Capítulo 2 (MangaDex)");
        dex2.setSource(MangaChapter.SOURCE_MANGADEX);
        dexChapters.add(dex2);

        MangaChapter dex3 = new MangaChapter();
        dex3.setId("dex_frieren_ch_3");
        dex3.setChapterNumber("3");
        dex3.setTitle("Capítulo 3 (MangaDex)");
        dex3.setSource(MangaChapter.SOURCE_MANGADEX);
        dexChapters.add(dex3);

        // 3. ManhuaTop (Capítulo 3 y 4 en Inglés)
        List<MangaChapter> enChapters = new ArrayList<>();
        MangaChapter en3 = new MangaChapter();
        en3.setId("mt_frieren_ch_3");
        en3.setChapterNumber("3");
        en3.setTitle("Chapter 3 (English)");
        en3.setSource(MangaChapter.SOURCE_MANHUATOP);
        enChapters.add(en3);

        MangaChapter en4 = new MangaChapter();
        en4.setId("mt_frieren_ch_4");
        en4.setChapterNumber("4");
        en4.setTitle("Chapter 4 (English)");
        en4.setSource(MangaChapter.SOURCE_MANHUATOP);
        enChapters.add(en4);

        @SuppressWarnings("unchecked")
        List<MangaChapter> merged = (List<MangaChapter>) fuseMethod.invoke(repo, tmoChapters, null, dexChapters, enChapters);

        assertNotNull(merged);
        assertEquals(4, merged.size());

        // Cap 1: Debe ser de LectorTmo
        assertEquals("1", merged.get(0).getChapterNumber());
        assertEquals(MangaChapter.SOURCE_LECTORTMO, merged.get(0).getSource());

        // Cap 2: LectorTmo debe prevalecer sobre MangaDex
        assertEquals("2", merged.get(1).getChapterNumber());
        assertEquals(MangaChapter.SOURCE_LECTORTMO, merged.get(1).getSource());
        assertEquals("Capítulo 2 (LectorTmo)", merged.get(1).getTitle());

        // Cap 3: MangaDex debe llenar el vacío de español prevaleciendo sobre ManhuaTop (inglés)
        assertEquals("3", merged.get(2).getChapterNumber());
        assertEquals(MangaChapter.SOURCE_MANGADEX, merged.get(2).getSource());
        assertFalse(merged.get(2).isFallbackEnglish());

        // Cap 4: ManhuaTop (inglés) debe completar el capítulo faltante
        assertEquals("4", merged.get(3).getChapterNumber());
        assertEquals(MangaChapter.SOURCE_MANHUATOP, merged.get(3).getSource());
        assertTrue(merged.get(3).isFallbackEnglish());
    }
}
