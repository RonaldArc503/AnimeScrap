package com.example.anime.offline;

import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import androidx.media3.common.MimeTypes;
import androidx.media3.exoplayer.offline.Download;
import androidx.media3.exoplayer.offline.DownloadProgress;
import androidx.media3.exoplayer.offline.DownloadRequest;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.anime.R;
import com.example.anime.models.AnimeItem;
import com.example.anime.ui.DetailRowsTestActivity;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import org.junit.runner.RunWith;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.assertion.ViewAssertions.*;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public class DownloadGroupsDeviceTest {
    @Test public void interleavedAnimeAreGroupedAndNumbersAreOrderedWithinEachLanguageAndBlock() {
        List<Download> downloads = Arrays.asList(sample("z12", "Zeta", 12, "es", "block1", Download.STATE_COMPLETED),
                sample("a1", "Alpha", 1, "es", "block1", Download.STATE_FAILED),
                sample("z2", "Zeta", 2, "es", "block1", Download.STATE_DOWNLOADING),
                sample("z1", "Zeta - Latino", 1, "es", "block1", Download.STATE_COMPLETED),
                sample("z13", "Zeta", 13, "es", "block13", Download.STATE_QUEUED),
                sample("zja", "Zeta", 1, "ja", "block1", Download.STATE_COMPLETED));
        List<OfflineDownloadAdapter.AnimeGroup> groups = OfflineDownloadAdapter.group(downloads);
        assertEquals(2, groups.size());
        assertEquals("Alpha", groups.get(0).title); assertEquals("Zeta", groups.get(1).title);
        List<OfflineDownloadAdapter.EpisodeRow> episodes = groups.get(1).episodes;
        assertEquals(Arrays.asList("z1", "z2", "z12", "zja", "z13"), Arrays.asList(episodes.get(0).download.request.id,
                episodes.get(1).download.request.id, episodes.get(2).download.request.id, episodes.get(3).download.request.id, episodes.get(4).download.request.id));
        List<Download> reversed = new ArrayList<>(downloads); Collections.reverse(reversed);
        assertEquals(groups.get(0).key, OfflineDownloadAdapter.group(reversed).get(0).key);
        assertEquals(groups.get(1).key, OfflineDownloadAdapter.group(reversed).get(1).key);
    }

    @Test public void cardsExpandIndependentlyAndKeepActionsAndExpansionDuringProgressRefresh() throws Exception {
        List<Download> samples = Arrays.asList(sample("naruto3", "Naruto", 3, "es", "block1", Download.STATE_FAILED),
                sample("onepiece1", "One Piece", 1, "es", "block1", Download.STATE_QUEUED),
                sample("naruto1", "Naruto", 1, "es", "block1", Download.STATE_COMPLETED),
                sample("naruto2", "Naruto", 2, "es", "block1", Download.STATE_DOWNLOADING));
        AtomicReference<String> action = new AtomicReference<>(), menu = new AtomicReference<>();
        AtomicReference<OfflineDownloadAdapter> adapter = new AtomicReference<>();
        try (ActivityScenario<DetailRowsTestActivity> scenario = host(samples, action, menu, adapter)) {
            onView(withText("Naruto")).check(matches(isDisplayed()));
            onView(withText("One Piece")).check(matches(isDisplayed()));
            onView(withText("Episodio 1")).check(doesNotExist());
            screenshot("qa-downloads-collapsed.png");
            onView(withContentDescription("Ver episodios de Naruto")).perform(click());
            onView(withText("Episodio 1")).check(matches(isDisplayed()));
            onView(withContentDescription("Ver: Episodio 1")).perform(click());
            assertEquals("naruto1", action.get());
            onView(withContentDescription("Opciones de Episodio 3")).perform(click());
            assertEquals("naruto3", menu.get());
            AtomicReference<View> originalAction = new AtomicReference<>();
            scenario.onActivity(activity -> {
                RecyclerView list = activity.findViewById(R.id.downloadsList);
                originalAction.set(list.findViewHolderForAdapterPosition(0).itemView.findViewById(R.id.downloadAction));
                List<Download> changedOrder = new ArrayList<>(samples); Collections.reverse(changedOrder);
                adapter.get().submit(changedOrder);
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(activity -> {
                RecyclerView list = activity.findViewById(R.id.downloadsList);
                assertSame("Refreshing progress must preserve focused buttons", originalAction.get(), list.findViewHolderForAdapterPosition(0).itemView.findViewById(R.id.downloadAction));
                Bundle state = new Bundle(); adapter.get().saveState(state);
                OfflineDownloadAdapter restored = new OfflineDownloadAdapter(callbacks(activity, action, menu));
                restored.restoreState(state); restored.submit(samples); list.setAdapter(restored); adapter.set(restored);
            });
            onView(withContentDescription("Ocultar episodios de Naruto")).check(matches(isDisplayed()));
            onView(withContentDescription("Ver episodios de One Piece")).check(matches(isDisplayed()));
            screenshot("qa-downloads-expanded.png");
            onView(withContentDescription("Opciones de Naruto")).perform(click());
            assertEquals("anime:Naruto", menu.get());
            onView(withContentDescription("Ocultar episodios de Naruto")).perform(click());
            onView(withText("Episodio 1")).check(matches(org.hamcrest.Matchers.not(isDisplayed())));
        }
    }

    @Test public void emptyLibraryIsBriefAndNetworkPreferenceIsInToolbarMenu() {
        try (ActivityScenario<DownloadsActivity> scenario = ActivityScenario.launch(DownloadsActivity.class)) {
            scenario.onActivity(activity -> assertFalse("The window action bar must not duplicate the Downloads toolbar",
                    activity.getSupportActionBar() != null && activity.getSupportActionBar().isShowing()));
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            onView(withText(R.string.offline_empty_title)).check(matches(isDisplayed()));
            onView(withText(R.string.offline_wifi_only)).check(doesNotExist());
            onView(withContentDescription(androidx.appcompat.R.string.abc_action_menu_overflow_description)).perform(click());
            onView(withText(R.string.offline_wifi_only)).check(matches(isDisplayed()));
        }
    }

    private ActivityScenario<DetailRowsTestActivity> host(List<Download> samples, AtomicReference<String> action,
            AtomicReference<String> menu, AtomicReference<OfflineDownloadAdapter> adapter) {
        Intent intent = new Intent(InstrumentationRegistry.getInstrumentation().getTargetContext(), DetailRowsTestActivity.class)
                .putExtra("count", 1).putExtra("seasons", 1);
        ActivityScenario<DetailRowsTestActivity> scenario = ActivityScenario.launch(intent);
        scenario.onActivity(activity -> {
            if (activity.getSupportActionBar() != null) activity.getSupportActionBar().hide();
            activity.setContentView(R.layout.activity_downloads);
            activity.findViewById(R.id.downloadsLoading).setVisibility(View.GONE);
            RecyclerView list = activity.findViewById(R.id.downloadsList);
            list.setLayoutManager(new LinearLayoutManager(activity)); list.setItemAnimator(null);
            OfflineDownloadAdapter rows = new OfflineDownloadAdapter(callbacks(activity, action, menu));
            rows.submit(samples); list.setAdapter(rows); adapter.set(rows);
        });
        return scenario;
    }
    private OfflineDownloadAdapter.Actions callbacks(android.content.Context context, AtomicReference<String> action, AtomicReference<String> menu) {
        return new OfflineDownloadAdapter.Actions() {
            @Override public boolean playable(Download download) { return download.state == Download.STATE_COMPLETED; }
            @Override public boolean paused(Download download) { return download.state == Download.STATE_STOPPED; }
            @Override public String status(Download download) { return context.getString(download.state == Download.STATE_COMPLETED ? R.string.offline_ready
                    : download.state == Download.STATE_FAILED ? R.string.offline_failed_short
                    : download.state == Download.STATE_DOWNLOADING ? R.string.offline_downloading : R.string.offline_queued); }
            @Override public void primary(Download download) { action.set(download.request.id); }
            @Override public void episodeMenu(View anchor, Download download) { menu.set(download.request.id); }
            @Override public void animeMenu(View anchor, OfflineDownloadAdapter.AnimeGroup anime) { menu.set("anime:" + anime.title); }
        };
    }
    private Download sample(String id, String title, int episode, String language, String pack, int state) {
        OfflineEpisode metadata = new OfflineEpisode();
        metadata.item = new AnimeItem(title, "Episodio " + episode, "", "https://jkanime.net/" + title.toLowerCase().replace(' ', '-') + "/" + episode + "/", 0);
        metadata.owner = "qa-local-only"; metadata.language = language; metadata.serverUrl = "https://qa.invalid/video.mp4";
        metadata.packageId = pack; metadata.packageLabel = "Temporada 1";
        DownloadRequest request = new DownloadRequest.Builder(id, Uri.parse(metadata.serverUrl)).setMimeType(MimeTypes.VIDEO_MP4).setData(metadata.encode()).build();
        DownloadProgress progress = new DownloadProgress();
        progress.bytesDownloaded = state == Download.STATE_COMPLETED ? 125_000_000 : 45_000_000;
        progress.percentDownloaded = state == Download.STATE_COMPLETED ? 100 : 36;
        return new Download(request, state, 1, 2, 125_000_000, 0,
                state == Download.STATE_FAILED ? Download.FAILURE_REASON_UNKNOWN : Download.FAILURE_REASON_NONE, progress);
    }
    private void screenshot(String filename) throws Exception {
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        Bitmap bitmap = InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
        if (bitmap == null) return;
        try (FileOutputStream output = new FileOutputStream(new File(InstrumentationRegistry.getInstrumentation().getTargetContext().getCacheDir(), filename))) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output);
        } finally { bitmap.recycle(); }
    }
}
