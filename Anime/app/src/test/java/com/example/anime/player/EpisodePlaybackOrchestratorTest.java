package com.example.anime.player;

import com.example.anime.models.AnimeItem;
import com.example.anime.models.Server;
import com.example.anime.network.JKAnimeScraper;
import org.junit.Test;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.*;
import static com.example.anime.player.EpisodeControlsTestSupport.*;

/** Orquestador y UI reales; sin vistas, red ni Android Log. */
public class EpisodePlaybackOrchestratorTest {
    private final EpisodePlaybackState state = new EpisodePlaybackState();
    private final EpisodePlaybackOrchestrator.Selection selection = new EpisodePlaybackOrchestrator.Selection();
    private final Scheduler queue = new Scheduler();
    private final Scheduler uiQueue = new Scheduler();
    private final List<Runnable> work = new ArrayList<>();
    private final List<String> events = new ArrayList<>();
    private final List<Server> servers = new ArrayList<>();
    private boolean av1, latino, finishing, extractorFails, backupFails, nativePlayer, pageLoaded;
    private final Scheduler timeoutQueue = new Scheduler();
    private int savedSuccessful = -1;
    private String extracted = "https://example.test/stream.mp4";
    private final JKAnimeScraper.EpisodeData backup = new JKAnimeScraper.EpisodeData();
    private final JKAnimeScraper.EpisodeData recoveredPrimary = new JKAnimeScraper.EpisodeData();
    private final AnimeItem item = new AnimeItem("Serie", "Episodio 1", "poster", "https://example.test/serie/1/", 1);
    private EpisodePlaybackOrchestrator orchestrator;
    private final EpisodeServerTimeoutController timeout = new EpisodeServerTimeoutController(name -> events.add("timeout"), timeoutQueue, ignored -> {});
    private final EpisodeServerUiCoordinator ui;

