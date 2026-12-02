package com.example.anime.manga.managers;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.example.anime.auth.LocalAccountData;
import com.example.anime.manga.models.MangaProgress;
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
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Gestor centralizado del progreso de lectura de mangas y preferencias del lector.
 * Mantiene la lista de mangas en curso (para el bloque "Continuar leyendo"),
 * el registro de la página exacta y los capítulos completados, con soporte
 * para persistencia local en SharedPreferences y sincronización en la nube con Cloud Firestore.
 */
public class MangaProgressManager {

    private static final String TAG = "MangaProgressManager";
    private static final String PREFS_NAME = "manga_progress_prefs";
    private static final String KEY_PROGRESS_LIST = "progress_list";
    private static final String KEY_READER_MODE = "reader_mode";
    private static final String PREF_READ_CHAPTERS_PREFIX = "read_chapters_";
    private static final int MAX_PROGRESS_ITEMS = 40;

    private static final String FIRESTORE_PROGRESS_COLLECTION = "manga_continue_reading";
    private static final String FIRESTORE_READ_CHAPTERS_COLLECTION = "manga_read_chapters";
    private static final long CLOUD_PROGRESS_SYNC_INTERVAL_MS = 180_000L; // 3 minutos
    private static final long CLOUD_FETCH_TTL_MS = 15 * 60 * 1000L; // 15 minutos
    private static final String KEY_LAST_CONTINUE_SYNC_PREFIX = "last_continue_sync_";
    private static final String KEY_LAST_READ_SYNC_PREFIX = "last_read_sync_";

    public static final int MODE_VERTICAL = 0;   // Cascada / Webtoon
    public static final int MODE_HORIZONTAL = 1; // Paginado

    private static volatile MangaProgressManager instance;

    private final SharedPreferences prefs;
    private final Gson gson;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Map<String, MangaProgress> memoryCache = new LinkedHashMap<>();
    private final Map<String, Set<String>> readChaptersCache = new HashMap<>();
    private final Map<String, Long> lastCloudProgressSyncAtMs = new HashMap<>();
    private final Map<String, String> lastCloudProgressChapterId = new HashMap<>();
    private final List<Runnable> pendingSyncCallbacks = new ArrayList<>();
    private boolean syncInFlight = false;
    private long lastFullCloudFetchAtMs = 0L;
    private String lastSyncedUid = null;

    private MangaProgressManager(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        this.gson = GsonInstance.getInstance();
        loadLocalCache();
    }

