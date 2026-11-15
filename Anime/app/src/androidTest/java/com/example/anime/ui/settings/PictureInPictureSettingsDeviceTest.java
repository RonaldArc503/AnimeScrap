package com.example.anime.ui.settings;

import android.content.Context;
import android.content.SharedPreferences;
import android.widget.Switch;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.anime.R;
import com.example.anime.player.VideoSettingsManager;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.scrollTo;

@RunWith(AndroidJUnit4.class)
public class PictureInPictureSettingsDeviceTest {
    @Test public void switchStartsOffAndPersistsBothChoicesAcrossRecreationAndReopening() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        SharedPreferences prefs = context.getSharedPreferences("anime_settings", Context.MODE_PRIVATE);
        String key = VideoSettingsManager.KEY_PICTURE_IN_PICTURE;
        boolean existed = prefs.contains(key), original = prefs.getBoolean(key, false);
        try {
            assertTrue(prefs.edit().remove(key).commit());
            try (ActivityScenario<SettingsActivity> scenario = ActivityScenario.launch(SettingsActivity.class)) {
                scenario.onActivity(a -> assertFalse(((Switch) a.findViewById(R.id.switch_picture_in_picture)).isChecked()));
                onView(withId(R.id.switch_picture_in_picture)).perform(scrollTo(), click());
                assertTrue(new VideoSettingsManager(context).isPictureInPictureEnabled());
                scenario.recreate();
                scenario.onActivity(a -> assertTrue(((Switch) a.findViewById(R.id.switch_picture_in_picture)).isChecked()));
            }
            try (ActivityScenario<SettingsActivity> scenario = ActivityScenario.launch(SettingsActivity.class)) {
                scenario.onActivity(a -> assertTrue(((Switch) a.findViewById(R.id.switch_picture_in_picture)).isChecked()));
                onView(withId(R.id.switch_picture_in_picture)).perform(scrollTo(), click());
                assertFalse(new VideoSettingsManager(context).isPictureInPictureEnabled());
                scenario.recreate();
                scenario.onActivity(a -> assertFalse(((Switch) a.findViewById(R.id.switch_picture_in_picture)).isChecked()));
            }
        } finally {
            SharedPreferences.Editor edit = prefs.edit();
            if (existed) edit.putBoolean(key, original); else edit.remove(key);
            assertTrue(edit.commit());
        }
    }
}
