package com.example.anime.ui.notifications;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.Collections;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public class EpisodePushInboxDeviceTest {
    @Test public void persistsTheBatchBeforePublicationAndUpgradesLegacyEventsPerAccount() throws Exception {
        Context test = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String name = "episode-push-" + UUID.randomUUID();
        SharedPreferences prefs = test.getSharedPreferences(name, Context.MODE_PRIVATE);
        Context isolated = new ContextWrapper(test) {
            @Override public SharedPreferences getSharedPreferences(String name, int mode) {
                return prefs;
            }
        };
        try {
            String key = "sample#ep_6";
            JSONObject event = new JSONObject().put("id", "sample").put("episode", 6);
            JSONArray events = new JSONArray().put(event);
            assertEquals(Collections.singleton(key), EpisodePushInbox.record(isolated, "account-a", events));
            String pending = prefs.getString("account-a|" + key, "");
            assertTrue(pending.endsWith("|"));
            String url = "https://animeav1.com/media/sample/6";
            event.put("url", url);
            assertEquals(Collections.singleton(key), EpisodePushInbox.record(isolated, "account-b", events));
            assertEquals(pending, prefs.getString("account-a|" + key, ""));
            assertTrue(prefs.getString("account-b|" + key, "").endsWith("|" + url));
            assertEquals(Collections.singleton(key), EpisodePushInbox.record(isolated, "account-a", events));
            assertEquals(pending + url, prefs.getString("account-a|" + key, ""));
            EpisodePushInbox.record(isolated, "account-a", events);
            assertEquals(pending + url, prefs.getString("account-a|" + key, ""));
        } finally {
            test.deleteSharedPreferences(name);
        }
    }
}
