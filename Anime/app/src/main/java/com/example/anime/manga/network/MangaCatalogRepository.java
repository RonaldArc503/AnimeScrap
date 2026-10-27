package com.example.anime.manga.network;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import com.example.anime.manga.models.MangaItem;
import com.example.anime.manga.models.dto.MangaDto;
import com.example.anime.utils.GsonInstance;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import okhttp3.Request;
import okhttp3.Response;

/** MangaDex catalog only. Disk cache and in-flight requests belong exclusively to manga. */
public final class MangaCatalogRepository {
    private static volatile MangaCatalogRepository instance;
    private final SharedPreferences cache;
    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, List<RawCallback>> pending = new LinkedHashMap<>();
    private static final long LIST_TTL = 25 * 60 * 1000L;
    private static final long TAG_TTL = 24 * 60 * 60 * 1000L;
    public interface Callback<T> {
        void onSuccess(T data, boolean stale);
        void onError(Exception error);
    }
    private interface RawCallback {
        void success(JsonObject data, boolean stale);
        void error(Exception error);
    }
    private MangaCatalogRepository(Context context) {
        cache = context.getApplicationContext().getSharedPreferences("manga_catalog_v1", Context.MODE_PRIVATE);
    }
    public static MangaCatalogRepository getInstance(Context context) {
        if (instance == null) synchronized (MangaCatalogRepository.class) {
            if (instance == null) instance = new MangaCatalogRepository(context);
        }
        return instance;
    }
    public void genres(boolean force, Callback<List<MangaCatalogData.Genre>> callback) {
        fetch("genres", MangaDexClient.BASE_URL + "/manga/tag", TAG_TTL, force, new RawCallback() {
            public void success(JsonObject json, boolean stale) {
                List<MangaCatalogData.Genre> genres = MangaCatalogData.firstGenres(json.getAsJsonArray("data"));
                if (genres.isEmpty()) { error(new IOException("No hay géneros")); return; }
                main.post(() -> callback.onSuccess(genres, stale));
            }
            public void error(Exception error) { main.post(() -> callback.onError(error)); }
        });
    }
    public void list(String section, String genre, int offset, boolean force, Callback<List<MangaItem>> callback) {
        String key = section + "_" + (genre == null ? "" : genre) + "_" + offset;
        fetch(key, MangaCatalogData.listUrl(section, genre, offset).toString(), LIST_TTL, force, new RawCallback() {
            public void success(JsonObject json, boolean stale) {
                List<MangaItem> items = new ArrayList<>();
                for (com.google.gson.JsonElement element : json.getAsJsonArray("data")) {
                    MangaDto dto = GsonInstance.getInstance().fromJson(element, MangaDto.class);
                    if (dto != null && dto.id != null && dto.attributes != null) {
                        items.add(MangaDexRepository.getInstance().mapToItem(dto));
                    }
                }
                List<MangaItem> unique = MangaCatalogData.unique(items);
                main.post(() -> callback.onSuccess(unique, stale));
            }
            public void error(Exception error) { main.post(() -> callback.onError(error)); }
        });
    }
    private void fetch(String key, String url, long ttl, boolean force, RawCallback callback) {
        synchronized (pending) {
            if (pending.containsKey(key)) { pending.get(key).add(callback); return; }
            List<RawCallback> callbacks = new ArrayList<>(); callbacks.add(callback); pending.put(key, callbacks);
        }
        executor.execute(() -> {
            JsonObject data = null; boolean stale = false; Exception failure = null;
            String saved = cache.getString(key, null);
            if (saved != null) try { parse(saved); } catch (Exception corrupt) {
                saved = null; cache.edit().remove(key).remove(key + "_time").apply();
            }
            try {
                long age = System.currentTimeMillis() - cache.getLong(key + "_time", 0);
                if (!force && saved != null && age >= 0 && age < ttl) {
                    data = parse(saved);
                } else {
                    try (Response response = MangaDexClient.getClient().newCall(new Request.Builder().url(url).build()).execute()) {
                        if (!response.isSuccessful() || response.body() == null) throw new IOException("HTTP " + response.code());
                        String body = response.body().string();
                        data = parse(body);
                        // Keep a valid previous list if a transient parser/backend issue returns no data.
                        if (data.getAsJsonArray("data").isEmpty() && saved != null
                                && !parse(saved).getAsJsonArray("data").isEmpty()) {
                            data = parse(saved); stale = true;
                        } else if ("genres".equals(key) || key.endsWith("_0")) {
                            // Persist first pages only; browsing many pages must not grow disk storage indefinitely.
                            cache.edit().putString(key, body).putLong(key + "_time", System.currentTimeMillis()).apply();
                        }
                    }
                }
            } catch (Exception error) {
                failure = error;
                if (saved != null) try { data = parse(saved); stale = true; } catch (Exception ignored) { }
            }
            List<RawCallback> callbacks;
            synchronized (pending) { callbacks = pending.remove(key); }
            for (RawCallback target : callbacks) {
                try {
                    if (data != null) target.success(data, stale);
                    else target.error(failure == null ? new IOException("Respuesta vacía") : failure);
                } catch (Exception error) { target.error(error); }
            }
        });
    }
    private static JsonObject parse(String body) throws IOException {
        JsonObject json = JsonParser.parseString(body).getAsJsonObject();
        if (!json.has("result") || !"ok".equals(json.get("result").getAsString())
                || !json.has("data") || !json.get("data").isJsonArray()) throw new IOException("Respuesta de catálogo inválida");
        return json;
    }
}
