package com.example.anime.data.repository;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.anime.models.ProfileMediaItem;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class ProfileMediaRepository {

    private static final String TAG = "ProfileMediaRepo";
    private static volatile ProfileMediaRepository sInstance;

    private final Context appContext;
    private final Gson gson = new Gson();
    private List<ProfileMediaItem> cachedBanners;
    private List<ProfileMediaItem> cachedAvatars;

    private ProfileMediaRepository(Context context) {
        this.appContext = context.getApplicationContext();
    }

    public static ProfileMediaRepository getInstance(Context context) {
        if (sInstance == null) {
            synchronized (ProfileMediaRepository.class) {
                if (sInstance == null) {
                    sInstance = new ProfileMediaRepository(context);
                }
            }
        }
        return sInstance;
    }

    @NonNull
    public List<ProfileMediaItem> getBanners() {
        if (cachedBanners != null) {
            return cachedBanners;
        }
        cachedBanners = loadFromAsset("profile_banners.json");
        return cachedBanners;
    }

    @NonNull
    public List<ProfileMediaItem> getAvatars() {
        if (cachedAvatars != null) {
            return cachedAvatars;
        }
        cachedAvatars = loadFromAsset("profile_avatars.json");
        return cachedAvatars;
    }

    @Nullable
    public ProfileMediaItem findBannerById(String id) {
        if (id == null) return null;
        for (ProfileMediaItem item : getBanners()) {
            if (id.equals(item.getId()) || id.equals(item.getOptimizedUrl()) || id.equals(item.getSecureUrl())) {
                return item;
            }
        }
        return null;
    }

    @Nullable
    public ProfileMediaItem findAvatarById(String id) {
        if (id == null) return null;
        for (ProfileMediaItem item : getAvatars()) {
            if (id.equals(item.getId()) || id.equals(item.getOptimizedUrl()) || id.equals(item.getSecureUrl())) {
                return item;
            }
        }
        return null;
    }

    @NonNull
    private List<ProfileMediaItem> loadFromAsset(String fileName) {
        try (InputStream is = appContext.getAssets().open(fileName);
             InputStreamReader reader = new InputStreamReader(is, StandardCharsets.UTF_8)) {
            Type listType = new TypeToken<List<ProfileMediaItem>>() {}.getType();
            List<ProfileMediaItem> list = gson.fromJson(reader, listType);
            if (list != null) {
                return Collections.unmodifiableList(list);
            }
        } catch (Exception e) {
            Log.e(TAG, "Error loading " + fileName + " from assets", e);
        }
        return Collections.emptyList();
    }
}
