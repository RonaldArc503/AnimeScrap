package com.example.anime.offline;

import android.content.Intent;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.anime.R;
import com.example.anime.adapters.EpisodeAdapter;
import com.example.anime.adapters.SeasonAdapter;
import com.example.anime.models.Episode;
import com.example.anime.ui.DetailRowsTestActivity;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import org.junit.runner.RunWith;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.assertion.ViewAssertions.*;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class EpisodeDownloadMenuDeviceTest {
    @Test public void retentionDefaultsToTwoWeeksAndSavesExplicitly() {
        AtomicInteger saved = new AtomicInteger(-1);
        try (ActivityScenario<DetailRowsTestActivity> scenario = showRetentionDialog(saved)) {
            onView(withText(R.string.offline_two_weeks)).check(matches(isChecked()));
            assertEquals(-1, saved.get());
            onView(withText(R.string.offline_save)).perform(click());
            assertEquals(14, saved.get());
        }
    }

    @Test public void choosingOneWeekDoesNotApplyUntilSave() {
        AtomicInteger saved = new AtomicInteger(-1);
        try (ActivityScenario<DetailRowsTestActivity> scenario = showRetentionDialog(saved)) {
            onView(withText(R.string.offline_one_week)).perform(click()).check(matches(isChecked()));
            assertEquals(-1, saved.get());
            onView(withText(R.string.offline_save)).perform(click());
            assertEquals(7, saved.get());
        }
    }

    @Test public void cancelingRetentionKeepsPreviousValue() {
        AtomicInteger saved = new AtomicInteger(-1);
        try (ActivityScenario<DetailRowsTestActivity> scenario = showRetentionDialog(saved)) {
            onView(withText(R.string.offline_one_week)).perform(click());
            onView(withText(android.R.string.cancel)).perform(click());
            assertEquals(-1, saved.get());
        }
    }

    private ActivityScenario<DetailRowsTestActivity> showRetentionDialog(AtomicInteger saved) {
        Intent intent = new Intent(InstrumentationRegistry.getInstrumentation().getTargetContext(), DetailRowsTestActivity.class)
                .putExtra("count", 1).putExtra("seasons", 1);
        ActivityScenario<DetailRowsTestActivity> scenario = ActivityScenario.launch(intent);
        scenario.onActivity(activity -> OfflineRetentionDialog.show(activity, 14, saved::set));
        return scenario;
    }

    @Test public void defaultSpanishStartsOnlyWhenDownloadNowIsPressed() {
        AtomicInteger selected = new AtomicInteger(-1);
        try (ActivityScenario<DetailRowsTestActivity> scenario = showLanguageDialog(selected)) {
            onView(withText(R.string.offline_language_spanish)).check(matches(isChecked()));
            assertEquals(-1, selected.get());
            onView(withText(R.string.offline_download_now)).perform(click());
            assertEquals(0, selected.get());
        }
    }

    @Test public void changingLanguageWaitsForExplicitDownloadConfirmation() {
        AtomicInteger selected = new AtomicInteger(-1);
        try (ActivityScenario<DetailRowsTestActivity> scenario = showLanguageDialog(selected)) {
            onView(withText(R.string.offline_language_japanese)).perform(click()).check(matches(isChecked()));
            onView(withText(R.string.offline_download_now)).check(matches(isDisplayed()));
            assertEquals(-1, selected.get());
            onView(withText(R.string.offline_download_now)).perform(click());
            assertEquals(1, selected.get());
        }
    }

    @Test public void cancelingTheLanguageDialogDoesNotStartADownload() {
        AtomicInteger selected = new AtomicInteger(-1);
        try (ActivityScenario<DetailRowsTestActivity> scenario = showLanguageDialog(selected)) {
            onView(withText(R.string.offline_language_japanese)).perform(click());
            onView(withText(android.R.string.cancel)).perform(click());
            onView(withText(R.string.offline_download_now)).check(doesNotExist());
            assertEquals(-1, selected.get());
        }
    }

    private ActivityScenario<DetailRowsTestActivity> showLanguageDialog(AtomicInteger selected) {
        Intent intent = new Intent(InstrumentationRegistry.getInstrumentation().getTargetContext(), DetailRowsTestActivity.class)
                .putExtra("count", 1).putExtra("seasons", 1);
        ActivityScenario<DetailRowsTestActivity> scenario = ActivityScenario.launch(intent);
        scenario.onActivity(activity -> OfflineDownloadLanguageDialog.show(activity,
                new String[]{activity.getString(R.string.offline_language_spanish), activity.getString(R.string.offline_language_japanese)},
                0, selected::set));
        return scenario;
    }

    @Test public void completedDownloadShowsOfflineBadgeAndSeparatePlayAndDownloadActions() {
        verifyMenu(true);
    }
    @Test public void pendingDownloadShowsProgressAndKeepsWatchedActionIndependent() {
        verifyMenu(false);
    }

    private void verifyMenu(boolean ready) {
        AtomicInteger downloads = new AtomicInteger(), plays = new AtomicInteger(), watched = new AtomicInteger();
        Intent intent = new Intent(InstrumentationRegistry.getInstrumentation().getTargetContext(), DetailRowsTestActivity.class)
                .putExtra("count", 1).putExtra("seasons", 1);
        try (ActivityScenario<DetailRowsTestActivity> scenario = ActivityScenario.launch(intent)) {
            scenario.onActivity(activity -> {
                activity.seasons.close();
                activity.seasons = new SeasonAdapter(activity, activity.catalogs, episode -> { }, url -> false,
                        "QA", null, (episode, value) -> watched.incrementAndGet());
                activity.seasons.setDownloadActions(new EpisodeAdapter.DownloadActions() {
                    @Override public String status(Episode episode) { return activity.getString(ready ? R.string.offline_ready : R.string.offline_downloading); }
                    @Override public boolean canPlay(Episode episode) { return ready; }
                    @Override public void download(Episode episode) { downloads.incrementAndGet(); }
                    @Override public void play(Episode episode) { plays.incrementAndGet(); }
                });
                activity.recycler.setAdapter(activity.seasons.asAdapter());
            });
            onView(withId(R.id.tvEpisodeDownloadState)).check(matches(isDisplayed()))
                    .check(matches(withText(ready ? R.string.offline_ready : R.string.offline_downloading)));
            onView(withId(R.id.btnEpisodeMore)).perform(click());
            if (ready) onView(withText(R.string.offline_view)).check(matches(isDisplayed()));
            else onView(withText(R.string.offline_view)).check(doesNotExist());
            onView(withText(ready ? R.string.offline_download_other_language : R.string.offline_download)).perform(click());
            assertEquals(1, downloads.get()); assertEquals(0, watched.get()); assertEquals(0, plays.get());
            if (ready) {
                onView(withId(R.id.btnEpisodeMore)).perform(click());
                onView(withText(R.string.offline_view)).perform(click());
                assertEquals(1, plays.get()); assertEquals(0, watched.get());
            }
            onView(withId(R.id.btnEpisodeMore)).perform(click());
            onView(withText("✓ Marcar como visto")).perform(click());
            assertEquals(1, watched.get()); assertEquals(1, downloads.get());
        }
    }
}
