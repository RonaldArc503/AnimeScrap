package com.example.anime;

import android.content.Intent;
import android.widget.EditText;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.anime.ui.DetailRowsTestActivity;
import com.example.anime.ui.DetailScrollPosition;
import com.example.anime.models.Season;
import org.junit.Test;
import org.junit.runner.RunWith;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.*;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class DetailEpisodeRecyclingDeviceTest {
    private Intent fixture(int count, int seasons) {
        return new Intent(InstrumentationRegistry.getInstrumentation().getTargetContext(), DetailRowsTestActivity.class)
                .putExtra("count", count).putExtra("seasons", seasons);
    }
    @Test public void emptyShortAndLargeCatalogsUseOnlyTheVisibleEpisodeViews() {
        for (int count : new int[]{0, 1, 24, 25, 220}) {
            try (ActivityScenario<DetailRowsTestActivity> scenario = ActivityScenario.launch(fixture(count, 1))) {
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(activity -> {
                    assertEquals(Math.min(count, 24) + 2, activity.recycler.getAdapter().getItemCount());
                    if (count >= 24) assertTrue("All episode rows were inflated", activity.recycler.getChildCount() < 24);
                });
            }
        }
    }
    @Test public void jumpRecreationAndClickRetainTheSameEpisodeUrl() {
        try (ActivityScenario<DetailRowsTestActivity> scenario = ActivityScenario.launch(fixture(220, 1))) {
            onView(withId(R.id.btnJumpToEpisode)).perform(click());
            onView(isAssignableFrom(EditText.class)).perform(typeText("100"), closeSoftKeyboard());
            onView(withId(android.R.id.button1)).perform(click());
            onView(withText("Ep. 100")).check(matches(isDisplayed()));
            scenario.recreate();
            onView(withText("Ep. 100")).check(matches(isDisplayed())).perform(click());
            scenario.onActivity(activity -> assertEquals("https://qa.invalid/season-1/100", activity.clickedUrl));
            scenario.onActivity(activity -> {
                android.os.Bundle anchor = DetailScrollPosition.capture(activity.recycler, 0, activity.seasons);
                activity.catalogs.add(new Season("Temporada adicional"));
                activity.seasons.updateCatalog(activity.catalogs);
                DetailScrollPosition.restore(activity.recycler, 0, activity.seasons, anchor);
                assertEquals(2, activity.seasons.getItemCount());
            });
            onView(withText("Ep. 100")).check(matches(isDisplayed()));
        }
    }
    @Test public void sharedEpisodeHoldersUseTheCurrentSeasonsClickHandler() {
        try (ActivityScenario<DetailRowsTestActivity> scenario = ActivityScenario.launch(fixture(25, 2))) {
            scenario.onActivity(activity -> activity.recycler.scrollToPosition(27));
            onView(withText("Ep. 1")).check(matches(isDisplayed())).perform(click());
            scenario.onActivity(activity -> assertEquals("https://qa.invalid/season-2/1", activity.clickedUrl));
        }
    }
}
