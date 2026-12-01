package com.example.anime;

import android.content.Intent;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import androidx.core.widget.NestedScrollView;
import android.webkit.WebView;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.anime.activities.EpisodeDetailActivity;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.Server;
import com.example.anime.player.EpisodePlaybackOrchestrator;
import java.lang.reflect.Field;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Opt-in live test: real network/video and normal progress writes; no mocked providers. */
@RunWith(AndroidJUnit4.class)
public class EpisodeAdditionalServersDeviceTest {
    private static final String TAG = "JkSourceDeviceQA";
    private static final String TITLE = "Yowaki Max Reijou nanoni, Ratsuwan Konyakusha-sama no Kake ni Notte Shimatta";
    private static final String URL = "https://animeav1.com/media/yowaki-max-reijou-nanoni-ratsuwan-konyakusha-sama-no-kake-ni-notte-shimatta/1";
    private static final String WEB_POSITION = "(function(){function find(d){var v=d.querySelector('video');"
            + "if(v)return v;var fs=d.querySelectorAll('iframe');for(var i=0;i<fs.length;i++){try{"
            + "var x=find(fs[i].contentDocument);if(x)return x;}catch(e){}}return null;}"
            + "var v=find(document);return v&&!v.paused&&!v.ended?Math.floor(v.currentTime*1000):-1;})()";

    @Test(timeout = 240000) public void addJkWithoutInterruptingAv1ThenSelectBothSources() throws Exception {
        Assume.assumeTrue("Requires explicit -e livePlayback true", "true".equals(
                InstrumentationRegistry.getArguments().getString("livePlayback")));
        String qaTitle = InstrumentationRegistry.getArguments().getString("qaTitle", TITLE);
        String qaUrl = InstrumentationRegistry.getArguments().getString("qaUrl", URL);
        AnimeItem item = new AnimeItem(qaTitle, "Episodio 1", "", qaUrl, 0);
        item.setFuente("animeav1");
        Intent intent = new Intent(InstrumentationRegistry.getInstrumentation().getTargetContext(), EpisodeDetailActivity.class);
        intent.putExtra("anime_item", item);
        try (ActivityScenario<EpisodeDetailActivity> scenario = ActivityScenario.launch(intent)) {
            awaitAdvancing(scenario, true);
            scenario.onActivity(activity -> {
                if ((Boolean) field(activity, "isFullscreenMode")) activity.findViewById(R.id.btnFullscreen).performClick();
            });
            Sample before = awaitAdvancing(scenario, true);
            verifyPlaybackWhileScrolled(scenario, before);
            evidence("AV1 video advancing for " + qaTitle);
            AtomicInteger originalCount = new AtomicInteger();
            AtomicInteger originalSelection = new AtomicInteger();
            scenario.onActivity(activity -> {
                List<Server> servers = field(activity, "serverList");
                originalCount.set(servers.size());
                originalSelection.set(((EpisodePlaybackOrchestrator.Selection) field(activity, "serverSelection")).getCurrentServerIndex());
                View button = activity.findViewById(R.id.episodeSourceF2);
                assertEquals(View.VISIBLE, button.getVisibility());
                assertTrue(button.isEnabled());
                button.performClick();
                assertTrue(button.isSelected());
                assertEquals(View.VISIBLE, activity.findViewById(R.id.episodeSourceSkeleton).getVisibility());
            });
            Log.i(TAG, "AV1_ADVANCING; requested JK metadata while keeping the selected engine");
            long deadline = SystemClock.elapsedRealtime() + 60000;
            AtomicInteger jkIndex = new AtomicInteger(-1);
            while (jkIndex.get() < 0 && SystemClock.elapsedRealtime() < deadline) {
                scenario.onActivity(activity -> {
                    List<Server> servers = field(activity, "serverList");
                    EpisodePlaybackOrchestrator orchestrator = field(activity, "playbackOrchestrator");
                    for (int i = 0; i < servers.size(); i++) {
                        if (orchestrator.isAdditionalJkServer(servers.get(i)) && servers.get(i).getNombre().startsWith("Desu")) jkIndex.set(i);
                    }
                });
                if (jkIndex.get() < 0) SystemClock.sleep(300);
            }
            scenario.onActivity(activity -> {
                List<Server> servers = field(activity, "serverList");
                EpisodePlaybackOrchestrator orchestrator = field(activity, "playbackOrchestrator");
                StringBuilder names = new StringBuilder();
                for (Server server : servers) names.append(server.getNombre()).append(" [JK=")
                        .append(orchestrator.isAdditionalJkServer(server)).append("]; ");
                evidence("Servers: " + names + " Button: " + ((android.widget.TextView) activity.findViewById(R.id.episodeSourceF2)).getText());
            });
            assertTrue("No matching JKAnime Desu entry arrived", jkIndex.get() >= 0);
            scenario.onActivity(activity -> {
                List<Server> servers = field(activity, "serverList");
                assertTrue(servers.size() > originalCount.get());
                assertTrue((Boolean) field(activity, "currentEpisodeUsesAv1Data"));
                assertEquals(originalSelection.get(), ((EpisodePlaybackOrchestrator.Selection) field(activity, "serverSelection")).getCurrentServerIndex());
                RecyclerView grid = activity.findViewById(R.id.rvServers);
                assertEquals(4, ((GridLayoutManager) grid.getLayoutManager()).getSpanCount());
                assertEquals(servers.size() - originalCount.get(), grid.getAdapter().getItemCount());
                assertEquals(View.GONE, activity.findViewById(R.id.episodeSourceSkeleton).getVisibility());
                activity.findViewById(R.id.episodeSourceF1).performClick();
                assertEquals(originalCount.get(), grid.getAdapter().getItemCount());
                activity.findViewById(R.id.episodeSourceF2).performClick();
                assertEquals(servers.size() - originalCount.get(), grid.getAdapter().getItemCount());
            });
            Sample after = awaitAdvancing(scenario, true);
            assertSame("Adding entries replaced the active engine", before.engine, after.engine);
            Log.i(TAG, "JK_ENTRIES_ADDED; AV1 engine unchanged and timeline advances");
            scenario.onActivity(activity -> ((EpisodePlaybackOrchestrator) field(activity, "playbackOrchestrator")).selectManualServer(jkIndex.get()));
            awaitAdvancing(scenario, false);
            evidence("JKAnime Desu video advancing");
            Log.i(TAG, "JK_DESU_ADVANCING; actual video time advances after manual source selection");
            scenario.onActivity(activity -> ((EpisodePlaybackOrchestrator) field(activity, "playbackOrchestrator")).selectManualServer(originalSelection.get()));
            awaitAdvancing(scenario, true);
            evidence("AV1 video advancing after returning from JKAnime");
            Log.i(TAG, "AV1_RETURN_ADVANCING; original source selected and video time advances");
        }
    }

