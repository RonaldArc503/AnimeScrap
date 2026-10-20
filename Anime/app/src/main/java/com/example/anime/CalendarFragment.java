package com.example.anime;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.example.anime.adapters.CalendarAnimeAdapter;
import com.example.anime.database.entities.CachedSchedule;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.AnimeSchedule;
import com.example.anime.network.ScheduleScraper;
import com.example.anime.network.ScheduleWebRenderer;
import com.example.anime.repository.CacheRepository;
import com.example.anime.utils.BroadcastScheduleResolver;
import com.example.anime.utils.GsonInstance;
import com.facebook.shimmer.ShimmerFrameLayout;
import com.google.android.material.tabs.TabLayout;
import com.google.gson.reflect.TypeToken;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Fragmento de Calendario de Emisiones Semanal.
 * Implementa estrategia Cache-First / Stale-While-Revalidate con carga instantánea (0ms)
 * tanto desde memoria (L1) como desde Room Database (L2) y precarga agresiva de posters en Glide.
 */
public class CalendarFragment extends Fragment implements CalendarAnimeAdapter.OnCalendarAnimeClickListener {
    private static final String TAG = "CalendarFragment";
    private static final String SCHEDULE_CACHE_KEY = "schedule_week_jkanime";
    private static final long CACHE_STALE_THRESHOLD_MS = 24 * 60 * 60 * 1000L; // 24 horas

    // L1 Caché estática en memoria para reapertura instantánea a 0ms
    private static Map<String, List<AnimeSchedule>> sMemoryScheduleCache = null;
    private static long sMemoryCachedAt = 0L;

    public static Map<String, List<AnimeSchedule>> getMemoryScheduleCache() {
        return sMemoryScheduleCache;
    }

    private TextView tvCalendarTitle;
    private TextView tvCalendarSubtitle;
    private TextView btnJumpToday;
    private ImageButton btnRefresh;
    private TabLayout tabLayoutDays;
    private SwipeRefreshLayout swipeRefreshCalendar;
    private RecyclerView rvCalendarDays;
    private ProgressBar progressCalendar;
    private ShimmerFrameLayout shimmerCalendarGrid;
    private LinearLayout layoutEmptyState;

    private CalendarAnimeAdapter animeAdapter;
    private GridLayoutManager dayLayoutManager;
    private final List<AnimeItem> currentDayAnimeList = new ArrayList<>();

    private ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private CacheRepository cacheRepository;
    private Map<String, List<AnimeSchedule>> fullScheduleMap;
    private int currentDayIndex = 0;
    private boolean isUpdatingFromCode = false;
    private boolean isNetworkLoading = false;

    private final String[] DAYS = {
            "Lunes",
            "Martes",
            "Mi\u00E9rcoles",
            "Jueves",
            "Viernes",
            "S\u00E1bado",
            "Domingo"
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_calendar_week, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        cacheRepository = CacheRepository.getInstance(requireContext());
        ensureExecutorAlive();
        initViews(view);
        setupRecyclerView();
        setupTabLayout();
        setupActions();

        // 1. Carga inmediata de datos (0ms)
        loadScheduleFast();
    }

    private void ensureExecutorAlive() {
        if (executor == null || executor.isShutdown() || executor.isTerminated()) {
            executor = Executors.newSingleThreadExecutor();
        }
    }

