package com.example.anime.player;

import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Dobles limitados al reloj/cola y a los contratos externos del reproductor. */
final class EpisodeControlsTestSupport {
    static final class Web extends android.webkit.WebView {
        int visibility = android.view.View.VISIBLE, touches, visibilityReads;
        boolean attached = true;
        String url = "https://qa.invalid/embed";
        final List<String> scripts = new ArrayList<>();
        final List<android.webkit.ValueCallback<String>> results = new ArrayList<>();
        final List<Runnable> posted = new ArrayList<>();
        Web() { super(null); }
        @Override public int getVisibility() { visibilityReads++; return visibility; }
        @Override public void setVisibility(int value) { visibility = value; }
        @Override public boolean isAttachedToWindow() { return attached; }
        @Override public String getUrl() { return url; }
        @Override public void loadUrl(String value, Map<String, String> headers) { url = value; }
        @Override public android.os.Handler getHandler() { return new android.os.Handler(android.os.Looper.getMainLooper()); }
        @Override public void evaluateJavascript(String script, android.webkit.ValueCallback<String> callback) {
            scripts.add(script); if (callback != null) results.add(callback);
        }
        @Override public boolean postDelayed(Runnable task, long delay) { posted.add(task); return true; }
        @Override public boolean onTouchEvent(android.view.MotionEvent event) { touches++; return true; }
        void reply(String result) { results.remove(0).onReceiveValue(result); }
    }

    static EpisodeProgressSyncCoordinator progress(Runnable save, java.util.function.Consumer<Boolean> sync, Runnable stop) {
        return new EpisodeProgressSyncCoordinator(null, null, new EpisodePlaybackState(), null,
                new Scheduler(), new Scheduler(), new Work(), () -> 0L, (level, message) -> {}) {
            @Override public void saveCurrentProgressSnapshot() { save.run(); }
            @Override public void syncCloudPlaybackProgress(boolean force) { sync.accept(force); }
            @Override public void stopProgressAutoSave() { stop.run(); }
            @Override public long getSavedProgressMs() { return 0L; }
        };
    }

    static final class Work extends java.util.concurrent.AbstractExecutorService {
        final List<Runnable> tasks = new ArrayList<>(); boolean closed;
        void runNext() { tasks.remove(0).run(); }
        @Override public void execute(Runnable task) { if (closed) throw new java.util.concurrent.RejectedExecutionException(); tasks.add(task); }
        @Override public void shutdown() { closed = true; }
        @Override public List<Runnable> shutdownNow() { closed = true; return tasks; }
        @Override public boolean isShutdown() { return closed; }
        @Override public boolean isTerminated() { return closed && tasks.isEmpty(); }
        @Override public boolean awaitTermination(long t, java.util.concurrent.TimeUnit unit) { return isTerminated(); }
    }
    static final class Scheduler implements EpisodePlayerScheduler {
        final Map<Runnable, Long> tasks = new LinkedHashMap<>();
        int clears;
        @Override public void postDelayed(Runnable task, long delayMs) { tasks.put(task, delayMs); }
        @Override public void remove(Runnable task) { tasks.remove(task); }
        @Override public void clear() { tasks.clear(); clears++; }
        Runnable onlyTask() { return tasks.keySet().iterator().next(); }
        long onlyDelay() { return tasks.values().iterator().next(); }
        void runNext() {
            Runnable task = onlyTask();
            tasks.remove(task);
            task.run();
        }
    }

    static final class Playback implements EpisodePlaybackTimeCoordinator.TimeCoordinatorHost,
            EpisodePlaybackActionCoordinator.Callback {
        final List<String> events = new ArrayList<>();
        long position = 50_000, duration = 200_000;
        boolean playing = true, finishing, watched;
        Boolean requestedPlay;
        final EpisodePlaybackState state = new EpisodePlaybackState();
        { state.setPlaying(true); state.setRecoveryPositionMs(50_000); }
        boolean openingToastShown;
        int openingToasts, watchedMarks;
        ExoPlayer player = (ExoPlayer) Proxy.newProxyInstance(ExoPlayer.class.getClassLoader(),
                new Class<?>[] { ExoPlayer.class }, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getCurrentPosition": return position;
                        case "getDuration": return duration;
                        case "isPlaying": return playing;
                        case "getPlayWhenReady": return requestedPlay != null ? requestedPlay : playing;
                        case "getPlayerError": return null;
                        case "getPlaybackState": return Player.STATE_READY;
                        case "seekTo": position = (long) args[0]; events.add("seek:" + position); return null;
                        case "pause": playing = false; if (requestedPlay != null) requestedPlay = false; events.add("pause"); return null;
                        case "play": playing = true; if (requestedPlay != null) requestedPlay = true; events.add("play"); return null;
                        default: throw new AssertionError("Unexpected player method: " + method.getName());
                    }
                });
        @Override public ExoPlayer getExoPlayer() { return player; }
        @Override public boolean isHostFinishingOrDestroyed() { return finishing; }
        @Override public void onOpeningSkipped() {
            events.add("opening");
            if (!openingToastShown) { openingToastShown = true; openingToasts++; }
        }
        @Override public void onLanguageSheetRequested() { events.add("language"); }
        @Override public void cancelExoLongBufferingCheck() { events.add("cancelBuffering"); }
        @Override public String getCurrentExoVideoUrl() { return null; }
        @Override public void retryExoPlayback(String url, long positionMs, boolean playWhenReady) {
            throw new AssertionError("Unexpected retry");
        }
        @Override public void simulateUserTapOnWebViewCenter(boolean oneShot) {
            throw new AssertionError("Unexpected web tap");
        }
        @Override public void updatePlayerNavControlsVisibility() { events.add("navigation"); }
        @Override public void runOnUiThread(Runnable task) { task.run(); }
        @Override public int getCurrentEpisodeNumber() { return 3; }
        @Override public String getAnimeBaseUrl() { return "https://example.test/serie"; }
        @Override public boolean isEpisodeMarkedWatched() { return watched; }
        @Override public void markCurrentEpisodeWatched() { watched = true; watchedMarks++; }
        boolean autoNextEnabled;
        boolean autoNextTriggered;
        int autoNextTriggerCount;
        Boolean nextAvailable = true;
        @Override public Boolean getNextEpisodeAvailable() { return nextAvailable; }
        @Override public boolean isAutoNext90sEnabled() { return autoNextEnabled; }
        @Override public boolean isAutoNextTriggered() { return autoNextTriggered; }
        @Override public void onTriggerAutoNext() { autoNextTriggered = true; autoNextTriggerCount++; events.add("autoNext"); }
    }

    static final class Fixture {
        final Playback host = new Playback();
        final EpisodeUiInitializer.Views views = new EpisodeUiInitializer.Views();
        final Scheduler timeQueue = new Scheduler();
        final Scheduler controlsQueue = new Scheduler();
        final EpisodePlaybackTimeCoordinator time = new EpisodePlaybackTimeCoordinator(
                host, views, null, null, null, timeQueue, host.state);
        final EpisodePlaybackActionCoordinator actions = new EpisodePlaybackActionCoordinator(
                host, views, time, controlsQueue, host.state);
    }
}
