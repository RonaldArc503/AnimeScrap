package com.example.anime.player;

import android.content.SharedPreferences;
import org.junit.Test;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import static org.junit.Assert.*;

public class VideoSettingsManagerTest {
    private final Map<String, Boolean> saved = new HashMap<>();
    private final SharedPreferences.Editor editor = (SharedPreferences.Editor) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[] { SharedPreferences.Editor.class },
            (proxy, method, args) -> {
                if (method.getName().equals("putBoolean")) {
                    saved.put((String) args[0], (Boolean) args[1]);
                    return proxy;
                }
                if (method.getName().equals("apply")) return null;
                throw new AssertionError(method.getName());
            });
    private final SharedPreferences prefs = (SharedPreferences) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[] { SharedPreferences.class },
            (proxy, method, args) -> {
                if (method.getName().equals("getBoolean")) {
                    return saved.getOrDefault((String) args[0], (Boolean) args[1]);
                }
                if (method.getName().equals("edit")) return editor;
                throw new AssertionError(method.getName());
            });
    private final VideoSettingsManager settings = new VideoSettingsManager(prefs);

    @Test public void pictureInPictureIsOffForNewAndExistingUsersWithoutAPreference() {
        assertFalse(settings.isPictureInPictureEnabled());
        saved.put(VideoSettingsManager.KEY_AUTO_NEXT_AT_END, false);
        assertFalse(new VideoSettingsManager(prefs).isPictureInPictureEnabled());
    }

    @Test public void pictureInPictureCanBeEnabledAndDisabledAcrossReopeningSettings() {
        settings.setPictureInPictureEnabled(true);
        assertTrue(new VideoSettingsManager(prefs).isPictureInPictureEnabled());
        settings.setPictureInPictureEnabled(false);
        assertFalse(new VideoSettingsManager(prefs).isPictureInPictureEnabled());
        assertTrue(settings.isAutoNextAtEndEnabled());
        assertFalse(settings.isAutoNext90sEnabled());
    }

    @Test public void defaultKeepsAutoplayAtEndAndDoesNotEnableEarlySkip() {
        assertTrue(settings.isAutoNextAtEndEnabled());
        assertFalse(settings.isAutoNext90sEnabled());
    }

    @Test public void disabledEndAutoplaySurvivesReopeningSettings() {
        settings.setAutoNextAtEndEnabled(false);
        assertFalse(new VideoSettingsManager(prefs).isAutoNextAtEndEnabled());
    }

    @Test public void earlySkipRemainsEnabledWhenEndAutoplayIsDisabled() {
        settings.setAutoNext90sEnabled(true);
        settings.setAutoNextAtEndEnabled(false);
        VideoSettingsManager reopened = new VideoSettingsManager(prefs);
        assertTrue(reopened.isAutoNext90sEnabled());
        assertFalse(reopened.isAutoNextAtEndEnabled());
    }

    @Test public void changingEarlySkipDoesNotChangeEndAutoplay() {
        settings.setAutoNextAtEndEnabled(false);
        settings.setAutoNext90sEnabled(true);
        assertFalse(settings.isAutoNextAtEndEnabled());
        settings.setAutoNext90sEnabled(false);
        assertFalse(settings.isAutoNextAtEndEnabled());
    }

    @Test public void existingEarlySkipPreferenceSurvivesNewSetting() {
        saved.put(VideoSettingsManager.KEY_AUTO_NEXT_90S, true);
        assertTrue(settings.isAutoNext90sEnabled());
        assertTrue(settings.isAutoNextAtEndEnabled());
    }
}
