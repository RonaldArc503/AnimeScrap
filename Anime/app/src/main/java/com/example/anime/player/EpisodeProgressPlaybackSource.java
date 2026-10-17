package com.example.anime.player;

import android.view.View;
import android.webkit.ValueCallback;
import androidx.media3.common.Player;
import java.util.function.Supplier;

/** Acceso directo a motores/tiempos existentes; no posee estado ni bucles nuevos. */
public class EpisodeProgressPlaybackSource {
    private final EpisodeUiInitializer.Views views;
    private final Supplier<? extends Player> player;
    private final Supplier<EpisodeWebTimingCoordinator> web;
    private final Supplier<EpisodePlaybackTimeCoordinator> time;
    private final WebJsExecutionGate gate;

    public EpisodeProgressPlaybackSource(EpisodeUiInitializer.Views views, Supplier<? extends Player> player,
            Supplier<EpisodeWebTimingCoordinator> web, Supplier<EpisodePlaybackTimeCoordinator> time,
            WebJsExecutionGate gate) {
        this.views = views;
        this.player = player;
        this.web = web;
        this.time = time;
        this.gate = gate;
    }
    public boolean isExoPlayerActive() { return player.get() != null; }
    public boolean isWebPlayerActive() { return views.webViewPlayer != null && views.webViewPlayer.getVisibility() == View.VISIBLE; }
    public long getExoPosition() { Player p = player.get(); return p != null ? p.getCurrentPosition() : 0L; }
    public long getExoDuration() { Player p = player.get(); return p != null ? p.getDuration() : 0L; }
    public float getWebCurrentTimeSec() { return web.get() != null ? web.get().getLastKnownWebCurrentTimeSec() : 0f; }
    public float getWebDurationSec() { return web.get() != null ? web.get().getLastKnownWebDurationSec() : 0f; }
    public boolean isWebJsEvalInFlight() { return gate.isInFlight(); }
    public long getLastWebPlaybackProgressAt() { return web.get() != null ? web.get().getLastWebPlaybackProgressAt() : 0L; }
    public long getVideoDurationMs() { return time.get() != null ? time.get().getVideoDurationMs() : 0L; }
    public long generation() { return web.get() != null ? web.get().getGeneration() : 0L; }
    public void saveWebProgress(String url) {
        if (web.get() != null) web.get().saveWebViewProgress(views.webViewPlayer, url);
    }
    public void evaluate(String script, ValueCallback<String> callback) {
        if (views.webViewPlayer != null) views.webViewPlayer.evaluateJavascript(script, callback);
    }
}
