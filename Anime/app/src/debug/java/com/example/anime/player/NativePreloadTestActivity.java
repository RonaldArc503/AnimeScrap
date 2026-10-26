package com.example.anime.player;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.webkit.WebView;
import android.widget.FrameLayout;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;
import androidx.media3.ui.PlayerView;
import java.lang.reflect.Proxy;
import java.util.Collections;

/** Exercises the real engine with a controlled local HTTP source; no personal progress writes. */
@UnstableApi
public class NativePreloadTestActivity extends Activity {
    public ExoPlayer player;
    public DefaultTrackSelector selector;
    public WebView web;
    public volatile long webPositionMs;
    public EpisodePlaybackEngineCoordinator engine;
    public final EpisodePlaybackState state = new EpisodePlaybackState();

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        FrameLayout root = new FrameLayout(this);
        setContentView(root);
        EpisodeUiInitializer.Views views = new EpisodeUiInitializer.Views();
        views.exoPlayerView = new PlayerView(this);
        root.addView(views.exoPlayerView);
        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setMediaPlaybackRequiresUserGesture(false);
        web.addJavascriptInterface(new Object() {
            @android.webkit.JavascriptInterface public void position(double seconds) {
                webPositionMs = Math.round(seconds * 1000);
            }
        }, "PreloadFixture");
        web.setVisibility(View.GONE);
        root.addView(web);
        views.webViewPlayer = web;
        EpisodePlaybackEngineCoordinator.Host host = (EpisodePlaybackEngineCoordinator.Host) Proxy.newProxyInstance(
                EpisodePlaybackEngineCoordinator.Host.class.getClassLoader(),
                new Class<?>[]{EpisodePlaybackEngineCoordinator.Host.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getContext": return this;
                        case "getExoPlayer": return player;
                        case "setExoPlayer": player = (ExoPlayer) args[0]; if (player != null) player.setVolume(0); return null;
                        case "getTrackSelector": return selector;
                        case "setTrackSelector": selector = (DefaultTrackSelector) args[0]; return null;
                        case "getServerList": return Collections.emptyList();
                        case "getUserAgent": return EpisodeMediaSourceHelper.DEFAULT_USER_AGENT;
                    }
                    if (method.getReturnType() == boolean.class) return false;
                    if (method.getReturnType() == long.class) return 0L;
                    return null;
                });
        engine = new EpisodePlaybackEngineCoordinator(host, views, state, new EpisodePlaybackOrchestrator.Selection());
        if (getIntent().getBooleanExtra("web", false)) engine.playWithWebView("http://127.0.0.1:8876/web.html");
        else startNative();
    }

    public void startNative() {
        engine.playWithExoPlayer("http://127.0.0.1:8876/video.mp4");
    }

    @Override protected void onDestroy() {
        if (engine != null) engine.release();
        if (web != null) { web.removeJavascriptInterface("PreloadFixture"); web.destroy(); }
        super.onDestroy();
    }
}
