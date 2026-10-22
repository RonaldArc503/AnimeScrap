package com.example.anime.data.remote;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.example.anime.models.AnimeItem;
import com.example.anime.utils.GsonInstance;
import com.example.anime.utils.LocalJsonCacheManager;
import com.example.anime.utils.ArtworkUrls;
import com.example.anime.utils.CarouselCatalogArtwork;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Servicio de Catálogo Centralizado Colaborativo en Cloud Firestore.
 * 
 * Permite que los datos del Home (carrusel, episodios recientes, populares,
 * recomendaciones y géneros) se almacenen en Firestore (global_catalog/home_layout).
 * 
 * - Un usuario en una instalación limpia o nuevo login descarga todo el Home en ~200ms.
 * - Los usuarios alimentan el catálogo de forma transparente al navegar o buscar.
 * - Aplica validaciones lógicas para evitar escrituras redundantes o spam en Firestore:
 *   * Debounce por cliente (máximo 1 envío por hora).
 *   * Verificación de frescura global (no se sobreescribe si Firestore se actualizó hace < 45 min).
 *   * Validación de calidad de datos (mínimo de elementos válidos requeridos).
 */
public class FirebaseCatalogService {

    private static final String TAG = "FirebaseCatalog";
    private static final String COLLECTION_GLOBAL_CATALOG = "global_catalog";
    private static final String DOC_HOME_LAYOUT = "home_layout";

    private static final String PREFS_CATALOG_SYNC = "firebase_catalog_sync";
    private static final String KEY_LAST_CONTRIBUTION = "last_contribution_ts";

    private static final long FIRESTORE_FRESHNESS_TTL_MS = 45 * 60 * 1000L; // 45 minutos base
    private static final long CLIENT_COOLDOWN_MS = 60 * 60 * 1000L; // 1 hora entre envíos por cliente
    private static final long MAX_RANDOM_JITTER_MS = 8 * 60 * 1000L; // 0-8 min de jitter anti-Thundering Herd

    private static volatile FirebaseCatalogService INSTANCE;
    private final FirebaseFirestore firestore;
    private final long clientJitterMs = (long) (Math.random() * MAX_RANDOM_JITTER_MS);
    private volatile long lastKnownRemoteUpdatedAtMs = 0L;

    private static final Type ANIME_LIST_TYPE = new TypeToken<List<AnimeItem>>() {}.getType();

    public static class HomeCatalogData {
        public List<AnimeItem> carousel = new ArrayList<>();
        public List<AnimeItem> recents = new ArrayList<>();
        public List<AnimeItem> popular = new ArrayList<>();
        public List<AnimeItem> recommendations = new ArrayList<>();
        public List<AnimeItem> seasonNow = new ArrayList<>();
        public Map<String, List<AnimeItem>> genres = new HashMap<>();
        public long updatedAt = 0L;
    }

    public interface CatalogCallback {
        void onSuccess(HomeCatalogData data);
        void onFallback();
    }

    private FirebaseCatalogService() {
        this.firestore = FirebaseFirestore.getInstance();
    }

    public static FirebaseCatalogService getInstance() {
        if (INSTANCE == null) {
            synchronized (FirebaseCatalogService.class) {
                if (INSTANCE == null) {
                    INSTANCE = new FirebaseCatalogService();
                }
            }
        }
        return INSTANCE;
    }

    /**
     * Obtiene el catálogo global consolidado desde Firestore.
     */
    public void getHomeCatalog(@NonNull CatalogCallback callback) {
        DocumentReference docRef = firestore.collection(COLLECTION_GLOBAL_CATALOG).document(DOC_HOME_LAYOUT);
        docRef.get().addOnCompleteListener(task -> {
            if (task.isSuccessful() && task.getResult() != null && task.getResult().exists()) {
                DocumentSnapshot doc = task.getResult();
                try {
                    HomeCatalogData data = parseDocumentSnapshot(doc);
                    if (data != null && (!data.carousel.isEmpty() || !data.recents.isEmpty())) {
                        if (data.updatedAt > 0L) {
                            lastKnownRemoteUpdatedAtMs = Math.max(lastKnownRemoteUpdatedAtMs, data.updatedAt);
                        }
                        Log.d(TAG, "Catálogo descargado exitosamente desde Firestore (" + data.recents.size() + " recientes, " + data.carousel.size() + " carrusel)");
                        callback.onSuccess(data);
                        return;
                    }
                } catch (Exception e) {
                    Log.w(TAG, "Error parseando catálogo de Firestore", e);
                }
            }
            callback.onFallback();
        });
    }

