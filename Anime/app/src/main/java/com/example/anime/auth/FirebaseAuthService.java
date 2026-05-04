package com.example.anime.auth;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;

import com.example.anime.CompletedManager;
import com.example.anime.FavoritesManager;
import com.example.anime.WatchedHistoryManager;
import com.example.anime.WatchedManager;
import com.example.anime.models.User;
import com.example.anime.utils.LocalJsonCacheManager;
import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;
import com.google.android.gms.tasks.OnCompleteListener;
import com.google.android.gms.tasks.Task;
import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.AuthResult;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GoogleAuthProvider;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ServerValue;
import com.google.firebase.database.ValueEventListener;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Firebase Authentication Service
 * Handles user login, registration, and data synchronization
 */
public class FirebaseAuthService {
    
    private static final String TAG = "FirebaseAuthService";
    private static volatile FirebaseAuthService INSTANCE;
    
    private final FirebaseAuth firebaseAuth;
    private final DatabaseReference databaseRef;
    private final Context context;

    private static final String PREFS_HISTORY = "watch_history";
    private static final String KEY_HISTORY = "history_urls";
    private static final String PREFS_VIDEO_PROGRESS = "video_progress";
    private static final String KEY_PROGRESS_MS_PREFIX = "progress_ms_";
    private static final String KEY_PROGRESS_SEC_PREFIX = "progress_sec_";

    private static final String APP_DATA_NODE = "appData";
    private static final String APP_DATA_FAVORITES = "favoritesJson";
    private static final String APP_DATA_HISTORY = "historyRaw";
    private static final String APP_DATA_WATCHED = "watchedUrls";
    private static final String APP_DATA_VIDEO_PROGRESS = "videoProgressMsJson";
    private static final String APP_DATA_COMPLETED = "completedJson";
    private static final String APP_DATA_WATCHED_HISTORY = "watchedHistoryJson";
    private static final String APP_DATA_UPDATED_AT = "updatedAt";

    private static final String PREFS_SYNC_STATE = "firebase_sync_state";
    private static final String KEY_PENDING_APP_DATA_SYNC = "pending_app_data_sync";
    private static final String KEY_LAST_SUCCESSFUL_SYNC_AT = "last_successful_sync_at";

    private static final int MAX_HISTORY = 30;
    public static final long USER_PROFILE_CACHE_TTL_MS = 15 * 60 * 1000L;
    private static final long CLOUD_SYNC_DEBOUNCE_MS = 2500L;
    private static final long CLOUD_SYNC_MIN_INTERVAL_MS = 12000L;
    private static final long CLOUD_SYNC_RETRY_DELAY_MS = 15000L;

    private final Handler syncHandler = new Handler(Looper.getMainLooper());
    private final Object syncLock = new Object();
    private volatile boolean syncInFlight = false;
    private volatile boolean pendingSyncRequest = false;
    private volatile long lastSyncAttemptAt = 0L;
    private final Runnable syncRunnable = this::executePendingLocalSync;
    
    private FirebaseAuthService(Context context) {
        this.context = context.getApplicationContext();
        this.firebaseAuth = FirebaseAuth.getInstance();
        this.databaseRef = FirebaseDatabase.getInstance().getReference();
    }
    
    /**
     * Get singleton instance
     */
    public static FirebaseAuthService getInstance(Context context) {
        if (INSTANCE == null) {
            synchronized (FirebaseAuthService.class) {
                if (INSTANCE == null) {
                    INSTANCE = new FirebaseAuthService(context);
                }
            }
        }
        return INSTANCE;
    }
    
    /**
     * Register user with email and password
     */
    public void registerWithEmail(String email, String password, String displayName,
                                   OnAuthCompleteListener listener) {
        firebaseAuth.createUserWithEmailAndPassword(email, password)
                .addOnCompleteListener(task -> {
                    if (task.isSuccessful()) {
                        FirebaseUser firebaseUser = firebaseAuth.getCurrentUser();
                        if (firebaseUser != null) {
                            User user = new User(firebaseUser.getUid(), email, displayName);
                            saveUserToDatabase(user, success -> {
                                if (success) {
                                    Log.d(TAG, "User registered successfully: " + email);
                                    listener.onSuccess(user);
                                } else {
                                    listener.onError("Failed to save user data");
                                }
                            });
                        }
                    } else {
                        Exception e = task.getException();
                        String errorMsg = e != null ? e.getMessage() : "Registration failed";
                        Log.e(TAG, "Registration error: " + errorMsg);
                        listener.onError(errorMsg);
                    }
                });
    }
    
