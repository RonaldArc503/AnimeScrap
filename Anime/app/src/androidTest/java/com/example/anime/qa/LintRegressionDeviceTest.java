package com.example.anime.qa;

import android.Manifest;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.pm.PackageManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.anime.R;
import com.example.anime.ui.notifications.SyncNotificationHelper;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.lang.reflect.Constructor;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class LintRegressionDeviceTest {
    @Test public void dispatcherClosesHtmlFullscreenBeforeSavingAndExiting() {
        try (ActivityScenario<RegressionHarnessActivity> scenario = ActivityScenario.launch(RegressionHarnessActivity.class)) {
            scenario.onActivity(a -> {
                View fullscreen = new View(a);
                a.fullscreen.enterWebViewFullscreen(fullscreen, () -> a.customViewHiddenCalls++);
                assertNotNull(fullscreen.getParent());
                a.getOnBackPressedDispatcher().onBackPressed();
                assertNull(fullscreen.getParent());
                assertEquals(1, a.customViewHiddenCalls);
                assertEquals(0, a.saveAndExitCalls);
                assertFalse(a.isFinishing());
                a.getOnBackPressedDispatcher().onBackPressed();
                assertEquals(1, a.saveAndExitCalls);
                assertTrue(a.isFinishing());
            });
        }
    }

    @Test public void allMigratedImageTintsResolveThroughAppCompat() {
        int[] layouts = {R.layout.activity_bootstrap_loading, R.layout.activity_episode_detail, R.layout.activity_login,
                R.layout.custom_player_controls, R.layout.dialog_language_selector, R.layout.dialog_video_settings,
                R.layout.fragment_profile, R.layout.fragment_search, R.layout.item_genre_card,
                R.layout.item_language_option, R.layout.item_search_history, R.layout.webview_player_controls};
        AtomicInteger tinted = new AtomicInteger();
        try (ActivityScenario<RegressionHarnessActivity> scenario = ActivityScenario.launch(RegressionHarnessActivity.class)) {
            scenario.onActivity(a -> {
                for (int layout : layouts) {
                    View root = a.getLayoutInflater().inflate(layout, new FrameLayout(a), false);
                    countResolvedTints(root, tinted);
                }
            });
        }
        assertTrue("Every migrated tint should resolve", tinted.get() >= 39);
    }

    private void countResolvedTints(View view, AtomicInteger count) {
        if (view instanceof ImageView && ((ImageView) view).getDrawable() != null
                && (((ImageView) view).getImageTintList() != null
                || ((ImageView) view).getDrawable().getColorFilter() != null)) count.incrementAndGet();
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) countResolvedTints(group.getChildAt(i), count);
        }
    }

    @Test public void eachSyncNotificationChecksDeniedPermissionWithoutPrompting() throws Exception {
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT >= 33);
        Context target = InstrumentationRegistry.getInstrumentation().getTargetContext();
        AtomicInteger checks = new AtomicInteger();
        Context denied = new ContextWrapper(target) {
            @Override public Context getApplicationContext() { return this; }
            @Override public int checkPermission(String permission, int pid, int uid) {
                if (Manifest.permission.POST_NOTIFICATIONS.equals(permission)) {
                    checks.incrementAndGet(); return PackageManager.PERMISSION_DENIED;
                }
                return super.checkPermission(permission, pid, uid);
            }
        };
        Constructor<SyncNotificationHelper> constructor = SyncNotificationHelper.class.getDeclaredConstructor(Context.class);
        constructor.setAccessible(true);
        SyncNotificationHelper helper = constructor.newInstance(denied);
        helper.notifySyncSuccess("QA permission denied");
        helper.notifySyncError("QA permission denied");
        helper.notifySyncProgress("QA permission denied", 1, 2);
        assertEquals(3, checks.get());
    }
}
