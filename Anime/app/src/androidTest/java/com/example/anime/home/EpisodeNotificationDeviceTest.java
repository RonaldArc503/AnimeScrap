package com.example.anime.home;

import android.app.Activity;
import android.app.NotificationManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;
import com.example.anime.MainActivity;
import com.example.anime.R;
import com.example.anime.ui.notifications.EpisodeNotificationStore;
import com.example.anime.ui.notifications.SyncNotificationHelper;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import java.io.FileInputStream;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class EpisodeNotificationDeviceTest {
    @Test public void coldAndWarmNotificationEntryAddsHomeOnce() throws Exception {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            for (Stage stage : new Stage[]{Stage.RESUMED, Stage.STARTED, Stage.STOPPED, Stage.PAUSED})
                for (Activity activity : new java.util.ArrayList<>(ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(stage)))
                    if (activity instanceof MainActivity) activity.finishAndRemoveTask();
        });
        SystemClock.sleep(300);
        launchNotificationIntent();
        MainActivity activity = awaitActivity();
        assertHomeOnce(activity);
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() ->
                ((BottomNavigationView) activity.findViewById(R.id.bottom_navigation)).setSelectedItemId(R.id.nav_profile));
        SystemClock.sleep(300);
        launchNotificationIntent();
        assertHomeOnce(awaitActivity());
    }

    @Test public void deniedPublicationStaysPendingAndSuccessfulRetryDeduplicates() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        SharedPreferences settings = context.getSharedPreferences("anime_settings", Context.MODE_PRIVATE);
        SharedPreferences scheduler = context.getSharedPreferences("watch_tracking_scheduler", Context.MODE_PRIVATE);
        boolean previous = settings.getBoolean(SyncNotificationHelper.PREF_KEY_NOTIFICATIONS_NEW_EPISODES, false);
        String event = "canon_qa_notification_retry#ep_1";
        java.util.Set<String> pending = new java.util.HashSet<>(scheduler.getStringSet("pending_notifications", Collections.emptySet()));
        try {
            scheduler.edit().remove("notified_" + event).remove("pending_notifications").commit();
            settings.edit().putBoolean(SyncNotificationHelper.PREF_KEY_NOTIFICATIONS_NEW_EPISODES, false).commit();
            assertFalse(EpisodeNotificationStore.publish(context, Collections.singleton(event)));
            assertFalse(scheduler.getBoolean("notified_" + event, false));
            assertTrue(scheduler.getStringSet("pending_notifications", Collections.emptySet()).contains(event));
            settings.edit().putBoolean(SyncNotificationHelper.PREF_KEY_NOTIFICATIONS_NEW_EPISODES, true).commit();
            assertTrue(EpisodeNotificationStore.publish(context, Collections.emptySet()));
            assertTrue(scheduler.getBoolean("notified_" + event, false));
            assertFalse(scheduler.contains("pending_notifications"));
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            assertTrue(java.util.Arrays.stream(manager.getActiveNotifications()).anyMatch(n -> n.getId() == 1004 && n.getNotification().contentIntent != null));
            assertTrue(EpisodeNotificationStore.publish(context, Collections.singleton(event)));
        } finally {
            scheduler.edit().remove("notified_" + event).putStringSet("pending_notifications", pending).commit();
            scheduler.edit().remove("notified_canon_qa_remote_push#ep_1").remove("notified_canon_qa_remote_push#ep_2")
                    .remove("notified_canon_qa_remote_push#ep_3").commit();
            settings.edit().putBoolean(SyncNotificationHelper.PREF_KEY_NOTIFICATIONS_NEW_EPISODES, previous).commit();
            SyncNotificationHelper.getInstance(context).dismissNewEpisodesNotification();
        }
    }

    private void launchNotificationIntent() throws Exception {
        try (ParcelFileDescriptor command = InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .executeShellCommand("am start -W -n com.example.anime/.MainActivity -f 0x34000000 --ez show_new_episodes true");
             FileInputStream output = new FileInputStream(command.getFileDescriptor())) {
            byte[] buffer = new byte[1024];
            while (output.read(buffer) != -1) { }
        }
    }

    private MainActivity awaitActivity() {
        long deadline = SystemClock.uptimeMillis() + 15000;
        while (SystemClock.uptimeMillis() < deadline) {
            AtomicReference<MainActivity> found = new AtomicReference<>();
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                for (Activity a : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED))
                    if (a instanceof MainActivity) found.set((MainActivity) a);
            });
            if (found.get() != null) return found.get();
            SystemClock.sleep(100);
        }
        throw new AssertionError("MainActivity did not resume; logged-in QA session required");
    }

    private void assertHomeOnce(MainActivity activity) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            activity.getSupportFragmentManager().executePendingTransactions();
            assertEquals(R.id.nav_home, ((BottomNavigationView) activity.findViewById(R.id.bottom_navigation)).getSelectedItemId());
            assertEquals(1, activity.getSupportFragmentManager().getFragments().stream().filter(f -> "tab_home".equals(f.getTag())).count());
        });
    }
}
