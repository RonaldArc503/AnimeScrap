package com.example.anime.managers;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import com.example.anime.utils.GsonInstance;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;

/**
 * Gestor del historial de búsquedas recientes del usuario guardado localmente en SharedPreferences.
 */
public class SearchHistoryManager {

    private static final String PREF_NAME = "anime_search_history_prefs";
    private static final String KEY_RECENT_QUERIES = "recent_queries_json";
    private static final int MAX_HISTORY_SIZE = 15;

    private static volatile SearchHistoryManager instance;
    private final SharedPreferences prefs;

    private SearchHistoryManager(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public static SearchHistoryManager getInstance(Context context) {
        if (instance == null) {
            synchronized (SearchHistoryManager.class) {
                if (instance == null) {
                    instance = new SearchHistoryManager(context);
                }
            }
        }
        return instance;
    }

    /**
     * Retorna la lista de búsquedas recientes (ordenadas de más a menos reciente).
     */
    @NonNull
    public synchronized List<String> getHistory() {
        String json = prefs.getString(KEY_RECENT_QUERIES, null);
        if (json == null || json.trim().isEmpty()) {
            return new ArrayList<>();
        }
        try {
            Type listType = new TypeToken<List<String>>() {}.getType();
            List<String> list = GsonInstance.getInstance().fromJson(json, listType);
            return list != null ? list : new ArrayList<>();
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    /**
     * Agrega una consulta al historial. Si ya existía, la mueve al primer lugar.
     */
    public synchronized void addQuery(String query) {
        if (query == null) return;
        String clean = query.trim();
        if (clean.isEmpty()) return;

        List<String> current = getHistory();
        // Evitar duplicados eliminando si ya estaba presente (case insensitive)
        for (int i = 0; i < current.size(); i++) {
            if (current.get(i).equalsIgnoreCase(clean)) {
                current.remove(i);
                break;
            }
        }

        // Agregar al inicio
        current.add(0, clean);

        // Limitar tamaño
        while (current.size() > MAX_HISTORY_SIZE) {
            current.remove(current.size() - 1);
        }

        saveList(current);
    }

    /**
     * Elimina una consulta específica del historial.
     */
    public synchronized void removeQuery(String query) {
        if (query == null) return;
        List<String> current = getHistory();
        boolean removed = false;
        for (int i = 0; i < current.size(); i++) {
            if (current.get(i).equalsIgnoreCase(query.trim())) {
                current.remove(i);
                removed = true;
                break;
            }
        }
        if (removed) {
            saveList(current);
        }
    }

    /**
     * Borra todo el historial de búsquedas.
     */
    public synchronized void clearAll() {
        prefs.edit().remove(KEY_RECENT_QUERIES).apply();
    }

    private void saveList(List<String> list) {
        String json = GsonInstance.getInstance().toJson(list);
        prefs.edit().putString(KEY_RECENT_QUERIES, json).apply();
    }
}