    public EpisodePlaybackOrchestratorTest() {
        EpisodeServerUiCoordinator.Callback uiHost = (EpisodeServerUiCoordinator.Callback) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] { EpisodeServerUiCoordinator.Callback.class }, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getContext": case "getServerAdapter": return null;
                        case "getServerList": return servers;
                        case "getAnimeItem": return item;
                        case "stopLoadingAnimation": events.add("failed"); return null;
                    }
                    if (method.getReturnType() == void.class) return null;
                    if (method.getReturnType() == boolean.class) return false;
                    if (method.getReturnType() == long.class) return 350L;
                    throw new AssertionError("Unexpected UI read: " + method.getName());
                });
        ui = new EpisodeServerUiCoordinator(uiHost, new EpisodeUiInitializer.Views(), state, selection, () -> orchestrator, timeout, uiQueue) {
            @Override public int getSavedSuccessfulServerIndex() { return savedSuccessful; }
        };
        EpisodePlaybackOrchestrator.Callback host = (EpisodePlaybackOrchestrator.Callback) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] { EpisodePlaybackOrchestrator.Callback.class }, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getServerList": return servers;
                        case "getAnimeItem": return item;
                        case "getLanguageManager": return null;
                        case "isCurrentEpisodeAv1Playback": return av1;
                        case "setCurrentEpisodeUsesAv1Data": av1 = (boolean) args[0]; return null;
                        case "isLatinoYTSource": return latino;
                        case "isAnimeV1Source": return false;
                        case "isHostFinishing": return finishing;
                        case "hasNativePlayer": return nativePlayer;
                        case "isHostDestroyed": return false;
                        case "isPageLoadedSuccessfully": return pageLoaded;
                        case "getLastKnownWebCurrentTimeSec": return 12f;
                        case "playWithWebView": events.add("web:" + args[0]); return null;
                        case "playWithExoPlayer": events.add("exo:" + args[0]); return null;
                        case "onManualServerSelected": events.add("manual:" + args[0]); state.setRecoveryPositionMs(0); return null;
                        case "onBackupServersReady": servers.clear(); servers.addAll((List<Server>) args[0]); events.add("backup:" + args[1]); return null;
                    }
                    if (method.getReturnType() == void.class) return null;
                    throw new AssertionError("Unexpected Host read: " + method.getName());
                });
        orchestrator = new EpisodePlaybackOrchestrator(host, work::add, state, selection, () -> ui, queue,
                url -> { if (extractorFails) throw new Exception("offline"); return extracted; },
                (url, anime) -> { if (backupFails) throw new Exception("offline"); return backup; },
                (url, anime) -> recoveredPrimary, (level, message) -> {}, timeout);
    }

    @Test public void directVideoUsesNativeWithoutExtraction() {
        servers.add(server("HLS", "video.m3u8"));
        orchestrator.playServer(0);
        assertTrue(events.contains("exo:https://example.test/video.m3u8"));
        assertTrue(work.isEmpty());
        assertEquals(0, selection.getCurrentServerIndex());
        assertTrue(selection.getAttemptedAutoServerIndexes().contains(0));
    }
    @Test public void webStartsBeforeBackgroundUpgrade() {
        servers.add(server("web", "embed"));
        orchestrator.playServer(0);
        queue.runNext();
        assertEquals("web:https://example.test/embed", events.get(0));
        runWork(); queue.runNext();
        assertEquals("exo:" + extracted, events.get(1));
    }
    @Test public void extractionFailureKeepsWebPlayer() {
        servers.add(server("web", "embed")); extractorFails = true;
        orchestrator.playServer(0); queue.runNext(); runWork();
        assertEquals(Arrays.asList("web:https://example.test/embed"), events);
        assertTrue(queue.tasks.isEmpty());
    }
    @Test public void alreadyPlayingWebIsNotReplaced() {
        servers.add(server("web", "embed")); orchestrator.playServer(0); queue.runNext(); runWork();
        state.setPlaying(true); queue.runNext();
        assertEquals(1, events.size());
    }
    @Test public void upgradeNeverRestartsAnExplicitPause() {
        servers.add(server("web", "embed")); orchestrator.playServer(0); queue.runNext(); runWork();
        state.setUserPaused(true); queue.runNext();
        assertEquals(1, events.size());
    }
    @Test public void aLoadedPageWithoutPlaybackStillReachesTheServerTimeout() {
        pageLoaded = true; av1 = true; nativePlayer = true; servers.add(server("web", "embed"));
        orchestrator.playServer(0); events.clear(); orchestrator.onServerTimeout("web");
        assertTrue(events.contains("web:https://example.test/embed"));
    }
    @Test public void invalidIndexEmptyListAndNullServerFailSafely() {
        orchestrator.playServer(0); orchestrator.playServer(-1);
        servers.add(null); orchestrator.playServer(0);
        assertEquals(Arrays.asList("failed", "failed", "failed"), events);
        assertEquals(-1, selection.getCurrentServerIndex());
    }
    @Test public void manualChoiceClearsAttemptsThenStartsChosenServer() {
        servers.add(server("first", "1.mp4")); servers.add(server("second", "2.mp4"));
        selection.addAttemptedAutoServerIndex(0); state.setRecoveryPositionMs(123_000);
        orchestrator.selectManualServer(1);
        assertEquals("manual:1", events.get(0));
        assertEquals(0, state.getRecoveryPositionMs());
        assertFalse(selection.getAttemptedAutoServerIndexes().contains(0));
        assertTrue(selection.getAttemptedAutoServerIndexes().contains(1));
    }
    @Test public void nextAttemptExcludesAlreadyAttemptedServersAndThenExhausts() {
        servers.add(server("first", "1.mp4")); servers.add(server("second", "2.mp4"));
        orchestrator.playServer(0); orchestrator.tryNextServer();
        assertEquals(1, selection.getCurrentServerIndex());
        assertEquals(1, selection.getServerRetryCount());
        orchestrator.tryNextServer(); assertEquals("failed", events.get(events.size()-1));
    }
    @Test public void emptyEmbedMovesToNextWithoutNetwork() {
        servers.add(new Server("empty", "")); servers.add(server("direct", "video.mp4"));
        orchestrator.playServer(0);
        assertEquals(1, selection.getCurrentServerIndex());
        assertTrue(events.contains("exo:https://example.test/video.mp4"));
    }
    @Test public void staleWebStartCannotReplaceManualChoice() {
        servers.add(server("web", "embed")); servers.add(server("native", "2.mp4"));
        orchestrator.playServer(0); Runnable old = queue.onlyTask();
        orchestrator.selectManualServer(1); old.run(); runWork();
        assertFalse(events.contains("web:https://example.test/embed"));
    }
    @Test public void lateUpgradeIsRejectedEvenWhenIndexIsReused() {
        servers.add(server("web", "embed")); orchestrator.playServer(0); queue.runNext(); runWork();
        Runnable old = queue.onlyTask();
        selection.setCurrentServerIndex(-1);
        servers.set(0, server("new", "new.mp4")); orchestrator.playServer(0); old.run();
        assertFalse(events.contains("exo:" + extracted));
        assertTrue(events.contains("exo:https://example.test/new.mp4"));
    }
    @Test public void backupResumesSnapshotAndOnlyRunsOnce() {
        av1 = true; state.setRecoveryPositionMs(123_000); backup.servers.add(server("backup", "backup.mp4"));
        orchestrator.attemptRuntimeFallbackToJk(); orchestrator.attemptRuntimeFallbackToJk();
        assertEquals(1, work.size()); runWork(); queue.runNext();
        assertTrue(events.contains("backup:123000"));
        assertTrue(events.contains("exo:https://example.test/backup.mp4"));
    }
    @Test public void emptyBackupReportsFailure() {
        orchestrator.attemptRuntimeFallbackToJk(); runWork(); queue.runNext();
        assertTrue(events.contains("failed"));
    }
    @Test public void failedBackupFromOldEpisodeCannotFailNewSelection() {
        backupFails = true; orchestrator.attemptRuntimeFallbackToJk(); runWork();
        Runnable old = queue.onlyTask(); selection.setCurrentServerIndex(-1);
        servers.add(server("new", "new.mp4")); orchestrator.playServer(0); old.run();
        assertFalse(events.contains("failed"));
    }
    @Test public void successfulBackupFromOldEpisodeCannotReplaceNewSelection() {
        backup.servers.add(server("backup", "backup.mp4")); orchestrator.attemptRuntimeFallbackToJk(); runWork();
        Runnable old = queue.onlyTask(); selection.setCurrentServerIndex(-1);
        servers.add(server("new", "new.mp4")); orchestrator.playServer(0); old.run();
        assertEquals("new", servers.get(0).getNombre());
        assertFalse(events.stream().anyMatch(event -> event.startsWith("backup:")));
    }
    @Test public void releaseRejectsDequeuedWorkAndFutureRequests() {
        servers.add(server("web", "embed")); orchestrator.playServer(0); Runnable old = queue.onlyTask();
        orchestrator.release(); old.run(); runWork(); orchestrator.playServer(0);
        assertTrue(events.isEmpty()); assertTrue(queue.tasks.isEmpty());
    }
    @Test public void finishingHostCannotStartPlayback() {
        finishing = true; servers.add(server("native", "video.mp4")); orchestrator.playServer(0);
        assertTrue(events.isEmpty());
    }
    @Test public void savedSuccessfulServerWinsOverInitialHlsPreference() {
        av1 = true; savedSuccessful = 1;
        servers.add(server("HLS", "first.m3u8")); servers.add(server("saved", "saved.mp4"));
        orchestrator.playInitialServer();
        assertEquals(1, selection.getCurrentServerIndex());
        assertTrue(events.contains("exo:https://example.test/saved.mp4"));
    }
    @Test public void initialAv1UsesHlsWhenNoSuccessfulServerWasSaved() {
        av1 = true;
        servers.add(server("VOE", "embed")); servers.add(server("HLS", "preferred.m3u8"));
        orchestrator.playInitialServer();
        assertEquals(1, selection.getCurrentServerIndex());
        assertTrue(events.contains("exo:https://example.test/preferred.m3u8"));
    }
    @Test public void initialGenericFallbackUsesFirstUnattemptedServer() {
        servers.add(server("first", "1.mp4")); servers.add(server("second", "2.mp4"));
        selection.addAttemptedAutoServerIndex(0);
        orchestrator.playInitialServer();
        assertEquals(1, selection.getCurrentServerIndex());
    }
    @Test public void latinoNextServerKeepsAlphaMoonOrder() {
        latino = true;
        servers.add(server("Moon", "moon.mp4")); servers.add(server("Alpha", "alpha.mp4"));
        assertEquals(1, orchestrator.resolveNextServerIndex());
        selection.addAttemptedAutoServerIndex(1);
        assertEquals(0, orchestrator.resolveNextServerIndex());
        selection.addAttemptedAutoServerIndex(0);
        assertEquals(-1, orchestrator.resolveNextServerIndex());
    }
    @Test public void failedUiDirectlyMovesToNextAttemptAndCancelsTimeout() {
        servers.add(server("first", "1.mp4")); servers.add(server("second", "2.mp4"));
        orchestrator.playServer(0);
        ui.onServerLoadFailed();
        assertEquals(1, selection.getCurrentServerIndex());
    }
    @Test public void av1ExhaustionStartsBackupOnce() {
        av1 = true; servers.add(server("first", "1.mp4"));
        orchestrator.playServer(0); orchestrator.tryNextServer();
        assertTrue(selection.isRuntimeFallbackAttempted());
        assertEquals(1, work.size());
    }
    @Test public void failedJkCanRecoverToAv1WithoutRestartingEpisodeOrLosingPosition() {
        item.setDetailUrl("https://jkanime.net/serie/1/"); item.setFuente("jkanime");
        servers.add(server("jk", "jk.mp4")); recoveredPrimary.servers.add(server("HLS", "recovered.m3u8"));
        state.setRecoveryPositionMs(87_000);
        orchestrator.playServer(0); orchestrator.tryNextServer(); runWork(); queue.runNext();
        assertTrue(av1); assertTrue(events.contains("backup:87000"));
        assertTrue(events.contains("exo:https://example.test/recovered.m3u8"));
        assertEquals("https://jkanime.net/serie/1/", item.getDetailUrl());
    }
    @Test public void exhaustedRecoveredAv1DoesNotLoopBackIntoFailedJk() {
        item.setDetailUrl("https://jkanime.net/serie/1/"); item.setFuente("jkanime");
        servers.add(server("jk", "jk.mp4")); recoveredPrimary.servers.add(server("HLS", "recovered.m3u8"));
        orchestrator.playServer(0); orchestrator.tryNextServer(); runWork(); queue.runNext();
        orchestrator.tryNextServer();
        assertTrue(events.contains("failed")); assertTrue(work.isEmpty());
    }
    @Test public void runtimeSourceResultWaitsForForeground() {
        backup.servers.add(server("backup", "backup.mp4"));
        orchestrator.attemptRuntimeFallbackToJk(); orchestrator.setForeground(false);
        runWork(); queue.runNext();
        assertFalse(events.stream().anyMatch(event -> event.startsWith("backup:")));
        orchestrator.setForeground(true);
        assertTrue(events.contains("backup:12000"));
    }
    @Test public void repeatedFailureCallbackCannotExhaustSourceWhileBackupIsLoading() {
        av1 = true; servers.add(server("first", "first.mp4"));
        orchestrator.playServer(0); orchestrator.tryNextServer(); orchestrator.tryNextServer();
        assertEquals(1, work.size()); assertFalse(events.contains("failed"));
    }
    @Test public void terminalFailureRejectsLateNativeUpgrade() {
        servers.add(server("web", "embed"));
        orchestrator.playServer(0); queue.runNext(); runWork(); Runnable lateUpgrade = queue.onlyTask();
        orchestrator.tryNextServer(); lateUpgrade.run();
        assertTrue(events.contains("failed")); assertFalse(events.contains("exo:" + extracted));
    }
    @Test public void newAttemptCancelsPreviouslyDequeuedTimeout() {
        servers.add(server("first", "1.mp4")); servers.add(server("second", "2.mp4"));
        orchestrator.playServer(0); orchestrator.startTimeout();
        Runnable old = timeoutQueue.onlyTask();
        orchestrator.selectManualServer(1); old.run();
        assertFalse(events.contains("timeout"));
        assertTrue(timeoutQueue.tasks.isEmpty());
    }
    @Test public void nativeAv1TimeoutUsesSameServerInWebView() {
        av1 = true; nativePlayer = true; servers.add(server("web", "embed"));
        orchestrator.playServer(0); events.clear();
        orchestrator.onServerTimeout("web");
        assertTrue(events.contains("web:https://example.test/embed"));
        assertEquals(0, selection.getCurrentServerIndex());
    }
    @Test public void timeoutDoesNotFailPlayingOrUserPausedVideo() {
        servers.add(server("native", "1.mp4")); orchestrator.playServer(0); events.clear();
        state.setPlaying(true); orchestrator.onServerTimeout("native");
        state.setPlaying(false); state.setUserPaused(true); orchestrator.onServerTimeout("native");
        assertTrue(events.isEmpty());
    }
    @Test public void additionalDiscoveryDoesNotStopOrReplaceAv1Playback() {
        prepareAdditionalServers();
        state.setRecoveryPositionMs(42_000);
        orchestrator.requestAdditionalJkServers((url, anime) -> backup);
        assertTrue(events.isEmpty());
        runWork(); queue.runNext();
        assertEquals(2, servers.size());
        assertTrue(av1); assertTrue(state.isPlaying());
        assertEquals(0, selection.getCurrentServerIndex());
        assertEquals(42_000, state.getRecoveryPositionMs());
        assertTrue(events.isEmpty());
        assertEquals("Servidor F1", orchestrator.getServerSourceLabel(servers.get(0)));
        assertEquals("Servidor F2", orchestrator.getServerSourceLabel(servers.get(1)));
    }

    @Test public void manualSelectionUsesEachEntrySourceAndCanReturnToAv1() {
        prepareAdditionalServers();
        orchestrator.requestAdditionalJkServers((url, anime) -> backup);
        runWork(); queue.runNext();
        orchestrator.selectManualServer(1);
        assertFalse(av1); assertTrue(orchestrator.isAdditionalJkServer(servers.get(1)));
        orchestrator.selectManualServer(0);
        assertTrue(av1); assertFalse(orchestrator.isAdditionalJkServer(servers.get(0)));
    }

    @Test public void repeatedAdditionalRequestIsSingleFlightAndNotDuplicated() {
        prepareAdditionalServers();
        orchestrator.requestAdditionalJkServers((url, anime) -> backup);
        orchestrator.requestAdditionalJkServers((url, anime) -> backup);
        assertEquals(1, work.size());
        runWork(); queue.runNext();
        orchestrator.requestAdditionalJkServers((url, anime) -> backup);
        assertTrue(work.isEmpty()); assertEquals(2, servers.size());
    }

    @Test public void failedAdditionalDiscoveryKeepsAv1AndCanBeRetried() {
        prepareAdditionalServers();
        orchestrator.requestAdditionalJkServers((url, anime) -> { throw new Exception("offline"); });
        runWork(); queue.runNext();
        assertEquals(1, servers.size()); assertTrue(av1); assertTrue(state.isPlaying());
        assertTrue(events.isEmpty());
        orchestrator.requestAdditionalJkServers((url, anime) -> backup);
        runWork(); queue.runNext(); assertEquals(2, servers.size());
    }

    @Test public void additionalResultCannotAppendToAnotherEpisodeCatalog() {
        prepareAdditionalServers();
        orchestrator.requestAdditionalJkServers((url, anime) -> backup);
        runWork();
        Server nextEpisode = server("New HLS", "new.m3u8");
        servers.clear(); servers.add(nextEpisode); orchestrator.onEpisodeDataApplied(servers);
        queue.runNext();
        assertEquals(Arrays.asList(nextEpisode), servers);
        assertTrue(av1); assertTrue(events.isEmpty());
    }

    @Test public void additionalRequestIsDiscardedAfterSelectionChangesOrRelease() {
        prepareAdditionalServers();
        orchestrator.requestAdditionalJkServers((url, anime) -> backup);
        runWork(); selection.invalidate(); queue.runNext();
        assertEquals(1, servers.size());
        orchestrator.requestAdditionalJkServers((url, anime) -> backup);
        runWork(); Runnable late = queue.onlyTask(); orchestrator.release(); late.run();
        assertEquals(1, servers.size()); assertTrue(events.isEmpty());
    }

    @Test public void additionalServersSurviveLanguageListRebuildWithoutReorderingPrimary() {
        prepareAdditionalServers();
        orchestrator.requestAdditionalJkServers((url, anime) -> backup);
        runWork(); queue.runNext();
        List<Server> rebuilt = orchestrator.includeAdditionalServers(Arrays.asList(servers.get(0)));
        assertEquals(servers, rebuilt);
        assertEquals(2, orchestrator.includeAdditionalServers(rebuilt).size());
        orchestrator.selectManualServer(1);
        assertEquals(Arrays.asList(servers.get(0)), orchestrator.sortServersByPriority(Arrays.asList(servers.get(0))));
    }

    @Test public void nextJkAttemptDoesNotJumpBackToUntestedAv1Entries() {
        prepareAdditionalServers();
        servers.add(server("Other AV1", "av1.mp4")); orchestrator.onEpisodeDataApplied(servers);
        backup.servers.add(server("Magi", "second-jk.mp4"));
        orchestrator.requestAdditionalJkServers((url, anime) -> backup);
        runWork(); queue.runNext();
        orchestrator.selectManualServer(2);
        assertFalse(av1); assertEquals(3, orchestrator.resolveNextServerIndex());
    }

    @Test public void additionalPriorityChangesOnlyJkTailAndPreservesActiveAv1() {
        prepareAdditionalServers();
        Server original = servers.get(0);
        Server streamwish = server("Streamwish (Sub)", "sw");
        Server voe = server("VOE (Sub)", "voe");
        Server magi = server("Magi (Sub)", "magi");
        Server desu = backup.servers.get(0);
        backup.servers.clear(); backup.servers.addAll(Arrays.asList(streamwish, voe, magi, desu));
        orchestrator.requestAdditionalJkServers((url, anime) -> backup);
        runWork(); queue.runNext();
        assertEquals(Arrays.asList(original, desu, magi, voe, streamwish), servers);
        assertEquals(0, selection.getCurrentServerIndex());
        assertTrue(av1); assertTrue(state.isPlaying()); assertTrue(events.isEmpty());
        assertEquals(servers, orchestrator.includeAdditionalServers(Arrays.asList(original)));
    }

    @Test public void standaloneJkUsesPreferredOrderWhileAv1RetainsExistingPriority() {
        item.setDetailUrl("https://jkanime.net/serie/1/"); item.setFuente("jkanime");
        Server desu = server("Desu (Sub)", "desu");
        Server voe = server("VOE (Sub)", "voe");
        Server magi = server("Magi (Sub)", "magi");
        Server hls = server("HLS", "hls.m3u8");
        assertEquals(Arrays.asList(desu, magi, voe), orchestrator.sortServersByPriority(Arrays.asList(voe, magi, desu)));
        av1 = true;
        assertEquals(Arrays.asList(hls, voe, desu), orchestrator.sortServersByPriority(Arrays.asList(desu, voe, hls)));
    }

    private void prepareAdditionalServers() {
        av1 = true;
        servers.add(server("HLS", "video.m3u8"));
        backup.servers.add(server("Desu", "jk.mp4"));
        orchestrator.onEpisodeDataApplied(servers);
        orchestrator.playServer(0); state.setPlaying(true); events.clear();
    }

    private void runWork() { work.remove(0).run(); }
    private static Server server(String name, String path) { return new Server(name, "https://example.test/" + path); }
}
