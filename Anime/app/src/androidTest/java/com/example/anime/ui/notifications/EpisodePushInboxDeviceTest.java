package com.example.anime.ui.notifications;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.Collections;
import java.util.UUID;
import java.util.List;
import java.util.ArrayList;
import com.example.anime.models.AnimeItem;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertFalse;

@RunWith(AndroidJUnit4.class)
public class EpisodePushInboxDeviceTest {
    @Test public void publicationWaitsForPreparationAndFailuresRemainDurablePerAccount() throws Exception {
        Context target = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String name = "episode-delivery-" + UUID.randomUUID();
        SharedPreferences prefs = target.getSharedPreferences(name, Context.MODE_PRIVATE);
        Context isolated = new ContextWrapper(target) {
            @Override public SharedPreferences getSharedPreferences(String ignored, int mode) { return prefs; }
        };
        List<String> order = new ArrayList<>();
        boolean[] ready = {false}, publishAllowed = {false};
        EpisodePushInbox.Delivery delivery = new EpisodePushInbox.Delivery() {
            @Override public boolean active() { return true; }
            @Override public List<AnimeItem> prepare(String id, EpisodePushInbox.Batch batch) {
                order.add("prepare");
                assertEquals("sample", id);
                assertEquals("https://animeav1.com/media/sample/6", batch.urls.get(6));
                return ready[0] ? Collections.singletonList(new AnimeItem()) : null;
            }
            @Override public boolean publish(List<AnimeItem> items) {
                order.add("publish");
                assertTrue("The pending observation survives until publication succeeds", prefs.contains("account-a|sample#ep_6"));
                return publishAllowed[0];
            }
        };
        try {
            JSONArray events = new JSONArray().put(new JSONObject().put("id", "sample").put("episode", 6)
                    .put("url", "https://animeav1.com/media/sample/6"));
            EpisodePushInbox.record(isolated, "account-a", events);
            EpisodePushInbox.record(isolated, "account-b", events);
            String pending = prefs.getString("account-a|sample#ep_6", "");
            assertFalse(EpisodePushInbox.drain(isolated, "account-a", delivery));
            assertEquals(Collections.singletonList("prepare"), order);
            ready[0] = true;
            assertFalse(EpisodePushInbox.drain(isolated, "account-a", delivery));
            assertEquals(pending, prefs.getString("account-a|sample#ep_6", ""));
            publishAllowed[0] = true;
            assertTrue(EpisodePushInbox.drain(isolated, "account-a", delivery));
            assertFalse(prefs.contains("account-a|sample#ep_6"));
            assertTrue(prefs.contains("account-b|sample#ep_6"));
            assertEquals(java.util.Arrays.asList("prepare", "prepare", "publish", "prepare", "publish"), order);
        } finally { target.deleteSharedPreferences(name); }
    }

    @Test public void accountChangeAfterPreparationPreventsPublicationAndConsumption() throws Exception {
        Context target = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String name = "episode-account-change-" + UUID.randomUUID();
        SharedPreferences prefs = target.getSharedPreferences(name, Context.MODE_PRIVATE);
        Context isolated = new ContextWrapper(target) {
            @Override public SharedPreferences getSharedPreferences(String ignored, int mode) { return prefs; }
        };
        boolean[] active = {true};
        try {
            EpisodePushInbox.record(isolated, "account-a", new JSONArray().put(new JSONObject().put("id", "sample").put("episode", 6)));
            assertFalse(EpisodePushInbox.drain(isolated, "account-a", new EpisodePushInbox.Delivery() {
                @Override public boolean active() { return active[0]; }
                @Override public List<AnimeItem> prepare(String id, EpisodePushInbox.Batch batch) {
                    active[0] = false;
                    return Collections.singletonList(new AnimeItem());
                }
                @Override public boolean publish(List<AnimeItem> items) { throw new AssertionError("Wrong account publication"); }
            }));
            assertTrue(prefs.contains("account-a|sample#ep_6"));
        } finally { target.deleteSharedPreferences(name); }
    }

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
