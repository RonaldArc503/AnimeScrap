package com.example.anime.utils;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.Nullable;

import com.example.anime.models.AnimeItem;
import com.example.anime.models.User;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;

/**
 * SharedPreferences-backed JSON cache for lightweight screen data.
 * Used for cache-first UI while Room covers heavier structured entities.
 */
public class LocalJsonCacheManager {

    private static final String PREFS_NAME = "local_json_cache";
    private static final String KEY_JSON_PREFIX = "json_";
    private static final String KEY_SAVED_AT_PREFIX = "saved_at_";
    private static final String KEY_TTL_PREFIX = "ttl_";

    private static volatile LocalJsonCacheManager INSTANCE;

    private final SharedPreferences prefs;

    public static final String KEY_HOME_RECENTS = "home_recents";
    public static final String KEY_HOME_CAROUSEL = "home_carousel_identity_v3";
    private static final Type ANIME_ITEM_LIST_TYPE =
            TypeToken.getParameterized(List.class, AnimeItem.class).getType();

    private LocalJsonCacheManager(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static LocalJsonCacheManager getInstance(Context context) {
        if (INSTANCE == null) {
            synchronized (LocalJsonCacheManager.class) {
                if (INSTANCE == null) {
                    INSTANCE = new LocalJsonCacheManager(context);
                }
            }
        }
        return INSTANCE;
    }

    public static String homeGenreKey(String key) {
        return "home_genre_" + sanitizeKey(key);
    }

    public static String profileUserKey(String uid) {
        return "profile_user_" + sanitizeKey(uid);
    }

    public <T> void put(String key, T value, long ttlMs) {
        if (key == null || key.trim().isEmpty() || value == null) return;
        String json = GsonInstance.getInstance().toJson(value);
        prefs.edit()
                .putString(KEY_JSON_PREFIX + key, json)
                .putLong(KEY_SAVED_AT_PREFIX + key, System.currentTimeMillis())
                .putLong(KEY_TTL_PREFIX + key, ttlMs)
                .apply();
    }

    @Nullable
    public CacheEntry getEntry(String key) {
        if (key == null || key.trim().isEmpty()) return null;
        String json = prefs.getString(KEY_JSON_PREFIX + key, null);
        if (json == null || json.trim().isEmpty()) return null;

        long savedAt = prefs.getLong(KEY_SAVED_AT_PREFIX + key, 0L);
        long ttlMs = prefs.getLong(KEY_TTL_PREFIX + key, 0L);
        return new CacheEntry(json, savedAt, ttlMs);
    }

    @Nullable
    public <T> T get(String key, Class<T> clazz) {
        CacheEntry entry = getEntry(key);
        if (entry == null || !entry.isFresh() || clazz == null) return null;
        try {
            return GsonInstance.getInstance().fromJson(entry.json, clazz);
        } catch (Exception ignored) {
            return null;
        }
    }

    @Nullable
    public <T> T get(String key, Type type) {
        CacheEntry entry = getEntry(key);
        if (entry == null || !entry.isFresh() || type == null) return null;
        try {
            return GsonInstance.getInstance().fromJson(entry.json, type);
        } catch (Exception ignored) {
            return null;
        }
    }

    @Nullable
    public <T> T parse(CacheEntry entry, Class<T> clazz) {
        if (entry == null || clazz == null) return null;
        try {
            return GsonInstance.getInstance().fromJson(entry.json, clazz);
        } catch (Exception ignored) {
            return null;
        }
    }

    @Nullable
    public <T> T parse(CacheEntry entry, Type type) {
        if (entry == null || type == null) return null;
        try {
            return GsonInstance.getInstance().fromJson(entry.json, type);
        } catch (Exception ignored) {
            return null;
        }
    }

    public void invalidate(String key) {
        if (key == null || key.trim().isEmpty()) return;
        prefs.edit()
                .remove(KEY_JSON_PREFIX + key)
                .remove(KEY_SAVED_AT_PREFIX + key)
                .remove(KEY_TTL_PREFIX + key)
                .apply();
    }

    /** Clears only regenerable JSON screen cache, never user Room data. */
    public void clearAll() {
        prefs.edit().clear().apply();
    }

    public void putAnimeItemList(String key, List<AnimeItem> items, long ttlMs) {
        put(key, items == null ? new ArrayList<>() : items, ttlMs);
    }

    /** Preserve the observation time; downloading old content must not make it fresh again. */
    public boolean putAnimeItemListAt(String key, List<AnimeItem> items, long ttlMs, long observedAt) {
        return prefs.edit()
                .putString(KEY_JSON_PREFIX + key, GsonInstance.getInstance().toJson(items))
                .putLong(KEY_SAVED_AT_PREFIX + key, observedAt)
                .putLong(KEY_TTL_PREFIX + key, ttlMs)
                .commit();
    }

    @Nullable
    public List<AnimeItem> getAnimeItemList(String key) {
        return get(key, ANIME_ITEM_LIST_TYPE);
    }

    @Nullable
    public List<AnimeItem> parseAnimeItemList(CacheEntry entry) {
        List<AnimeItem> list = parse(entry, ANIME_ITEM_LIST_TYPE);
        return list != null ? list : new ArrayList<>();
    }

    public void putUserProfile(String uid, User user, long ttlMs) {
        put(profileUserKey(uid), user, ttlMs);
    }

    @Nullable
    public User getUserProfile(String uid) {
        return get(profileUserKey(uid), User.class);
    }

    @Nullable
    public User getUserProfileAllowStale(String uid) {
        return parse(getEntry(profileUserKey(uid)), User.class);
    }

    public boolean isFresh(String key) {
        CacheEntry entry = getEntry(key);
        return entry != null && entry.isFresh();
    }

    private static String sanitizeKey(String key) {
        if (key == null || key.trim().isEmpty()) return "";
        String cleaned = key.trim().replaceAll("[^a-zA-Z0-9_\\-]", "_");
        if (!cleaned.equals(key.trim())) {
            String hash = Integer.toHexString(key.trim().hashCode());
            cleaned = cleaned + "_" + hash;
        }
        return cleaned;
    }

    public static final class CacheEntry {
        public final String json;
        public final long savedAtMs;
        public final long ttlMs;

        CacheEntry(String json, long savedAtMs, long ttlMs) {
            this.json = json;
            this.savedAtMs = savedAtMs;
            this.ttlMs = ttlMs;
        }

        public boolean isFresh() {
            return savedAtMs > 0L && ttlMs > 0L && (System.currentTimeMillis() - savedAtMs) <= ttlMs;
        }

        public boolean isExpired() {
            return !isFresh();
        }
    }
}
