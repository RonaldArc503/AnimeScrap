package com.example.anime.qa;

import android.view.View;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Real coordinator, Android overlay and dispatcher; deterministic timeline, no history/cloud writes. */
@RunWith(AndroidJUnit4.class)
public class NextEpisodePolicyDeviceTest {
    @Test public void manualOverlayUsesNinetyTwoPercentWhileWatchedStateUsesNinetyPercent() {
        try (ActivityScenario<RegressionHarnessActivity> scenario = ActivityScenario.launch(RegressionHarnessActivity.class)) {
            scenario.onActivity(a -> {
                a.initializeTimeline();
                a.time.syncOverlayFromRealPosition(1_200_000, 1_079_999, true);
                assertFalse(a.nextOverlay.isShown()); assertEquals(0, a.watchedCalls);
                a.time.syncOverlayFromRealPosition(1_200_000, 1_080_000, true);
                assertFalse(a.nextOverlay.isShown()); assertEquals(1, a.watchedCalls);
                a.time.syncOverlayFromRealPosition(1_200_000, 1_103_999, true);
                assertFalse(a.nextOverlay.isShown());
                a.time.syncOverlayFromRealPosition(1_200_000, 1_104_000, true);
                assertTrue(a.nextOverlay.isShown()); assertEquals(1, a.watchedCalls);
                a.advancing = false;
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(a -> {
                assertEquals(View.VISIBLE, a.nextView.getVisibility());
                assertEquals("96s", a.countdown.getText().toString());
                a.advancing = false;
                a.time.syncOverlayFromRealPosition(1_200_000, 1_200_000, false);
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(a -> {
                assertEquals(View.VISIBLE, a.nextView.getVisibility());
                assertEquals("0s", a.countdown.getText().toString());
                assertEquals(1, a.watchedCalls); assertEquals(0, a.autoNextCalls);
            });
        }
    }

    @Test public void automaticNinetySecondsRequiresPreferenceAdvancementAndAvailableNext() {
        try (ActivityScenario<RegressionHarnessActivity> scenario = ActivityScenario.launch(RegressionHarnessActivity.class)) {
            scenario.onActivity(a -> {
                a.initializeTimeline();
                a.time.syncOverlayFromRealPosition(200_000, 110_000, true);
                assertEquals(0, a.autoNextCalls);
                a.autoNextEnabled = true;
                a.time.syncOverlayFromRealPosition(200_000, 105_000, true);
                a.time.syncOverlayFromRealPosition(200_000, 110_000, false);
                assertEquals(0, a.autoNextCalls);
                a.nextAvailable = false;
                a.time.syncOverlayFromRealPosition(200_000, 110_000, true);
                assertEquals(0, a.autoNextCalls);
                a.nextAvailable = true;
                a.time.syncOverlayFromRealPosition(200_000, 110_000, true);
                a.time.syncOverlayFromRealPosition(200_000, 115_000, true);
                assertEquals(1, a.autoNextCalls);
            });
        }
    }
}