    /**
     * Login with email and password
     */
    public void loginWithEmail(String email, String password,
                               OnAuthCompleteListener listener) {
        firebaseAuth.signInWithEmailAndPassword(email, password)
                .addOnCompleteListener(task -> {
                    if (task.isSuccessful()) {
                        FirebaseUser firebaseUser = firebaseAuth.getCurrentUser();
                        if (firebaseUser != null) {
                            loadUserFromDatabase(firebaseUser.getUid(), listener);
                        }
                    } else {
                        Exception e = task.getException();
                        String errorMsg = e != null ? e.getMessage() : "Login failed";
                        Log.e(TAG, "Login error: " + errorMsg);
                        listener.onError(errorMsg);
                    }
                });
    }

    /**
     * Sends password reset email.
     */
    public void sendPasswordResetEmail(String email, OnDbOperationListener listener) {
        firebaseAuth.sendPasswordResetEmail(email)
                .addOnSuccessListener(unused -> {
                    if (listener != null) listener.onSuccess(true);
                })
                .addOnFailureListener(e -> {
                    Log.e(TAG, "Password reset error: " + e.getMessage());
                    if (listener != null) listener.onSuccess(false);
                });
    }
    
    /**
     * Login with Google
     */
    public void loginWithGoogle(GoogleSignInAccount account,
                               OnAuthCompleteListener listener) {
        if (account == null) {
            listener.onError("Google sign-in failed");
            return;
        }
        
        AuthCredential credential = GoogleAuthProvider.getCredential(account.getIdToken(), null);
        firebaseAuth.signInWithCredential(credential)
                .addOnCompleteListener(task -> {
                    if (task.isSuccessful()) {
                        FirebaseUser firebaseUser = firebaseAuth.getCurrentUser();
                        if (firebaseUser != null) {
                            // Check if user exists in database
                            loadUserFromDatabase(firebaseUser.getUid(), new OnAuthCompleteListener() {
                                @Override
                                public void onSuccess(User user) {
                                    if (user == null) {
                                        // Create new user from Google account
                                        User newUser = new User(
                                                firebaseUser.getUid(),
                                                firebaseUser.getEmail(),
                                                firebaseUser.getDisplayName() != null ? 
                                                        firebaseUser.getDisplayName() : "Usuario"
                                        );
                                        if (firebaseUser.getPhotoUrl() != null) {
                                            newUser.profileImageUrl = firebaseUser.getPhotoUrl().toString();
                                        }
                                        saveUserToDatabase(newUser, success -> {
                                            if (success) {
                                                Log.d(TAG, "User created from Google: " + firebaseUser.getEmail());
                                                listener.onSuccess(newUser);
                                            } else {
                                                listener.onError("Failed to save user data");
                                            }
                                        });
                                    } else {
                                        // Update last login
                                        user.lastLoginAt = System.currentTimeMillis();
                                        updateUserLastLogin(user.uid, success -> {
                                            if (success) {
                                                Log.d(TAG, "User logged in with Google: " + user.email);
                                                listener.onSuccess(user);
                                            } else {
                                                listener.onError("Failed to update user data");
                                            }
                                        });
                                    }
                                }
                                
                                @Override
                                public void onError(String error) {
                                    Log.e(TAG, "Failed to load user from database: " + error);
                                    listener.onError(error);
                                }
                            });
                        }
                    } else {
                        Exception e = task.getException();
                        String errorMsg = e != null ? e.getMessage() : "Google sign-in failed";
                        Log.e(TAG, "Google sign-in error: " + errorMsg);
                        listener.onError(errorMsg);
                    }
                });
    }
    
    /**
     * Get current logged-in user
     */
    public FirebaseUser getCurrentUser() {
        return firebaseAuth.getCurrentUser();
    }
    
    /**
     * Check if user is logged in
     */
    public boolean isLoggedIn() {
        return getCurrentUser() != null;
    }
    
    /**
     * Logout user
     */
    public void logout() {
        firebaseAuth.signOut();
        Log.d(TAG, "User logged out");
    }
    
    /**
     * Save user to Firebase Realtime Database
     */
    private void saveUserToDatabase(User user, OnDbOperationListener listener) {
        databaseRef.child("users").child(user.uid).setValue(user)
                .addOnSuccessListener(unused -> {
                    Log.d(TAG, "User saved to database: " + user.uid);
                    if (listener != null) listener.onSuccess(true);
                })
                .addOnFailureListener(e -> {
                    Log.e(TAG, "Failed to save user: " + e.getMessage());
                    if (listener != null) listener.onSuccess(false);
                });
    }
    
