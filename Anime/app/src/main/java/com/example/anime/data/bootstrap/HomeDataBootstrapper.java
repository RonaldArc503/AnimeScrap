package com.example.anime.data.bootstrap;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.example.anime.data.remote.FirebaseCatalogService;
import com.example.anime.data.sync.SyncManager;
import com.example.anime.managers.AnimeSourceResolver;
import com.example.anime.models.AnimeItem;
import com.example.anime.network.AniListApiClient;
import com.example.anime.network.AnimeAV1Scraper;
import com.example.anime.network.JKAnimeScraper;
import com.example.anime.utils.LocalJsonCacheManager;
import com.example.anime.utils.ArtworkUrls;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Gestor de pre-caching y bootstrap de datos tras login o registro.
 * Utiliza FirebaseCatalogService (catálogo centralizado en Firestore) como fuente
 * principal ultrarrápida (~200ms). Si Firestore está vacío, ejecuta scraping local,
 * almacena en caché y alimenta automáticamente el catálogo global para otros usuarios.
 */
public class HomeDataBootstrapper {

    private static final String TAG = "HomeDataBootstrapper";
    private static final String PREFS_HISTORY = "watch_history";
    private static final String KEY_RECENT_CACHE = "home_cache_recent";
    private static final String KEY_RECENT_CACHE_TS = "home_cache_recent_ts";

    private static final long HOME_CAROUSEL_CACHE_TTL_MS = 60 * 60 * 1000L;
    private static final long HOME_RECENT_CACHE_TTL_MS = 20 * 60 * 1000L;
    private static final long HOME_GENRE_CACHE_TTL_MS = 6 * 60 * 60 * 1000L;

    public interface BootstrapListener {
        void onProgress(int progressPercent, String statusMessage);
        void onComplete();
    }

    public static void start(Context context, BootstrapListener listener) {
        final Context appContext = context.getApplicationContext();
        final Handler mainHandler = new Handler(Looper.getMainLooper());
        final ExecutorService executor = Executors.newFixedThreadPool(3);
        final AtomicBoolean finished = new AtomicBoolean(false);

        Runnable safeComplete = () -> {
            if (finished.compareAndSet(false, true)) {
                mainHandler.post(() -> {
                    if (listener != null) listener.onComplete();
                });
            }
        };

        // Timeout de seguridad máximo para evitar bloqueos indefinidos si no hay red
        mainHandler.postDelayed(safeComplete, 7000L);

        executor.execute(() -> {
            try {
                // 1. Sincronizar datos de usuario (favoritos, historial y vistos en Room/SP)
                postProgress(mainHandler, listener, 20, "Sincronizando tu perfil y favoritos...");
                CountDownLatch userSyncLatch = new CountDownLatch(1);
                SyncManager.getInstance(appContext).syncOnLogin(userSyncLatch::countDown);

                // 2. Intentar descargar el catálogo global consolidado de Firestore en paralelo
                postProgress(mainHandler, listener, 40, "Consultando catálogo anime...");
                CountDownLatch firestoreLatch = new CountDownLatch(1);
                AtomicBoolean firestoreSuccess = new AtomicBoolean(false);

                FirebaseCatalogService.getInstance().getHomeCatalog(new FirebaseCatalogService.CatalogCallback() {
                    @Override
                    public void onSuccess(FirebaseCatalogService.HomeCatalogData data) {
                        FirebaseCatalogService.getInstance().applyCatalogToLocalCache(appContext, data);
                        firestoreSuccess.set(true);
                        firestoreLatch.countDown();
                    }

                    @Override
                    public void onFallback() {
                        firestoreSuccess.set(false);
                        firestoreLatch.countDown();
                    }
                });

                firestoreLatch.await(3000, TimeUnit.MILLISECONDS);
                userSyncLatch.await(4000, TimeUnit.MILLISECONDS);

                if (firestoreSuccess.get()) {
                    // Catálogo y datos del usuario obtenidos desde Firestore
                    postProgress(mainHandler, listener, 90, "Optimizando carátulas e imágenes...");
                    Thread.sleep(250);
                    postProgress(mainHandler, listener, 100, "¡Catálogo preparado!");
                    Thread.sleep(200);
                    safeComplete.run();
                    return;
                }

                // 3. Fallback: Scraping directo si Firestore estaba vacío
                postProgress(mainHandler, listener, 55, "Descargando estrenos y tendencias...");
                CountDownLatch localLatch = new CountDownLatch(2);

                executor.execute(() -> {
                    try {
                        preloadCarousel(appContext);
                    } catch (Exception e) {
                        Log.w(TAG, "Error precargando carrusel", e);
                    } finally {
                        localLatch.countDown();
                    }
                });

                executor.execute(() -> {
                    try {
                        preloadRecents(appContext);
                    } catch (Exception e) {
                        Log.w(TAG, "Error precargando recientes", e);
                    } finally {
                        localLatch.countDown();
                    }
                });

                localLatch.await(3500, TimeUnit.MILLISECONDS);

                postProgress(mainHandler, listener, 85, "Preparando catálogo anime...");
                preloadKeyGenres(appContext);

                // 4. Alimentar el catálogo de Firestore con lo obtenido para los demás usuarios
                feedFirestoreWithLocalData(appContext);

                postProgress(mainHandler, listener, 100, "¡Todo listo!");
                Thread.sleep(300);
                safeComplete.run();

            } catch (Exception e) {
                Log.w(TAG, "Excepción durante bootstrapping", e);
                safeComplete.run();
            } finally {
                executor.shutdown();
            }
        });
    }