    public static MangaProgressManager getInstance(Context context) {
        if (instance == null) {
            synchronized (MangaProgressManager.class) {
                if (instance == null) {
                    instance = new MangaProgressManager(context);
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
        readChaptersCache.clear();
        lastCloudProgressSyncAtMs.clear();
        lastCloudProgressChapterId.clear();
        SharedPreferences.Editor edit = prefs.edit().remove(KEY_PROGRESS_LIST);
        for (String key : prefs.getAll().keySet()) {
            if (key.startsWith(PREF_READ_CHAPTERS_PREFIX) || key.startsWith(KEY_LAST_CONTINUE_SYNC_PREFIX)
                    || key.startsWith(KEY_LAST_READ_SYNC_PREFIX)) edit.remove(key);
        }
        edit.apply();
    }

    private synchronized void loadLocalCache() {
        memoryCache.clear();
        String json = prefs.getString(KEY_PROGRESS_LIST, null);
        if (json != null && !json.trim().isEmpty()) {
            try {
                // Deserialización directa por Array (100% inmune a optimizaciones de R8 sobre TypeToken)
                MangaProgress[] array = gson.fromJson(json, MangaProgress[].class);
                if (array != null) {
                    for (MangaProgress item : array) {
                        if (item != null && item.getMangaId() != null && !item.getMangaId().isEmpty()) {
                            memoryCache.put(item.getMangaId(), item);
                        }
                    }
                }
            } catch (Exception e) {
                Log.w(TAG, "Fallback parsing manga progress", e);
                try {
                    Type listType = new TypeToken<List<MangaProgress>>() {}.getType();
                    List<MangaProgress> list = gson.fromJson(json, listType);
                    if (list != null) {
                        for (MangaProgress item : list) {
                            if (item != null && item.getMangaId() != null && !item.getMangaId().isEmpty()) {
                                memoryCache.put(item.getMangaId(), item);
                            }
                        }
                    }
                } catch (Exception ex) {
                    Log.e(TAG, "Error deserializando progreso de manga", ex);
                }
            }
        }
    }

    private synchronized void persistLocalCache() {
        final List<MangaProgress> snapshot = new ArrayList<>(memoryCache.values());
        long session = LocalAccountData.generation();
        com.example.anime.AnimeApp.APP_IO.execute(() -> {
            try {
                String json = gson.toJson(snapshot);
                synchronized (MangaProgressManager.this) {
                    if (!LocalAccountData.isCurrent(session)) return;
                    prefs.edit().putString(KEY_PROGRESS_LIST, json).apply();
                }
            } catch (Exception e) {
                Log.e(TAG, "Error guardando progreso local", e);
            }
        });
    }

    /**
     * Guarda o actualiza el progreso de lectura de un manga (Local + Cloud Firestore con throttle).
     */
    public synchronized void saveProgress(MangaProgress progress) {
        saveProgress(progress, false);
    }

    /**
     * Guarda o actualiza el progreso de lectura de un manga.
     * @param forceCloudSync true al pausar/salir del lector o cambiar de capítulo; false al pasar página.
     */
    public synchronized void saveProgress(MangaProgress progress, boolean forceCloudSync) {
        if (progress == null || progress.getMangaId() == null || progress.getMangaId().isEmpty()) return;

        String mangaId = progress.getMangaId();
        MangaProgress existing = memoryCache.get(mangaId);
        if (existing != null) {
            if ((progress.getCoverUrl() == null || progress.getCoverUrl().isEmpty())
                    && existing.getCoverUrl() != null && !existing.getCoverUrl().isEmpty()) {
                progress.setCoverUrl(existing.getCoverUrl());
            }
            if ((progress.getMangaTitle() == null || progress.getMangaTitle().equals("Manga") || progress.getMangaTitle().isEmpty())
                    && existing.getMangaTitle() != null && !existing.getMangaTitle().isEmpty()) {
                progress.setMangaTitle(existing.getMangaTitle());
            }
            memoryCache.remove(mangaId);
        }

        long now = System.currentTimeMillis();
        progress.setLastReadTimestamp(now);

        // Colocar al frente como el más reciente
        Map<String, MangaProgress> updated = new LinkedHashMap<>();
        updated.put(mangaId, progress);
        for (Map.Entry<String, MangaProgress> entry : memoryCache.entrySet()) {
            if (updated.size() >= MAX_PROGRESS_ITEMS) break;
            updated.put(entry.getKey(), entry.getValue());
        }
        memoryCache.clear();
        memoryCache.putAll(updated);

        persistLocalCache();

        // Si se llegó a la última página o más del 80%, marcar capítulo como leído
        if (progress.getTotalPages() > 0 && (progress.getCurrentPage() >= progress.getTotalPages()
                || (progress.getTotalPages() > 3 && progress.getCurrentPage() >= (progress.getTotalPages() - 1)))) {
            markChapterRead(mangaId, progress.getChapterId(), progress.getChapterNumber());
        }

        // Sincronizar en Firestore solo cuando corresponde (evita 1 escritura por página)
        if (forceCloudSync || shouldSyncProgressToCloud(mangaId, progress.getChapterId(), now)) {
            lastCloudProgressSyncAtMs.put(mangaId, now);
            if (progress.getChapterId() != null) {
                lastCloudProgressChapterId.put(mangaId, progress.getChapterId());
            }
            syncProgressToCloud(progress);
        }
    }

    private boolean shouldSyncProgressToCloud(String mangaId, String chapterId, long now) {
        Long lastSyncAt = lastCloudProgressSyncAtMs.get(mangaId);
        String lastChapterId = lastCloudProgressChapterId.get(mangaId);
        if (lastSyncAt == null) return true;
        if (chapterId != null && !chapterId.equals(lastChapterId)) return true;
        return (now - lastSyncAt) >= CLOUD_PROGRESS_SYNC_INTERVAL_MS;
    }

    /**
     * Obtiene el progreso de un manga específico
     */
    public synchronized MangaProgress getProgress(String mangaId) {
        if (mangaId == null) return null;
        return memoryCache.get(mangaId);
    }

    /**
     * Obtiene todos los progresos recientes ordenados por fecha
     */
    public synchronized List<MangaProgress> getAllProgress() {
        return new ArrayList<>(memoryCache.values());
    }

    /**
     * Elimina el registro de un manga (Local + Cloud)
     */
    public synchronized void removeProgress(String mangaId) {
        if (mangaId == null) return;
        lastCloudProgressSyncAtMs.remove(mangaId);
        lastCloudProgressChapterId.remove(mangaId);
        if (memoryCache.remove(mangaId) != null) {
            persistLocalCache();
        }

        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user != null) {
            try {
                FirebaseFirestore.getInstance()
                        .collection("users").document(user.getUid())
                        .collection(FIRESTORE_PROGRESS_COLLECTION).document(mangaId)
                        .delete();
            } catch (Exception ignored) {}
        }
    }

    /**
     * Registra un capítulo como leído (Local + Cloud Firestore, idempotente)
     */
    public synchronized void markChapterRead(String mangaId, String chapterId, String chapterNumber) {
        if (mangaId == null || chapterId == null || chapterId.isEmpty()) return;

        Set<String> set = readChaptersCache.get(mangaId);
        if (set == null) {
            String key = PREF_READ_CHAPTERS_PREFIX + mangaId;
            set = new HashSet<>(prefs.getStringSet(key, new HashSet<>()));
            readChaptersCache.put(mangaId, set);
        }
        // Idempotencia: si ya estaba marcado como leído localmente, no reescribir en disco ni en Firestore
        if (!set.add(chapterId)) {
            return;
        }

        String key = PREF_READ_CHAPTERS_PREFIX + mangaId;
        prefs.edit().putStringSet(key, new HashSet<>(set)).apply();

        // Sincronizar en Firestore
        syncReadChapterToCloud(mangaId, chapterId, chapterNumber);
    }

    public synchronized void markChapterRead(String mangaId, String chapterId) {
        markChapterRead(mangaId, chapterId, "");
    }

    /**
     * Verifica si un capítulo ya fue leído
     */
    public synchronized boolean isChapterRead(String mangaId, String chapterId) {
        if (mangaId == null || chapterId == null) return false;
        Set<String> set = readChaptersCache.get(mangaId);
        if (set == null) {
            String key = PREF_READ_CHAPTERS_PREFIX + mangaId;
            set = new HashSet<>(prefs.getStringSet(key, Collections.emptySet()));
            readChaptersCache.put(mangaId, set);
        }
        return set.contains(chapterId);
    }

    /**
     * Obtiene el número total de capítulos leídos de un manga
     */
    public synchronized int getReadChaptersCount(String mangaId) {
        if (mangaId == null) return 0;
        Set<String> set = readChaptersCache.get(mangaId);
        if (set == null) {
            String key = PREF_READ_CHAPTERS_PREFIX + mangaId;
            set = new HashSet<>(prefs.getStringSet(key, Collections.emptySet()));
            readChaptersCache.put(mangaId, set);
        }
        return set.size();
    }

    // ─── Sincronización en la Nube (Cloud Firestore) ───

    private void syncProgressToCloud(MangaProgress progress) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return;

        try {
            FirebaseFirestore.getInstance()
                    .collection("users").document(user.getUid())
                    .collection(FIRESTORE_PROGRESS_COLLECTION).document(progress.getMangaId())
                    .set(progress, SetOptions.merge())
                    .addOnFailureListener(e -> Log.w(TAG, "Error subiendo progreso de manga a Firestore", e));
        } catch (Exception e) {
            Log.w(TAG, "Fallo al conectar con Firestore", e);
        }
    }

    private void syncReadChapterToCloud(String mangaId, String chapterId, String chapterNumber) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return;

        try {
            Map<String, Object> data = new HashMap<>();
            data.put("mangaId", mangaId);
            data.put("chapterId", chapterId);
            data.put("chapterNumber", chapterNumber != null ? chapterNumber : "");
            data.put("readAt", System.currentTimeMillis());

            FirebaseFirestore.getInstance()
                    .collection("users").document(user.getUid())
                    .collection(FIRESTORE_READ_CHAPTERS_COLLECTION).document(mangaId + "_" + chapterId)
                    .set(data, SetOptions.merge())
                    .addOnFailureListener(e -> Log.w(TAG, "Error subiendo capítulo leído a Firestore", e));
        } catch (Exception e) {
            Log.w(TAG, "Fallo al conectar con Firestore", e);
        }
    }

