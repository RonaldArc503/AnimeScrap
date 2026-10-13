package com.example.anime;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.Nullable;

import com.example.anime.data.local.LocalPersistenceManager;
import com.example.anime.data.local.entity.ContinueWatchingEntity;
import com.example.anime.data.local.entity.FavoriteAnimeEntity;
import com.example.anime.data.local.entity.WatchHistoryEntity;
import com.example.anime.database.entities.CachedAnimeDetail;
import com.example.anime.models.AnimeDetail;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.Episode;
import com.example.anime.models.Season;
import com.example.anime.network.AnimeAV1Scraper;
import com.example.anime.network.AnimeV1Scraper;
import com.example.anime.network.JKAnimeScraper;
import com.example.anime.repository.CacheRepository;
import com.example.anime.utils.BroadcastScheduleResolver;
import com.example.anime.utils.CanonicalAnimeUtil;
import com.example.anime.utils.GsonInstance;
import com.example.anime.utils.NextEpisodeValidator;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Servicio centralizado para el seguimiento y detección de nuevos episodios
 * de animes que el usuario sigue (en seguimiento, en continuar viendo o en favoritos).
 *
 * Características principales:
 * 1. Independiente de la navegación: se ejecuta sin importar qué pantalla esté activa.
 * 2. Política de frescura (TTL):
 *    - TTL global: 15 minutos entre sincronizaciones automáticas.
 *    - TTL por anime: 15 minutos para evitar consultas redundantes a la misma serie.
 *    - Respeta refresh forzado (SwipeRefresh en Home).
 * 3. Detección precisa basada en la fuente real (AnimeDetail / CacheRepository),
 *    evitando adivinanzas de URLs o peticiones especulativas sin metadata.
 * 4. Actualización reactiva: al detectar episodios nuevos, actualiza Room, SharedPreferences
 *    y notifica inmediatamente a la UI para que el bloque "Continuar viendo" se actualice.
 * 5. Caché compartida: al obtener episodios de un anime, pobla CacheRepository para que
 *    la posterior apertura de AnimeDetailActivity sea instantánea sin peticiones de red.
 */
public final class ContinueWatchingTracker {

    private static final String TAG = "ContinueWatchingTracker";

    private static final String PREFS_HISTORY = "watch_history";
    private static final String KEY_HISTORY = "history_urls";

    /** Intervalo mínimo global entre sincronizaciones automáticas (15 minutos). */
    public static final long GLOBAL_SYNC_TTL_MS = 15 * 60 * 1000L;

    /** Intervalo mínimo entre comprobaciones de red para un mismo anime (15 minutos). */
    public static final long PER_ANIME_TTL_MS = 15 * 60 * 1000L;

    /** Cooldown mínimo de seguridad entre ejecuciones para evitar ráfagas (10 segundos). */
    private static final long MIN_COOLDOWN_BETWEEN_RUNS_MS = 10_000L;

    /** Límite máximo de animes a escanear en cada ciclo del rastreador para evitar saturación de red/batería. */
    public static final int MAX_FOLLOWED_ANIMES_TO_SCAN = 20;

    /** Antigüedad máxima para considerar animes del historial general en el escaneo (45 días). */
    public static final long MAX_HISTORY_SCAN_AGE_MS = 45L * 24L * 60L * 60L * 1000L;

    private static volatile long lastGlobalSyncMs = 0L;
    private static final Map<String, Long> lastAnimeCheckMs = new ConcurrentHashMap<>();
    private static final AtomicBoolean isSyncRunning = new AtomicBoolean(false);
    private static volatile boolean playbackSessionActive = false;

