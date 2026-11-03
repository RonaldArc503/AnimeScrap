package com.example.anime.player;

import android.view.View;
import android.widget.LinearLayout;
import com.example.anime.models.Server;
import java.lang.reflect.Proxy;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.example.anime.player.EpisodeControlsTestSupport.*;

public class EpisodeServerRevealTest {
    @Test public void successRevealsImmediatelyAndNeverCoversAnAlreadyRevealedVideo() {
        int[] shown = {0}, hidden = {0};
        LinearLayout overlay = new LinearLayout(null) {
            @Override public void setVisibility(int value) {
                if (value == View.VISIBLE) shown[0]++;
                if (value == View.GONE) hidden[0]++;
            }
        };
        EpisodeUiInitializer.Views views = new EpisodeUiInitializer.Views();
        views.loadingOverlay = overlay;
        EpisodePlaybackState state = new EpisodePlaybackState();
        EpisodePlaybackOrchestrator.Selection selection = new EpisodePlaybackOrchestrator.Selection();
        selection.setCurrentServerIndex(0);
        Scheduler queue = new Scheduler();
        EpisodeServerUiCoordinator.Callback callback = (EpisodeServerUiCoordinator.Callback) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class[]{EpisodeServerUiCoordinator.Callback.class}, (p, method, args) -> {
                    switch (method.getName()) {
                        case "getServerList": return Collections.singletonList(new Server("HLS", "https://qa.invalid/video"));
                        case "getPlayPauseSyncDelayMs": return 350L;
                        case "revealPlayback": overlay.setVisibility(View.GONE); return null;
                    }
                    return method.getReturnType() == boolean.class ? false : null;
                });
        EpisodeServerUiCoordinator ui = new EpisodeServerUiCoordinator(callback, views, state, selection, () -> null, null, queue);
        ui.onServerLoadSuccess();
        assertEquals(1, hidden[0]); assertEquals(0, shown[0]);
        ui.onServerLoadSuccess(); queue.runNext();
        assertEquals(2, hidden[0]); assertEquals(0, shown[0]); assertTrue(state.isPlaying());
    }
}
