package com.example.anime.player;

import android.content.Context;
import android.content.Intent;

import com.example.anime.models.AnimeItem;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

/** Ejecuta el coordinador real; sustituye solo el Host y la escritura de historial. */
public class EpisodeSessionTransitionCoordinatorTest {
    private RecordingHost host;
    private EpisodeSessionTransitionCoordinator coordinator;
    private final List<AnimeItem> history = new ArrayList<>();

    @Before
    public void setUp() {
        host = new RecordingHost();
        host.item = episode("Serie A", "https://jkanime.net/serie-a/4/", "jkanime");
        coordinator = new EpisodeSessionTransitionCoordinator(host, item -> {
            history.add(item);
            host.events.add("history");
        }, host.state, host.selection, EpisodeControlsTestSupport.progress(host::saveCurrentProgressSnapshot, force -> {}, () -> {}));
        coordinator.parseEpisodeUrl();
        host.events.clear();
    }

    @Test
    public void nextEpisodeSavesOutgoingProgressBeforeResetAndReplacement() {
        coordinator.navigateToEpisode(5);

        assertSavedOutgoingProgress();
        assertEquals("https://jkanime.net/serie-a/5/", host.item.getDetailUrl());
        assertEquals(5, host.number);
        assertBefore("save", "replaceItem");
        assertBefore("save", "releaseExo");
        assertBefore("save", "resetWebView");
    }

    @Test
    public void previousEpisodePreservesSeriesMetadata() {
        coordinator.navigateToEpisode(3);

        assertEquals("https://jkanime.net/serie-a/3/", host.item.getDetailUrl());
        assertEquals("Serie A", host.item.getTitulo());
        assertEquals("Episodio 3", host.item.getEpisodio());
        assertEquals("poster.jpg", host.item.getImagenUrl());
        assertEquals(2, host.item.getDayOfWeek());
        assertEquals("jkanime", host.item.getFuente());
        assertSavedOutgoingProgress();
    }

    @Test
    public void transitionClearsOldPlaybackStateBeforeLoadingNewEpisode() {
        coordinator.navigateToEpisode(5);

        for (String reset : Arrays.asList("cancelTimeout", "invalidateWebTiming", "stopEndChecker",
                "cancelCountdown", "hideOverlay",
                "loaded:false",
                "resetWatched", "marked:false", "openingToast:false", "resetNavigation",
                "releaseExo", "resetWebView", "clearServers", "notifyServers")) {
            assertBefore(reset, "load");
        }
        assertBefore("replaceItem", "history");
        assertBefore("history", "load");
        assertBefore("displayInfo", "load");
        assertEquals("Serie A / Episodio 5", host.playerTitle);
        assertEquals(1, history.size());
        assertSame(host.item, history.get(0));
        assertEquals(0L, host.state.getRecoveryPositionMs());
        assertFalse(host.state.wasPlayingBeforePause());
        assertFalse(host.state.isPlaying());
    }

    @Test
    public void fullscreenIsReappliedInBothDirectionsWhenAlreadyActive() {
        host.fullscreen = true;

        for (int target : new int[]{5, 4}) {
            host.events.clear();
            coordinator.navigateToEpisode(target);
            assertEquals(target, host.number);
            assertTrue(host.fullscreen);
            assertBefore("load", "fullscreen");
            assertBefore("fullscreen", "scrollTop");
        }
    }

    @Test
    public void transitionResetsOnlyTheSamePlaybackFieldsAsBefore() {
        host.state.setUserPaused(true);
        host.state.setSeeking(true);
        host.state.setActivityPaused(true);
        coordinator.navigateToEpisode(5);
        assertSavedOutgoingProgress();
        assertEquals(0, host.state.getRecoveryPositionMs());
        assertFalse(host.state.wasPlayingBeforePause());
        assertFalse(host.state.isPlaying());
        assertTrue(host.state.isUserPaused());
        assertTrue(host.state.isSeeking());
        assertTrue(host.state.isActivityPaused());
    }

