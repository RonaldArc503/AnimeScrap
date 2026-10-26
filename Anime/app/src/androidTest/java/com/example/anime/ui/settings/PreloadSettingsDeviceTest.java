package com.example.anime.ui.settings;

import android.content.Context;
import android.content.SharedPreferences;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.espresso.action.GeneralClickAction;
import androidx.test.espresso.action.Press;
import androidx.test.espresso.action.Tap;
import com.example.anime.R;
import com.example.anime.video.VideoQualityManager;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.Map;
import static org.junit.Assert.*;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.action.ViewActions.scrollTo;

@RunWith(AndroidJUnit4.class)
public class PreloadSettingsDeviceTest {
    @Test public void realSettingsPersistBothEndpointsAndRestoreDisabledSlider() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        SharedPreferences prefs = context.getSharedPreferences("anime_settings", Context.MODE_PRIVATE);
        Map<String, ?> original = prefs.getAll();
        try {
            assertTrue(prefs.edit().remove("enable_preload").remove("preload_mb").commit());
            try (ActivityScenario<SettingsActivity> scenario = ActivityScenario.launch(SettingsActivity.class)) {
                scenario.onActivity(a -> {
                    assertTrue(((Switch) a.findViewById(R.id.preload_switch)).isChecked());
                    assertEquals("10 MB", ((TextView) a.findViewById(R.id.preload_size_text)).getText().toString());
                });
                slider(1f);
                assertEquals(50, new VideoQualityManager(context).getPreloadMB());
                scenario.recreate();
                scenario.onActivity(a -> assertEquals(45, ((SeekBar) a.findViewById(R.id.preload_size_bar)).getProgress()));
                slider(0f);
                assertEquals(5, new VideoQualityManager(context).getPreloadMB());
                onView(withId(R.id.preload_switch)).perform(scrollTo(), androidx.test.espresso.action.ViewActions.click());
                assertFalse(new VideoQualityManager(context).isPreloadEnabled());
                scenario.recreate();
                scenario.onActivity(a -> {
                    assertFalse(a.findViewById(R.id.preload_size_bar).isEnabled());
                    assertFalse(((Switch) a.findViewById(R.id.preload_switch)).isChecked());
                    assertEquals(0, ((SeekBar) a.findViewById(R.id.preload_size_bar)).getProgress());
                });
            }
        } finally {
            SharedPreferences.Editor edit = prefs.edit();
            for (String key : new String[]{"enable_preload", "preload_mb"}) {
                Object value = original.get(key);
                if (value instanceof Boolean) edit.putBoolean(key, (Boolean) value);
                else if (value instanceof Integer) edit.putInt(key, (Integer) value);
                else edit.remove(key);
            }
            assertTrue(edit.commit());
        }
    }

    private void slider(float fraction) {
        onView(withId(R.id.preload_size_bar)).perform(scrollTo(), new GeneralClickAction(Tap.SINGLE, view -> {
            int[] xy = new int[2]; view.getLocationOnScreen(xy);
            return new float[]{xy[0] + view.getPaddingLeft() + fraction * (view.getWidth() - view.getPaddingLeft() - view.getPaddingRight()),
                    xy[1] + view.getHeight() / 2f};
        }, Press.FINGER));
    }
}
