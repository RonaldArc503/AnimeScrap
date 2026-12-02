package com.example.anime.manga.managers;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.example.anime.auth.LocalAccountData;
import com.example.anime.manga.models.MangaFavorite;
import com.example.anime.utils.GsonInstance;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Gestor unificado para favoritos de manga con persistencia local en SharedPreferences
 * y sincronización bidireccional en la nube con Cloud Firestore.
 */
public class MangaFavoritesManager {

    private static final String TAG = "MangaFavoritesManager";
    private static final String PREFS_NAME = "manga_favorites_prefs";
    private static final String KEY_FAVORITES_LIST = "favorites_list";
    private static final String FIRESTORE_COLLECTION = "manga_favorites";
    private static final long CLOUD_FETCH_TTL_MS = 15 * 60 * 1000L; // 15 minutos
    private static final String KEY_LAST_FAV_SYNC_PREFIX = "last_fav_sync_";

    private static volatile MangaFavoritesManager instance;

    private final SharedPreferences prefs;
    private final Gson gson;
    private final Map<String, MangaFavorite> memoryCache = new LinkedHashMap<>();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final List<Runnable> pendingSyncCallbacks = new ArrayList<>();
    private boolean syncInFlight = false;
    private long lastFullCloudFetchAtMs = 0L;
    private String lastSyncedUid = null;

    private MangaFavoritesManager(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        this.gson = GsonInstance.getInstance();
        loadLocalCache();
    }

    public static MangaFavoritesManager getInstance(Context context) {
        if (instance == null) {
            synchronized (MangaFavoritesManager.class) {
                if (instance == null) {
                    instance = new MangaFavoritesManager(context);
                }
            }
        }
        return instance;
    }

    public synchronized void clearLocalAccountData() {
        memoryCache.clear();
        pendingSyncCallbacks.clear();
        syncInFlight = false;
        lastFullCloudFetchAtMs = 0L;
        lastSyncedUid = null;
        prefs.edit().clear().apply();
    }

    private synchronized void loadLocalCache() {
        memoryCache.clear();
        String json = prefs.getString(KEY_FAVORITES_LIST, null);
        if (json != null && !json.trim().isEmpty()) {
            try {
                MangaFavorite[] array = gson.fromJson(json, MangaFavorite[].class);
                if (array != null) {
                    for (MangaFavorite item : array) {
                        if (item != null && item.getMangaId() != null && !item.getMangaId().isEmpty()) {
                            memoryCache.put(item.getMangaId(), item);
                        }
                    }
                }
            } catch (Exception e) {
                try {
                    Type listType = new TypeToken<List<MangaFavorite>>() {}.getType();
                    List<MangaFavorite> list = gson.fromJson(json, listType);
                    if (list != null) {
                        for (MangaFavorite item : list) {
                            if (item != null && item.getMangaId() != null && !item.getMangaId().isEmpty()) {
                                memoryCache.put(item.getMangaId(), item);
                            }
                        }
                    }
                } catch (Exception ex) {
                    Log.w(TAG, "Error deserializando favoritos locales", ex);
                }
            }
        }
    }

    private synchronized void persistLocalCache() {
        try {
            List<MangaFavorite> list = new ArrayList<>(memoryCache.values());
            String json = gson.toJson(list);
            prefs.edit().putString(KEY_FAVORITES_LIST, json).apply();
        } catch (Exception e) {
            Log.e(TAG, "Error guardando favoritos locales", e);
        }
    }

    /**
     * Comprueba si un manga está en favoritos
     */
    public synchronized boolean isFavorite(String mangaId) {
        if (mangaId == null || mangaId.isEmpty()) return false;
        return memoryCache.containsKey(mangaId);
    }

    /**
     * Agrega un manga a favoritos (Local + Cloud Firestore)
     */
    public synchronized void addFavorite(MangaFavorite favorite) {
        if (favorite == null || favorite.getMangaId() == null || favorite.getMangaId().isEmpty()) return;

        favorite.setAddedAt(System.currentTimeMillis());
        memoryCache.put(favorite.getMangaId(), favorite);
        persistLocalCache();

        syncAddFavoriteToCloud(favorite);
    }

    /**
     * Quita un manga de favoritos (Local + Cloud Firestore)
     */
    public synchronized void removeFavorite(String mangaId) {
        if (mangaId == null || mangaId.isEmpty()) return;

        memoryCache.remove(mangaId);
        persistLocalCache();

        syncRemoveFavoriteFromCloud(mangaId);
    }

    /**
     * Devuelve la lista completa de mangas favoritos
     */
    public synchronized List<MangaFavorite> getAllFavorites() {
        return new ArrayList<>(memoryCache.values());
    }

    public synchronized int getFavoritesCount() {
        return memoryCache.size();
    }

    // ─── Sincronización con Cloud Firestore ───