    private static final ExecutorService TRACKER_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "CW-Tracker");
        t.setDaemon(true);
        return t;
    });

    private ContinueWatchingTracker() {}

    /**
     * Toggles tracker pause while playback UI is active.
     */
    public static void setPlaybackSessionActive(boolean active) {
        playbackSessionActive = active;
        Log.d(TAG, active
                ? "Playback session active: pausing background tracker"
                : "Playback session ended: background tracker resumed");
    }

    public static boolean isPlaybackSessionActive() {
        return playbackSessionActive;
    }

    /**
     * Indica si los datos de seguimiento han expirado según el TTL global.
     */
    public static boolean isSyncExpired() {
        if (lastGlobalSyncMs == 0L) return true;
        return (System.currentTimeMillis() - lastGlobalSyncMs) >= GLOBAL_SYNC_TTL_MS;
    }

    public static long getLastGlobalSyncMs() {
        return lastGlobalSyncMs;
    }

    /** Reset state for tests */
    static void resetTrackingStateForTesting() {
        lastGlobalSyncMs = 0L;
        lastAnimeCheckMs.clear();
        isSyncRunning.set(false);
        playbackSessionActive = false;
    }

    /**
     * Ejecuta el escaneo de animes en seguimiento.
     *
     * @param context    Contexto de la aplicación
     * @param force      true para ignorar TTL global e individual y forzar actualización
     * @param onComplete Callback ejecutado en el hilo principal al finalizar
     */
    public static void runTracking(Context context, boolean force, Runnable onComplete) {
        if (context == null) {
            postCallback(onComplete);
            return;
        }

        if (playbackSessionActive) {
            Log.d(TAG, "Tracking skipped: playback session is active");
            postCallback(onComplete);
            return;
        }

        long now = System.currentTimeMillis();
        if (!force) {
            if (now - lastGlobalSyncMs < MIN_COOLDOWN_BETWEEN_RUNS_MS) {
                postCallback(onComplete);
                return;
            }
            if (!isSyncExpired()) {
                Log.d(TAG, "Tracking skipped: followed anime sync is still fresh (TTL < 15m)");
                postCallback(onComplete);
                return;
            }
        }

        if (!isSyncRunning.compareAndSet(false, true)) {
            Log.d(TAG, "Tracking already in progress, skipping concurrent run");
            postCallback(onComplete);
            return;
        }

        final Context appContext = context.getApplicationContext();

        TRACKER_EXECUTOR.execute(() -> {
            boolean anyNewDetected = false;
            try {
                if (playbackSessionActive) return;

                Log.d(TAG, "Starting followed anime tracking (force=" + force + ")...");
                List<FollowedAnime> followedAnimes = getFollowedAnimes(appContext);
                Log.d(TAG, "Followed animes found: " + followedAnimes.size());

                if (!followedAnimes.isEmpty()) {
                    anyNewDetected = checkFollowedAnimes(appContext, followedAnimes, force);
                }

                if (!playbackSessionActive) {
                    checkPendingEpisodes(appContext);
                }

                lastGlobalSyncMs = System.currentTimeMillis();
            } catch (Exception e) {
                Log.w(TAG, "Tracking error: " + e.getMessage(), e);
            } finally {
                isSyncRunning.set(false);
                final boolean finalNewDetected = anyNewDetected;
                new Handler(Looper.getMainLooper()).post(() -> {
                    try {
                        com.example.anime.data.sync.SyncManager.getInstance(appContext).notifySyncComplete();
                    } catch (Exception ignored) {}
                    if (onComplete != null) {
                        try {
                            onComplete.run();
                        } catch (Exception ignored) {}
                    }
                });
            }
        });
    }

    public static void runTracking(Context context, Runnable onComplete) {
        runTracking(context, false, onComplete);
    }

    public static void runTracking(Context context) {
        runTracking(context, false, null);
    }

    public static void runTrackingForce(Context context, Runnable onComplete) {
        runTracking(context, true, onComplete);
    }

    // ─────────────────────────────────────────────────────────────
    //  Identificación de animes en Seguimiento
    // ─────────────────────────────────────────────────────────────

    public static class FollowedAnime {
        public final String animeId;
        public final String titulo;
        public String posterUrl;
        public final String detailUrl;
        public final String fuente;
        public final int maxWatchedEpisode;
        public final long lastUserWatchedAt;
        public String broadcastDay;
        public long lastWeeklyEpisodeDetectedAt;

        public FollowedAnime(String animeId, String titulo, String posterUrl,
                             String detailUrl, String fuente, int maxWatchedEpisode,
                             long lastUserWatchedAt) {
            this.animeId = animeId;
            this.titulo = titulo;
            this.posterUrl = posterUrl;
            this.detailUrl = detailUrl;
            this.fuente = fuente;
            this.maxWatchedEpisode = maxWatchedEpisode;
            this.lastUserWatchedAt = lastUserWatchedAt;
        }

        public FollowedAnime(String animeId, String titulo, String posterUrl,
                             String detailUrl, String fuente, int maxWatchedEpisode) {
            this(animeId, titulo, posterUrl, detailUrl, fuente, maxWatchedEpisode, 0L);
        }
    }

    /**
     * Recopila todos los animes que el usuario sigue:
     * - Animes en Continuar viendo
     * - Animes en Favoritos
     * - Animes en Historial de visualización
     * Excluye aquellos que estén marcados como completados.
     */
    public static List<FollowedAnime> getFollowedAnimes(Context ctx) {
        Map<String, FollowedAnime> followedMap = new LinkedHashMap<>();
        if (ctx == null) return new ArrayList<>();

        LocalPersistenceManager lpm = LocalPersistenceManager.getInstance(ctx);
        Set<String> watchedUrls = WatchedManager.getWatchedUrls(ctx);

        // Precalcular episodio máximo visto por base URL
        Map<String, Integer> maxWatchedByBase = new HashMap<>();
        for (String wu : watchedUrls) {
            String clean = WatchedManager.cleanUrl(wu);
            if (clean.isEmpty()) continue;
            String base = WatchedManager.getAnimeBaseUrl(clean);
            if (base.isEmpty()) continue;
            int ep = WatchedManager.extractEpisodeNumber(clean);
            if (ep > 0) {
                Integer current = maxWatchedByBase.get(base);
                if (current == null || ep > current) {
                    maxWatchedByBase.put(base, ep);
                }
            }
        }

        Map<String, Long> lastWatchedAtByBase = new HashMap<>();

        // 1. Animes en Continuar viendo (Room y SharedPreferences)
        try {
            List<ContinueWatchingEntity> cwEntities = lpm.getContinueWatching();
            if (cwEntities != null) {
                for (ContinueWatchingEntity cw : cwEntities) {
                    if (cw == null) continue;
                    String base = WatchedManager.getAnimeBaseUrl(cw.getEpisodeUrl());
                    if (base.isEmpty()) base = WatchedManager.getAnimeBaseUrl(cw.getDetailUrl());
                    if (!base.isEmpty() && cw.getLastWatchedAt() > 0) {
                        lastWatchedAtByBase.put(base, Math.max(lastWatchedAtByBase.getOrDefault(base, 0L), cw.getLastWatchedAt()));
                    }
                    addCandidateIfEligible(ctx, cw.getTitulo(), cw.getImagenUrl(),
                            cw.getDetailUrl(), cw.getFuente(), maxWatchedByBase, lastWatchedAtByBase, followedMap);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Error reading CW entities: " + e.getMessage());
        }

        // 2. Animes en Favoritos
        try {
            List<FavoriteAnimeEntity> favs = lpm.getFavorites();
            if (favs != null) {
                for (FavoriteAnimeEntity fav : favs) {
                    if (fav == null) continue;
                    addCandidateIfEligible(ctx, fav.getTitulo(), fav.getImagenUrl(),
                            fav.getDetailUrl(), "", maxWatchedByBase, lastWatchedAtByBase, followedMap);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Error reading favorites: " + e.getMessage());
        }

        // 3. Animes en Historial de reproducción (filtrado por antigüedad de 45 días)
        try {
            long minWatchedThreshold = System.currentTimeMillis() - MAX_HISTORY_SCAN_AGE_MS;
            List<WatchHistoryEntity> history = lpm.getWatchHistory();
            if (history != null) {
                for (WatchHistoryEntity h : history) {
                    if (h == null || h.isCompleted()) continue;
                    if (h.getWatchedAt() > 0 && h.getWatchedAt() < minWatchedThreshold) {
                        continue; // Demasiado antiguo para escaneo activo recurrente
                    }
                    String base = WatchedManager.getAnimeBaseUrl(h.getDetailUrl());
                    if (base.isEmpty()) base = WatchedManager.getAnimeBaseUrl(h.getLastEpisodeUrl());
                    if (!base.isEmpty() && h.getWatchedAt() > 0) {
                        lastWatchedAtByBase.put(base, Math.max(lastWatchedAtByBase.getOrDefault(base, 0L), h.getWatchedAt()));
                    }
                    addCandidateIfEligible(ctx, h.getTitulo(), h.getImagenUrl(),
                            h.getDetailUrl(), h.getFuente(), maxWatchedByBase, lastWatchedAtByBase, followedMap);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Error reading watch history: " + e.getMessage());
        }

        // 4. Fallback SharedPreferences de Continuar viendo legacy
        try {
            List<AnimeItem> legacyCw = ContinueWatchingManager.getContinueWatchingItems(ctx);
            if (legacyCw != null) {
                for (AnimeItem it : legacyCw) {
                    if (it == null) continue;
                    String base = WatchedManager.getAnimeBaseUrl(it.getDetailUrl());
                    if (!base.isEmpty() && it.getLastWatchedAt() > 0) {
                        lastWatchedAtByBase.put(base, Math.max(lastWatchedAtByBase.getOrDefault(base, 0L), it.getLastWatchedAt()));
                    }
                    addCandidateIfEligible(ctx, it.getTitulo(), it.getImagenUrl(),
                            it.getDetailUrl(), it.getFuente(), maxWatchedByBase, lastWatchedAtByBase, followedMap);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Error reading legacy CW: " + e.getMessage());
        }

        List<FollowedAnime> result = new ArrayList<>(followedMap.values());
        // Priorizar: animes con visualización más reciente van primero
        result.sort((a, b) -> Long.compare(b.lastUserWatchedAt, a.lastUserWatchedAt));

        if (result.size() > MAX_FOLLOWED_ANIMES_TO_SCAN) {
            return new ArrayList<>(result.subList(0, MAX_FOLLOWED_ANIMES_TO_SCAN));
        }
        return result;
    }

    private static void addCandidateIfEligible(Context ctx, String title, String poster,
                                               String rawUrl, String fuente,
                                               Map<String, Integer> maxWatchedByBase,
                                               Map<String, Long> lastWatchedAtByBase,
                                               Map<String, FollowedAnime> followedMap) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) return;
        String animeDetailUrl = WatchedManager.getAnimeBaseUrl(rawUrl);
        if (animeDetailUrl.isEmpty()) animeDetailUrl = WatchedManager.cleanUrl(rawUrl);
        if (animeDetailUrl.isEmpty()) return;

        // Si ya está completado o descartado de CW, no necesitamos seguir buscando episodios nuevos
        if (CompletedManager.isCompleted(ctx, animeDetailUrl)) return;
        if (DismissedContinueWatchingManager.isDismissed(ctx, title, animeDetailUrl)) return;

        String validTitle = title != null ? title.trim() : "";
        if (validTitle.isEmpty() || validTitle.startsWith("http")) {
            validTitle = animeDetailUrl.replaceFirst("https?://", "").replaceFirst("\\..*", "");
        }

        String canonicalKey = CanonicalAnimeUtil.getCanonicalAnimeId(validTitle, animeDetailUrl);
        if (canonicalKey.isEmpty()) {
            canonicalKey = animeDetailUrl;
        }

        String validFuente = fuente != null ? fuente : detectFuente(animeDetailUrl);
        String cleanPoster = sanitizeTrackerPoster(poster, validFuente);

        FollowedAnime existing = followedMap.get(canonicalKey);
        if (existing != null) {
            if ((existing.posterUrl == null || existing.posterUrl.trim().isEmpty() || existing.posterUrl.equalsIgnoreCase("null"))
                    && !cleanPoster.isEmpty()) {
                existing.posterUrl = cleanPoster;
            }
            return;
        }

        if (cleanPoster.isEmpty()) {
            try {
                CachedAnimeDetail cached = CacheRepository.getInstance(ctx).peekAnimeDetail(animeDetailUrl);
                if (cached != null && cached.posterUrl != null && !cached.posterUrl.trim().isEmpty()) {
                    cleanPoster = sanitizeTrackerPoster(cached.posterUrl, validFuente);
                }
            } catch (Exception ignored) {}
        }

        int maxWatched = maxWatchedByBase.getOrDefault(animeDetailUrl, 0);
        if (maxWatched <= 0) {
            // Intentar calcular por coincidencia
            int ep = WatchedManager.extractEpisodeNumber(rawUrl);
            if (ep > 0 && WatchedManager.isWatched(ctx, rawUrl)) {
                maxWatched = ep;
            }
        }

        long lastWatchedAt = lastWatchedAtByBase.getOrDefault(animeDetailUrl, 0L);

        FollowedAnime fa = new FollowedAnime(canonicalKey, validTitle,
                cleanPoster, animeDetailUrl, validFuente, maxWatched, lastWatchedAt);

        // Resolver día de emisión y último episodio semanal detectado
        try {
            ContinueWatchingEntity cwe = LocalPersistenceManager.getInstance(ctx).getContinueWatchingEntry(canonicalKey);
            if (cwe != null) {
                fa.broadcastDay = cwe.getBroadcastDay();
                fa.lastWeeklyEpisodeDetectedAt = cwe.getLastWeeklyEpisodeDetectedAt();
            }
            if (fa.broadcastDay == null || fa.broadcastDay.isEmpty()) {
                fa.broadcastDay = BroadcastScheduleResolver.resolveBroadcastDayFast(ctx, canonicalKey, validTitle, animeDetailUrl);
                if (fa.broadcastDay == null || fa.broadcastDay.isEmpty()) {
                    BroadcastScheduleResolver.resolveBroadcastDayFromRemoteAsync(ctx, canonicalKey, validTitle, animeDetailUrl);
                }
            }
        } catch (Exception ignored) {}

        followedMap.put(canonicalKey, fa);
    }

    private static String sanitizeTrackerPoster(String url, String fuente) {
        if (url == null) return "";
        String trimmed = url.trim();
        if (trimmed.isEmpty() || trimmed.equalsIgnoreCase("null") || trimmed.equalsIgnoreCase("undefined")) {
            return "";
        }
        if (trimmed.startsWith("//")) return "https:" + trimmed;
        if (trimmed.startsWith("/")) {
            if ("animeav1".equalsIgnoreCase(fuente) || trimmed.contains("covers")) {
                return "https://animeav1.com" + trimmed;
            } else {
                return "https://jkanime.net" + trimmed;
            }
        }
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
            if ("animeav1".equalsIgnoreCase(fuente)) {
                return "https://animeav1.com/" + trimmed.replaceFirst("^\\./", "");
            } else {
                return "https://jkanime.net/" + trimmed.replaceFirst("^\\./", "");
            }
        }
        return trimmed;
    }

    // ─────────────────────────────────────────────────────────────
    //  Detección de Nuevos Episodios para Animes Seguidos
    // ─────────────────────────────────────────────────────────────

    private static boolean checkFollowedAnimes(Context ctx, List<FollowedAnime> followedAnimes, boolean force) {
        long now = System.currentTimeMillis();
        boolean anyNewFound = false;
        Set<String> cwUrls = getCurrentCwUrls(ctx);

        for (FollowedAnime anime : followedAnimes) {
            if (playbackSessionActive) return anyNewFound;

            if (DismissedContinueWatchingManager.isDismissed(ctx, anime.titulo, anime.detailUrl)) continue;

            // Si el usuario no ha visto ningún episodio, no lo metemos a Continuar Viendo todavía
            if (anime.maxWatchedEpisode <= 0) continue;

            // ── FILTRO INTELIGENTE POR DÍA DE EMISIÓN (BROADCAST SCHEDULE WINDOW) ──
            if (anime.broadcastDay != null && !anime.broadcastDay.isEmpty()) {
                // 1. ¿Estamos dentro de la ventana de emisión de 32h (desde 04:00 AM del día de emisión)?
                if (!force && !BroadcastScheduleResolver.isInAiringWindow(anime.broadcastDay)) {
                    Log.d(TAG, "Omitiendo escaneo de '" + anime.titulo + "' (Día: " + anime.broadcastDay + "): fuera de ventana activa (0 peticiones hoy).");
                    continue;
                }

                // 2. ¿El episodio de esta semana ya fue detectado?
                if (!force && BroadcastScheduleResolver.isWeeklyEpisodeAlreadyFound(anime.lastWeeklyEpisodeDetectedAt, anime.broadcastDay)) {
                    Log.d(TAG, "Omitiendo escaneo de '" + anime.titulo + "': nuevo episodio semanal ya detectado previamente.");
                    continue;
                }
            }

            String animeKey = anime.animeId;
            boolean animeNeedsForceCheck = force;

            if (!animeNeedsForceCheck) {
                Long lastCheck = lastAnimeCheckMs.get(animeKey);
                if (lastCheck != null && (now - lastCheck) < PER_ANIME_TTL_MS) {
                    continue; // Recientemente verificado
                }
            }

            // 1. Consultar detalle primero con caché rápido
            AnimeDetail detail = fetchAnimeDetail(ctx, anime.detailUrl, anime.fuente, animeNeedsForceCheck);

            // 2. LÓGICA INTELIGENTE: Si la caché dice que ya vimos todo, estamos esperando un episodio nuevo.
            // Forzamos petición a internet para descubrir si ya salió.
            if (!animeNeedsForceCheck && detail != null && detail.getSeasons() != null) {
                int maxAvailableInCache = 0;
                for (Season season : detail.getSeasons()) {
                    if (season.getEpisodes() == null) continue;
                    for (Episode ep : season.getEpisodes()) {
                        int epNum = ep.getEpisodeNumberInt() > 0 ? ep.getEpisodeNumberInt() 
                                : WatchedManager.extractEpisodeNumber(ep.getDetailUrl());
                        if (epNum > maxAvailableInCache) maxAvailableInCache = epNum;
                    }
                }
                
                // Si el usuario ya vio el máximo (o más), verificar si la serie finalizó antes de forzar la red
                if (anime.maxWatchedEpisode >= maxAvailableInCache) {
                    if (isAnimeFinished(detail)) {
                        AnimeItem completedItem = new AnimeItem(anime.titulo, "", anime.posterUrl, anime.detailUrl, 0);
                        CompletedManager.addCompleted(ctx, completedItem);
                        Log.d(TAG, "Anime finalizado detectado y omitido de rastreo: " + anime.titulo);
                        continue;
                    }
                    animeNeedsForceCheck = true;
                    detail = fetchAnimeDetail(ctx, anime.detailUrl, anime.fuente, true); // Petición Real a la Web
                }
            }

            lastAnimeCheckMs.put(animeKey, now);

            if (detail == null || detail.getSeasons() == null || detail.getSeasons().isEmpty()) {
                continue;
            }

            // Buscar el primer episodio posterior al último visto que esté disponible y no visto
            Episode nextUnwatched = findFirstUnwatchedEpisodeAfter(ctx, detail, anime.maxWatchedEpisode);
            if (nextUnwatched == null) continue;

            String cleanEpUrl = WatchedManager.cleanUrl(nextUnwatched.getDetailUrl());
            if (cleanEpUrl.isEmpty() || WatchedManager.isWatched(ctx, cleanEpUrl)) continue;
            if (cwUrls.contains(cleanEpUrl)) continue;

            int nextEpNum = nextUnwatched.getEpisodeNumberInt() > 0
                    ? nextUnwatched.getEpisodeNumberInt()
                    : WatchedManager.extractEpisodeNumber(cleanEpUrl);

            int maxAvailableEpisode = 0;
            if (detail.getSeasons() != null) {
                for (Season season : detail.getSeasons()) {
                    if (season == null || season.getEpisodes() == null) continue;
                    for (Episode ep : season.getEpisodes()) {
                        if (ep == null) continue;
                        int epNum = ep.getEpisodeNumberInt() > 0
                                ? ep.getEpisodeNumberInt()
                                : WatchedManager.extractEpisodeNumber(ep.getDetailUrl());
                        if (epNum > maxAvailableEpisode) {
                            maxAvailableEpisode = epNum;
                        }
                    }
                }
            }

            boolean isAnimeCompleted = CompletedManager.isCompleted(ctx, anime.detailUrl);
            int previousKnownEpisodes = WatchedManager.getLastKnownEpisodeCount(ctx, anime.detailUrl);
            boolean isNew = false;
            if (!isAnimeCompleted && anime.maxWatchedEpisode > 0) {
                if (previousKnownEpisodes > 0) {
                    // Solo es NUEVO si la serie realmente creció (maxAvailableEpisode > previousKnownEpisodes)
                    // y el usuario ya había visto todos los episodios previamente existentes:
                    if (maxAvailableEpisode > previousKnownEpisodes
                            && anime.maxWatchedEpisode >= previousKnownEpisodes
                            && nextEpNum == maxAvailableEpisode) {
                        isNew = true;
                    }
                } else {
                    if (anime.maxWatchedEpisode == maxAvailableEpisode - 1 && nextEpNum == maxAvailableEpisode) {
                        isNew = true;
                    }
                }
            }

            if (maxAvailableEpisode > 0) {
                WatchedManager.setLastKnownEpisodeCount(ctx, anime.detailUrl, maxAvailableEpisode);
            }

            String episodeLabel = nextUnwatched.getTitle() != null && !nextUnwatched.getTitle().trim().isEmpty()
                    ? nextUnwatched.getTitle().trim()
                    : (nextEpNum > 0 ? "Episodio " + nextEpNum : "Episodio");

            String rawPoster = nextUnwatched.getThumbnail() != null && !nextUnwatched.getThumbnail().trim().isEmpty()
                    ? nextUnwatched.getThumbnail().trim()
                    : (detail.getPoster() != null && !detail.getPoster().trim().isEmpty()
                        ? detail.getPoster().trim() : anime.posterUrl);

            String poster = sanitizeTrackerPoster(rawPoster, anime.fuente);
            if (poster.isEmpty()) {
                try {
                    CachedAnimeDetail cached = CacheRepository.getInstance(ctx).peekAnimeDetail(anime.detailUrl);
                    if (cached != null && cached.posterUrl != null && !cached.posterUrl.trim().isEmpty()) {
                        poster = sanitizeTrackerPoster(cached.posterUrl, anime.fuente);
                    }
                } catch (Exception ignored) {}
            }

            String title = detail.getTitle() != null && !detail.getTitle().trim().isEmpty()
                    ? detail.getTitle().trim() : anime.titulo;

            AnimeItem newItem = new AnimeItem(title, episodeLabel, poster, cleanEpUrl, 0);
            newItem.setFuente(anime.fuente);
            newItem.setNewEpisode(isNew);
            if (isNew) {
                newItem.setLastWatchedAt(System.currentTimeMillis());
            } else if (anime.lastUserWatchedAt > 0) {
                newItem.setLastWatchedAt(anime.lastUserWatchedAt);
            }

            // Guardar inmediatamente en SharedPreferences y Room
            if (isNew) {
                HomeFragment.markNewEpisodeFlag(ctx, cleanEpUrl);
            } else {
                HomeFragment.clearNewEpisodeFlag(ctx, cleanEpUrl);
            }
            HomeFragment.saveToHistory(ctx, newItem);
            NextEpisodeValidator.removePendingForEpisodeUrl(ctx, cleanEpUrl);

            cwUrls.add(cleanEpUrl);
            if (isNew) {
                anyNewFound = true;
                BroadcastScheduleResolver.markWeeklyEpisodeDetected(ctx, anime.animeId);
                anime.lastWeeklyEpisodeDetectedAt = System.currentTimeMillis();
                Log.d(TAG, "Nuevo episodio detectado y añadido a Continuar viendo: "
                        + title + " - " + episodeLabel + " (" + cleanEpUrl + ")");
                try {
                    com.example.anime.ui.notifications.SyncNotificationHelper.getInstance(ctx)
                            .notifyNewEpisode(title, episodeLabel, cleanEpUrl, poster);
                } catch (Exception ignored) {}
            } else {
                Log.d(TAG, "Episodio a continuar añadido: "
                        + title + " - " + episodeLabel + " (" + cleanEpUrl + ")");
            }
        }

        return anyNewFound;
    }

    @Nullable
    private static Episode findFirstUnwatchedEpisodeAfter(Context ctx, AnimeDetail detail, int maxWatchedEp) {
        if (detail == null || detail.getSeasons() == null) return null;

        for (Season season : detail.getSeasons()) {
            if (season == null || season.getEpisodes() == null) continue;
            for (Episode episode : season.getEpisodes()) {
                if (episode == null || episode.getDetailUrl() == null) continue;
                String cleanUrl = WatchedManager.cleanUrl(episode.getDetailUrl());
                if (cleanUrl.isEmpty()) continue;

                int epNum = episode.getEpisodeNumberInt() > 0
                        ? episode.getEpisodeNumberInt()
                        : WatchedManager.extractEpisodeNumber(cleanUrl);

                if (epNum > maxWatchedEp && !WatchedManager.isWatched(ctx, cleanUrl)) {
                    return episode;
                }
            }
        }
        return null;
    }

    /**
     * Sincroniza episodios recientes de la portada con los animes seguidos.
     * Detección a coste cero de red si el episodio ya vino en la portada.
     */
    public static void syncRecentEpisodes(Context ctx, List<AnimeItem> recentItems) {
        if (ctx == null || recentItems == null || recentItems.isEmpty()) return;
        if (playbackSessionActive) return;

        TRACKER_EXECUTOR.execute(() -> {
            try {
                // 1. Actualizar el conteo conocido e invalidar cachés obsoletas para TODOS los recientes de portada
                for (AnimeItem recent : recentItems) {
                    if (recent == null || recent.getDetailUrl() == null) continue;
                    String cleanEpUrl = WatchedManager.cleanUrl(recent.getDetailUrl());
                    if (cleanEpUrl.isEmpty()) continue;
                    int epNum = WatchedManager.extractEpisodeNumber(cleanEpUrl);
                    if (epNum <= 0 && recent.getEpisodio() != null) {
                        epNum = WatchedManager.extractEpisodeNumber(recent.getEpisodio());
                    }
                    if (epNum <= 0) continue;
                    String epBase = WatchedManager.getAnimeBaseUrl(cleanEpUrl);
                    if (!epBase.isEmpty()) {
                        invalidateStaleDetailCacheIfNeeded(ctx, epBase, epNum);
                    }
                }

                List<FollowedAnime> followed = getFollowedAnimes(ctx);
                if (followed.isEmpty()) return;

                Set<String> cwUrls = getCurrentCwUrls(ctx);
                boolean addedAny = false;

                for (AnimeItem recent : recentItems) {
                    if (recent == null || recent.getDetailUrl() == null) continue;
                    String cleanEpUrl = WatchedManager.cleanUrl(recent.getDetailUrl());
                    if (cleanEpUrl.isEmpty() || WatchedManager.isWatched(ctx, cleanEpUrl)) continue;
                    if (cwUrls.contains(cleanEpUrl)) continue;

                    int epNum = WatchedManager.extractEpisodeNumber(cleanEpUrl);
                    if (epNum <= 0) continue;

                    String epBase = WatchedManager.getAnimeBaseUrl(cleanEpUrl);

                    for (FollowedAnime fa : followed) {
                        if (fa.maxWatchedEpisode <= 0 || epNum <= fa.maxWatchedEpisode) continue;

                        boolean match = epBase.equals(fa.detailUrl)
                                || CanonicalAnimeUtil.isSameAnime(fa.titulo, fa.detailUrl, recent.getTitulo(), cleanEpUrl);

                        if (match) {
                            invalidateStaleDetailCacheIfNeeded(ctx, fa.detailUrl, epNum);
                        }

                        if (epNum != fa.maxWatchedEpisode + 1) continue;

                        if (match) {
                            if (CompletedManager.isCompleted(ctx, fa.detailUrl)) continue;
                            if (DismissedContinueWatchingManager.isDismissed(ctx, recent.getTitulo(), cleanEpUrl)
                                    || DismissedContinueWatchingManager.isDismissed(ctx, fa.titulo, fa.detailUrl)) continue;

                            String title = recent.getTitulo() != null && !recent.getTitulo().isEmpty()
                                    ? recent.getTitulo() : fa.titulo;
                            String image = recent.getImagenUrl() != null && !recent.getImagenUrl().isEmpty()
                                    ? recent.getImagenUrl() : fa.posterUrl;
                            String label = "Episodio " + epNum;

                            AnimeItem newItem = new AnimeItem(title, label, image, cleanEpUrl, 0);
                            String fuente = recent.getFuente() != null ? recent.getFuente() : fa.fuente;
                            if (fuente != null && !fuente.isEmpty()) newItem.setFuente(fuente);
                            newItem.setNewEpisode(true);
                            newItem.setLastWatchedAt(System.currentTimeMillis());

                            HomeFragment.markNewEpisodeFlag(ctx, cleanEpUrl);
                            HomeFragment.saveToHistory(ctx, newItem);
                            NextEpisodeValidator.removePendingForEpisodeUrl(ctx, cleanEpUrl);
                            BroadcastScheduleResolver.markWeeklyEpisodeDetected(ctx, fa.animeId);
                            fa.lastWeeklyEpisodeDetectedAt = System.currentTimeMillis();

                            cwUrls.add(cleanEpUrl);
                            lastAnimeCheckMs.put(fa.animeId, System.currentTimeMillis());
                            addedAny = true;
                            Log.d(TAG, "Quick-sync recent episode detected: " + title + " - " + label);
                            try {
                                com.example.anime.ui.notifications.SyncNotificationHelper.getInstance(ctx)
                                        .notifyNewEpisode(title, label, cleanEpUrl, image);
                            } catch (Exception ignored) {}
                            break;
                        }
                    }
                }

                if (addedAny) {
                    new Handler(Looper.getMainLooper()).post(() -> {
                        try {
                            com.example.anime.data.sync.SyncManager.getInstance(ctx).notifySyncComplete();
                        } catch (Exception ignored) {}
                    });
                }
            } catch (Exception e) {
                Log.w(TAG, "syncRecentEpisodes error: " + e.getMessage());
            }
        });
    }

    private static void invalidateStaleDetailCacheIfNeeded(Context ctx, String detailUrl, int minExpectedEpisode) {
        if (ctx == null || detailUrl == null || detailUrl.isEmpty() || minExpectedEpisode <= 0) return;
        try {
            String normalizedUrl = normalizeDetailUrlForCache(detailUrl);
            List<String> candidateUrls = new ArrayList<>();
            candidateUrls.add(normalizedUrl);

            String slug = CanonicalAnimeUtil.extractSlugFromUrl(normalizedUrl);
            if (!slug.isEmpty()) {
                String jkUrl = "https://jkanime.net/" + slug + "/";
                String av1Url = "https://animeav1.com/media/" + slug + "/";
                if (!candidateUrls.contains(jkUrl)) candidateUrls.add(jkUrl);
                if (!candidateUrls.contains(av1Url)) candidateUrls.add(av1Url);
            }

            CacheRepository repo = CacheRepository.getInstance(ctx);
            for (String candidateUrl : candidateUrls) {
                int currentKnown = WatchedManager.getLastKnownEpisodeCount(ctx, candidateUrl);
                if (minExpectedEpisode > currentKnown) {
                    WatchedManager.setLastKnownEpisodeCount(ctx, candidateUrl, minExpectedEpisode);
                }

                CachedAnimeDetail diskCached = repo.peekAnimeDetail(candidateUrl);
                if (diskCached != null && diskCached.jsonData != null && !diskCached.jsonData.isEmpty()) {
                    AnimeDetail cachedDetail = GsonInstance.getInstance().fromJson(diskCached.jsonData, AnimeDetail.class);
                    int cachedMaxEp = getMaxEpisodeNumber(cachedDetail);
                    if (cachedMaxEp < minExpectedEpisode) {
                        Log.d(TAG, "Invalidating stale detail cache for " + candidateUrl
                                + " (cachedMax=" + cachedMaxEp + ", recentEp=" + minExpectedEpisode + ")");
                        repo.deleteAnimeDetail(candidateUrl);
                        repo.deleteEpisodeList(candidateUrl);
                        JKAnimeScraper.invalidateDetailCache(candidateUrl);
                        AnimeDetailActivity.invalidateMemoryDetailCache(candidateUrl);
                    }
                } else {
                    JKAnimeScraper.invalidateDetailCache(candidateUrl);
                    AnimeDetailActivity.invalidateMemoryDetailCache(candidateUrl);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Error invalidating stale detail cache for " + detailUrl + ": " + e.getMessage());
        }
    }

    private static int getMaxEpisodeNumber(@Nullable AnimeDetail detail) {
        if (detail == null || detail.getSeasons() == null) return 0;
        int maxEp = 0;
        for (Season season : detail.getSeasons()) {
            if (season == null || season.getEpisodes() == null) continue;
            for (Episode ep : season.getEpisodes()) {
                if (ep == null) continue;
                int num = ep.getEpisodeNumberInt() > 0
                        ? ep.getEpisodeNumberInt()
                        : WatchedManager.extractEpisodeNumber(ep.getDetailUrl());
                if (num > maxEp) maxEp = num;
            }
        }
        return maxEp;
    }

    // ─────────────────────────────────────────────────────────────
    //  Fetch seguro con Caché de AnimeDetail
    // ─────────────────────────────────────────────────────────────

    @Nullable
    private static AnimeDetail fetchAnimeDetail(Context ctx, String detailUrl, String fuente, boolean force) {
        if (detailUrl == null || detailUrl.isEmpty()) return null;
        String normalizedUrl = normalizeDetailUrlForCache(detailUrl);

        // 1. Revisar CacheRepository primero si no es forzado
        if (!force) {
            try {
                CacheRepository repo = CacheRepository.getInstance(ctx);
                CachedAnimeDetail diskCached = repo.peekAnimeDetail(normalizedUrl);
                if (diskCached != null && diskCached.isValid() && diskCached.jsonData != null && !diskCached.jsonData.isEmpty()) {
                    AnimeDetail diskDetail = GsonInstance.getInstance().fromJson(diskCached.jsonData, AnimeDetail.class);
                    if (diskDetail != null && diskDetail.getSeasons() != null && !diskDetail.getSeasons().isEmpty()) {
                        int cachedMax = getMaxEpisodeNumber(diskDetail);
                        int knownMax = WatchedManager.getLastKnownEpisodeCount(ctx, normalizedUrl);
                        if (knownMax <= cachedMax) {
                            return diskDetail;
                        }
                    }
                }
            } catch (Exception e) {
                Log.w(TAG, "Error checking CacheRepository for " + detailUrl + ": " + e.getMessage());
            }
        } else {
            JKAnimeScraper.invalidateDetailCache(detailUrl);
        }

        // 2. Fetch remoto según scraper
        try {
            String source = fuente != null ? fuente.toLowerCase() : detectFuente(detailUrl);
            final AnimeDetail detail;
            if ("animev1".equals(source) || detailUrl.contains("animev1.com")) {
                detail = AnimeV1Scraper.getAnimeDetail(detailUrl);
            } else if ("animeav1".equals(source) || detailUrl.contains("animeav1.com")) {
                detail = AnimeAV1Scraper.getAnimeDetail(detailUrl);
            } else {
                detail = JKAnimeScraper.getAnimeDetail(detailUrl);
            }

            if (detail != null && detail.getSeasons() != null && !detail.getSeasons().isEmpty()) {
                // Guardar en CacheRepository para uso instantáneo en AnimeDetailActivity
                try {
                    AnimeDetailActivity.invalidateMemoryDetailCache(normalizedUrl);
                    CacheRepository.getInstance(ctx).cacheAnimeDetail(
                            normalizedUrl,
                            detail.getTitle() != null ? detail.getTitle() : "",
                            detail.getPoster() != null ? detail.getPoster() : "",
                            detail.getDescription() != null ? detail.getDescription() : "",
                            GsonInstance.getInstance().toJson(detail),
                            source
                    );
                } catch (Exception e) {
                    Log.w(TAG, "Error caching detail in repository: " + e.getMessage());
                }
                return detail;
            }
        } catch (Exception e) {
            Log.w(TAG, "Error fetching detail from network for " + detailUrl + ": " + e.getMessage());
        }
        return null;
    }

    private static String normalizeDetailUrlForCache(String url) {
        if (url == null) return "";
        String clean = url.trim();
        int queryIdx = clean.indexOf('?');
        if (queryIdx >= 0) clean = clean.substring(0, queryIdx);
        int hashIdx = clean.indexOf('#');
        if (hashIdx >= 0) clean = clean.substring(0, hashIdx);
        return clean.endsWith("/") ? clean : (clean + "/");
    }

    private static String detectFuente(String url) {
        if (url == null) return "jkanime";
        String lower = url.toLowerCase();
        if (lower.contains("animeav1.com")) return "animeav1";
        if (lower.contains("animev1.com"))  return "animev1";
        if (lower.contains("latinoyt.com")) return "latinoyt";
        return "jkanime";
    }

    // ─────────────────────────────────────────────────────────────
    //  Pending-episode check (delegates to NextEpisodeValidator)
    // ─────────────────────────────────────────────────────────────

    private static void checkPendingEpisodes(Context ctx) {
        if (playbackSessionActive) return;
        NextEpisodeValidator.checkPendingNextEpisodes(ctx, TRACKER_EXECUTOR, newItem -> {
            if (playbackSessionActive) return;
            String cleanUrl = WatchedManager.cleanUrl(newItem.getDetailUrl());
            if (cleanUrl.isEmpty()) return;
            if (DismissedContinueWatchingManager.isDismissed(ctx, newItem.getTitulo(), cleanUrl)) {
                NextEpisodeValidator.removePendingForEpisodeUrl(ctx, cleanUrl);
                return;
            }
            if (WatchedManager.isWatched(ctx, cleanUrl)) {
                NextEpisodeValidator.removePendingForEpisodeUrl(ctx, cleanUrl);
                return;
            }
            if (newItem.getFuente() == null || newItem.getFuente().isEmpty()) {
                newItem.setFuente(detectFuente(cleanUrl));
            }
            HomeFragment.markNewEpisodeFlag(ctx, cleanUrl);
            newItem.setNewEpisode(true);
            HomeFragment.saveToHistory(ctx, newItem);
            NextEpisodeValidator.removePendingForEpisodeUrl(ctx, cleanUrl);
            String canonId = CanonicalAnimeUtil.getCanonicalAnimeId(newItem.getTitulo(), cleanUrl);
            if (!canonId.isEmpty()) {
                BroadcastScheduleResolver.markWeeklyEpisodeDetected(ctx, canonId);
            }
            Log.d(TAG, "Pending now available: " + newItem.getTitulo() + " - " + newItem.getEpisodio());
            try {
                com.example.anime.ui.notifications.SyncNotificationHelper.getInstance(ctx)
                        .notifyNewEpisode(newItem.getTitulo(), newItem.getEpisodio(), cleanUrl, newItem.getImagenUrl());
            } catch (Exception ignored) {}
        });
    }

    // ─────────────────────────────────────────────────────────────
    //  Helpers
    // ─────────────────────────────────────────────────────────────

    private static void postCallback(@Nullable Runnable callback) {
        if (callback != null) {
            new Handler(Looper.getMainLooper()).post(callback);
        }
    }

    private static boolean isAnimeFinished(@Nullable AnimeDetail detail) {
        if (detail == null) return false;
        String status = detail.getStatusText();
        if (status == null || status.trim().isEmpty()) return false;
        String lower = status.trim().toLowerCase();
        return lower.contains("finaliz") || lower.contains("finish") || lower.contains("concluid") || lower.contains("complet");
    }

    private static Set<String> getCurrentCwUrls(Context ctx) {
        Set<String> urls = new HashSet<>();
        try {
            List<ContinueWatchingEntity> roomEntries = LocalPersistenceManager.getInstance(ctx).getContinueWatching();
            if (roomEntries != null) {
                for (ContinueWatchingEntity entity : roomEntries) {
                    String clean = WatchedManager.cleanUrl(entity.getEpisodeUrl());
                    if (!clean.isEmpty()) urls.add(clean);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "getCurrentCwUrls from Room failed: " + e.getMessage());
        }
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_HISTORY, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_HISTORY, "");
        if (!raw.isEmpty()) {
            for (String entry : raw.split("\\|\\|")) {
                String[] parts = entry.split("\\|", 4);
                if (parts.length < 4) continue;
                String urlRaw = parts[3];
                String url = urlRaw.contains("@@") ? urlRaw.substring(0, urlRaw.indexOf("@@")) : urlRaw;
                String clean = WatchedManager.cleanUrl(url);
                if (!clean.isEmpty()) urls.add(clean);
            }
        }
        return urls;
    }
}