    /**
     * Load user from Firebase Realtime Database
     */
    public void loadUserFromDatabase(String uid, OnAuthCompleteListener listener) {
        databaseRef.child("users").child(uid).addListenerForSingleValueEvent(
                new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        if (snapshot.exists()) {
                            User user = snapshot.getValue(User.class);
                            if (user != null) {
                                cacheUserProfile(user);
                            }
                            Log.d(TAG, "User loaded from database: " + uid);
                            listener.onSuccess(user);
                        } else {
                            Log.w(TAG, "User not found in database: " + uid);
                            listener.onSuccess(null);
                        }
                    }
                    
                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        Log.e(TAG, "Failed to load user: " + error.getMessage());
                        listener.onError(error.getMessage());
                    }
                });
    }
    
    /**
     * Update user last login timestamp
     */
    private void updateUserLastLogin(String uid, OnDbOperationListener listener) {
        databaseRef.child("users").child(uid).child("lastLoginAt")
                .setValue(System.currentTimeMillis())
                .addOnSuccessListener(unused -> {
                    if (listener != null) listener.onSuccess(true);
                })
                .addOnFailureListener(e -> {
                    if (listener != null) listener.onSuccess(false);
                });
    }
    
    /**
     * Update user profile
     */
    public void updateUserProfile(String uid, String displayName, String profileImageUrl,
                                  OnDbOperationListener listener) {
        DatabaseReference userRef = databaseRef.child("users").child(uid);
        if (displayName != null) {
            userRef.child("displayName").setValue(displayName);
        }
        if (profileImageUrl != null) {
            userRef.child("profileImageUrl").setValue(profileImageUrl);
        }
        if (listener != null) listener.onSuccess(true);
    }

    public User getCachedUserProfile(String uid) {
        if (uid == null || uid.trim().isEmpty()) return null;
        return LocalJsonCacheManager.getInstance(context).getUserProfileAllowStale(uid);
    }

    public boolean isUserProfileCacheFresh(String uid, long maxAgeMs) {
        if (uid == null || uid.trim().isEmpty()) return false;
        LocalJsonCacheManager.CacheEntry entry = LocalJsonCacheManager.getInstance(context)
                .getEntry(LocalJsonCacheManager.profileUserKey(uid));
        if (entry == null || entry.savedAtMs <= 0L) return false;
        long ttlToUse = maxAgeMs > 0L ? maxAgeMs : USER_PROFILE_CACHE_TTL_MS;
        return (System.currentTimeMillis() - entry.savedAtMs) <= ttlToUse;
    }

    public void cacheUserProfile(User user) {
        if (user == null || user.uid == null || user.uid.trim().isEmpty()) return;
        LocalJsonCacheManager.getInstance(context)
                .putUserProfile(user.uid, user, USER_PROFILE_CACHE_TTL_MS);
    }

    /**
     * Sync local app data to Firebase without remote merge.
     * Used after local mutations (favorite/history/watched changes).
     */
    public void syncAppDataFromLocal() {
        scheduleLocalAppDataSync(false);
    }

    /**
     * Triggers immediate app-data sync, bypassing debounce.
     */
    public void syncAppDataFromLocalImmediate() {
        scheduleLocalAppDataSync(true);
    }

    /**
     * Retries cloud sync when a previous push failed.
     */
    public void retryPendingAppDataSync() {
        if (!hasPendingAppDataSync()) return;
        scheduleLocalAppDataSync(true);
    }

    /**
     * Merge local + remote data and persist the merged result in both places.
     * Used after successful login so data survives app reinstall/data clear.
     */
    public void synchronizeUserData(OnDataSyncListener listener) {
        FirebaseUser currentUser = getCurrentUser();
        if (currentUser == null) {
            if (listener != null) listener.onComplete(false, "No authenticated user");
            return;
        }

        final String uid = currentUser.getUid();
        final String localFavorites = sanitizeFavoritesJson(FavoritesManager.getFavoritesJson(context));
        final String localHistory = sanitizeHistoryRaw(getLocalHistoryRaw());
        final Set<String> localWatched = WatchedManager.getWatchedUrls(context);
        final String localVideoProgress = sanitizeVideoProgressJson(getLocalVideoProgressJson());
        final String localCompleted = sanitizeCompletedJson(CompletedManager.getCompletedJson(context));
        final String localWatchedHistory = sanitizeWatchedHistoryJson(
            WatchedHistoryManager.getWatchedHistoryJson(context)
        );

        databaseRef.child("users").child(uid).child(APP_DATA_NODE)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        String remoteFavorites = snapshot.child(APP_DATA_FAVORITES).getValue(String.class);
                        String remoteHistory = snapshot.child(APP_DATA_HISTORY).getValue(String.class);
                        String remoteVideoProgress = snapshot.child(APP_DATA_VIDEO_PROGRESS).getValue(String.class);
                        String remoteCompleted = snapshot.child(APP_DATA_COMPLETED).getValue(String.class);
                        String remoteWatchedHistory = snapshot.child(APP_DATA_WATCHED_HISTORY)
                            .getValue(String.class);
                        Set<String> remoteWatched = extractWatchedUrls(snapshot.child(APP_DATA_WATCHED));

                        String mergedFavorites = mergeFavoritesJson(remoteFavorites, localFavorites);
                        String mergedHistory = mergeHistoryRaw(remoteHistory, localHistory);
                        Set<String> mergedWatched = new HashSet<>(remoteWatched);
                        mergedWatched.addAll(localWatched);
                        String mergedVideoProgress = mergeVideoProgressJson(remoteVideoProgress, localVideoProgress);
                        String mergedCompleted = mergeCompletedJson(remoteCompleted, localCompleted);
                        String mergedWatchedHistory = mergeWatchedHistoryJson(
                            remoteWatchedHistory,
                            localWatchedHistory
                        );

                        applyMergedLocalData(
                            mergedFavorites,
                            mergedHistory,
                            mergedWatched,
                            mergedVideoProgress,
                            mergedCompleted,
                            mergedWatchedHistory
                        );
                        pushAppData(uid, mergedFavorites, mergedHistory, mergedWatched, mergedVideoProgress,
                            mergedCompleted, mergedWatchedHistory, listener);
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        Log.w(TAG, "App data sync cancelled: " + error.getMessage());
                        if (listener != null) listener.onComplete(false, error.getMessage());
                    }
                });
    }

    private void scheduleLocalAppDataSync(boolean immediate) {
        FirebaseUser currentUser = getCurrentUser();
        if (currentUser == null) return;

        saveSyncState(true, getLastSuccessfulSyncAt());

        synchronized (syncLock) {
            pendingSyncRequest = true;
            syncHandler.removeCallbacks(syncRunnable);

            long delayMs = immediate ? 0L : CLOUD_SYNC_DEBOUNCE_MS;
            if (!immediate && lastSyncAttemptAt > 0L) {
                long elapsed = System.currentTimeMillis() - lastSyncAttemptAt;
                if (elapsed < CLOUD_SYNC_MIN_INTERVAL_MS) {
                    delayMs = Math.max(delayMs, CLOUD_SYNC_MIN_INTERVAL_MS - elapsed);
                }
            }
            syncHandler.postDelayed(syncRunnable, delayMs);
        }
    }

    private void executePendingLocalSync() {
        FirebaseUser currentUser = getCurrentUser();
        if (currentUser == null) return;

        synchronized (syncLock) {
            if (syncInFlight) {
                syncHandler.postDelayed(syncRunnable, CLOUD_SYNC_DEBOUNCE_MS);
                return;
            }
            syncInFlight = true;
            pendingSyncRequest = false;
            lastSyncAttemptAt = System.currentTimeMillis();
        }

        String favoritesJson = sanitizeFavoritesJson(FavoritesManager.getFavoritesJson(context));
        String historyRaw = sanitizeHistoryRaw(getLocalHistoryRaw());
        Set<String> watchedUrls = WatchedManager.getWatchedUrls(context);
        String videoProgressJson = sanitizeVideoProgressJson(getLocalVideoProgressJson());
        String completedJson = sanitizeCompletedJson(CompletedManager.getCompletedJson(context));
        String watchedHistoryJson = sanitizeWatchedHistoryJson(
            WatchedHistoryManager.getWatchedHistoryJson(context)
        );

        pushAppData(currentUser.getUid(), favoritesJson, historyRaw, watchedUrls, videoProgressJson,
            completedJson, watchedHistoryJson, (success, message) -> {
                    boolean shouldRunAgain;
                    synchronized (syncLock) {
                        syncInFlight = false;
                        shouldRunAgain = pendingSyncRequest;
                    }

                    if (shouldRunAgain) {
                        scheduleLocalAppDataSync(false);
                        return;
                    }

                    if (!success) {
                        syncHandler.postDelayed(() -> scheduleLocalAppDataSync(true), CLOUD_SYNC_RETRY_DELAY_MS);
                    }
                });
    }

    private void pushAppData(String uid,
                             String favoritesJson,
                             String historyRaw,
                             Set<String> watchedUrls,
                             String videoProgressJson,
                             String completedJson,
                             String watchedHistoryJson,
                             OnDataSyncListener listener) {
        Map<String, Object> payload = new HashMap<>();
        payload.put(APP_DATA_FAVORITES, favoritesJson != null ? favoritesJson : "[]");
        payload.put(APP_DATA_HISTORY, historyRaw != null ? historyRaw : "");
        payload.put(APP_DATA_WATCHED, new ArrayList<>(watchedUrls != null ? watchedUrls : new HashSet<>()));
        payload.put(APP_DATA_VIDEO_PROGRESS, videoProgressJson != null ? videoProgressJson : "{}");
        payload.put(APP_DATA_COMPLETED, completedJson != null ? completedJson : "[]");
        payload.put(APP_DATA_WATCHED_HISTORY, watchedHistoryJson != null ? watchedHistoryJson : "[]");
        payload.put(APP_DATA_UPDATED_AT, ServerValue.TIMESTAMP);

        databaseRef.child("users").child(uid).child(APP_DATA_NODE)
                .updateChildren(payload)
                .addOnSuccessListener(unused -> {
                    Log.d(TAG, "App data synced to cloud: " + uid);
                    saveSyncState(false, System.currentTimeMillis());
                    if (listener != null) listener.onComplete(true, "");
                })
                .addOnFailureListener(e -> {
                    Log.w(TAG, "App data sync failed: " + e.getMessage());
                    saveSyncState(true, getLastSuccessfulSyncAt());
                    if (listener != null) listener.onComplete(false, e.getMessage());
                });
    }

    private void applyMergedLocalData(String favoritesJson,
                                      String historyRaw,
                                      Set<String> watchedUrls,
                                      String videoProgressJson,
                                      String completedJson,
                                      String watchedHistoryJson) {
        FavoritesManager.replaceFavoritesFromJson(context, favoritesJson);

        context.getSharedPreferences(PREFS_HISTORY, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_HISTORY, historyRaw)
                .apply();

        WatchedManager.replaceWatchedUrls(context, watchedUrls);
        applyVideoProgressJson(videoProgressJson);
        CompletedManager.replaceCompletedFromJson(context, completedJson);
        WatchedHistoryManager.replaceWatchedHistoryFromJson(context, watchedHistoryJson);
    }

    public boolean hasPendingAppDataSync() {
        return context.getSharedPreferences(PREFS_SYNC_STATE, Context.MODE_PRIVATE)
                .getBoolean(KEY_PENDING_APP_DATA_SYNC, false);
    }

    public long getLastSuccessfulSyncAt() {
        return context.getSharedPreferences(PREFS_SYNC_STATE, Context.MODE_PRIVATE)
                .getLong(KEY_LAST_SUCCESSFUL_SYNC_AT, 0L);
    }

    private void saveSyncState(boolean pending, long lastSuccessfulAt) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_SYNC_STATE, Context.MODE_PRIVATE);
        SharedPreferences.Editor editor = prefs.edit();
        editor.putBoolean(KEY_PENDING_APP_DATA_SYNC, pending);
        if (lastSuccessfulAt > 0L) {
            editor.putLong(KEY_LAST_SUCCESSFUL_SYNC_AT, lastSuccessfulAt);
        }
        editor.apply();
    }

    private String getLocalHistoryRaw() {
        return context.getSharedPreferences(PREFS_HISTORY, Context.MODE_PRIVATE)
                .getString(KEY_HISTORY, "");
    }

    private String getLocalVideoProgressJson() {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_VIDEO_PROGRESS, Context.MODE_PRIVATE);
        Map<String, ?> all = prefs.getAll();
        LinkedHashMap<String, Long> progress = new LinkedHashMap<>();

        for (Map.Entry<String, ?> entry : all.entrySet()) {
            String key = entry.getKey();
            if (key == null || !key.startsWith(KEY_PROGRESS_MS_PREFIX)) continue;

            String episodeKey = normalizeEpisodeUrl(key.substring(KEY_PROGRESS_MS_PREFIX.length()));
            if (episodeKey.isEmpty()) continue;

            Long millis = parseMillisValue(entry.getValue());
            if (millis == null || millis <= 0L) continue;

            Long existing = progress.get(episodeKey);
            if (existing == null || millis > existing) {
                progress.put(episodeKey, millis);
            }
        }

        return toVideoProgressJson(progress);
    }

    private Long parseMillisValue(Object rawValue) {
        if (rawValue == null) return null;
        try {
            if (rawValue instanceof Long) return (Long) rawValue;
            if (rawValue instanceof Integer) return ((Integer) rawValue).longValue();
            if (rawValue instanceof Float) return (long) Math.round((Float) rawValue);
            if (rawValue instanceof Double) return Math.round((Double) rawValue);
            if (rawValue instanceof String) {
                String value = ((String) rawValue).trim();
                if (value.isEmpty()) return null;
                if (value.contains(".")) return Math.round(Double.parseDouble(value));
                return Long.parseLong(value);
            }
        } catch (Exception ignored) {}
        return null;
    }

    private String sanitizeVideoProgressJson(String json) {
        return toVideoProgressJson(parseVideoProgressMap(json));
    }

    private LinkedHashMap<String, Long> parseVideoProgressMap(String json) {
        LinkedHashMap<String, Long> map = new LinkedHashMap<>();
        if (json == null || json.trim().isEmpty()) return map;

        try {
            JSONObject obj = new JSONObject(json);
            Iterator<String> keys = obj.keys();
            while (keys.hasNext()) {
                String rawKey = keys.next();
                String key = normalizeEpisodeUrl(rawKey);
                if (key.isEmpty()) continue;

                Long millis = parseMillisValue(obj.opt(rawKey));
                if (millis == null || millis <= 0L) continue;

                Long existing = map.get(key);
                if (existing == null || millis > existing) {
                    map.put(key, millis);
                }
            }
        } catch (Exception ignored) {}

        return map;
    }

    private String mergeVideoProgressJson(String remoteJson, String localJson) {
        LinkedHashMap<String, Long> merged = parseVideoProgressMap(remoteJson);
        LinkedHashMap<String, Long> local = parseVideoProgressMap(localJson);

        for (Map.Entry<String, Long> entry : local.entrySet()) {
            String key = entry.getKey();
            Long value = entry.getValue();
            if (key == null || key.isEmpty() || value == null || value <= 0L) continue;

            Long existing = merged.get(key);
            if (existing == null || value > existing) {
                merged.put(key, value);
            }
        }

        return toVideoProgressJson(merged);
    }

    private String toVideoProgressJson(Map<String, Long> progressMap) {
        JSONObject out = new JSONObject();
        if (progressMap == null || progressMap.isEmpty()) return out.toString();

        for (Map.Entry<String, Long> entry : progressMap.entrySet()) {
            String key = normalizeEpisodeUrl(entry.getKey());
            Long value = entry.getValue();
            if (key.isEmpty() || value == null || value <= 0L) continue;
            try {
                out.put(key, value);
            } catch (Exception ignored) {}
        }

        return out.toString();
    }

    private void applyVideoProgressJson(String videoProgressJson) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_VIDEO_PROGRESS, Context.MODE_PRIVATE);
        Map<String, ?> all = prefs.getAll();
        SharedPreferences.Editor editor = prefs.edit();

        for (Map.Entry<String, ?> entry : all.entrySet()) {
            String key = entry.getKey();
            Object value = entry.getValue();
            if (key == null) continue;
            if (key.startsWith(KEY_PROGRESS_MS_PREFIX) || key.startsWith(KEY_PROGRESS_SEC_PREFIX)) {
                editor.remove(key);
                continue;
            }

            boolean urlLikeKey = key.startsWith("http://") || key.startsWith("https://");
            boolean numericValue = value instanceof Number;
            if (urlLikeKey && numericValue) {
                editor.remove(key);
            }
        }

        LinkedHashMap<String, Long> map = parseVideoProgressMap(videoProgressJson);
        for (Map.Entry<String, Long> entry : map.entrySet()) {
            String normalizedUrl = entry.getKey();
            Long millis = entry.getValue();
            if (normalizedUrl == null || normalizedUrl.isEmpty() || millis == null || millis <= 0L) continue;

            editor.putLong(KEY_PROGRESS_MS_PREFIX + normalizedUrl, millis);
            editor.putFloat(KEY_PROGRESS_SEC_PREFIX + normalizedUrl, millis / 1000f);
        }

        editor.apply();
    }

    private String normalizeEpisodeUrl(String detailUrl) {
        if (detailUrl == null) return "";
        try {
            String clean = detailUrl.trim();
            int qIndex = clean.indexOf('?');
            if (qIndex >= 0) clean = clean.substring(0, qIndex);

            int hIndex = clean.indexOf('#');
            if (hIndex >= 0) clean = clean.substring(0, hIndex);

            while (clean.endsWith("/")) {
                clean = clean.substring(0, clean.length() - 1);
            }

            return clean;
        } catch (Exception ignored) {
            return detailUrl;
        }
    }

    private Set<String> extractWatchedUrls(DataSnapshot watchedSnapshot) {
        Set<String> watched = new HashSet<>();
        if (watchedSnapshot == null || !watchedSnapshot.exists()) return watched;

        Object raw = watchedSnapshot.getValue();
        if (raw instanceof List) {
            for (Object item : (List<?>) raw) {
                if (item == null) continue;
                String value = item.toString().trim();
                if (!value.isEmpty()) watched.add(value);
            }
            return watched;
        }

        if (raw instanceof Map) {
            Map<?, ?> map = (Map<?, ?>) raw;
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (entry.getValue() instanceof Boolean) {
                    if (Boolean.TRUE.equals(entry.getValue()) && entry.getKey() != null) {
                        watched.add(entry.getKey().toString());
                    }
                } else if (entry.getValue() != null) {
                    String value = entry.getValue().toString().trim();
                    if (!value.isEmpty()) watched.add(value);
                }
            }
            return watched;
        }

        for (DataSnapshot child : watchedSnapshot.getChildren()) {
            String value = child.getValue(String.class);
            if (value != null && !value.trim().isEmpty()) {
                watched.add(value.trim());
                continue;
            }

            Boolean bool = child.getValue(Boolean.class);
            if (Boolean.TRUE.equals(bool) && child.getKey() != null) {
                watched.add(child.getKey());
            }
        }

        return watched;
    }

    private String sanitizeFavoritesJson(String json) {
        if (json == null || json.trim().isEmpty()) return "[]";
        try {
            JSONArray arr = new JSONArray(json);
            return arr.toString();
        } catch (Exception ignored) {
            return "[]";
        }
    }

    private String mergeFavoritesJson(String remoteJson, String localJson) {
        LinkedHashMap<String, JSONObject> merged = new LinkedHashMap<>();
        appendFavorites(merged, sanitizeFavoritesJson(remoteJson));
        appendFavorites(merged, sanitizeFavoritesJson(localJson));

        JSONArray out = new JSONArray();
        for (JSONObject obj : merged.values()) {
            out.put(obj);
        }
        return out.toString();
    }

    private void appendFavorites(LinkedHashMap<String, JSONObject> merged, String json) {
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject src = arr.optJSONObject(i);
                if (src == null) continue;

                String detailUrl = src.optString("detailUrl", "").trim();
                if (detailUrl.isEmpty()) continue;

                JSONObject normalized = new JSONObject();
                normalized.put("titulo", src.optString("titulo", ""));
                normalized.put("imagenUrl", src.optString("imagenUrl", ""));
                normalized.put("detailUrl", detailUrl);
                normalized.put("episodio", src.optString("episodio", ""));
                normalized.put("sinopsis", src.optString("sinopsis", ""));

                if (merged.containsKey(detailUrl)) {
                    merged.remove(detailUrl);
                }
                merged.put(detailUrl, normalized);
            }
        } catch (Exception ignored) {}
    }

    private String sanitizeCompletedJson(String json) {
        if (json == null || json.trim().isEmpty()) return "[]";
        try {
            JSONArray arr = new JSONArray(json);
            return arr.toString();
        } catch (Exception ignored) {
            return "[]";
        }
    }

    private String mergeCompletedJson(String remoteJson, String localJson) {
        LinkedHashMap<String, JSONObject> merged = new LinkedHashMap<>();
        appendCompleted(merged, sanitizeCompletedJson(remoteJson));
        appendCompleted(merged, sanitizeCompletedJson(localJson));

        JSONArray out = new JSONArray();
        for (JSONObject obj : merged.values()) {
            out.put(obj);
        }
        return out.toString();
    }

    private void appendCompleted(LinkedHashMap<String, JSONObject> merged, String json) {
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject src = arr.optJSONObject(i);
                if (src == null) continue;

                String detailUrl = src.optString("detailUrl", "").trim();
                if (detailUrl.isEmpty()) continue;

                String key = getHistoryKey(detailUrl);
                if (key == null || key.isEmpty()) key = detailUrl;

                JSONObject normalized = new JSONObject();
                normalized.put("titulo", src.optString("titulo", ""));
                normalized.put("imagenUrl", src.optString("imagenUrl", ""));
                normalized.put("detailUrl", key);
                normalized.put("episodio", src.optString("episodio", ""));

                if (merged.containsKey(key)) {
                    merged.remove(key);
                }
                merged.put(key, normalized);
            }
        } catch (Exception ignored) {}
    }

    private String sanitizeWatchedHistoryJson(String json) {
        if (json == null || json.trim().isEmpty()) return "[]";
        try {
            JSONArray arr = new JSONArray(json);
            return arr.toString();
        } catch (Exception ignored) {
            return "[]";
        }
    }

    private String mergeWatchedHistoryJson(String remoteJson, String localJson) {
        LinkedHashMap<String, JSONObject> merged = new LinkedHashMap<>();
        appendWatchedHistory(merged, sanitizeWatchedHistoryJson(remoteJson));
        appendWatchedHistory(merged, sanitizeWatchedHistoryJson(localJson));

        JSONArray out = new JSONArray();
        for (JSONObject obj : merged.values()) {
            out.put(obj);
        }
        return out.toString();
    }

    private void appendWatchedHistory(LinkedHashMap<String, JSONObject> merged, String json) {
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject src = arr.optJSONObject(i);
                if (src == null) continue;

                String detailUrl = src.optString("detailUrl", "").trim();
                if (detailUrl.isEmpty()) continue;

                String key = WatchedManager.cleanUrl(detailUrl);
                if (key.isEmpty()) key = detailUrl;

                long watchedAt = src.optLong("watchedAt", 0L);

                JSONObject existing = merged.get(key);
                if (existing != null) {
                    long existingAt = existing.optLong("watchedAt", 0L);
                    if (watchedAt <= existingAt) {
                        continue;
                    }
                    merged.remove(key);
                }

                JSONObject normalized = new JSONObject();
                normalized.put("titulo", src.optString("titulo", ""));
                normalized.put("episodio", src.optString("episodio", ""));
                normalized.put("imagenUrl", src.optString("imagenUrl", ""));
                normalized.put("detailUrl", key);
                normalized.put("fuente", src.optString("fuente", ""));
                normalized.put("progressMs", src.optLong("progressMs", 0L));
                normalized.put("watchedAt", watchedAt);

                merged.put(key, normalized);
            }
        } catch (Exception ignored) {}
    }

    private String sanitizeHistoryRaw(String raw) {
        LinkedHashMap<String, HistoryEntry> map = new LinkedHashMap<>();
        appendHistoryEntries(map, parseHistoryEntries(raw));
        trimHistoryMap(map);
        return serializeHistory(map.values());
    }

    private String mergeHistoryRaw(String remoteRaw, String localRaw) {
        LinkedHashMap<String, HistoryEntry> map = new LinkedHashMap<>();
        appendHistoryEntries(map, parseHistoryEntries(remoteRaw));
        appendHistoryEntries(map, parseHistoryEntries(localRaw));
        trimHistoryMap(map);
        return serializeHistory(map.values());
    }

    private List<HistoryEntry> parseHistoryEntries(String raw) {
        List<HistoryEntry> result = new ArrayList<>();
        if (raw == null || raw.trim().isEmpty()) return result;

        String[] entries = raw.split("\\|\\|");
        for (String entry : entries) {
            if (entry == null || entry.trim().isEmpty()) continue;

            String[] parts = entry.split("\\|", 4);
            if (parts.length < 4) continue;

            String detailUrl = parts[3] != null ? parts[3].trim() : "";
            if (detailUrl.isEmpty()) continue;

            HistoryEntry data = new HistoryEntry(
                    parts[0] != null ? parts[0] : "",
                    parts[1] != null ? parts[1] : "",
                    parts[2] != null ? parts[2] : "",
                    detailUrl
            );
            result.add(data);
        }

        return result;
    }

    private void appendHistoryEntries(LinkedHashMap<String, HistoryEntry> map, List<HistoryEntry> entries) {
        for (HistoryEntry entry : entries) {
            String key = getHistoryKey(entry.detailUrl);
            if (map.containsKey(key)) {
                map.remove(key);
            }
            map.put(key, entry);
        }
    }

    private void trimHistoryMap(LinkedHashMap<String, HistoryEntry> map) {
        while (map.size() > MAX_HISTORY) {
            String firstKey = map.keySet().iterator().next();
            map.remove(firstKey);
        }
    }

    private String serializeHistory(Collection<HistoryEntry> entries) {
        StringBuilder sb = new StringBuilder();
        int index = 0;
        for (HistoryEntry entry : entries) {
            if (index++ > 0) sb.append("||");
            sb.append(cleanHistoryValue(entry.title)).append("|")
                    .append(cleanHistoryValue(entry.episode)).append("|")
                    .append(cleanHistoryValue(entry.imageUrl)).append("|")
                    .append(cleanHistoryValue(entry.detailUrl));
        }
        return sb.toString();
    }

    private String cleanHistoryValue(String value) {
        if (value == null) return "";
        return value.replace("|", " ").trim();
    }

    private String getHistoryKey(String detailUrl) {
        if (detailUrl == null || detailUrl.trim().isEmpty()) return "";
        try {
            String clean = detailUrl.trim();
            int qIndex = clean.indexOf('?');
            if (qIndex >= 0) clean = clean.substring(0, qIndex);
            int hIndex = clean.indexOf('#');
            if (hIndex >= 0) clean = clean.substring(0, hIndex);

            String trimmed = clean.endsWith("/")
                    ? clean.substring(0, clean.length() - 1)
                    : clean;

            String withoutEpisode = trimmed.replaceFirst("(?i)-(?:capitulo|episodio|ep)-\\d+$", "");
            if (!withoutEpisode.equals(trimmed)) {
                if (!withoutEpisode.endsWith("/")) withoutEpisode += "/";
                return withoutEpisode;
            }

            int lastSlash = trimmed.lastIndexOf('/');
            if (lastSlash > 0 && trimmed.substring(lastSlash + 1).matches("\\d+")) {
                return trimmed.substring(0, lastSlash + 1);
            }

            return clean.endsWith("/") ? clean : clean + "/";
        } catch (Exception ignored) {
            return detailUrl;
        }
    }

    private static class HistoryEntry {
        final String title;
        final String episode;
        final String imageUrl;
        final String detailUrl;

        HistoryEntry(String title, String episode, String imageUrl, String detailUrl) {
            this.title = title;
            this.episode = episode;
            this.imageUrl = imageUrl;
            this.detailUrl = detailUrl;
        }
    }
    
    /**
     * Callback for authentication operations
     */
    public interface OnAuthCompleteListener {
        void onSuccess(User user);
        void onError(String error);
    }
    
    /**
     * Callback for database operations
     */
    public interface OnDbOperationListener {
        void onSuccess(boolean success);
    }

    /** Callback for app-data sync operations. */
    public interface OnDataSyncListener {
        void onComplete(boolean success, String message);
    }
}