    private void syncAddFavoriteToCloud(MangaFavorite favorite) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return;

        try {
            FirebaseFirestore.getInstance()
                    .collection("users").document(user.getUid())
                    .collection(FIRESTORE_COLLECTION).document(favorite.getMangaId())
                    .set(favorite, SetOptions.merge())
                    .addOnSuccessListener(aVoid -> Log.d(TAG, "Manga favorito sincronizado en Firestore: " + favorite.getTitle()))
                    .addOnFailureListener(e -> Log.w(TAG, "Error sincronizando manga favorito en Firestore", e));
        } catch (Exception e) {
            Log.w(TAG, "Error de Firebase al agregar favorito", e);
        }
    }

    private void syncRemoveFavoriteFromCloud(String mangaId) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return;

        try {
            FirebaseFirestore.getInstance()
                    .collection("users").document(user.getUid())
                    .collection(FIRESTORE_COLLECTION).document(mangaId)
                    .delete()
                    .addOnSuccessListener(aVoid -> Log.d(TAG, "Manga favorito eliminado de Firestore: " + mangaId))
                    .addOnFailureListener(e -> Log.w(TAG, "Error eliminando manga favorito en Firestore", e));
        } catch (Exception e) {
            Log.w(TAG, "Error de Firebase al eliminar favorito", e);
        }
    }

    /**
     * Sincroniza incrementalmente los favoritos desde Cloud Firestore con TTL y Mutex.
     */
    public void syncFromFirestore(Runnable onComplete) {
        long session = LocalAccountData.generation();
        String uid = LocalAccountData.currentUid();
        if (uid == null) {
            if (onComplete != null) mainHandler.post(onComplete);
            return;
        }

        long now = System.currentTimeMillis();

        synchronized (this) {
            if (uid.equals(lastSyncedUid) && !syncInFlight && (now - lastFullCloudFetchAtMs) < CLOUD_FETCH_TTL_MS) {
                if (onComplete != null) mainHandler.post(onComplete);
                return;
            }
            if (onComplete != null) {
                pendingSyncCallbacks.add(onComplete);
            }
            if (syncInFlight) {
                return;
            }
            syncInFlight = true;
            lastSyncedUid = uid;
        }

        try {
            final String syncKey = KEY_LAST_FAV_SYNC_PREFIX + uid;
            long lastSync = prefs.getLong(syncKey, 0L);

            com.google.firebase.firestore.Query query = FirebaseFirestore.getInstance()
                    .collection("users").document(uid)
                    .collection(FIRESTORE_COLLECTION);
            if (lastSync > 0L && !memoryCache.isEmpty()) {
                query = query.whereGreaterThan("addedAt", lastSync);
            }

            query.get()
                    .addOnSuccessListener(querySnapshot -> {
                        if (!LocalAccountData.isCurrent(session)) return;
                        long maxAddedAt = lastSync;
                        if (querySnapshot != null && !querySnapshot.isEmpty()) {
                            synchronized (MangaFavoritesManager.this) {
                                boolean modified = false;
                                for (DocumentSnapshot doc : querySnapshot.getDocuments()) {
                                    MangaFavorite cloudFav = doc.toObject(MangaFavorite.class);
                                    if (cloudFav != null && cloudFav.getMangaId() != null && !cloudFav.getMangaId().isEmpty()) {
                                        if (cloudFav.getAddedAt() > maxAddedAt) {
                                            maxAddedAt = cloudFav.getAddedAt();
                                        }
                                        if (!memoryCache.containsKey(cloudFav.getMangaId())) {
                                            memoryCache.put(cloudFav.getMangaId(), cloudFav);
                                            modified = true;
                                        }
                                    }
                                }
                                if (modified) {
                                    persistLocalCache();
                                }
                            }
                        }
                        prefs.edit().putLong(syncKey, Math.max(maxAddedAt, System.currentTimeMillis() - 5000L)).apply();
                        finishCloudSync(session, true);
                    })
                    .addOnFailureListener(e -> {
                        Log.w(TAG, "Error al sincronizar favoritos desde Firestore", e);
                        finishCloudSync(session, false);
                    });
        } catch (Exception e) {
            Log.w(TAG, "Fallo al consultar Firestore para favoritos", e);
            finishCloudSync(session, false);
        }
    }

    private void finishCloudSync(long session, boolean success) {
        List<Runnable> callbacks;
        synchronized (this) {
            if (!LocalAccountData.isCurrent(session)) return;
            syncInFlight = false;
            if (success) {
                lastFullCloudFetchAtMs = System.currentTimeMillis();
            }
            callbacks = new ArrayList<>(pendingSyncCallbacks);
            pendingSyncCallbacks.clear();
        }
        for (Runnable cb : callbacks) {
            if (cb != null) mainHandler.post(() -> {
                if (LocalAccountData.isCurrent(session)) cb.run();
            });
        }
    }
}
