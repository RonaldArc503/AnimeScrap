package com.example.anime.player;

import android.view.View;
import android.view.ViewStub;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import androidx.media3.common.Player;
import androidx.media3.ui.PlayerView;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;
import java.util.concurrent.atomic.AtomicReference;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.example.anime.R;
import com.example.anime.MainActivity;
import java.lang.reflect.Proxy;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class PlaybackPerformanceDeviceTest {
    @Test public void episodeLayoutCreatesOnlyTheRequestedSurfaceInEitherOrder() {
        withActivity(activity -> {
                for (boolean nativeFirst : new boolean[]{true, false}) {
                    View root = activity.getLayoutInflater().inflate(R.layout.activity_episode_detail, new FrameLayout(activity), false);
                    assertNull(root.findViewById(R.id.exoPlayerView));
                    assertNull(root.findViewById(R.id.webViewPlayer));
                    ViewStub nativeStub = root.findViewById(R.id.exoPlayerStub);
                    ViewStub webStub = root.findViewById(R.id.webPlayerStub);
                    if (nativeFirst) {
                        assertTrue(nativeStub.inflate() instanceof PlayerView);
                        assertNull(root.findViewById(R.id.webViewPlayer));
                        webStub.inflate();
                    } else {
                        assertTrue(webStub.inflate() instanceof WebView);
                        assertNull(root.findViewById(R.id.exoPlayerView));
                        nativeStub.inflate();
                    }
                    assertNotNull(root.findViewById(R.id.exoPlayerView));
                    WebView web = root.findViewById(R.id.webViewPlayer);
                    web.destroy();
                }
        });
    }

    @Test public void clockSkipsUnchangedSecondsAndHiddenControls() {
        withActivity(activity -> {
                final long[] position = {1000L};
                final int[] changes = {0};
                FrameLayout panel = new FrameLayout(activity);
                TextView clock = new TextView(activity) {
                    @Override protected void onTextChanged(CharSequence text, int start, int before, int count) { changes[0]++; }
                };
                TextView duration = new TextView(activity);
                SeekBar seek = new SeekBar(activity); seek.setMax(1000);
                panel.addView(clock); panel.addView(duration); panel.addView(seek);
                activity.setContentView(panel);
                EpisodeUiInitializer.Views views = new EpisodeUiInitializer.Views();
                views.tvCurrentTime = clock; views.tvTotalTime = duration; views.seekBar = seek;
                views.customControlsContainer = panel;
                Player player = (Player) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{Player.class},
                        (proxy, method, args) -> {
                            if (method.getName().equals("getCurrentPosition")) return position[0];
                            if (method.getName().equals("getDuration")) return 100_000L;
                            if (method.getReturnType() == boolean.class) return true;
                            return null;
                        });
                EpisodePlaybackTimeCoordinator.TimeCoordinatorHost host = (EpisodePlaybackTimeCoordinator.TimeCoordinatorHost)
                        Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{EpisodePlaybackTimeCoordinator.TimeCoordinatorHost.class},
                                (proxy, method, args) -> method.getName().equals("getExoPlayer") ? player : null);
                EpisodePlaybackTimeCoordinator time = new EpisodePlaybackTimeCoordinator(host, views, null, null, null, new EpisodePlaybackState());
                try {
                    time.updateTimeDisplay(); int first = changes[0];
                    position[0] = 1250L; time.updateTimeDisplay(); assertEquals(first, changes[0]);
                    position[0] = 2000L; time.updateTimeDisplay(); assertEquals(first + 1, changes[0]);
                    panel.setVisibility(View.GONE); position[0] = 3000L; time.updateTimeDisplay();
                    assertEquals(first + 1, changes[0]);
                    panel.setVisibility(View.VISIBLE); time.updateTimeDisplay(); assertEquals(first + 2, changes[0]);
                } finally { time.destroy(); }
        });
    }

    @Test public void cachedHomeRowsSkipSkeletonInflationAndRestoreHorizontalOffsetAfterRecycling() {
        withActivity(activity -> {
            androidx.recyclerview.widget.RecyclerView host = new androidx.recyclerview.widget.RecyclerView(activity);
            host.setLayoutManager(new androidx.recyclerview.widget.LinearLayoutManager(activity));
            host.setItemViewCacheSize(0); host.getRecycledViewPool().setMaxRecycledViews(0, 0);
            com.example.anime.home.HomeSectionRenderer renderer = new com.example.anime.home.HomeSectionRenderer(
                    host, item -> { }, section -> { }, new androidx.recyclerview.widget.RecyclerView.RecycledViewPool());
            java.util.List<com.example.anime.home.HomeSectionsRepository.Section> sections =
                    com.example.anime.home.HomeSectionsRepository.activeSections();
            for (int row = 0; row < 5; row++) {
                renderer.create(sections.get(row));
                java.util.List<com.example.anime.models.AnimeItem> items = new java.util.ArrayList<>();
                for (int i = 0; i < 12; i++) {
                    com.example.anime.models.AnimeItem item = new com.example.anime.models.AnimeItem(
                            "QA " + row + " " + i, "", "", "https://qa.invalid/anime/" + row + "/" + i, 0);
                    item.setAnime(true); items.add(item);
                }
                renderer.showItems(sections.get(row), items);
            }
            host.setAdapter(renderer); activity.setContentView(host);
            int width = activity.getResources().getDisplayMetrics().widthPixels;
            int height = Math.round(500 * activity.getResources().getDisplayMetrics().density);
            try {
                layout(host, width, height);
                View originalRow = host.findViewHolderForAdapterPosition(0).itemView;
                assertNull("A cached row must not create the unused shimmer cards", originalRow.findViewById(R.id.shimmerRow));
                androidx.recyclerview.widget.RecyclerView cards = nestedRecycler(originalRow);
                androidx.recyclerview.widget.LinearLayoutManager horizontal =
                        (androidx.recyclerview.widget.LinearLayoutManager) cards.getLayoutManager();
                horizontal.scrollToPositionWithOffset(6, -27); layout(host, width, height);
                int position = horizontal.findFirstVisibleItemPosition();
                int offset = horizontal.getDecoratedLeft(horizontal.findViewByPosition(position));
                assertEquals(6, position);
                host.scrollToPosition(4); layout(host, width, height);
                assertNull(host.findViewHolderForAdapterPosition(0));
                host.scrollToPosition(0); layout(host, width, height);
                cards = nestedRecycler(host.findViewHolderForAdapterPosition(0).itemView);
                horizontal = (androidx.recyclerview.widget.LinearLayoutManager) cards.getLayoutManager();
                assertEquals(position, horizontal.findFirstVisibleItemPosition());
                assertEquals(offset, horizontal.getDecoratedLeft(horizontal.findViewByPosition(position)));
                host.setItemViewCacheSize(10);
                View cachedRow = host.findViewHolderForAdapterPosition(0).itemView;
                host.scrollToPosition(4); layout(host, width, height);
                assertNull(host.findViewHolderForAdapterPosition(0));
                assertEquals("Detached rows must return their cards to the shared pool", 0,
                        nestedRecycler(cachedRow).getChildCount());
                host.scrollToPosition(0); layout(host, width, height);
                assertSame(cachedRow, host.findViewHolderForAdapterPosition(0).itemView);
                horizontal = (androidx.recyclerview.widget.LinearLayoutManager) nestedRecycler(cachedRow).getLayoutManager();
                assertEquals(position, horizontal.findFirstVisibleItemPosition());
                assertEquals(offset, horizontal.getDecoratedLeft(horizontal.findViewByPosition(position)));
            } finally { renderer.destroy(); host.setAdapter(null); }
        });
    }

    private void layout(View view, int width, int height) {
        view.forceLayout();
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, width, height);
    }

    @Test public void nativeEventBatchRearmsWatchdogWhenBufferingIntentReturns() {
        withActivity(activity -> {
            final boolean[] intent = {true}; final int[] suppression = {0}, watches = {0};
            final Player.Listener[] listener = {null};
            androidx.media3.exoplayer.ExoPlayer player = (androidx.media3.exoplayer.ExoPlayer) Proxy.newProxyInstance(
                    getClass().getClassLoader(), new Class<?>[]{androidx.media3.exoplayer.ExoPlayer.class}, (proxy, method, args) -> {
                        switch (method.getName()) {
                            case "addListener": listener[0] = (Player.Listener) args[0]; return null;
                            case "getPlayWhenReady": return intent[0];
                            case "getPlaybackState": return Player.STATE_BUFFERING;
                            case "getPlaybackSuppressionReason": return suppression[0];
                        }
                        if (method.getReturnType() == boolean.class) return false;
                        return null;
                    });
            EpisodeExoPlaybackController.Callback callback = (EpisodeExoPlaybackController.Callback) Proxy.newProxyInstance(
                    getClass().getClassLoader(), new Class<?>[]{EpisodeExoPlaybackController.Callback.class}, (proxy, method, args) -> {
                        if (method.getName().equals("onWatchBufferingIntent")) watches[0]++;
                        if (method.getName().equals("onCancelLongBufferingCheck")) watches[0] = 0;
                        if (method.getReturnType() == boolean.class) return false;
                        return null;
                    });
            EpisodePlaybackState state = new EpisodePlaybackState();
            EpisodeExoPlaybackController controller = new EpisodeExoPlaybackController(callback, state);
            Player.Events events = new Player.Events(new androidx.media3.common.FlagSet.Builder()
                    .add(Player.EVENT_PLAY_WHEN_READY_CHANGED).add(Player.EVENT_PLAYBACK_SUPPRESSION_REASON_CHANGED).build());
            try {
                controller.setupPlayer(player); listener[0].onEvents(player, events); assertEquals(1, watches[0]);
                intent[0] = false; listener[0].onEvents(player, events); assertEquals(0, watches[0]);
                intent[0] = true; listener[0].onEvents(player, events); assertEquals(1, watches[0]);
                suppression[0] = 1; listener[0].onEvents(player, events); assertEquals(0, watches[0]);
                suppression[0] = 0; listener[0].onEvents(player, events); assertEquals(1, watches[0]);
            } finally { controller.release(); }
        });
    }

    private androidx.recyclerview.widget.RecyclerView nestedRecycler(View view) {
        if (view instanceof androidx.recyclerview.widget.RecyclerView) return (androidx.recyclerview.widget.RecyclerView) view;
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                androidx.recyclerview.widget.RecyclerView found = nestedRecycler(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private void withActivity(java.util.function.Consumer<MainActivity> check) {
        android.app.Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        // MIUI blocks startActivitySync for debug-only hosts; use the same shell route as HomeNavigationDeviceTest.
        try (android.os.ParcelFileDescriptor command = instrumentation.getUiAutomation()
                .executeShellCommand("am start -W -n com.example.anime/.MainActivity");
             java.io.FileInputStream output = new java.io.FileInputStream(command.getFileDescriptor())) {
            byte[] buffer = new byte[1024];
            while (output.read(buffer) != -1) { }
        } catch (java.io.IOException error) { throw new AssertionError(error); }
        AtomicReference<MainActivity> found = new AtomicReference<>();
        long deadline = android.os.SystemClock.uptimeMillis() + 15000L;
        while (found.get() == null && android.os.SystemClock.uptimeMillis() < deadline) {
            instrumentation.runOnMainSync(() -> {
                for (android.app.Activity activity : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)) {
                    if (activity instanceof MainActivity && !activity.isFinishing()) {
                        found.set((MainActivity) activity);
                    }
                }
            });
            if (found.get() == null) android.os.SystemClock.sleep(100L);
        }
        assertNotNull("Signed-in MainActivity did not launch within 15 seconds", found.get());
        try { instrumentation.runOnMainSync(() -> check.accept(found.get())); }
        finally { instrumentation.runOnMainSync(() -> found.get().finish()); }
    }
}
