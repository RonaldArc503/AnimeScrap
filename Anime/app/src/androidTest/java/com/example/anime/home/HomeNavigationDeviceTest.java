package com.example.anime.home;

import android.os.SystemClock;
import android.os.ParcelFileDescriptor;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;
import com.example.anime.MainActivity;
import com.example.anime.R;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import java.io.FileInputStream;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Exercises in-flight Home preparation while hiding, resuming and recreating its view. */
@RunWith(AndroidJUnit4.class)
public class HomeNavigationDeviceTest {
    @Test public void homeRemainsUsableAfterTabSwitchesAndRecreation() throws Exception {
        // Shell launch avoids ActivityScenario's pre-launch idle wait on this MIUI device.
        try (ParcelFileDescriptor command = InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .executeShellCommand("am start -W -n com.example.anime/.MainActivity");
             FileInputStream output = new FileInputStream(command.getFileDescriptor())) {
            byte[] buffer = new byte[1024];
            while (output.read(buffer) != -1) { /* Drain the bounded launch result. */ }
        }
        try {
            awaitActivity(null);
            for (int cycle = 0; cycle < 3; cycle++) {
                for (int id : new int[]{R.id.nav_search, R.id.nav_profile, R.id.nav_home}) {
                    MainActivity activity = awaitActivity(null);
                    InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                        BottomNavigationView navigation = activity.findViewById(R.id.bottom_navigation);
                        assertNotNull("Logged-in QA session required", navigation);
                        navigation.setSelectedItemId(id);
                    });
                    SystemClock.sleep(250);
                }
            }
            MainActivity previous = awaitActivity(null);
            InstrumentationRegistry.getInstrumentation().runOnMainSync(previous::recreate);
            MainActivity activity = awaitActivity(previous);
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                assertEquals(R.id.nav_home, ((BottomNavigationView) activity.findViewById(R.id.bottom_navigation)).getSelectedItemId());
                RecyclerView rows = activity.findViewById(R.id.rvHomeRows);
                assertNotNull(rows);
                assertNotNull(rows.getAdapter());
                assertTrue(rows.getAdapter().getItemCount() > 0);
            });
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                for (android.app.Activity activity : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)) {
                    if (activity instanceof MainActivity) activity.finish();
                }
            });
        }
    }

    private MainActivity awaitActivity(MainActivity previous) {
        long deadline = SystemClock.uptimeMillis() + 15000;
        while (SystemClock.uptimeMillis() < deadline) {
            AtomicReference<MainActivity> found = new AtomicReference<>();
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                for (android.app.Activity activity : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)) {
                    if (activity instanceof MainActivity && activity != previous) found.set((MainActivity) activity);
                }
            });
            if (found.get() != null) return found.get();
            SystemClock.sleep(100);
        }
        throw new AssertionError("MainActivity did not resume");
    }
}
