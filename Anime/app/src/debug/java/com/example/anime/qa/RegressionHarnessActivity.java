package com.example.anime.qa;

import android.os.Bundle;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.view.View;
import androidx.appcompat.app.AppCompatActivity;
import com.example.anime.player.EpisodeBackCallback;
import com.example.anime.player.EpisodeFullscreenController;
import com.example.anime.player.WebJsExecutionGate;
import com.example.anime.player.EpisodeNextOverlayController;
import com.example.anime.player.EpisodePlaybackTimeCoordinator;
import com.example.anime.player.EpisodePlaybackState;
import com.example.anime.player.EpisodeUiInitializer;
import java.lang.reflect.Proxy;

/** Debug UI host. Does not read or write user lists, playback progress or cloud data. */
public class RegressionHarnessActivity extends AppCompatActivity {
    public EpisodeFullscreenController fullscreen;
    public int saveAndExitCalls;
    public int customViewHiddenCalls;
    public View nextView;
    public TextView countdown;
    public EpisodeNextOverlayController nextOverlay;
    public EpisodePlaybackTimeCoordinator time;
    public boolean advancing = true, watched, autoNextEnabled, autoNextTriggered;
    public Boolean nextAvailable = true;
    public int watchedCalls, autoNextCalls;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setContentView(new FrameLayout(this));
        EpisodeFullscreenController.FullscreenCallback host = (EpisodeFullscreenController.FullscreenCallback) Proxy.newProxyInstance(
                EpisodeFullscreenController.FullscreenCallback.class.getClassLoader(),
                new Class<?>[]{EpisodeFullscreenController.FullscreenCallback.class}, (proxy, method, args) -> {
                    if (method.getReturnType() == boolean.class) return false;
                    return null;
                });
        fullscreen = new EpisodeFullscreenController(this, host, new WebJsExecutionGate());
        getOnBackPressedDispatcher().addCallback(this, new EpisodeBackCallback(fullscreen::handleBackPressedCustomView,
                () -> { saveAndExitCalls++; finish(); }));
    }

    public void initializeTimeline() {
        FrameLayout panel = new FrameLayout(this);
        countdown = new TextView(this); panel.addView(countdown);
        panel.setVisibility(View.GONE); nextView = panel;
        addContentView(panel, new FrameLayout.LayoutParams(-1, 160));
        nextOverlay = new EpisodeNextOverlayController(panel, null, countdown, () -> advancing, () -> {});
        EpisodePlaybackTimeCoordinator.TimeCoordinatorHost host = new EpisodePlaybackTimeCoordinator.TimeCoordinatorHost() {
            @Override public androidx.media3.common.Player getExoPlayer() { return null; }
            @Override public int getCurrentEpisodeNumber() { return 3; }
            @Override public String getAnimeBaseUrl() { return "https://qa.invalid/serie"; }
            @Override public Boolean getNextEpisodeAvailable() { return nextAvailable; }
            @Override public boolean isEpisodeMarkedWatched() { return watched; }
            @Override public void markCurrentEpisodeWatched() { watched = true; watchedCalls++; }
            @Override public boolean isAutoNext90sEnabled() { return autoNextEnabled; }
            @Override public boolean isAutoNextTriggered() { return autoNextTriggered; }
            @Override public void onTriggerAutoNext() { autoNextTriggered = true; autoNextCalls++; }
        };
        time = new EpisodePlaybackTimeCoordinator(host, new EpisodeUiInitializer.Views(), null, null, nextOverlay, new EpisodePlaybackState());
    }

    @Override protected void onDestroy() {
        if (time != null) time.destroy();
        if (nextOverlay != null) nextOverlay.destroy();
        super.onDestroy();
    }
}