    private static void postProgress(Handler handler, BootstrapListener listener, int percent, String msg) {
        handler.post(() -> {
            if (listener != null) listener.onProgress(percent, msg);
        });
    }

    private static void preloadCarousel(Context context) {
        LocalJsonCacheManager cache = LocalJsonCacheManager.getInstance(context);
        if (cache.isFresh(LocalJsonCacheManager.KEY_HOME_CAROUSEL)) {
            Log.d(TAG, "Carrusel ya se encuentra en caché fresca");
            return;
        }

        List<AnimeItem> featured = new ArrayList<>();
        AnimeSourceResolver resolver = new AnimeSourceResolver();

        try {
            List<AniListApiClient.AniListMedia> trending = AniListApiClient.fetchTrending(10);
            if (trending != null) {
                for (AniListApiClient.AniListMedia media : trending) {
                    if (featured.size() >= 8) break;
                    AnimeItem item = resolver.resolveAniListToAnimeAV1(media);
                    if (item != null) featured.add(item);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Error consultando trending en AniList", e);
        }

        if (featured.size() < 4) {
            try {
                List<AnimeItem> fallback = AnimeAV1Scraper.fetchByGenre("accion", 1, 8);
                if (fallback != null) {
                    for (AnimeItem item : fallback) {
                        if (item == null) continue;
                        item.setAnime(true);
                        item.setFuente("animeav1");
                        if (item.getEpisodio() == null || item.getEpisodio().isEmpty()) {
                            item.setEpisodio("DESTACADO");
                        }
                        featured.add(item);
                        if (featured.size() >= 8) break;
                    }
                }
            } catch (Exception e) {
                Log.w(TAG, "Error consultando fallback de carrusel", e);
            }
        }

        if (!featured.isEmpty()) {
            cache.putAnimeItemList(
                    LocalJsonCacheManager.KEY_HOME_CAROUSEL,
                    featured,
                    HOME_CAROUSEL_CACHE_TTL_MS
            );
            preloadImages(context, featured, 8);
            Log.d(TAG, "Carrusel precargado exitosamente: " + featured.size() + " items");
        }
    }

    private static void preloadRecents(Context context) {
        LocalJsonCacheManager cache = LocalJsonCacheManager.getInstance(context);
        try {
            List<AnimeItem> items = JKAnimeScraper.fetchLatestEpisodes();
            if (items != null && !items.isEmpty()) {
                int count = Math.min(30, items.size());
                List<AnimeItem> toCache = new ArrayList<>(items.subList(0, count));

                cache.putAnimeItemList(
                        LocalJsonCacheManager.KEY_HOME_RECENTS,
                        toCache,
                        HOME_RECENT_CACHE_TTL_MS
                );

                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < toCache.size(); i++) {
                    AnimeItem it = toCache.get(i);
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

                context.getSharedPreferences(PREFS_HISTORY, Context.MODE_PRIVATE)
                        .edit()
                        .putString(KEY_RECENT_CACHE, sb.toString())
                        .putLong(KEY_RECENT_CACHE_TS, System.currentTimeMillis())
                        .apply();

                preloadImages(context, toCache, 16);
                Log.d(TAG, "Recientes precargados exitosamente: " + toCache.size() + " items");
            }
        } catch (Exception e) {
            Log.w(TAG, "Error precargando recientes", e);
        }
    }

    private static void preloadKeyGenres(Context context) {
        LocalJsonCacheManager cache = LocalJsonCacheManager.getInstance(context);
        String[] genres = new String[]{"romance", "accion", "aventura", "comedia"};
        for (String slug : genres) {
            String key = LocalJsonCacheManager.homeGenreKey(slug);
            if (!cache.isFresh(key)) {
                try {
                    List<AnimeItem> items = AnimeAV1Scraper.fetchByGenre(slug, 1, 16);
                    if (items != null && !items.isEmpty()) {
                        for (AnimeItem item : items) {
                            item.setFuente("animeav1");
                            item.setDublado(false);
                        }
                        cache.putAnimeItemList(key, items, HOME_GENRE_CACHE_TTL_MS);
                        preloadImages(context, items, 6);
                    }
                } catch (Exception e) {
                    Log.w(TAG, "Error precargando genero: " + slug, e);
                }
            }
        }
    }

    private static void feedFirestoreWithLocalData(Context context) {
        try {
            LocalJsonCacheManager cache = LocalJsonCacheManager.getInstance(context);
            FirebaseCatalogService.HomeCatalogData catalog = new FirebaseCatalogService.HomeCatalogData();
            catalog.carousel = cache.getAnimeItemList(LocalJsonCacheManager.KEY_HOME_CAROUSEL);
            catalog.recents = cache.getAnimeItemList(LocalJsonCacheManager.KEY_HOME_RECENTS);

            String[] genres = new String[]{"romance", "accion", "aventura", "comedia"};
            for (String slug : genres) {
                List<AnimeItem> items = cache.getAnimeItemList(LocalJsonCacheManager.homeGenreKey(slug));
                if (items != null) catalog.genres.put(slug, items);
            }

            FirebaseCatalogService.getInstance().saveHomeCatalogIfEligible(context, catalog);
        } catch (Exception e) {
            Log.w(TAG, "Error alimentando Firestore con datos locales", e);
        }
    }

    private static void preloadImages(Context context, List<AnimeItem> items, int maxCount) {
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