    private void initViews(View view) {
        tvCalendarTitle = view.findViewById(R.id.tvCalendarTitle);
        tvCalendarSubtitle = view.findViewById(R.id.tvCalendarSubtitle);
        btnJumpToday = view.findViewById(R.id.btnJumpToday);
        btnRefresh = view.findViewById(R.id.btnRefresh);
        tabLayoutDays = view.findViewById(R.id.tabLayoutDays);
        swipeRefreshCalendar = view.findViewById(R.id.swipeRefreshCalendar);
        rvCalendarDays = view.findViewById(R.id.rvCalendarDays);
        progressCalendar = view.findViewById(R.id.progressCalendar);
        shimmerCalendarGrid = view.findViewById(R.id.shimmerCalendarGrid);
        layoutEmptyState = view.findViewById(R.id.layoutEmptyState);

        swipeRefreshCalendar.setColorSchemeResources(
                R.color.purple_primary,
                R.color.pink_accent
        );
        swipeRefreshCalendar.setProgressBackgroundColorSchemeResource(R.color.surface_dark);

        // ── Ajuste de margen superior seguro (Status Bar / Recorte de cámara) ──
        View layoutCalendarHeader = view.findViewById(R.id.layoutCalendarHeader);
        if (layoutCalendarHeader != null) {
            final int basePaddingTop = layoutCalendarHeader.getPaddingTop();
            final int basePaddingStart = layoutCalendarHeader.getPaddingStart();
            final int basePaddingEnd = layoutCalendarHeader.getPaddingEnd();
            final int basePaddingBottom = layoutCalendarHeader.getPaddingBottom();

            ViewCompat.setOnApplyWindowInsetsListener(layoutCalendarHeader, (v, windowInsets) -> {
                Insets topInsets = windowInsets.getInsets(
                        WindowInsetsCompat.Type.statusBars() | WindowInsetsCompat.Type.displayCutout()
                );
                v.setPaddingRelative(
                        basePaddingStart,
                        basePaddingTop + topInsets.top,
                        basePaddingEnd,
                        basePaddingBottom
                );
                return windowInsets;
            });
            ViewCompat.requestApplyInsets(layoutCalendarHeader);
        }
    }

    private void setupRecyclerView() {
        int spanCount = getResources().getConfiguration().orientation ==
                android.content.res.Configuration.ORIENTATION_LANDSCAPE ? 3 : 2;

        dayLayoutManager = new GridLayoutManager(requireContext(), spanCount);
        rvCalendarDays.setLayoutManager(dayLayoutManager);
        rvCalendarDays.setHasFixedSize(true);
        rvCalendarDays.setItemAnimator(null);

        animeAdapter = new CalendarAnimeAdapter(requireContext(), currentDayAnimeList, this);
        rvCalendarDays.setAdapter(animeAdapter);
    }

