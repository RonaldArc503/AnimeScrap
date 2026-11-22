package com.example.anime.player;

import android.webkit.ValueCallback;
import com.example.anime.models.AnimeItem;
import org.junit.Test;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import static org.junit.Assert.*;
import static com.example.anime.player.EpisodeControlsTestSupport.*;

/** Coordinador real con E/S, motor y colas sustituibles; nunca escribe datos del usuario. */
public class EpisodeProgressSyncCoordinatorTest {
    private final Host host = new Host();
    private final Source source = new Source();
    private final Store store = new Store();
    private final Scheduler main = new Scheduler(), saves = new Scheduler();
    private final Work cloud = new Work();
    private final AtomicLong clock = new AtomicLong(1_000_000);
    private final EpisodePlaybackState state = new EpisodePlaybackState();
    private final EpisodeProgressSyncCoordinator progress = new EpisodeProgressSyncCoordinator(
            store, host, state, source, main, saves, cloud, clock::get, (level, message) -> {});

    @Test public void snapshotSavesRealNativePositionAndMetadata() {
        source.position = 123_000; source.duration = 240_000;
        progress.saveCurrentProgressSnapshot();
        assertEquals(Long.valueOf(123_000), store.values.get(url(1)));
        Row row = store.rows.get(0);
        assertEquals(url(1), row.episode.url);
        assertEquals(1, row.episode.episodeNumber);
        assertEquals(240_000, row.episode.durationMs);
        assertTrue(row.force);
    }
    @Test public void queuedOutgoingRecordCannotInheritNewEpisodeMetadata() {
        source.position = 123_000; source.duration = 240_000;
        progress.saveCurrentProgressSnapshot();
        host.item = item(2); host.number = 2; source.position = 30_000; source.duration = 120_000;
        progress.saveCurrentProgressSnapshot();
        assertEquals(url(1), store.rows.get(0).episode.url);
        assertEquals("Serie 1", store.rows.get(0).episode.title);
        assertEquals(1, store.rows.get(0).episode.episodeNumber);
        assertEquals(240_000, store.rows.get(0).episode.durationMs);
        assertEquals(url(2), store.rows.get(1).episode.url);
        assertEquals("Serie 2", store.rows.get(1).episode.title);
        assertEquals(2, store.rows.get(1).episode.episodeNumber);
    }
    @Test public void mutableAnimeItemCannotChangeAlreadyQueuedRecord() {
        source.position = 60_000; progress.saveCurrentProgressSnapshot();
        host.item.setTitulo("modified"); host.item.setDetailUrl(url(9));
        assertEquals("Serie 1", store.rows.get(0).episode.title);
        assertEquals(url(1), store.rows.get(0).episode.url);
    }
    @Test public void foreignUrlDoesNotBuildRoomRowsUsingCurrentEpisode() {
        store.values.put(url(2), 50_000L);
        progress.saveProgressToLocalPersistence(url(2), true);
        assertTrue(store.rows.isEmpty());
    }
    @Test public void deltaIsTwoSecondsAndDoesNotCrossEpisodeIdentity() {
        progress.saveProgressMs(60_000);
        assertFalse(progress.shouldPersistProgress(61_999));
        assertTrue(progress.shouldPersistProgress(62_000));
        host.item = item(2); host.number = 2;
        assertTrue(progress.shouldPersistProgress(60_000));
    }
    @Test public void identicalPositionDoesNotRewritePreferences() {
        progress.saveProgressMs(60_000); progress.saveProgressMs(60_000);
        assertEquals(1, store.writes);
        assertFalse(progress.shouldPersistProgress(60_000));
    }
    @Test public void resetAllowsNewTrackingWithoutClearingSavedData() {
        progress.saveProgressMs(60_000); progress.resetPlaybackPosition();
        assertTrue(progress.shouldPersistProgress(60_000));
        assertEquals(Long.valueOf(60_000), store.values.get(url(1)));
    }
    @Test public void zeroNegativeAndUnknownPositionsDoNotQueueRoomRecords() {
        source.position = 0; source.duration = -1; progress.saveCurrentProgressSnapshot();
        progress.saveProgressMs(-1);
        assertTrue(store.rows.isEmpty());
        assertTrue(store.values.isEmpty());
        assertFalse(progress.shouldPersistProgress(0));
    }
    @Test public void webSnapshotSavesCacheAndRequestsWebReadForSameUrl() {
        source.nativeActive = false; source.webActive = true; source.webPosition = 33f;
        progress.saveCurrentProgressSnapshot();
        assertEquals(Long.valueOf(33_000), store.values.get(url(1)));
        assertEquals(url(1), source.requestedUrl);
        assertEquals(url(1), store.rows.get(0).episode.url);
    }
    @Test public void lateWebFinishCannotWriteMarkOrCloseNewEpisode() {
        webFinish();
        host.item = item(2); host.number = 2; source.generation++;
        source.answer.onReceiveValue("\"119000,120000,1\"");
        assertFalse(store.values.containsKey(url(2)));
        assertEquals(0, host.marked);
        assertEquals(0, host.finished);
        assertEquals(Long.valueOf(30_000), store.values.get(url(1)));
    }
    @Test public void generationChangeRejectsLateResponseEvenForSameEpisode() {
        webFinish(); source.generation++;
        source.answer.onReceiveValue("\"119000,120000,1\"");
        assertEquals(0, host.marked); assertEquals(0, host.finished);
    }
    @Test public void webFinishUses350msFallbackAndFinishesOnlyOnce() {
        webFinish(); assertEquals(350, main.onlyDelay());
        Runnable fallback = main.onlyTask();
        source.answer.onReceiveValue("\"50000,240000,0\""); fallback.run();
        assertEquals(1, host.finished); assertEquals(0, host.marked);
        assertEquals(Long.valueOf(50_000), store.values.get(url(1)));
    }
    @Test public void fallbackFinishesWithoutJsAndLateJsDoesNothing() {
        webFinish(); main.runNext(); source.answer.onReceiveValue("\"119000,120000,1\"");
        assertEquals(1, host.finished); assertEquals(0, host.marked);
        assertEquals(Long.valueOf(30_000), store.values.get(url(1)));
    }
    @Test public void malformedWebResultStillClosesCurrentScreenOnce() {
        webFinish(); source.answer.onReceiveValue("not a snapshot");
        assertEquals(1, host.finished); assertEquals(0, host.marked);
    }
    @Test public void endedOrNearEndKeepsExistingWatchedRule() {
        webFinish(); source.answer.onReceiveValue("\"110000,120000,0\"");
        assertEquals(1, host.marked); assertEquals(1, host.finished);
    }
    @Test public void autosaveUsesRequestedIntervalAndFivePercentThreshold() {
        state.setPlaying(true); source.position = 5_000; source.duration = 100_000;
        progress.startProgressAutoSave(8_000); assertEquals(8_000, saves.onlyDelay());
        saves.runNext(); assertEquals(1, host.threshold);
        assertEquals(1, saves.tasks.size());
    }
    @Test public void lessThanFivePercentDoesNotMarkPendingEpisode() {
        state.setPlaying(true); source.position = 4_999; source.duration = 100_000;
        progress.startProgressAutoSave(10_000); saves.runNext();
        assertEquals(0, host.threshold);
    }
    @Test public void stoppingAutosaveRejectsDequeuedTickAndRestartKeepsOneTask() {
        progress.startProgressAutoSave(8_000); Runnable old = saves.onlyTask();
        progress.stopProgressAutoSave(); old.run(); assertTrue(saves.tasks.isEmpty());
        progress.startProgressAutoSave(8_000); progress.startProgressAutoSave(10_000);
        assertEquals(1, saves.tasks.size()); assertEquals(10_000, saves.onlyDelay());
    }
    @Test public void releaseRejectsLateJsAutosaveAndCloudRequests() {
        webFinish(); progress.startProgressAutoSave(8_000); Runnable old = saves.onlyTask();
        progress.release(); old.run(); source.answer.onReceiveValue("\"119000,120000,1\"");
        progress.startProgressAutoSave(8_000); progress.syncCloudPlaybackProgress(true);
        assertTrue(saves.tasks.isEmpty()); assertTrue(main.tasks.isEmpty());
        assertEquals(0, host.finished); assertEquals(0, host.marked);
        assertTrue(cloud.isShutdown());
    }
    @Test public void cloudThrottleAndFailureDoNotLeaveSyncLocked() {
        store.failSync = true; progress.syncCloudPlaybackProgress(false); cloud.runNext();
        clock.addAndGet(1_999); progress.syncCloudPlaybackProgress(true); assertTrue(cloud.tasks.isEmpty());
        clock.incrementAndGet(); progress.syncCloudPlaybackProgress(true); assertEquals(1, cloud.tasks.size());
        store.failSync = false; cloud.runNext(); assertEquals(2, store.syncs);
    }
    @Test public void inflightCloudTaskIsNotDuplicated() {
        progress.syncCloudPlaybackProgress(false); clock.addAndGet(180_000);
        progress.syncCloudPlaybackProgress(false); assertEquals(1, cloud.tasks.size());
    }
    @Test public void localQueueFailureDoesNotCrashSnapshot() {
        store.failEnqueue = true; source.position = 50_000;
        progress.saveCurrentProgressSnapshot();
        assertEquals(Long.valueOf(50_000), store.values.get(url(1)));
        assertTrue(store.rows.isEmpty());
    }
    @Test public void clearDelegatesOnlyRequestedUrlAndForcesCloud() {
        store.values.put(url(1), 60_000L); store.values.put(url(2), 70_000L);
        progress.clearProgressForUrl(url(1));
        assertFalse(store.values.containsKey(url(1)));
        assertEquals(Long.valueOf(70_000), store.values.get(url(2)));
        assertEquals(1, cloud.tasks.size());
    }
    @Test public void webSampleQueuesOneRoomRecordForTheCurrentEpisode() {
        progress.saveProgressMsForUrl(60_000, url(1));
        progress.saveProgressMsForUrl(60_000, url(1));
        progress.saveProgressMsForUrl(70_000, url(2));
        assertEquals(1, store.rows.size());
        Row row = store.rows.get(0);
        assertEquals(url(1), row.episode.url);
        assertEquals(60_000, row.progress);
        assertFalse(row.force);
    }
    @Test public void autosaveAfterWatchedThresholdKeepsProgressWithoutBridgingOutgoingEpisode() {
        host.marked = 1; state.setPlaying(true);
        source.duration = 1_200_000; source.position = 1_080_000; // 90%
        progress.startProgressAutoSave(8_000); saves.runNext();
        source.position += 8_000; saves.runNext();
        assertEquals(Long.valueOf(1_088_000), store.values.get(url(1)));
        assertEquals(2, store.rows.size());
    }
    @Test public void nativeExitAfterWatchedThresholdDoesNotBridgeOutgoingEpisode() {
        host.marked = 1; source.duration = 1_200_000; source.position = 1_080_000;
        progress.persistProgressAndFinish();
        progress.saveCurrentProgressSnapshot(); // onPause/onStop
        assertEquals(Long.valueOf(1_080_000), store.values.get(url(1)));
        assertEquals(1, host.finished);
        assertEquals(1, host.marked);
        assertEquals(1, store.rows.size());
    }
    @Test public void webExitSavesFinalSampleBeforeLifecycleCanOverwriteIt() {
        host.marked = 1; source.nativeActive = false; source.webActive = true;
        source.webPosition = 1_080f; source.duration = 1_200_000;
        state.setPlaying(true);
        progress.startProgressAutoSave(10_000);
        progress.persistProgressAndFinish();
        source.answer.onReceiveValue("\"1082000,1200000,0\"");
        progress.saveCurrentProgressSnapshot(); // WebView's cached position is older on onPause/onStop.
        saves.runNext();
        assertEquals(Long.valueOf(1_082_000), store.values.get(url(1)));
        assertEquals(1, store.rows.size());
        assertEquals(1_082_000, store.rows.get(0).progress);
        assertTrue(store.rows.get(0).force);
        assertEquals(1, host.finished);
        assertEquals(1, host.marked);
    }
    @Test public void missingEpisodeDoesNotWriteOrBlockWebExit() {
        host.item = null; source.nativeActive = false; source.webActive = true;
        progress.saveCurrentProgressSnapshot(); progress.persistProgressAndFinish();
        assertEquals(1, host.finished); assertTrue(store.values.isEmpty()); assertTrue(main.tasks.isEmpty());
    }
    @Test public void releasePreventsNewWritesOrClears() {
        store.values.put(url(1), 60_000L); progress.release();
        source.position = 120_000; progress.saveCurrentProgressSnapshot();
        progress.saveProgressMs(120_000); progress.clearProgressForUrl(url(1));
        progress.persistProgressAndFinish();
        assertEquals(Long.valueOf(60_000), store.values.get(url(1)));
        assertTrue(store.rows.isEmpty()); assertEquals(0, host.finished);
    }
    @Test public void pausedVideoDoesNotAutosaveOrMarkPendingEpisode() {
        state.setPlaying(false); source.position = 120_000;
        progress.startProgressAutoSave(8_000); saves.runNext();
        assertTrue(store.values.isEmpty()); assertEquals(0, host.threshold);
    }
    @Test public void replayStartsAtZeroThenSavesItsOwnPosition() {
        host.item.setReplayStartedAt(1L);
        store.values.put(url(1), 200_000L);
        assertEquals(0L, progress.getSavedProgressMs());
        source.position = 8_000L;
        progress.saveCurrentProgressSnapshot();
        assertEquals(8_000L, progress.getSavedProgressMs());
        assertEquals(8_000L, store.rows.get(0).progress);
        assertEquals(1L, store.rows.get(0).episode.replayStartedAt);
        assertEquals(Long.valueOf(200_000), store.values.get(url(1)));
    }
    @Test public void finishingReplayDoesNotSaveItBackToContinueWatching() {
        host.item.setReplayStartedAt(1L);
        source.duration = 240_000;
        source.position = 230_000;
        progress.persistProgressAndFinish();
        assertEquals(1, host.marked);
        assertTrue(store.rows.isEmpty());
        assertEquals(1, host.finished);
    }
    @Test public void exitingReplayBeforeWatchedThresholdSavesProgress() {
        host.item.setReplayStartedAt(1L);
        source.duration = 240_000;
        source.position = 150_000;
        progress.persistProgressAndFinish();
        assertEquals(0, host.marked);
        assertEquals(150_000L, store.rows.get(0).progress);
    }
    @Test public void nativeExitPreservesLastHundredSecondsWatchedRule() {
        source.position = 140_000; source.duration = 240_000;
        progress.persistProgressAndFinish();
        assertEquals(1, host.marked); assertEquals(1, host.finished);
        assertEquals(Long.valueOf(140_000), store.values.get(url(1)));
    }
    @Test public void nativeUnknownDurationDoesNotMarkEpisodeWatched() {
        source.position = 60_000; source.duration = androidx.media3.common.C.TIME_UNSET;
        progress.persistProgressAndFinish();
        assertEquals(0, host.marked); assertEquals(1, host.finished);
        assertEquals(Long.valueOf(60_000), store.values.get(url(1)));
    }
    @Test public void actualSessionTransitionQueuesOutgoingIdentityBeforeNewEpisode() {
        source.position = 123_000; source.duration = 240_000;
        EpisodePlaybackOrchestrator.Selection selection = new EpisodePlaybackOrchestrator.Selection();
        EpisodeSessionTransitionCoordinator.Host transitionHost = (EpisodeSessionTransitionCoordinator.Host)
                java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),
                        new Class<?>[] { EpisodeSessionTransitionCoordinator.Host.class }, (proxy, method, args) -> {
                            switch (method.getName()) {
                                case "isHostFinishingOrDestroyed": case "isFullscreenMode": return false;
                                case "getAnimeItem": return host.item;
                                case "setAnimeItem":
                                    assertEquals(1, store.rows.size());
                                    assertEquals(url(1), store.rows.get(0).episode.url);
                                    host.item = (AnimeItem) args[0]; return null;
                                case "getAnimeBaseUrl": return "https://jkanime.net/serie/";
                                case "getCurrentEpisodeNumber": return host.number;
                                case "setCurrentEpisodeNumber": host.number = (int) args[0]; return null;
                                case "getAnimeEpisodeUrlSuffix": return "/";
                                case "releaseExoPlayer": source.nativeActive = false; source.position = 0; return null;
                            }
                            if (method.getReturnType() == void.class) return null;
                            throw new AssertionError("Unexpected transition read: " + method.getName());
                        });
        EpisodeSessionTransitionCoordinator transition = new EpisodeSessionTransitionCoordinator(
                transitionHost, ignored -> {}, state, selection, progress);
        transition.navigateToEpisode(2);
        assertEquals(url(2), host.item.getDetailUrl());
        assertEquals(1, store.rows.get(0).episode.episodeNumber);
        assertEquals(123_000, store.rows.get(0).progress);
        source.nativeActive = true; source.position = 20_000; progress.saveCurrentProgressSnapshot();
        assertEquals(url(2), store.rows.get(1).episode.url);
        assertEquals(2, store.rows.get(1).episode.episodeNumber);
    }
    @Test public void durationReadFailureStillSavesPositionAndUsesDurationFallback() {
        source.position = 60_000; source.failDuration = true;
        progress.saveCurrentProgressSnapshot();
        assertEquals(Long.valueOf(60_000), store.values.get(url(1)));
        assertEquals(0, store.rows.get(0).episode.durationMs);
    }
    @Test public void rejectedCloudSubmissionDoesNotLeaveCoordinatorLocked() {
        cloud.shutdown(); progress.syncCloudPlaybackProgress(true);
        cloud.closed = false; clock.addAndGet(2_000); progress.syncCloudPlaybackProgress(true);
        assertEquals(1, cloud.tasks.size()); cloud.runNext(); assertEquals(1, store.syncs);
    }
    private void webFinish() {
        source.nativeActive = false; source.webActive = true; source.webPosition = 30f;
        progress.persistProgressAndFinish();
    }
    private static String url(int ep) { return "https://jkanime.net/serie/" + ep + "/"; }
    static AnimeItem item(int ep) {
        AnimeItem item = new AnimeItem("Serie " + ep, "Episodio " + ep, "poster" + ep, url(ep), 2);
        item.setFuente("jkanime"); return item;
    }
    static final class Host implements EpisodeProgressSyncCoordinator.SyncCallback {
        AnimeItem item = item(1); int number = 1, marked, threshold, finished;
        @Override public AnimeItem getAnimeItem() { return item; }
        @Override public int getCurrentEpisodeNumber() { return number; }
        @Override public boolean isManagersInitialized() { return true; }
        @Override public boolean isEpisodeMarkedWatched() { return marked > 0; }
        @Override public void onThreshold5PercentReached() { threshold++; }
        @Override public void onMarkEpisodeWatched() { marked++; }
        @Override public boolean isActivityFinishingOrDestroyed() { return false; }
        @Override public void finishActivity() { finished++; }
    }
    static final class Source extends EpisodeProgressPlaybackSource {
        boolean nativeActive = true, webActive, failDuration; long position, duration = 240_000, generation;
        float webPosition; String requestedUrl; ValueCallback<String> answer;
        Source() { super(null, null, null, null, null); }
        @Override public boolean isExoPlayerActive() { return nativeActive; }
        @Override public boolean isWebPlayerActive() { return webActive; }
        @Override public long getExoPosition() { return position; }
        @Override public long getExoDuration() { return duration; }
        @Override public float getWebCurrentTimeSec() { return webPosition; }
        @Override public float getWebDurationSec() { return duration / 1000f; }
        @Override public long getVideoDurationMs() { if (failDuration) throw new IllegalStateException("released motor"); return duration; }
        @Override public boolean isWebJsEvalInFlight() { return false; }
        @Override public long getLastWebPlaybackProgressAt() { return 0; }
        @Override public long generation() { return generation; }
        @Override public void saveWebProgress(String url) { requestedUrl = url; }
        @Override public void evaluate(String script, ValueCallback<String> callback) { answer = callback; }
    }
    static final class Row {
        final EpisodeProgressSnapshot episode; final long progress; final boolean force;
        Row(EpisodeProgressSnapshot episode, long progress, boolean force) { this.episode=episode; this.progress=progress; this.force=force; }
    }
    static final class Store implements EpisodePlaybackStorageHelper.ProgressStore {
        final Map<String, Long> values = new HashMap<>(); final List<Row> rows = new ArrayList<>();
        int writes, syncs; boolean failSync, failEnqueue;
        @Override public boolean write(long ms, String url) {
            if (Objects.equals(values.get(url), ms)) return false;
            values.put(url, ms); writes++; return true;
        }
        @Override public long read(String url, AnimeItem item) {
            return values.getOrDefault(url, 0L);
        }
        @Override public void clear(String url) { values.remove(url); }
        @Override public void enqueue(EpisodeProgressSnapshot episode, long ms, boolean force, Runnable afterSave) {
            if (failEnqueue) throw new IllegalStateException("offline store"); rows.add(new Row(episode, ms, force));
        }
        @Override public void sync() { syncs++; if (failSync) throw new IllegalStateException("offline"); }
    }
}