    /**
     * Aplica el catálogo de Firestore a la caché local del dispositivo (LocalJsonCacheManager, SharedPreferences y Glide).
     */
    public void applyCatalogToLocalCache(Context context, HomeCatalogData data) {
        if (context == null || data == null) return;
        Context appContext = context.getApplicationContext();
        LocalJsonCacheManager localCache = LocalJsonCacheManager.getInstance(appContext);

        long ttlCarousel = 60 * 60 * 1000L;
        long ttlRecents = 30 * 60 * 1000L;
        long ttlGenres = 6 * 60 * 60 * 1000L;

        // 1. Guardar Carrusel
        if (data.carousel != null && !data.carousel.isEmpty()) {
            localCache.putAnimeItemList(LocalJsonCacheManager.KEY_HOME_CAROUSEL, data.carousel, ttlCarousel);
            preloadImages(appContext, data.carousel, 8);
        }

        // 2. Guardar Recientes
        if (data.recents != null && !data.recents.isEmpty()) {
            localCache.putAnimeItemList(LocalJsonCacheManager.KEY_HOME_RECENTS, data.recents, ttlRecents);

            // SharedPreferences para compatibilidad con HomeFragment
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < data.recents.size(); i++) {
                AnimeItem it = data.recents.get(i);
                if (i > 0) sb.append("||");
                sb.append(it.getTitulo() != null ? it.getTitulo() : "").append("|");
                sb.append(it.getEpisodio() != null ? it.getEpisodio() : "").append("|");
                sb.append(it.getImagenUrl() != null ? it.getImagenUrl() : "").append("|");
                String detailUrl = it.getDetailUrl() != null ? it.getDetailUrl() : "";
                String fuente = it.getFuente();
                if (fuente != null && !fuente.isEmpty()) {
                    detailUrl = detailUrl + "@@" + fuente;
                }
                sb.append(detailUrl);
            }
            appContext.getSharedPreferences("watch_history", Context.MODE_PRIVATE)
                    .edit()
                    .putString("home_cache_recent", sb.toString())
                    .putLong("home_cache_recent_ts", System.currentTimeMillis())
                    .apply();

            preloadImages(appContext, data.recents, 16);
        }

        // 3. Guardar Populares
        if (data.popular != null && !data.popular.isEmpty()) {
            localCache.putAnimeItemList("home:popular", data.popular, ttlGenres);
            preloadImages(appContext, data.popular, 6);
        }

        // 4. Guardar Recomendaciones
        if (data.recommendations != null && !data.recommendations.isEmpty()) {
            localCache.putAnimeItemList("home:recommendations", data.recommendations, ttlGenres);
        }

        // 5. Guardar Temporada Actual
        if (data.seasonNow != null && !data.seasonNow.isEmpty()) {
            localCache.putAnimeItemList("home:season_now", data.seasonNow, ttlGenres);
        }

        // 6. Guardar Géneros
        if (data.genres != null && !data.genres.isEmpty()) {
            for (Map.Entry<String, List<AnimeItem>> entry : data.genres.entrySet()) {
                if (entry.getValue() != null && !entry.getValue().isEmpty()) {
                    localCache.putAnimeItemList(
                            LocalJsonCacheManager.homeGenreKey(entry.getKey()),
                            entry.getValue(),
                            ttlGenres
                    );
                }
            }
        }