    private void setupTabLayout() {
        tabLayoutDays.removeAllTabs();
        int todayIndex = getTodayIndex();

        for (int i = 0; i < DAYS.length; i++) {
            String label = DAYS[i];
            if (i == todayIndex) {
                label = label + " (Hoy)";
            }
            tabLayoutDays.addTab(tabLayoutDays.newTab().setText(label));
        }

        tabLayoutDays.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                if (!isUpdatingFromCode) {
                    switchToDay(tab.getPosition(), false);
                }
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {}

            @Override
            public void onTabReselected(TabLayout.Tab tab) {
                if (!isUpdatingFromCode) {
                    switchToDay(tab.getPosition(), false);
                }
            }
        });
    }

    private void setupActions() {
        btnJumpToday.setOnClickListener(v -> jumpToToday());

        btnRefresh.setOnClickListener(v -> {
            if (!isNetworkLoading) {
                swipeRefreshCalendar.setRefreshing(true);
                fetchScheduleFromNetwork(true);
            }
        });

        swipeRefreshCalendar.setOnRefreshListener(() -> fetchScheduleFromNetwork(true));
    }

    private void jumpToToday() {
        int todayIdx = getTodayIndex();
        if (tabLayoutDays != null) {
            TabLayout.Tab tab = tabLayoutDays.getTabAt(todayIdx);
            if (tab != null && !tab.isSelected()) {
                tab.select();
            } else {
                switchToDay(todayIdx, false);
            }
        }
    }

    /**
     * Carga rápida: Cache-First.
     * 1) Si existe en RAM (L1) -> Renderiza al instante en 0ms.
     * 2) Si existe en Room (L2) -> Renderiza de inmediato.
     * 3) Si la caché tiene más de 24h -> Solicita actualización en segundo plano sin bloquear.
     * 4) Si no hay ninguna caché -> Muestra spinner y solicita scraping.
     */
    private void setCalendarLoading(boolean loading) {
        if (progressCalendar != null) {
            progressCalendar.setVisibility(View.GONE);
        }
        if (shimmerCalendarGrid != null) {
            if (loading) {
                shimmerCalendarGrid.setVisibility(View.VISIBLE);
                shimmerCalendarGrid.startShimmer();
                if (rvCalendarDays != null) rvCalendarDays.setVisibility(View.GONE);
                if (layoutEmptyState != null) layoutEmptyState.setVisibility(View.GONE);
            } else {
                shimmerCalendarGrid.stopShimmer();
                shimmerCalendarGrid.setVisibility(View.GONE);
            }
        }
    }

    private void loadScheduleFast() {
        // Nivel 1: Caché en memoria
        if (sMemoryScheduleCache != null && !sMemoryScheduleCache.isEmpty()) {
            Log.d(TAG, "L1 Cache HIT: Renderizando calendario desde memoria (0ms)");
            setCalendarLoading(false);
            applySchedule(sMemoryScheduleCache, false);
            triggerBackgroundPreload(sMemoryScheduleCache);

            long ageMs = System.currentTimeMillis() - sMemoryCachedAt;
            if (ageMs > CACHE_STALE_THRESHOLD_MS) {
                Log.d(TAG, "Caché de memoria obsoleta (" + (ageMs / 3600000) + "h). Refrescando en segundo plano.");
                fetchScheduleFromNetwork(false);
            }
            return;
        }

        // Nivel 2: Caché Room en disco
        ensureExecutorAlive();
        executor.execute(() -> {
            CachedSchedule cached = null;
            try {
                if (cacheRepository != null) {
                    cached = cacheRepository.peekSchedule(SCHEDULE_CACHE_KEY);
                }
            } catch (Exception e) {
                Log.w(TAG, "Error leyendo caché de Room: " + e.getMessage());
            }

            if (cached != null && cached.jsonScheduleData != null && !cached.jsonScheduleData.isEmpty()) {
                try {
                    java.lang.reflect.Type mapType = new TypeToken<Map<String, List<AnimeSchedule>>>() {}.getType();
                    Map<String, List<AnimeSchedule>> cachedMap = GsonInstance.getInstance()
                            .fromJson(cached.jsonScheduleData, mapType);

                    if (cachedMap != null && getTotalScheduleItems(cachedMap) > 0) {
                        final Map<String, List<AnimeSchedule>> finalMap = cachedMap;
                        final long cachedTime = cached.cachedAt;

                        sMemoryScheduleCache = finalMap;
                        sMemoryCachedAt = cachedTime;

                        mainHandler.post(() -> {
                            if (!isAdded()) return;
                            Log.d(TAG, "L2 Room HIT: Renderizando calendario desde base de datos local");
                            setCalendarLoading(false);
                            applySchedule(finalMap, false);
                            triggerBackgroundPreload(finalMap);
                        });

                        long ageMs = System.currentTimeMillis() - cachedTime;
                        if (ageMs > CACHE_STALE_THRESHOLD_MS) {
                            Log.d(TAG, "Caché de Room superó 24h. Solicitando actualización en segundo plano.");
                            mainHandler.post(() -> fetchScheduleFromNetwork(false));
                        }
                        return;
                    }
                } catch (Exception e) {
                    Log.w(TAG, "Error deserializando JSON de Room: " + e.getMessage());
                }
            }

            // Nivel 3: Primera ejecución sin ninguna caché previa
            mainHandler.post(() -> {
                if (!isAdded()) return;
                setCalendarLoading(true);
                fetchScheduleFromNetwork(false);
            });
        });
    }

    private void fetchScheduleFromNetwork(boolean isManualRefresh) {
        if (isNetworkLoading) return;
        isNetworkLoading = true;
        ensureExecutorAlive();

        executor.execute(() -> {
            try {
                Log.d(TAG, "Iniciando scraping de horario desde JKAnime...");
                Map<String, List<AnimeSchedule>> schedule = ScheduleScraper.fetchSchedule();
                int totalItems = getTotalScheduleItems(schedule);

                if (schedule != null && totalItems > 0) {
                    Log.d(TAG, "Scraping exitoso. " + totalItems + " animes encontrados.");
                    sMemoryScheduleCache = schedule;
                    sMemoryCachedAt = System.currentTimeMillis();

                    // Guardar asíncronamente en Room
                    if (cacheRepository != null) {
                        cacheRepository.cacheScheduleAsync(
                                SCHEDULE_CACHE_KEY,
                                GsonInstance.getInstance().toJson(schedule),
                                "jkanime",
                                null
                        );
                    }

                    mainHandler.post(() -> {
                        if (!isAdded()) return;
                        isNetworkLoading = false;
                        setCalendarLoading(false);
                        swipeRefreshCalendar.setRefreshing(false);
                        applySchedule(schedule, true);
                        triggerBackgroundPreload(schedule);
                        if (isManualRefresh) {
                            Toast.makeText(requireContext(), "Calendario actualizado", Toast.LENGTH_SHORT).show();
                        }
                    });
                } else {
                    // Fallback a WebRenderer si Jsoup no obtuvo elementos
                    mainHandler.post(() -> tryWebRendererFallback(isManualRefresh));
                }
            } catch (Exception e) {
                Log.e(TAG, "Error en fetchSchedule: " + e.getMessage());
                mainHandler.post(() -> {
                    if (!isAdded()) return;
                    isNetworkLoading = false;
                    swipeRefreshCalendar.setRefreshing(false);

                    // Si ya teníamos datos cacheados, no romper la experiencia
                    if (fullScheduleMap == null || fullScheduleMap.isEmpty()) {
                        tryWebRendererFallback(isManualRefresh);
                    } else {
                        setCalendarLoading(false);
                        if (isManualRefresh) {
                            Toast.makeText(requireContext(), "No se pudo actualizar: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                        }
                    }
                });
            }
        });
    }

    private void tryWebRendererFallback(boolean isManualRefresh) {
        if (!isAdded() || getActivity() == null) {
            isNetworkLoading = false;
            return;
        }

        ScheduleWebRenderer.render(requireActivity(), "https://jkanime.net/horario", 18000,
                new ScheduleWebRenderer.DataCallback() {
                    @Override
                    public void onResult(Map<String, List<AnimeSchedule>> groupedSchedule, String rawHtml) {
                        if (!isAdded()) return;
                        isNetworkLoading = false;
                        setCalendarLoading(false);
                        swipeRefreshCalendar.setRefreshing(false);

                        int total = getTotalScheduleItems(groupedSchedule);
                        if (total > 0) {
                            sMemoryScheduleCache = groupedSchedule;
                            sMemoryCachedAt = System.currentTimeMillis();
                            if (cacheRepository != null) {
                                cacheRepository.cacheScheduleAsync(
                                        SCHEDULE_CACHE_KEY,
                                        GsonInstance.getInstance().toJson(groupedSchedule),
                                        "jkanime",
                                        null
                                );
                            }
                            applySchedule(groupedSchedule, true);
                            triggerBackgroundPreload(groupedSchedule);
                        } else {
                            handleEmptyStateIfNeeded();
                        }
                    }

                    @Override
                    public void onError(Exception e) {
                        if (!isAdded()) return;
                        isNetworkLoading = false;
                        setCalendarLoading(false);
                        swipeRefreshCalendar.setRefreshing(false);
                        handleEmptyStateIfNeeded();
                        if (isManualRefresh) {
                            Toast.makeText(requireContext(), "Error al cargar: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                        }
                    }
                });
    }

    private void handleEmptyStateIfNeeded() {
        if (fullScheduleMap == null || fullScheduleMap.isEmpty()) {
            layoutEmptyState.setVisibility(View.VISIBLE);
            rvCalendarDays.setVisibility(View.GONE);
            tvCalendarSubtitle.setText("Sin datos de emisión");
        }
    }

    private void triggerBackgroundPreload(Map<String, List<AnimeSchedule>> schedule) {
        if (!isAdded() || schedule == null) return;
        mainHandler.post(() -> {
            if (!isAdded() || getContext() == null) return;
            try {
                String todayName = DAYS[normalizeDayIndex(currentDayIndex)];
                List<AnimeSchedule> dayList = getSchedulesForDay(todayName);
                if (dayList == null) return;
                Context appCtx = requireContext().getApplicationContext();
                int count = 0;
                for (AnimeSchedule item : dayList) {
                    if (count >= 12) break;
                    if (item != null && item.imageUrl != null && !item.imageUrl.isEmpty()) {
                        com.bumptech.glide.Glide.with(appCtx)
                                .load(item.imageUrl)
                                .diskCacheStrategy(com.bumptech.glide.load.engine.DiskCacheStrategy.ALL)
                                .preload();
                        count++;
                    }
                }
            } catch (Exception ignored) {}
        });
    }

    private void applySchedule(Map<String, List<AnimeSchedule>> schedule, boolean animate) {
        fullScheduleMap = schedule;
        BroadcastScheduleResolver.populateFromScheduleMap(schedule);
        int todayIndex = getTodayIndex();
        int initialDay = resolveInitialDayIndex(todayIndex);

        isUpdatingFromCode = true;
        if (tabLayoutDays != null) {
            TabLayout.Tab tab = tabLayoutDays.getTabAt(initialDay);
            if (tab != null && !tab.isSelected()) {
                tab.select();
            }
        }
        isUpdatingFromCode = false;

        switchToDay(initialDay, animate);
    }

    private void switchToDay(int dayIndex, boolean animate) {
        currentDayIndex = normalizeDayIndex(dayIndex);
        String dayName = DAYS[currentDayIndex];

        if (fullScheduleMap == null || fullScheduleMap.isEmpty()) {
            currentDayAnimeList.clear();
            if (animeAdapter != null) {
                animeAdapter.updateList(new ArrayList<>());
            }
            handleEmptyStateIfNeeded();
            return;
        }

        List<AnimeSchedule> schedules = getSchedulesForDay(dayName);
        List<AnimeItem> items = toAnimeItems(schedules);

        currentDayAnimeList.clear();
        currentDayAnimeList.addAll(items);

        if (items.isEmpty()) {
            layoutEmptyState.setVisibility(View.VISIBLE);
            rvCalendarDays.setVisibility(View.GONE);
        } else {
            layoutEmptyState.setVisibility(View.GONE);
            rvCalendarDays.setVisibility(View.VISIBLE);

            if (animate) {
                rvCalendarDays.setAlpha(0.2f);
                rvCalendarDays.animate().alpha(1f).setDuration(160).start();
            }
        }

        if (animeAdapter != null) {
            animeAdapter.updateList(items);
        }

        updateSubtitle(dayName, items.size());
        rvCalendarDays.scrollToPosition(0);
    }

    private void updateSubtitle(String dayName, int count) {
        if (tvCalendarSubtitle == null) return;
        boolean isToday = currentDayIndex == getTodayIndex();
        String daySuffix = isToday ? " (Hoy)" : "";
        String text = dayName + daySuffix + " • " + count + " " + (count == 1 ? "anime" : "animes") + " en emisión";
        tvCalendarSubtitle.setText(text);
    }

    private List<AnimeSchedule> getSchedulesForDay(String expectedDay) {
        if (fullScheduleMap == null) return new ArrayList<>();

        List<AnimeSchedule> exact = fullScheduleMap.get(expectedDay);
        if (exact != null && !exact.isEmpty()) return exact;

        String expectedNormalized = normalizeDayName(expectedDay);

        for (Map.Entry<String, List<AnimeSchedule>> entry : fullScheduleMap.entrySet()) {
            String keyNormalized = normalizeDayName(entry.getKey());
            if (keyNormalized.equals(expectedNormalized)
                    || keyNormalized.contains(expectedNormalized)
                    || expectedNormalized.contains(keyNormalized)) {
                return entry.getValue();
            }
        }

        List<AnimeSchedule> byItemDay = new ArrayList<>();
        for (Map.Entry<String, List<AnimeSchedule>> entry : fullScheduleMap.entrySet()) {
            List<AnimeSchedule> list = entry.getValue();
            if (list == null || list.isEmpty()) continue;
            for (AnimeSchedule schedule : list) {
                if (schedule == null || schedule.day == null) continue;
                String itemDay = normalizeDayName(schedule.day);
                if (itemDay.equals(expectedNormalized)) {
                    byItemDay.add(schedule);
                }
            }
        }
        if (!byItemDay.isEmpty()) {
            return byItemDay;
        }

        return new ArrayList<>();
    }

    private int resolveInitialDayIndex(int preferredIndex) {
        int normalizedPreferred = normalizeDayIndex(preferredIndex);
        List<AnimeSchedule> preferred = getSchedulesForDay(DAYS[normalizedPreferred]);
        if (preferred != null && !preferred.isEmpty()) {
            return normalizedPreferred;
        }

        for (int i = 0; i < DAYS.length; i++) {
            List<AnimeSchedule> list = getSchedulesForDay(DAYS[i]);
            if (list != null && !list.isEmpty()) {
                return i;
            }
        }
        return normalizedPreferred;
    }

    private List<AnimeItem> toAnimeItems(List<AnimeSchedule> schedules) {
        List<AnimeItem> animeItems = new ArrayList<>();
        if (schedules == null) return animeItems;

        for (AnimeSchedule schedule : schedules) {
            AnimeItem item = new AnimeItem();
            item.setTitulo(schedule.title);
            item.setImagenUrl(schedule.imageUrl);
            item.setDetailUrl(schedule.detailUrl);
            item.setAnime(true);
            item.setFuente("jkanime");
            animeItems.add(item);
        }

        return animeItems;
    }

    private int normalizeDayIndex(int dayIndex) {
        int size = DAYS.length;
        int mod = dayIndex % size;
        return mod < 0 ? mod + size : mod;
    }

    private String normalizeDayName(String dayName) {
        if (dayName == null) return "";
        String normalized = dayName.toLowerCase(Locale.ROOT)
                .replace("\u00E1", "a")
                .replace("\u00E9", "e")
                .replace("\u00ED", "i")
                .replace("\u00F3", "o")
                .replace("\u00FA", "u")
                .replace("\u00F1", "n");

        normalized = Normalizer.normalize(normalized, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replaceAll("[^a-z]", "");
        return normalized.trim();
    }

    private int getTotalScheduleItems(Map<String, List<AnimeSchedule>> map) {
        if (map == null || map.isEmpty()) return 0;
        int total = 0;
        for (List<AnimeSchedule> list : map.values()) {
            if (list != null) total += list.size();
        }
        return total;
    }

    private int getTodayIndex() {
        int dow = Calendar.getInstance().get(Calendar.DAY_OF_WEEK);
        switch (dow) {
            case Calendar.MONDAY:
                return 0;
            case Calendar.TUESDAY:
                return 1;
            case Calendar.WEDNESDAY:
                return 2;
            case Calendar.THURSDAY:
                return 3;
            case Calendar.FRIDAY:
                return 4;
            case Calendar.SATURDAY:
                return 5;
            case Calendar.SUNDAY:
                return 6;
            default:
                return 0;
        }
    }

    @Override
    public void onAnimeClick(AnimeItem anime) {
        Intent intent = new Intent(requireContext(), AnimeDetailActivity.class);
        intent.putExtra("detailUrl", anime.getDetailUrl());
        intent.putExtra("animeItem", anime);
        intent.putExtra("fuente", "jkanime");
        intent.putExtra("preferSource", "animeav1");
        if (currentDayIndex >= 0 && currentDayIndex < DAYS.length) {
            String day = BroadcastScheduleResolver.normalizeDayName(DAYS[currentDayIndex]);
            if (day != null) {
                intent.putExtra("broadcastDay", day);
                BroadcastScheduleResolver.saveBroadcastDayToFirestore(requireContext(), anime.getDetailUrl(), anime.getTitulo(), day);
            }
        }
        startActivity(intent);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (animeAdapter != null) {
            animeAdapter.notifyDataSetChanged();
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (shimmerCalendarGrid != null) {
            shimmerCalendarGrid.stopShimmer();
        }
        // Limpiar animaciones pendientes para prevenir fugas de vista
        if (rvCalendarDays != null) {
            rvCalendarDays.animate().cancel();
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (executor != null && !executor.isShutdown()) {
            executor.shutdownNow();
        }
    }
}
