package com.example.anime.utils;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.anime.data.local.LocalPersistenceManager;
import com.example.anime.data.local.entity.ContinueWatchingEntity;
import com.example.anime.data.remote.FirestoreService;
import com.example.anime.database.entities.CachedSchedule;
import com.example.anime.models.AnimeSchedule;
import com.example.anime.models.CatalogAnimeMetadata;
import com.example.anime.repository.CacheRepository;
import com.google.gson.reflect.TypeToken;

import java.text.Normalizer;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Motor central de resolución de día de emisión y cálculo de ventanas de emisión.
 * Permite que los animes en seguimiento se escaneen ÚNICAMENTE durante su ventana activa
 * (desde las 04:00 AM del día de emisión hasta las 12:00 PM del día siguiente).
 */
public final class BroadcastScheduleResolver {

    private static final String TAG = "BroadcastResolver";

    public static final String DAY_MONDAY = "LUNES";
    public static final String DAY_TUESDAY = "MARTES";
    public static final String DAY_WEDNESDAY = "MIERCOLES";
    public static final String DAY_THURSDAY = "JUEVES";
    public static final String DAY_FRIDAY = "VIERNES";
    public static final String DAY_SATURDAY = "SABADO";
    public static final String DAY_SUNDAY = "DOMINGO";

    // Duración de la ventana de escaneo: 32 horas (Día de emisión 04:00 AM -> Sig. día 12:00 PM)
    private static final long AIRING_WINDOW_DURATION_MS = 32L * 60L * 60L * 1000L;

    // Caché en memoria para evitar accesos repetidos a disco/red
    private static final Map<String, String> RESOLVED_DAYS_CACHE = new ConcurrentHashMap<>();

    private BroadcastScheduleResolver() {}

    /**
     * Normaliza un nombre de día en español a una constante canónica en mayúsculas sin tildes.
     */
    @Nullable
    public static String normalizeDayName(@Nullable String rawDay) {
        if (rawDay == null || rawDay.trim().isEmpty()) return null;
        String clean = Normalizer.normalize(rawDay.trim().toUpperCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "");

        if (clean.contains("LUNES")) return DAY_MONDAY;
        if (clean.contains("MARTES")) return DAY_TUESDAY;
        if (clean.contains("MIERCOLES")) return DAY_WEDNESDAY;
        if (clean.contains("JUEVES")) return DAY_THURSDAY;
        if (clean.contains("VIERNES")) return DAY_FRIDAY;
        if (clean.contains("SABADO")) return DAY_SATURDAY;
        if (clean.contains("DOMINGO")) return DAY_SUNDAY;

        return null;
    }

    /**
     * Convierte el nombre del día al entero de Calendar (Calendar.MONDAY .. Calendar.SUNDAY).
     * Retorna -1 si no es válido.
     */
    public static int dayNameToCalendarDay(@Nullable String dayName) {
        String normalized = normalizeDayName(dayName);
        if (normalized == null) return -1;
        switch (normalized) {
            case DAY_MONDAY: return Calendar.MONDAY;
            case DAY_TUESDAY: return Calendar.TUESDAY;
            case DAY_WEDNESDAY: return Calendar.WEDNESDAY;
            case DAY_THURSDAY: return Calendar.THURSDAY;
            case DAY_FRIDAY: return Calendar.FRIDAY;
            case DAY_SATURDAY: return Calendar.SATURDAY;
            case DAY_SUNDAY: return Calendar.SUNDAY;
            default: return -1;
        }
    }

    /**
     * Convierte un entero de Calendar al nombre normalizado de día.
     */
    @Nullable
    public static String calendarDayToDayName(int calendarDay) {
        switch (calendarDay) {
            case Calendar.MONDAY: return DAY_MONDAY;
            case Calendar.TUESDAY: return DAY_TUESDAY;
            case Calendar.WEDNESDAY: return DAY_WEDNESDAY;
            case Calendar.THURSDAY: return DAY_THURSDAY;
            case Calendar.FRIDAY: return DAY_FRIDAY;
            case Calendar.SATURDAY: return DAY_SATURDAY;
            case Calendar.SUNDAY: return DAY_SUNDAY;
            default: return null;
        }
    }