    /**
     * Sincronización incremental desde Cloud Firestore hacia almacenamiento local con TTL y Mutex.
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
            if ( onComplete != null) {
                pendingSyncCallbacks.add(onComplete);
            }
            if (syncInFlight) {
                return;
            }
            syncInFlight = true;
            lastSyncedUid = uid;
        }

        try {
            FirebaseFirestore db = FirebaseFirestore.getInstance();
            final String continueSyncKey = KEY_LAST_CONTINUE_SYNC_PREFIX + uid;
            final String readSyncKey = KEY_LAST_READ_SYNC_PREFIX + uid;
            long lastContinueSync = prefs.getLong(continueSyncKey, 0L);
            long lastReadSync = prefs.getLong(readSyncKey, 0L);

            com.google.firebase.firestore.Query continueQuery = db.collection("users").document(uid)
                    .collection(FIRESTORE_PROGRESS_COLLECTION);
            if (lastContinueSync > 0L && !memoryCache.isEmpty()) {
                continueQuery = continueQuery.whereGreaterThan("lastReadTimestamp", lastContinueSync);
            }

            // 1. Obtener progreso de lectura incremental (manga_continue_reading)
            continueQuery.get()
                    .addOnSuccessListener(querySnapshot -> {
                        if (!LocalAccountData.isCurrent(session)) return;
                        long maxContinueTs = lastContinueSync;
                        if (querySnapshot != null && !querySnapshot.isEmpty()) {
                            synchronized (MangaProgressManager.this) {
                                boolean modified = false;
                                for (DocumentSnapshot doc : querySnapshot.getDocuments()) {
                                    try {
                                        MangaProgress cp = doc.toObject(MangaProgress.class);
                                        if (cp != null && cp.getMangaId() != null && !cp.getMangaId().isEmpty()) {
                                            if (cp.getLastReadTimestamp() > maxContinueTs) {
                                                maxContinueTs = cp.getLastReadTimestamp();
                                            }
                                            MangaProgress lp = memoryCache.get(cp.getMangaId());
                                            if (lp == null || cp.getLastReadTimestamp() > lp.getLastReadTimestamp()) {
                                                memoryCache.put(cp.getMangaId(), cp);
                                                modified = true;
                                            }
                                        }
                                    } catch (Exception ex) {
                                        Log.w(TAG, "Error deserializando progreso desde Firestore", ex);
                                    }
                                }
                                if (modified) {
                                    List<MangaProgress> sorted = new ArrayList<>(memoryCache.values());
                                    Collections.sort(sorted, (a, b) -> Long.compare(b.getLastReadTimestamp(), a.getLastReadTimestamp()));
                                    memoryCache.clear();
                                    for (MangaProgress p : sorted) {
                                        memoryCache.put(p.getMangaId(), p);
                                    }
                                    persistLocalCache();
                                }
                            }
                        }
                        prefs.edit().putLong(continueSyncKey, Math.max(maxContinueTs, System.currentTimeMillis() - 5000L)).apply();

                        // 2. Obtener capítulos leídos de forma incremental (manga_read_chapters)
                        com.google.firebase.firestore.Query readQuery = db.collection("users").document(uid)
                                .collection(FIRESTORE_READ_CHAPTERS_COLLECTION);
                        if (lastReadSync > 0L) {
                            readQuery = readQuery.whereGreaterThan("readAt", lastReadSync);
                        }

                        readQuery.get()
                                .addOnSuccessListener(chSnapshot -> {
                                    if (!LocalAccountData.isCurrent(session)) return;
                                    long maxReadTs = lastReadSync;
                                    if (chSnapshot != null && !chSnapshot.isEmpty()) {
                                        synchronized (MangaProgressManager.this) {
                                            for (DocumentSnapshot doc : chSnapshot.getDocuments()) {
                                                try {
                                                    String mId = doc.getString("mangaId");
                                                    String cId = doc.getString("chapterId");
                                                    Long readAt = doc.getLong("readAt");
                                                    if (readAt != null && readAt > maxReadTs) {
                                                        maxReadTs = readAt;
                                                    }
                                                    if (mId != null && cId != null && !mId.isEmpty() && !cId.isEmpty()) {
                                                        Set<String> set = readChaptersCache.computeIfAbsent(mId, k -> {
                                                            String key = PREF_READ_CHAPTERS_PREFIX + mId;
                                                            return new HashSet<>(prefs.getStringSet(key, new HashSet<>()));
                                                        });
                                                        if (set.add(cId)) {
                                                            String key = PREF_READ_CHAPTERS_PREFIX + mId;
                                                            prefs.edit().putStringSet(key, new HashSet<>(set)).apply();
                                                        }
                                                    }
                                                } catch (Exception ex) {
                                                    Log.w(TAG, "Error procesando capítulo leído de Firestore", ex);
                                                }
                                            }
                                        }
                                    }
                                    prefs.edit().putLong(readSyncKey, Math.max(maxReadTs, System.currentTimeMillis() - 5000L)).apply();
                                    finishCloudSync(session, true);
                                })
                                .addOnFailureListener(e -> finishCloudSync(session, false));
                    })
                    .addOnFailureListener(e -> {
                        Log.w(TAG, "Error consultando manga_continue_reading de Firestore", e);
                        finishCloudSync(session, false);
                    });
        } catch (Exception e) {
            Log.w(TAG, "Error general sincronizando manga progress", e);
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

    /**
     * Preferencia del modo de lectura (Vertical / Paginado)
     */
    public int getReaderMode() {
        return prefs.getInt(KEY_READER_MODE, MODE_VERTICAL);
    }

    public void setReaderMode(int mode) {
        prefs.edit().putInt(KEY_READER_MODE, mode).apply();
    }

    public boolean isRightToLeft(String mangaId) {
        return mangaId != null && prefs.getBoolean("reader_rtl_" + mangaId, false);
    }

    public void setRightToLeft(String mangaId, boolean rightToLeft) {
        if (mangaId != null) {
            prefs.edit().putBoolean("reader_rtl_" + mangaId, rightToLeft).apply();
        }
    }
}
