package com.example.anime.manga.managers;

import android.content.Context;
import android.content.SharedPreferences;

import com.example.anime.manga.models.MangaProgress;
import com.example.anime.utils.GsonInstance;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Gestor centralizado del progreso de lectura de mangas y preferencias del lector.
 * Mantiene la lista de mangas en curso (para el bloque "Continuar leyendo"),
 * el registro de la página exacta y los capítulos completados.
 */
public class MangaProgressManager {

    private static final String PREFS_NAME = "manga_progress_prefs";
    private static final String KEY_PROGRESS_LIST = "progress_list";
    private static final String KEY_READER_MODE = "reader_mode";
    private static final String PREF_READ_CHAPTERS_PREFIX = "read_chapters_";
    private static final int MAX_PROGRESS_ITEMS = 30;

    public static final int MODE_VERTICAL = 0;   // Cascada / Webtoon
    public static final int MODE_HORIZONTAL = 1; // Paginado

    private static volatile MangaProgressManager instance;

    private final SharedPreferences prefs;
    private final Gson gson;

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
     * Guarda o actualiza el progreso de lectura de un manga.
     */
    public synchronized void saveProgress(MangaProgress progress) {
        if (progress == null || progress.getMangaId() == null) return;

        List<MangaProgress> list = getAllProgress();

        // Eliminar existente si ya está en la lista para moverlo a la primera posición
        for (int i = 0; i < list.size(); i++) {
            if (progress.getMangaId().equals(list.get(i).getMangaId())) {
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

        // Marcar capítulo como leído si se llegó a la última página o más del 90%
        if (progress.getCurrentPage() >= progress.getTotalPages() && progress.getTotalPages() > 0) {
            markChapterRead(progress.getMangaId(), progress.getChapterId());
        }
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
     * Elimina el registro de un manga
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
    }

    /**
     * Registra un capítulo como leído
     */
    public synchronized void markChapterRead(String mangaId, String chapterId) {
        if (mangaId == null || chapterId == null) return;
        String key = PREF_READ_CHAPTERS_PREFIX + mangaId;
        Set<String> set = new HashSet<>(prefs.getStringSet(key, new HashSet<>()));
        set.add(chapterId);
        prefs.edit().putStringSet(key, set).apply();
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
     * Preferencia del modo de lectura (Vertical / Paginado)
     */
    public int getReaderMode() {
        return prefs.getInt(KEY_READER_MODE, MODE_VERTICAL);
    }

    public void setReaderMode(int mode) {
        prefs.edit().putInt(KEY_READER_MODE, mode).apply();
    }
}
