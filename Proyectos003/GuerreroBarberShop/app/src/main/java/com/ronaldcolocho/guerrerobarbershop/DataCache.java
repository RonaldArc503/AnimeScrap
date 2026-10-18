package com.ronaldcolocho.guerrerobarbershop;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.firebase.Timestamp;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class DataCache {

    private static final String PREFS_NAME = "gbs_data_cache";
    private static final String KEY_LAST_SYNC = "last_sync_";
    private static final String KEY_DATA = "data_";

    private final SharedPreferences prefs;
    private final Gson gson;

    public DataCache(Context context) {
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        gson = new Gson();
    }

    public void cacheCollection(String collection, List<Map<String, Object>> data) {
        prefs.edit()
                .putString(KEY_DATA + collection, gson.toJson(data))
                .putLong(KEY_LAST_SYNC + collection, System.currentTimeMillis())
                .apply();
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> getCachedCollection(String collection) {
        String json = prefs.getString(KEY_DATA + collection, null);
        if (json == null || json.isEmpty()) {
            return null;
        }
        try {
            Type listType = new TypeToken<List<Map<String, Object>>>() {}.getType();
            return gson.fromJson(json, listType);
        } catch (Exception e) {
            return null;
        }
    }

    public long getLastSyncTime(String collection) {
        return prefs.getLong(KEY_LAST_SYNC + collection, 0);
    }

    public void setLastSyncTime(String collection, long timestamp) {
        prefs.edit().putLong(KEY_LAST_SYNC + collection, timestamp).apply();
    }

    public boolean needsRefresh(String collection, long maxAgeMs) {
        long lastSync = getLastSyncTime(collection);
        return (System.currentTimeMillis() - lastSync) > maxAgeMs;
    }

    public void clearCollection(String collection) {
        prefs.edit()
                .remove(KEY_DATA + collection)
                .remove(KEY_LAST_SYNC + collection)
                .apply();
    }

    public void clearAll() {
        prefs.edit().clear().apply();
    }
}