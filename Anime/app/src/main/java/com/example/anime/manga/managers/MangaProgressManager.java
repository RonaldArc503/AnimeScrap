package com.example.anime.manga.managers;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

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

    public static final int MODE_VERTICAL = 0;   // Cascada / Webtoon
    public static final int MODE_HORIZONTAL = 1; // Paginado

    private static volatile MangaProgressManager instance;

    private final SharedPreferences prefs;
    private final Gson gson;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private MangaProgressManager(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        this.gson = GsonInstance.getInstance();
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

    /**
     * Guarda o actualiza el progreso de lectura de un manga (Local + Cloud Firestore).
     */
    public synchronized void saveProgress(MangaProgress progress) {
        if (progress == null || progress.getMangaId() == null || progress.getMangaId().isEmpty()) return;

        List<MangaProgress> list = getAllProgress();

        // Eliminar existente si ya está en la lista para moverlo a la primera posición
        for (int i = 0; i < list.size(); i++) {
            MangaProgress existing = list.get(i);
            if (progress.getMangaId().equals(existing.getMangaId())) {
                // Conservar portada o título si el nuevo viene vacío
                if ((progress.getCoverUrl() == null || progress.getCoverUrl().isEmpty())
                        && existing.getCoverUrl() != null && !existing.getCoverUrl().isEmpty()) {
                    progress.setCoverUrl(existing.getCoverUrl());
                }
                if ((progress.getMangaTitle() == null || progress.getMangaTitle().equals("Manga") || progress.getMangaTitle().isEmpty())
                        && existing.getMangaTitle() != null && !existing.getMangaTitle().isEmpty()) {
                    progress.setMangaTitle(existing.getMangaTitle());
                }
                list.remove(i);
                break;
            }
        }

        progress.setLastReadTimestamp(System.currentTimeMillis());
        list.add(0, progress);

        // Limitar tamaño máximo
        if (list.size() > MAX_PROGRESS_ITEMS) {
            list = new ArrayList<>(list.subList(0, MAX_PROGRESS_ITEMS));
        }

        String json = gson.toJson(list);
        prefs.edit().putString(KEY_PROGRESS_LIST, json).apply();

        // Si se llegó a la última página o más del 85%, marcar capítulo como leído
        if (progress.getCurrentPage() >= progress.getTotalPages() && progress.getTotalPages() > 0) {
            markChapterRead(progress.getMangaId(), progress.getChapterId(), progress.getChapterNumber());
        }

        // Sincronizar en Firestore
        syncProgressToCloud(progress);
    }

    /**
     * Obtiene el progreso de un manga específico
     */
    public synchronized MangaProgress getProgress(String mangaId) {
        if (mangaId == null) return null;
        List<MangaProgress> list = getAllProgress();
        for (MangaProgress item : list) {
            if (mangaId.equals(item.getMangaId())) {
                return item;
            }
        }
        return null;
    }

    /**
     * Obtiene todos los progresos recientes ordenados por fecha
     */
    public synchronized List<MangaProgress> getAllProgress() {
        String json = prefs.getString(KEY_PROGRESS_LIST, null);
        if (json == null || json.isEmpty()) {
            return new ArrayList<>();
        }
        try {
            Type listType = new TypeToken<List<MangaProgress>>() {}.getType();
            List<MangaProgress> list = gson.fromJson(json, listType);
            return list != null ? list : new ArrayList<>();
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    /**
     * Elimina el registro de un manga (Local + Cloud)
     */
    public synchronized void removeProgress(String mangaId) {
        if (mangaId == null) return;
        List<MangaProgress> list = getAllProgress();
        boolean removed = false;
        for (int i = 0; i < list.size(); i++) {
            if (mangaId.equals(list.get(i).getMangaId())) {
                list.remove(i);
                removed = true;
                break;
            }
        }
        if (removed) {
            prefs.edit().putString(KEY_PROGRESS_LIST, gson.toJson(list)).apply();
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
     * Registra un capítulo como leído (Local + Cloud Firestore)
     */
    public synchronized void markChapterRead(String mangaId, String chapterId, String chapterNumber) {
        if (mangaId == null || chapterId == null || chapterId.isEmpty()) return;

        String key = PREF_READ_CHAPTERS_PREFIX + mangaId;
        Set<String> set = new HashSet<>(prefs.getStringSet(key, new HashSet<>()));
        set.add(chapterId);
        prefs.edit().putStringSet(key, set).apply();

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
        String key = PREF_READ_CHAPTERS_PREFIX + mangaId;
        Set<String> set = prefs.getStringSet(key, Collections.emptySet());
        return set.contains(chapterId);
    }

    /**
     * Obtiene el número total de capítulos leídos de un manga
     */
    public synchronized int getReadChaptersCount(String mangaId) {
        if (mangaId == null) return 0;
        String key = PREF_READ_CHAPTERS_PREFIX + mangaId;
        Set<String> set = prefs.getStringSet(key, Collections.emptySet());
        return set != null ? set.size() : 0;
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
     * Sincronización bidireccional desde Cloud Firestore hacia almacenamiento local
     */
    public void syncFromFirestore(Runnable onComplete) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            if (onComplete != null) mainHandler.post(onComplete);
            return;
        }

        try {
            FirebaseFirestore db = FirebaseFirestore.getInstance();
            String uid = user.getUid();

            // 1. Obtener progreso de lectura (manga_continue_reading)
            db.collection("users").document(uid)
                    .collection(FIRESTORE_PROGRESS_COLLECTION)
                    .get()
                    .addOnSuccessListener(querySnapshot -> {
                        if (querySnapshot != null && !querySnapshot.isEmpty()) {
                            synchronized (MangaProgressManager.this) {
                                List<MangaProgress> localList = getAllProgress();
                                Map<String, MangaProgress> mergedMap = new HashMap<>();

                                for (MangaProgress lp : localList) {
                                    if (lp.getMangaId() != null) mergedMap.put(lp.getMangaId(), lp);
                                }

                                for (DocumentSnapshot doc : querySnapshot.getDocuments()) {
                                    MangaProgress cp = doc.toObject(MangaProgress.class);
                                    if (cp != null && cp.getMangaId() != null) {
                                        MangaProgress lp = mergedMap.get(cp.getMangaId());
                                        if (lp == null || cp.getLastReadTimestamp() > lp.getLastReadTimestamp()) {
                                            mergedMap.put(cp.getMangaId(), cp);
                                        }
                                    }
                                }

                                List<MangaProgress> finalList = new ArrayList<>(mergedMap.values());
                                Collections.sort(finalList, (a, b) -> Long.compare(b.getLastReadTimestamp(), a.getLastReadTimestamp()));
                                prefs.edit().putString(KEY_PROGRESS_LIST, gson.toJson(finalList)).apply();
                            }
                        }

                        // 2. Obtener capítulos leídos (manga_read_chapters)
                        db.collection("users").document(uid)
                                .collection(FIRESTORE_READ_CHAPTERS_COLLECTION)
                                .get()
                                .addOnSuccessListener(chSnapshot -> {
                                    if (chSnapshot != null && !chSnapshot.isEmpty()) {
                                        synchronized (MangaProgressManager.this) {
                                            for (DocumentSnapshot doc : chSnapshot.getDocuments()) {
                                                String mId = doc.getString("mangaId");
                                                String cId = doc.getString("chapterId");
                                                if (mId != null && cId != null) {
                                                    String key = PREF_READ_CHAPTERS_PREFIX + mId;
                                                    Set<String> set = new HashSet<>(prefs.getStringSet(key, new HashSet<>()));
                                                    set.add(cId);
                                                    prefs.edit().putStringSet(key, set).apply();
                                                }
                                            }
                                        }
                                    }
                                    if (onComplete != null) mainHandler.post(onComplete);
                                })
                                .addOnFailureListener(e -> {
                                    if (onComplete != null) mainHandler.post(onComplete);
                                });
                    })
                    .addOnFailureListener(e -> {
                        Log.w(TAG, "Error consultando manga_continue_reading de Firestore", e);
                        if (onComplete != null) mainHandler.post(onComplete);
                    });
        } catch (Exception e) {
            Log.w(TAG, "Error general sincronizando manga progress", e);
            if (onComplete != null) mainHandler.post(onComplete);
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
}
