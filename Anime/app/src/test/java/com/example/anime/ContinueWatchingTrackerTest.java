package com.example.anime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.anime.models.AnimeDetail;
import com.example.anime.models.Episode;
import com.example.anime.models.Season;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class ContinueWatchingTrackerTest {

    @Before
    public void setUp() {
        ContinueWatchingTracker.resetTrackingStateForTesting();
    }

    @Test
    public void testTrackingTtlPolicy() {
        // Al inicio, el tracking debe considerarse expirado para ejecutar la primera comprobación
        assertTrue("El estado inicial de sync debe ser expirado", ContinueWatchingTracker.isSyncExpired());

        // Al ejecutarse o resetearse, verificamos la ventana de frescura
        ContinueWatchingTracker.resetTrackingStateForTesting();
        assertTrue(ContinueWatchingTracker.isSyncExpired());
    }

    @Test
    public void testPlaybackSessionActiveGuard() {
        assertFalse(ContinueWatchingTracker.isPlaybackSessionActive());

        ContinueWatchingTracker.setPlaybackSessionActive(true);
        assertTrue(ContinueWatchingTracker.isPlaybackSessionActive());

        ContinueWatchingTracker.setPlaybackSessionActive(false);
        assertFalse(ContinueWatchingTracker.isPlaybackSessionActive());
    }

    @Test
    public void defersLatestWorkUntilTheLastPlaybackSessionCloses() {
        List<String> ran = new ArrayList<>();
        assertFalse(ContinueWatchingTracker.deferDuringPlayback("projection", () -> ran.add("unexpected")));
        ContinueWatchingTracker.setPlaybackSessionActive(true);
        ContinueWatchingTracker.setPlaybackSessionActive(true);
        assertTrue(ContinueWatchingTracker.deferDuringPlayback("projection", () -> ran.add("old")));
        assertTrue(ContinueWatchingTracker.deferDuringPlayback("projection", () -> ran.add("latest")));
        assertTrue(ContinueWatchingTracker.deferDuringPlayback("push", () -> ran.add("push")));
        ContinueWatchingTracker.setPlaybackSessionActive(false);
        assertTrue(ran.isEmpty());
        ContinueWatchingTracker.setPlaybackSessionActive(false);
        ContinueWatchingTracker.setPlaybackSessionActive(false);
        assertEquals(java.util.Arrays.asList("latest", "push"), ran);
    }

    @Test
    public void cancelledFollowedScanIsDistinctFromAnEmptyList() {
        assertNull(ContinueWatchingTracker.getFollowedAnimes(null, () -> true));
        assertTrue(ContinueWatchingTracker.getFollowedAnimes(null, () -> false).isEmpty());
        ContinueWatchingTracker.setPlaybackSessionActive(true);
        assertNull(ContinueWatchingTracker.getFollowedAnimes(null, () -> false));
    }

    @Test
    public void testFollowedAnimeStructure() {
        ContinueWatchingTracker.FollowedAnime fa = new ContinueWatchingTracker.FollowedAnime(
                "dandadan",
                "Dan Da Dan",
                "https://example.com/poster.jpg",
                "https://jkanime.net/dan-da-dan/",
                "jkanime",
                5
        );

        assertEquals("dandadan", fa.animeId);
        assertEquals("Dan Da Dan", fa.titulo);
        assertEquals("https://example.com/poster.jpg", fa.posterUrl);
        assertEquals("https://jkanime.net/dan-da-dan/", fa.detailUrl);
        assertEquals("jkanime", fa.fuente);
        assertEquals(5, fa.maxWatchedEpisode);
    }

    @Test
    public void testEpisodeProgressionDetection() {
        // Simular AnimeDetail con episodios 1 al 6
        AnimeDetail detail = new AnimeDetail();
        detail.setTitle("Dan Da Dan");
        detail.setPoster("https://example.com/poster.jpg");

        List<Episode> episodes = new ArrayList<>();
        for (int i = 1; i <= 6; i++) {
            Episode ep = new Episode();
            ep.setEpisodeNumber(String.valueOf(i));
            ep.setEpisodeNumberInt(i);
            ep.setTitle("Episodio " + i);
            ep.setDetailUrl("https://jkanime.net/dan-da-dan/" + i + "/");
            episodes.add(ep);
        }

        Season season = new Season("Temporada 1");
        season.setEpisodes(episodes);

        List<Season> seasons = new ArrayList<>();
        seasons.add(season);
        detail.setSeasons(seasons);

        // Si el usuario vio hasta el episodio 5:
        // El episodio 6 es el nuevo episodio que debe detectarse
        int maxWatched = 5;
        Episode candidate = null;
        for (Season s : detail.getSeasons()) {
            for (Episode ep : s.getEpisodes()) {
                if (ep.getEpisodeNumberInt() > maxWatched) {
                    candidate = ep;
                    break;
                }
            }
        }

        assertNotNull("Debe encontrar el episodio 6 como nuevo", candidate);
        assertEquals(6, candidate.getEpisodeNumberInt());
        assertEquals("Episodio 6", candidate.getTitle());
        assertEquals("https://jkanime.net/dan-da-dan/6/", candidate.getDetailUrl());

        // Si el usuario ya vio hasta el episodio 6:
        maxWatched = 6;
        candidate = null;
        for (Season s : detail.getSeasons()) {
            for (Episode ep : s.getEpisodes()) {
                if (ep.getEpisodeNumberInt() > maxWatched) {
                    candidate = ep;
                    break;
                }
            }
        }
        assertNull("No debe encontrar episodios pendientes si ya vio hasta el último", candidate);
    }

    @Test
    public void testNewVsContinueStateDetermination() {
        // Caso 1: Anime antiguo o con episodios por delante (12 episodios, usuario vio ep 1, siguiente ep 2)
        int maxWatched1 = 1;
        int nextEp1 = 2;
        int maxAvailable1 = 12;
        boolean isCompleted1 = false;
        int previousKnown1 = 12;
        boolean isNew1 = !isCompleted1 && maxWatched1 > 0
                && (previousKnown1 > 0 ? (maxAvailable1 > previousKnown1 && maxWatched1 >= previousKnown1 && nextEp1 == maxAvailable1)
                                       : (maxWatched1 == maxAvailable1 - 1 && nextEp1 == maxAvailable1));
        assertFalse("Episodio 2 de un anime de 12 episodios NO debe ser NUEVO (debe ser CONTINUAR)", isNew1);

        // Caso 2: Anime finalizado (12 episodios, usuario en ep 11, siguiente ep 12)
        int maxWatched2 = 11;
        int nextEp2 = 12;
        int maxAvailable2 = 12;
        boolean isCompleted2 = true;
        int previousKnown2 = 12;
        boolean isNew2 = !isCompleted2 && maxWatched2 > 0
                && (previousKnown2 > 0 ? (maxAvailable2 > previousKnown2 && maxWatched2 >= previousKnown2 && nextEp2 == maxAvailable2)
                                       : (maxWatched2 == maxAvailable2 - 1 && nextEp2 == maxAvailable2));
        assertFalse("Episodio de anime finalizado NUNCA debe ser NUEVO", isNew2);

        // Caso 3: MARATÓN - Serie en emisión donde ya existían 12 episodios conocidos, y el usuario maratonea hoy del 1 al 11
        int maxWatched3 = 11;
        int nextEp3 = 12;
        int maxAvailable3 = 12;
        int previousKnown3 = 12; // Ya se sabía que habían 12 disponibles
        boolean isCompleted3 = false;
        boolean isNew3 = !isCompleted3 && maxWatched3 > 0
                && (previousKnown3 > 0 ? (maxAvailable3 > previousKnown3 && maxWatched3 >= previousKnown3 && nextEp3 == maxAvailable3)
                                       : (maxWatched3 == maxAvailable3 - 1 && nextEp3 == maxAvailable3));
        assertFalse("MARATÓN: Si la serie ya tenía 12 episodios y el usuario maratoneó hasta el 11, el ep 12 NO es NUEVO (es CONTINUAR)", isNew3);

        // Caso 4: ESTRENO REAL - Serie en emisión donde el usuario estaba al día (11 conocidos y vistos) y luego la serie creció a 12
        int maxWatched4 = 11;
        int nextEp4 = 12;
        int maxAvailable4 = 12;
        int previousKnown4 = 11; // Previamente habían 11, ahora creció a 12
        boolean isCompleted4 = false;
        boolean isNew4 = !isCompleted4 && maxWatched4 > 0
                && (previousKnown4 > 0 ? (maxAvailable4 > previousKnown4 && maxWatched4 >= previousKnown4 && nextEp4 == maxAvailable4)
                                       : (maxWatched4 == maxAvailable4 - 1 && nextEp4 == maxAvailable4));
        assertTrue("ESTRENO REAL: Si la serie creció a 12 después de que el usuario vio los 11 previos, SÍ es NUEVO", isNew4);
    }

    @Test
    public void testContinueWatchingSortingPriority() {
        long now = System.currentTimeMillis();

        // Anime A: recién visto por el usuario hace 5 minutos (CONTINUAR ep 2)
        com.example.anime.models.AnimeItem animeA = new com.example.anime.models.AnimeItem(
                "Anime Reciente", "Episodio 2", "https://example.com/a.jpg", "https://example.com/a/2", 0);
        animeA.setLastWatchedAt(now - 300_000L);
        animeA.setNewEpisode(false);

        // Anime B: anime visto hace 3 días, pero con un episodio NUEVO detectado hoy
        com.example.anime.models.AnimeItem animeB = new com.example.anime.models.AnimeItem(
                "Anime con Ep Nuevo", "Episodio 5", "https://example.com/b.jpg", "https://example.com/b/5", 0);
        animeB.setLastWatchedAt(now - (3 * 86_400_000L));
        animeB.setNewEpisode(true);

        List<com.example.anime.models.AnimeItem> list = new ArrayList<>();
        list.add(animeB);
        list.add(animeA);

        // Ordenador del HomeFragment: prioridad a la última reproducción real del usuario
        list.sort((a, b) -> {
            int timeCmp = Long.compare(b.getLastWatchedAt(), a.getLastWatchedAt());
            if (timeCmp != 0) {
                return timeCmp;
            }
            if (a.isNewEpisode() && !b.isNewEpisode()) return -1;
            if (!a.isNewEpisode() && b.isNewEpisode()) return 1;
            return 0;
        });

        // El anime que el usuario vio hace 5 minutos debe quedar en el PRIMER lugar
        assertEquals("El anime recién reproducido por el usuario debe tener prioridad #1",
                "Anime Reciente", list.get(0).getTitulo());
        assertEquals("El anime con nuevo episodio pero reproducido hace 3 días debe quedar después",
                "Anime con Ep Nuevo", list.get(1).getTitulo());
    }

    @Test
    public void testSequentialContinueEligibility() {
        // Usuario vio ep 1 (maxWatched = 1)
        int maxWatched = 1;

        // El siguiente legítimo es ep 2 con progreso 0
        int epNumConsecutivo = 2;
        boolean isSequential = (epNumConsecutivo > 0 && maxWatched > 0 && epNumConsecutivo == maxWatched + 1);
        assertTrue("El siguiente episodio secuencial (ep 2 tras ver ep 1) debe ser elegible aunque progreso sea 0", isSequential);

        // Si el usuario abrió un episodio salteado (ej. ep 7) con progreso 0:
        int epNumSalteado = 7;
        boolean isSalteado = (epNumSalteado > 0 && maxWatched > 0 && epNumSalteado == maxWatched + 1);
        assertFalse("Un episodio no consecutivo (ep 7 tras ver ep 1) NO debe ser elegible si progreso es 0", isSalteado);
    }
}
