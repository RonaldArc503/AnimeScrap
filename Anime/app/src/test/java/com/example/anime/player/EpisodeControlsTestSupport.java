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
        boolean playing = true, paused, seeking, inactive, finishing, watched;
        boolean openingToastShown;
        int openingToasts, watchedMarks;
        ExoPlayer player = (ExoPlayer) Proxy.newProxyInstance(ExoPlayer.class.getClassLoader(),
                new Class<?>[] { ExoPlayer.class }, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getCurrentPosition": return position;
                        case "getDuration": return duration;
                        case "isPlaying": return playing;
                        case "getPlayerError": return null;
                        case "getPlaybackState": return Player.STATE_READY;
                        case "seekTo": position = (long) args[0]; events.add("seek:" + position); return null;
                        case "pause": playing = false; events.add("pause"); return null;
                        case "play": playing = true; events.add("play"); return null;
                        default: throw new AssertionError("Unexpected player method: " + method.getName());
                    }
                });
        @Override public ExoPlayer getExoPlayer() { return player; }
        @Override public boolean isPlaying() { return playing; }
        @Override public void setPlaying(boolean value) { playing = value; }
        @Override public boolean isSeeking() { return seeking; }
        @Override public void setSeeking(boolean value) { seeking = value; events.add("seeking:" + value); }
        @Override public void setUserPaused(boolean value) { paused = value; }
        @Override public boolean isActivityPaused() { return inactive; }
        @Override public boolean isHostFinishingOrDestroyed() { return finishing; }
        @Override public void onOpeningSkipped() {
            events.add("opening");
            if (!openingToastShown) { openingToastShown = true; openingToasts++; }
        }
        @Override public void onLanguageSheetRequested() { events.add("language"); }
        @Override public void cancelExoLongBufferingCheck() { events.add("cancelBuffering"); }
        @Override public long getExoPlayerPosition() { return position; }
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
        @Override public Boolean getNextEpisodeAvailable() { return true; }
        @Override public boolean isEpisodeMarkedWatched() { return watched; }
        @Override public void markCurrentEpisodeWatched() { watched = true; watchedMarks++; }
    }

    static final class Fixture {
        final Playback host = new Playback();
        final EpisodeUiInitializer.Views views = new EpisodeUiInitializer.Views();
        final Scheduler timeQueue = new Scheduler();
        final Scheduler controlsQueue = new Scheduler();
        final EpisodePlaybackTimeCoordinator time = new EpisodePlaybackTimeCoordinator(
                host, views, null, null, null, timeQueue);
        final EpisodePlaybackActionCoordinator actions = new EpisodePlaybackActionCoordinator(
                host, views, time, controlsQueue);
    }
}