    /**
     * Calcula el inicio (timestamp ms) de la ventana de emisión más reciente para el día dado.
     * La ventana siempre comienza a las 04:00 AM del día de emisión.
     */
    public static long getRecentWindowStartMs(int targetDayOfWeek) {
        Calendar cal = Calendar.getInstance();
        Calendar windowStart = (Calendar) cal.clone();
        windowStart.set(Calendar.HOUR_OF_DAY, 4);
        windowStart.set(Calendar.MINUTE, 0);
        windowStart.set(Calendar.SECOND, 0);
        windowStart.set(Calendar.MILLISECOND, 0);

        int currentDayOfWeek = cal.get(Calendar.DAY_OF_WEEK);
        int diff = currentDayOfWeek - targetDayOfWeek;
        if (diff < 0) {
            diff += 7;
        }
        // Si hoy es el día objetivo pero aún no son las 04:00 AM, la última ventana fue hace 7 días
        if (diff == 0 && cal.before(windowStart)) {
            diff = 7;
        }
        windowStart.add(Calendar.DAY_OF_YEAR, -diff);
        return windowStart.getTimeInMillis();
    }

    /**
     * Comprueba si el momento actual se encuentra dentro de la ventana de emisión activa de 32 horas:
     * desde las 04:00 AM del día de emisión hasta las 12:00 PM del día posterior.
     */
    public static boolean isInAiringWindow(@Nullable String broadcastDay) {
        if (broadcastDay == null || broadcastDay.trim().isEmpty()) {
            return true; // Fallback: si no se conoce el día, se permite el escaneo regular
        }
        int targetCalDay = dayNameToCalendarDay(broadcastDay);
        if (targetCalDay == -1) {
            return true; // Fallback ante día irreconocible
        }

        long windowStartMs = getRecentWindowStartMs(targetCalDay);
        long windowEndMs = windowStartMs + AIRING_WINDOW_DURATION_MS;
        long now = System.currentTimeMillis();

        return now >= windowStartMs && now <= windowEndMs;
    }

    /**
     * Determina si ya se detectó el nuevo episodio de la semana en curso.
     * Si el episodio fue detectado a partir del inicio de la ventana activa actual,
     * el escaneo para ese anime se apaga hasta la próxima semana.
     */
    public static boolean isWeeklyEpisodeAlreadyFound(long lastWeeklyEpisodeDetectedAt, @Nullable String broadcastDay) {
        if (lastWeeklyEpisodeDetectedAt <= 0) return false;
        if (broadcastDay == null || broadcastDay.trim().isEmpty()) return false;

        int targetCalDay = dayNameToCalendarDay(broadcastDay);
        if (targetCalDay == -1) return false;

        long windowStartMs = getRecentWindowStartMs(targetCalDay);
        // Si fue detectado durante la ventana actual (>= windowStartMs), ya estamos al día
        return lastWeeklyEpisodeDetectedAt >= windowStartMs;
    }

