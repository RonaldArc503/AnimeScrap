package com.example.anime.manga.network;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.example.anime.manga.models.MangaChapter;

import org.junit.Test;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

public class OnfMangasIntegrationTest {

    @Test
    public void testSourceConstant() {
        assertEquals("onfmangas", MangaChapter.SOURCE_ONFMANGAS);
    }

    @Test
    public void testHexDecoder() {
        // "Hello" en hex es "48656c6c6f"
        String decoded = OnfMangasClient.decodeHex("48656c6c6f");
        assertEquals("Hello", decoded);

        // JSON de prueba
        String sampleJson = "{\"id\":440858,\"numero\":\"106.00\"}";
        StringBuilder hexBuilder = new StringBuilder();
        for (byte b : sampleJson.getBytes(java.nio.charset.StandardCharsets.UTF_8)) {
            hexBuilder.append(String.format("%02x", b));
        }
        String decodedJson = OnfMangasClient.decodeHex(hexBuilder.toString());
        assertEquals(sampleJson, decodedJson);
    }

    @Test
    public void testChapterNumberCleaning() throws Exception {
        Method method = OnfMangasClient.class.getDeclaredMethod("cleanChapterNumber", String.class);
        method.setAccessible(true);

        assertEquals("106", method.invoke(null, "106.00"));
        assertEquals("1", method.invoke(null, "1.00"));
        assertEquals("43", method.invoke(null, "43.0"));
        assertEquals("14.5", method.invoke(null, "14.5"));
    }

    @Test
    public void testExtractSlugPath() throws Exception {
        Method method = OnfMangasClient.class.getDeclaredMethod("extractSlugPath", String.class);
        method.setAccessible(true);

        assertEquals("4440/koori-no-jouheki", method.invoke(null, "/manga/4440/koori-no-jouheki"));
        assertEquals("4440/koori-no-jouheki", method.invoke(null, "https://onfmangas.com/manga/4440/koori-no-jouheki"));
    }

    @Test
    public void testHybridChapterFusionWithOnfMangas() throws Exception {
        Method fuseMethod = HybridMangaRepository.class.getDeclaredMethod("fuseChapters",
                List.class, List.class, List.class, List.class, List.class);
        fuseMethod.setAccessible(true);

        HybridMangaRepository repo = HybridMangaRepository.getInstance();

        // 1. Simular 106 capítulos de ONF Mangas (hasta el 106)
        List<MangaChapter> onfChapters = new ArrayList<>();
        for (int i = 1; i <= 106; i++) {
            MangaChapter c = new MangaChapter();
            c.setId("onf_4440_ch_" + (400000 + i));
            c.setChapterNumber(String.valueOf(i));
            c.setTitle("Capítulo " + i + " (ONF)");
            c.setSource(MangaChapter.SOURCE_ONFMANGAS);
            c.setTranslatedLanguage("es");
            onfChapters.add(c);
        }

        // 2. Simular 43 capítulos de LectorMangasLat
        List<MangaChapter> latChapters = new ArrayList<>();
        for (int i = 1; i <= 43; i++) {
            MangaChapter c = new MangaChapter();
            c.setId("lat_koori_ch_" + i);
            c.setChapterNumber(String.valueOf(i));
            c.setTitle("Capítulo " + i + " (Lat)");
            c.setSource(MangaChapter.SOURCE_LECTORMANGAS_LAT);
            latChapters.add(c);
        }

        // 3. MangaDex solo tiene el capítulo 1
        List<MangaChapter> dexChapters = new ArrayList<>();
        MangaChapter dex1 = new MangaChapter();
        dex1.setId("dex_koori_ch_1");
        dex1.setChapterNumber("1");
        dex1.setTitle("Capítulo 1 (MangaDex)");
        dex1.setSource(MangaChapter.SOURCE_MANGADEX);
        dexChapters.add(dex1);

        @SuppressWarnings("unchecked")
        List<MangaChapter> merged = (List<MangaChapter>) fuseMethod.invoke(repo,
                onfChapters, latChapters, null, dexChapters, null);

        assertNotNull(merged);
        // Debe tener 106 capítulos completos
        assertEquals(106, merged.size());

        // El capítulo 1 debe ser de ONF Mangas (prioridad primaria)
        assertEquals("1", merged.get(0).getChapterNumber());
        assertEquals(MangaChapter.SOURCE_ONFMANGAS, merged.get(0).getSource());

        // El capítulo 106 debe estar presente y ser de ONF Mangas
        assertEquals("106", merged.get(105).getChapterNumber());
        assertEquals(MangaChapter.SOURCE_ONFMANGAS, merged.get(105).getSource());
    }
}
