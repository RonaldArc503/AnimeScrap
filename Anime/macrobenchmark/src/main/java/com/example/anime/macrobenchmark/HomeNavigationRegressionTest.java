package com.example.anime.macrobenchmark;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.Until;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** QA session must already be logged in. Navigation only; never clears data or writes user lists. */
@RunWith(AndroidJUnit4.class)
public class HomeNavigationRegressionTest {
    private static final String PACKAGE = "com.example.anime";
    @Test public void repeatedTabSwitchesAndRecycledSectionsRemainUsable() throws Exception {
        UiDevice device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());
        device.executeShellCommand("am force-stop com.example.anime");
        device.executeShellCommand("am start -n com.example.anime/.activities.SplashActivity");
        assertTrue(device.wait(Until.hasObject(By.res(PACKAGE, "nav_home")), 20000));
        device.findObject(By.res(PACKAGE, "nav_home")).click(); device.waitForIdle();
        assertTrue("Hidden rows left a gap above the hero", device.findObject(By.res(PACKAGE, "vpCarousel"))
                .getVisibleBounds().top <= device.getDisplayHeight() / 8);
        for (int cycle = 0; cycle < 5; cycle++) {
            for (String id : new String[]{"nav_search", "nav_calendar", "nav_manga", "nav_profile", "nav_home"}) {
                assertTrue("Missing tab " + id, device.wait(Until.hasObject(By.res(PACKAGE, id)), 5000));
                device.findObject(By.res(PACKAGE, id)).click(); device.waitForIdle();
            }
        }
        assertTrue(device.hasObject(By.res(PACKAGE, "rvHomeRows")));
        int width = device.getDisplayWidth(), height = device.getDisplayHeight();
        for (int cycle = 0; cycle < 3; cycle++) {
            for (int row = 0; row < 8; row++) device.swipe(width / 2, height * 3 / 4, width / 2, height / 4, 30);
            device.waitForIdle();
            assertTrue(device.wait(Until.hasObject(By.res(PACKAGE, "fabScrollTop")), 5000));
            device.findObject(By.res(PACKAGE, "fabScrollTop")).click(); device.waitForIdle();
            assertTrue(device.wait(Until.hasObject(By.res(PACKAGE, "vpCarousel")), 5000));
        }
    }
}