    @Test
    public void windowedNavigationKeepsTheModeInBothDirections() {
        for (int target : new int[]{5, 4}) {
            host.events.clear();
            coordinator.navigateToEpisode(target);
            assertEquals(target, host.number);
            assertFalse(host.fullscreen);
            assertFalse(host.events.contains("fullscreen"));
            assertTrue(host.events.contains("scrollTop"));
        }
    }

    @Test
    public void finishingHostDoesNotNavigateOrSave() {
        AnimeItem original = host.item;
        host.finishing = true;

        coordinator.navigateToEpisode(5);

        assertSame(original, host.item);
        assertTrue(host.events.isEmpty());
        assertTrue(history.isEmpty());
    }

    @Test
    public void missingCurrentEpisodeDoesNotNavigate() {
        host.item = null;

        coordinator.navigateToEpisode(5);

        assertNull(host.item);
        assertTrue(host.events.isEmpty());
        assertTrue(history.isEmpty());
    }

    @Test
    public void reloadSavesOutgoingEpisodeBeforeChangingItsIdentity() {
        coordinator.reloadForNewEpisode(episode("Serie A", "https://jkanime.net/serie-a/8/", "jkanime"));

        assertSavedOutgoingProgress();
        assertBefore("save", "replaceItem");
        assertEquals("https://jkanime.net/serie-a/8/", host.item.getDetailUrl());
        assertEquals(8, host.number);
        assertEquals(1, history.size());
    }

    @Test
    public void reloadToAnotherSeriesUsesTargetUrlAndMetadata() {
        coordinator.reloadForNewEpisode(episode("Serie B", "https://animev1.com/ver/serie-b-12", "animev1"));

        assertSavedOutgoingProgress();
        assertEquals("Serie B", host.item.getTitulo());
        assertEquals("animev1", host.item.getFuente());
        assertEquals("https://animev1.com/ver/serie-b-12/", host.item.getDetailUrl());
        assertEquals("https://animev1.com/ver/serie-b-", host.baseUrl);
        assertEquals(12, host.number);
        assertEquals("https://animev1.com/ver/serie-b-13/", coordinator.buildEpisodeUrl(13));
    }

    @Test
    public void finishingHostDoesNotReplaceEpisodeOnReload() {
        AnimeItem original = host.item;
        host.finishing = true;

        coordinator.reloadForNewEpisode(episode("Serie B", "https://animeav1.com/media/serie-b/2/", "animeav1"));

        assertSame(original, host.item);
        assertEquals(4, host.number);
        assertTrue(host.events.isEmpty());
        assertTrue(history.isEmpty());
    }

    private void assertSavedOutgoingProgress() {
        assertEquals("Debe existir una sola instantanea de progreso", 1, host.snapshots.size());
        Snapshot saved = host.snapshots.get(0);
        assertEquals("https://jkanime.net/serie-a/4/", saved.url);
        assertEquals(4, saved.episodeNumber);
        assertEquals(123_000L, saved.positionMs);
    }

    private void assertBefore(String first, String second) {
        assertTrue("Falta evento: " + first, host.events.contains(first));
        assertTrue("Falta evento: " + second, host.events.contains(second));
        assertTrue(first + " debe ocurrir antes de " + second,
                host.events.indexOf(first) < host.events.indexOf(second));
    }

    private static AnimeItem episode(String title, String url, String source) {
        AnimeItem item = new AnimeItem(title, "Episodio", "poster.jpg", url, 2);
        item.setFuente(source);
        return item;
    }

    private static final class Snapshot {
        final String url;
        final int episodeNumber;
        final long positionMs;

        Snapshot(AnimeItem item, int episodeNumber, long positionMs) {
            this.url = item.getDetailUrl();
            this.episodeNumber = episodeNumber;
            this.positionMs = positionMs;
        }
    }