    /**
     * Resuelve el día de emisión de un anime de manera síncrona/rápida consultando
     * en orden de menor a mayor costo:
     * 1. Caché en memoria de la clase
     * 2. Tabla local de Continuar Viendo (Room)
     * 3. Calendario semanal en disco (Room CachedSchedule)
     */
    @Nullable
    public static String resolveBroadcastDayFast(@NonNull Context ctx, @NonNull String animeId,
                                                @Nullable String title, @Nullable String detailUrl) {
        // 1. Caché en memoria rápida
        String cached = RESOLVED_DAYS_CACHE.get(animeId);
        if (cached == null && title != null && !title.isEmpty()) {
            String cleanTitle = CanonicalAnimeUtil.normalizeAnimeTitle(title);
            if (!cleanTitle.isEmpty()) {
                cached = RESOLVED_DAYS_CACHE.get("title_" + cleanTitle.toLowerCase(Locale.ROOT));
            }
        }
        if (cached == null && detailUrl != null && !detailUrl.isEmpty()) {
            String slug = CanonicalAnimeUtil.extractSlugFromUrl(detailUrl);
            if (!slug.isEmpty()) {
                cached = RESOLVED_DAYS_CACHE.get(slug);
            }
        }
        if (cached != null) return cached;

        // 2. Room ContinueWatchingEntity
        try {
            ContinueWatchingEntity entity = LocalPersistenceManager.getInstance(ctx).getContinueWatchingEntry(animeId);
            if (entity != null && entity.getBroadcastDay() != null && !entity.getBroadcastDay().isEmpty()) {
                String norm = normalizeDayName(entity.getBroadcastDay());
                if (norm != null) {
                    onDayResolved(ctx, animeId, title, detailUrl, norm);
                    return norm;
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Error checking Room for broadcastDay: " + e.getMessage());
        }

        // 3. Calendario en memoria de CalendarFragment (L1)
        Map<String, List<AnimeSchedule>> memMap = com.example.anime.CalendarFragment.getMemoryScheduleCache();
        if (memMap != null && !memMap.isEmpty()) {
            populateFromScheduleMap(memMap);
            String day = matchDayFromMap(memMap, title, detailUrl);
            if (day != null) {
                onDayResolved(ctx, animeId, title, detailUrl, day);
                return day;
            }
        }

        // 4. Calendario semanal local (CachedSchedule Room L2)
        try {
            CacheRepository repo = CacheRepository.getInstance(ctx);
            CachedSchedule weekly = repo.peekSchedule(com.example.anime.calendar.ScheduleRepository.CACHE_KEY);
            if (weekly != null && weekly.jsonScheduleData != null) {
                com.example.anime.models.AnimeScheduleWeek week = GsonInstance.getInstance().fromJson(
                        weekly.jsonScheduleData, com.example.anime.models.AnimeScheduleWeek.class);
                if (week != null && week.entries != null) {
                    Map<String, List<AnimeSchedule>> days = com.example.anime.calendar.ScheduleWeek.group(week, java.time.ZoneId.systemDefault());
                    populateFromScheduleMap(days);
                    String day = matchDayFromMap(days, title, detailUrl);
                    if (day != null) { onDayResolved(ctx, animeId, title, detailUrl, day); return day; }
                }
            }
            CachedSchedule sched = repo.peekSchedule("schedule_week_jkanime");
            if (sched == null || sched.jsonScheduleData == null || sched.jsonScheduleData.isEmpty()) {
                sched = repo.peekSchedule("schedule_jkanime");
            }
            if (sched != null && sched.jsonScheduleData != null && !sched.jsonScheduleData.isEmpty()) {
                java.lang.reflect.Type type = new TypeToken<Map<String, List<AnimeSchedule>>>() {}.getType();
                Map<String, List<AnimeSchedule>> map = GsonInstance.getInstance().fromJson(sched.jsonScheduleData, type);
                if (map != null) {
                    populateFromScheduleMap(map);
                    String day = matchDayFromMap(map, title, detailUrl);
                    if (day != null) {
                        onDayResolved(ctx, animeId, title, detailUrl, day);
                        return day;
                    }
                }
            } else {
                // Si no hay horario en caché, programar precarga silenciosa en segundo plano
                triggerBackgroundScheduleFetch(ctx);
            }
        } catch (Exception e) {
            Log.w(TAG, "Error matching schedule in Room: " + e.getMessage());
        }

        return null;
    }

    /**
     * Llena la memoria caché con todos los animes del horario semanal
     * para que cualquier resolución por título, ID canónico o slug sea inmediata a 0ms.
     */
    public static void populateFromScheduleMap(@Nullable Map<String, List<AnimeSchedule>> schedule) {
        if (schedule == null || schedule.isEmpty()) return;
        for (Map.Entry<String, List<AnimeSchedule>> entry : schedule.entrySet()) {
            String dayKey = entry.getKey();
            String normDay = normalizeDayName(dayKey);
            if (normDay == null || entry.getValue() == null) continue;

            for (AnimeSchedule item : entry.getValue()) {
                if (item == null) continue;
                if (item.title != null && !item.title.trim().isEmpty()) {
                    String cleanTitle = CanonicalAnimeUtil.normalizeAnimeTitle(item.title);
                    if (!cleanTitle.isEmpty()) {
                        RESOLVED_DAYS_CACHE.put("title_" + cleanTitle.toLowerCase(Locale.ROOT), normDay);
                    }
                }
                String providerUrl = item.anilistId > 0 ? null : item.detailUrl;
                String canonId = CanonicalAnimeUtil.getCanonicalAnimeId(item.title, providerUrl);
                if (!canonId.isEmpty()) {
                    RESOLVED_DAYS_CACHE.put(canonId, normDay);
                }
                String slug = CanonicalAnimeUtil.extractSlugFromUrl(providerUrl);
                if (!slug.isEmpty()) {
                    RESOLVED_DAYS_CACHE.put(slug, normDay);
                }
            }
        }
    }

    @Nullable
    private static String matchDayFromMap(Map<String, List<AnimeSchedule>> map, @Nullable String title, @Nullable String detailUrl) {
        if (map == null) return null;
        for (Map.Entry<String, List<AnimeSchedule>> entry : map.entrySet()) {
            String dayKey = entry.getKey();
            List<AnimeSchedule> list = entry.getValue();
            if (list == null) continue;

            for (AnimeSchedule item : list) {
                if (item == null) continue;
                if (item.anilistId > 0
                        ? com.example.anime.calendar.ScheduleCatalogMatcher.matchesTitle(item, title)
                        : CanonicalAnimeUtil.isSameAnime(title, detailUrl, item.title, item.detailUrl)) {
                    String norm = normalizeDayName(dayKey != null ? dayKey : item.day);
                    if (norm != null) {
                        return norm;
                    }
                }
            }
        }
        return null;
    }

    private static void onDayResolved(@NonNull Context ctx, @NonNull String animeId,
                                      @Nullable String title, @Nullable String detailUrl, @NonNull String normDay) {
        RESOLVED_DAYS_CACHE.put(animeId, normDay);
        if (title != null && !title.isEmpty()) {
            String cleanTitle = CanonicalAnimeUtil.normalizeAnimeTitle(title);
            if (!cleanTitle.isEmpty()) {
                RESOLVED_DAYS_CACHE.put("title_" + cleanTitle.toLowerCase(Locale.ROOT), normDay);
            }
        }
        if (detailUrl != null && !detailUrl.isEmpty()) {
            String slug = CanonicalAnimeUtil.extractSlugFromUrl(detailUrl);
            if (!slug.isEmpty()) {
                RESOLVED_DAYS_CACHE.put(slug, normDay);
            }
        }
        LocalPersistenceManager.getInstance(ctx).updateContinueWatchingBroadcastDay(animeId, normDay);
        saveBroadcastDayToFirestore(ctx, detailUrl, title, normDay);
        Log.d(TAG, "Día de emisión resuelto desde calendario: " + title + " -> " + normDay);
    }

    private static void triggerBackgroundScheduleFetch(@NonNull Context ctx) {
        com.example.anime.calendar.ScheduleRepository.getInstance(ctx).refreshIfNeeded(null);
    }

    /**
     * Intenta resolver el día de emisión desde Firestore de forma asíncrona si no se conocía localmente.
     */
    public static void resolveBroadcastDayFromRemoteAsync(@NonNull Context ctx, @NonNull String animeId,
                                                          @Nullable String title, @Nullable String detailUrl) {
        if (detailUrl == null || detailUrl.isEmpty()) return;
        try {
            FirestoreService.getInstance().getCatalogMetadata(detailUrl, meta -> {
                if (meta != null && meta.getBroadcastDay() != null && !meta.getBroadcastDay().isEmpty()) {
                    String norm = normalizeDayName(meta.getBroadcastDay());
                    if (norm != null) {
                        Map<String, List<AnimeSchedule>> schedule = com.example.anime.calendar.ScheduleRepository.peekMemory();
                        String cachedDay = matchDayFromMap(schedule, title, detailUrl);
                        if (cachedDay != null && !norm.equals(cachedDay)) {
                            com.example.anime.calendar.ScheduleRepository.getInstance(ctx).onImportantChange();
                        }
                        RESOLVED_DAYS_CACHE.put(animeId, norm);
                        LocalPersistenceManager.getInstance(ctx).updateContinueWatchingBroadcastDay(animeId, norm);
                        Log.d(TAG, "Día de emisión resuelto desde Firestore: " + title + " -> " + norm);
                    }
                }
            });
        } catch (Exception e) {
            Log.w(TAG, "Error querying Firestore for broadcastDay: " + e.getMessage());
        }
    }

    /**
     * Guarda colaborativamente el día de emisión en Cloud Firestore.
     */
    public static void saveBroadcastDayToFirestore(@NonNull Context ctx, @Nullable String detailUrl,
                                                   @Nullable String title, @NonNull String broadcastDay) {
        if (detailUrl == null || detailUrl.isEmpty()) return;
        try {
            FirestoreService fs = FirestoreService.getInstance();
            CatalogAnimeMetadata meta = new CatalogAnimeMetadata();
            meta.setSlug(detailUrl);
            meta.setTitle(title != null ? title : "");
            meta.setBroadcastDay(broadcastDay);
            fs.saveCatalogMetadataIfEligible(meta);
        } catch (Exception e) {
            Log.w(TAG, "Error saving broadcastDay to Firestore: " + e.getMessage());
        }
    }

    /**
     * Registra que se descubrió el episodio semanal para apagar el escaneo de este anime.
     */
    public static void markWeeklyEpisodeDetected(@NonNull Context ctx, @NonNull String animeId) {
        long now = System.currentTimeMillis();
        try {
            LocalPersistenceManager.getInstance(ctx).updateContinueWatchingLastWeeklyEpisode(animeId, now);
            Log.d(TAG, "Episodio semanal detectado y marcado para " + animeId + " a las " + now);
        } catch (Exception e) {
            Log.w(TAG, "Error marking weekly episode detected: " + e.getMessage());
        }
    }
}