    private void verifyPlaybackWhileScrolled(ActivityScenario<EpisodeDetailActivity> scenario, Sample before)
            throws Exception {
        AtomicReference<View> spacer = new AtomicReference<>();
        scenario.onActivity(activity -> {
            NestedScrollView scroll = activity.findViewById(R.id.scrollContent);
            ViewGroup details = activity.findViewById(R.id.episodeDetails);
            View additionalContent = new View(activity);
            spacer.set(additionalContent);
            details.addView(additionalContent, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, scroll.getHeight()));
        });
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        scenario.onActivity(activity -> {
            NestedScrollView scroll = activity.findViewById(R.id.scrollContent);
            View player = activity.findViewById(R.id.playerContainer);
            assertSame(scroll.getChildAt(0), player.getParent());
            scroll.scrollTo(0, player.getBottom());
            android.graphics.Rect visible = new android.graphics.Rect();
            assertFalse("The player should scroll out of view", player.getGlobalVisibleRect(visible));
        });
        assertSame("Scrolling replaced the active engine", before.engine, awaitAdvancing(scenario, true).engine);
        scenario.onActivity(activity -> {
            NestedScrollView scroll = activity.findViewById(R.id.scrollContent);
            ViewGroup details = activity.findViewById(R.id.episodeDetails);
            details.removeView(spacer.get());
            scroll.scrollTo(0, 0);
        });
    }

    private static void evidence(String text) {
        android.os.Bundle status = new android.os.Bundle(); status.putString("stream", "\nLive QA: " + text + "\n");
        InstrumentationRegistry.getInstrumentation().sendStatus(0, status);
    }

    private Sample awaitAdvancing(ActivityScenario<EpisodeDetailActivity> scenario, boolean av1) throws Exception {
        long deadline = SystemClock.elapsedRealtime() + 50000;
        Sample first = null;
        while (SystemClock.elapsedRealtime() < deadline) {
            Sample sample = sample(scenario);
            if (sample.position >= 0 && sample.av1 == av1) {
                if (first == null || first.engine != sample.engine) first = sample;
                else if (sample.position - first.position >= 1500) return sample;
            }
            SystemClock.sleep(400);
        }
        throw new AssertionError("No advancing video observed for " + (av1 ? "AnimeAV1" : "JKAnime"));
    }

    private Sample sample(ActivityScenario<EpisodeDetailActivity> scenario) throws Exception {
        AtomicReference<Sample> result = new AtomicReference<>(new Sample(null, -1, false));
        CountDownLatch ready = new CountDownLatch(1);
        scenario.onActivity(activity -> {
            boolean av1 = field(activity, "currentEpisodeUsesAv1Data");
            ExoPlayer player = field(activity, "exoPlayer");
            View nativeView = activity.findViewById(R.id.exoPlayerView);
            if (player != null && nativeView.getVisibility() == View.VISIBLE) {
                result.set(new Sample(player, player.isPlaying() ? player.getCurrentPosition() : -1, av1));
                ready.countDown();
            } else {
                WebView web = activity.findViewById(R.id.webViewPlayer);
                if (web.getVisibility() != View.VISIBLE) { ready.countDown(); return; }
                web.evaluateJavascript(WEB_POSITION, value -> {
                    try { result.set(new Sample(web, Long.parseLong(value), av1)); }
                    catch (NumberFormatException ignored) { }
                    ready.countDown();
                });
            }
        });
        ready.await(2, TimeUnit.SECONDS);
        return result.get();
    }

    @SuppressWarnings("unchecked") private static <T> T field(Object target, String name) {
        try {
            Field field = target.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return (T) field.get(target);
        } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }

    private static final class Sample {
        final Object engine;
        final long position;
        final boolean av1;
        Sample(Object engine, long position, boolean av1) {
            this.engine = engine; this.position = position; this.av1 = av1;
        }
    }
}