    private static final class RecordingHost implements EpisodeSessionTransitionCoordinator.Host {
        AnimeItem item;
        String baseUrl = "";
        String suffix = "/";
        int number = -1;
        boolean finishing;
        boolean fullscreen;
        final EpisodePlaybackOrchestrator.Selection selection = new EpisodePlaybackOrchestrator.Selection();
        { selection.setCurrentServerIndex(2); selection.setRuntimeFallbackAttempted(true); }
        final EpisodePlaybackState state = new EpisodePlaybackState();
        { state.setRecoveryPositionMs(123_000); state.setPlayingBeforePause(true); state.setPlaying(true); }
        String playerTitle;
        final List<String> events = new ArrayList<>();
        final List<Snapshot> snapshots = new ArrayList<>();

        @Override public Context getContext() { throw new AssertionError("No se debe acceder a Android en estas pruebas"); }
        @Override public boolean isHostFinishingOrDestroyed() { return finishing; }
        @Override public AnimeItem getAnimeItem() { return item; }
        @Override public void setAnimeItem(AnimeItem item) { events.add("replaceItem"); this.item = item; }
        @Override public String getAnimeBaseUrl() { return baseUrl; }
        @Override public void setAnimeBaseUrl(String url) { baseUrl = url; }
        @Override public int getCurrentEpisodeNumber() { return number; }
        @Override public void setCurrentEpisodeNumber(int number) { this.number = number; }
        @Override public String getAnimeEpisodeUrlSuffix() { return suffix; }
        @Override public void setAnimeEpisodeUrlSuffix(String suffix) { this.suffix = suffix; }
        @Override public boolean isFullscreenMode() { return fullscreen; }
        @Override public void setPageLoadedSuccessfully(boolean loaded) { events.add("loaded:" + loaded); }
        @Override public void setEpisodeMarkedWatched(boolean marked) { events.add("marked:" + marked); }
        @Override public void setSkipOpeningToastShown(boolean shown) { events.add("openingToast:" + shown); }
        @Override public void invalidatePlaybackTiming() { events.add("invalidatePlaybackTiming"); }
        public void saveCurrentProgressSnapshot() { events.add("save"); snapshots.add(new Snapshot(item, number, state.getRecoveryPositionMs())); }
        @Override public void cancelTimeout() { events.add("cancelTimeout"); }
        @Override public void invalidateWebTiming() { events.add("invalidateWebTiming"); }
        @Override public void stopExoPlayerEndChecker() { events.add("stopEndChecker"); }
        @Override public void removeNextEpisodeCountdownCallbacks() { events.add("cancelCountdown"); }
        @Override public void hideNextEpisodeOverlay() { events.add("hideOverlay"); }
        @Override public void resetNavigationState() { events.add("resetNavigation"); }
        @Override public void resetWatchedCoordinator() { events.add("resetWatched"); }
        @Override public void releaseExoPlayer() { events.add("releaseExo"); }
        @Override public void resetWebViewToBlank() { events.add("resetWebView"); }
        @Override public void clearServerList() { events.add("clearServers"); }
        @Override public void notifyServerAdapterChanged() { events.add("notifyServers"); }
        @Override public void displayAnimeInfo() { events.add("displayInfo"); }
        @Override public void updatePlayerTitles(String title, String episodeText) { events.add("title"); playerTitle = title + " / " + episodeText; }
        @Override public void loadEpisodeData() {
            assertEquals("Reset recovery before loading", 0L, state.getRecoveryPositionMs());
            assertEquals(-1, selection.getCurrentServerIndex());
            assertFalse(selection.isRuntimeFallbackAttempted());
            assertFalse(state.wasPlayingBeforePause());
            assertFalse(state.isPlaying());
            events.add("load");
        }
        @Override public void reapplyFullscreen() { events.add("fullscreen"); }
        @Override public void scrollToTop() { events.add("scrollTop"); }
        @Override public void startActivity(Intent intent) { throw new AssertionError("No se esperan intents en transiciones internas"); }
    }
}