        Log.d(TAG, "Catálogo consolidado aplicado a caché local exitosamente.");
    }

    /**
     * Alimenta el catálogo centralizado en Firestore si cumple con los criterios de validación:
     * - No enviar datos incompletos.
     * - Cooldown local de 1 hora por dispositivo para evitar consumo excesivo.
     * - Comprobación en memoria + Jitter aleatorio antes de golpear Firestore (evita Thundering Herd).
     */
    public void saveHomeCatalogIfEligible(Context context, HomeCatalogData data) {
        if (context == null || data == null) return;
        if ((data.carousel == null || data.carousel.size() < 3) && (data.recents == null || data.recents.size() < 5)) {
            Log.d(TAG, "Datos insuficientes para alimentar catálogo global, omitiendo.");
            return;
        }

        SharedPreferences prefs = context.getApplicationContext().getSharedPreferences(PREFS_CATALOG_SYNC, Context.MODE_PRIVATE);
        long lastContribution = prefs.getLong(KEY_LAST_CONTRIBUTION, 0L);
        long now = System.currentTimeMillis();
        long effectiveFreshnessTtl = FIRESTORE_FRESHNESS_TTL_MS + clientJitterMs;

        // Evitar múltiples envíos o lecturas de verificación del mismo cliente
        if (now - lastContribution < CLIENT_COOLDOWN_MS) {
            Log.d(TAG, "Cliente en cooldown para alimentar catálogo (" + ((now - lastContribution) / 60000) + "m transcurridos).");
            return;
        }

        // Si ya conocemos por lectura previa que el catálogo remoto sigue fresco, omitir el .get() a Firestore
        if (lastKnownRemoteUpdatedAtMs > 0L && (now - lastKnownRemoteUpdatedAtMs) < effectiveFreshnessTtl) {
            Log.d(TAG, "Catálogo remoto conocido en memoria aún fresco, omitiendo lectura de verificación.");
            return;
        }

        DocumentReference docRef = firestore.collection(COLLECTION_GLOBAL_CATALOG).document(DOC_HOME_LAYOUT);
        docRef.get().addOnSuccessListener(snapshot -> {
            if (snapshot.exists()) {
                Long remoteUpdatedAt = snapshot.getLong("updatedAt");
                if (remoteUpdatedAt != null) {
                    lastKnownRemoteUpdatedAtMs = Math.max(lastKnownRemoteUpdatedAtMs, remoteUpdatedAt);
                    if ((now - remoteUpdatedAt) < effectiveFreshnessTtl) {
                        prefs.edit().putLong(KEY_LAST_CONTRIBUTION, now).apply();
                        Log.d(TAG, "Catálogo remoto en Firestore aún fresco (< 45m + jitter), no requiere actualización.");
                        return;
                    }
                }
            }

            // Preparar mapa de subida
            Map<String, Object> map = new HashMap<>();
            map.put("updatedAt", now);
            if (data.carousel != null && !data.carousel.isEmpty()) {
                map.put("carousel_json", GsonInstance.getInstance().toJson(CarouselCatalogArtwork.forSharing(data.carousel)));
            }
            if (data.recents != null && !data.recents.isEmpty()) {
                map.put("recents_json", GsonInstance.getInstance().toJson(data.recents));
            }
            if (data.popular != null && !data.popular.isEmpty()) {
                map.put("popular_json", GsonInstance.getInstance().toJson(data.popular));
            }
            if (data.seasonNow != null && !data.seasonNow.isEmpty()) {
                map.put("season_now_json", GsonInstance.getInstance().toJson(data.seasonNow));
            }
            if (data.genres != null && !data.genres.isEmpty()) {
                Map<String, String> genreMap = new HashMap<>();
                for (Map.Entry<String, List<AnimeItem>> entry : data.genres.entrySet()) {
                    genreMap.put(entry.getKey(), GsonInstance.getInstance().toJson(entry.getValue()));
                }
                map.put("genres_map", genreMap);
            }

            docRef.set(map, SetOptions.merge())
                    .addOnSuccessListener(aVoid -> {
                        lastKnownRemoteUpdatedAtMs = now;
                        prefs.edit().putLong(KEY_LAST_CONTRIBUTION, now).apply();
                        Log.d(TAG, "¡Catálogo global de Firestore actualizado exitosamente por este usuario!");
                    })
                    .addOnFailureListener(e -> Log.w(TAG, "Error guardando catálogo global en Firestore", e));

        }).addOnFailureListener(e -> Log.w(TAG, "Error comprobando catálogo remoto", e));
    }

    private HomeCatalogData parseDocumentSnapshot(DocumentSnapshot doc) {
        HomeCatalogData data = new HomeCatalogData();
        Long updatedAt = doc.getLong("updatedAt");
        data.updatedAt = updatedAt != null ? updatedAt : 0L;

        String carouselJson = doc.getString("carousel_json");
        if (carouselJson != null && !carouselJson.isEmpty()) {
            List<AnimeItem> carousel = GsonInstance.getInstance().fromJson(carouselJson, ANIME_LIST_TYPE);
            // Also repair older shared catalogs that still contain expired download signatures.
            data.carousel = CarouselCatalogArtwork.forSharing(carousel);
        }

        String recentsJson = doc.getString("recents_json");
        if (recentsJson != null && !recentsJson.isEmpty()) {
            data.recents = GsonInstance.getInstance().fromJson(recentsJson, ANIME_LIST_TYPE);
        }

        String popularJson = doc.getString("popular_json");
        if (popularJson != null && !popularJson.isEmpty()) {
            data.popular = GsonInstance.getInstance().fromJson(popularJson, ANIME_LIST_TYPE);
        }

        String seasonNowJson = doc.getString("season_now_json");
        if (seasonNowJson != null && !seasonNowJson.isEmpty()) {
            data.seasonNow = GsonInstance.getInstance().fromJson(seasonNowJson, ANIME_LIST_TYPE);
        }

        Map<String, Object> genresMap = (Map<String, Object>) doc.get("genres_map");
        if (genresMap != null) {
            for (Map.Entry<String, Object> entry : genresMap.entrySet()) {
                if (entry.getValue() instanceof String) {
                    List<AnimeItem> items = GsonInstance.getInstance().fromJson((String) entry.getValue(), ANIME_LIST_TYPE);
                    if (items != null) {
                        data.genres.put(entry.getKey(), items);
                    }
                }
            }
        }

        return data;
    }

    private void preloadImages(Context context, List<AnimeItem> items, int maxCount) {
        if (items == null || items.isEmpty()) return;
        int preloaded = 0;
        for (AnimeItem item : items) {
            if (item == null || !ArtworkUrls.isUsable(item.getImagenUrl())) {
                continue;
            }
            try {
                Glide.with(context.getApplicationContext())
                        .load(item.getImagenUrl())
                        .diskCacheStrategy(DiskCacheStrategy.ALL)
                        .preload(180, 260);
                preloaded++;
                if (preloaded >= maxCount) break;
            } catch (Exception ignored) {}
        }
    }
}
