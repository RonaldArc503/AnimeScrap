package com.example.anime;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.anime.adapters.AnimeAdapter;
import com.example.anime.database.entities.CachedSchedule;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.AnimeSchedule;
import com.example.anime.network.ScheduleScraper;
import com.example.anime.network.ScheduleWebRenderer;
import com.example.anime.repository.CacheRepository;
import com.example.anime.utils.GsonInstance;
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

public class CalendarFragment extends Fragment implements AnimeAdapter.OnAnimeClickListener {
    private static final String TAG = "CalendarFragment";

    private static final String SCHEDULE_CACHE_KEY = "schedule_week_jkanime";
    private static final long DAY_SWITCH_ANIM_OUT_MS = 140L;
    private static final long DAY_SWITCH_ANIM_IN_MS = 220L;
    private static final long DAY_SWITCH_COOLDOWN_MS = 700L;
    private static final float DAY_SWITCH_THRESHOLD_DP = 78f;

    private TabLayout tabLayoutDays;
    private TextView tvCalendarTitle;
    private ProgressBar progressCalendar;
    private RecyclerView rvCalendarDays;

    private AnimeAdapter animeAdapter;
    private GridLayoutManager dayLayoutManager;
    private final List<AnimeItem> dayAnimeItems = new ArrayList<>();

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private CacheRepository cacheRepository;
    private Map<String, List<AnimeSchedule>> fullScheduleCache;

    private boolean isLoading = false;
    private boolean isUpdatingFromTab = false;
    private boolean isDayTransitionRunning = false;

    private float overscrollUpPx = 0f;
    private float overscrollDownPx = 0f;
    private float lastTouchY = 0f;
    private float switchThresholdPx = 0f;
    private int currentDayIndex = 0;
    private boolean autoDaySwitchArmed = false;
    private long lastDaySwitchAtMs = 0L;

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
    public void onDestroy() {
        super.onDestroy();
        executor.shutdownNow();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        cacheRepository = CacheRepository.getInstance(requireContext());
        initViews(view);
        setupRecyclerView();
        setupTabLayout();
        loadFullSchedule();
    }

    private void initViews(View view) {
        tabLayoutDays = view.findViewById(R.id.tabLayoutDays);
        tvCalendarTitle = view.findViewById(R.id.tvCalendarTitle);
        progressCalendar = view.findViewById(R.id.progressCalendar);
        rvCalendarDays = view.findViewById(R.id.rvCalendarDays);

        switchThresholdPx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                DAY_SWITCH_THRESHOLD_DP,
                requireContext().getResources().getDisplayMetrics()
        );
    }

    private void setupRecyclerView() {
        int spanCount = requireContext().getResources().getConfiguration().orientation ==
                android.content.res.Configuration.ORIENTATION_LANDSCAPE ? 3 : 2;

        dayLayoutManager = new GridLayoutManager(requireContext(), spanCount);
        rvCalendarDays.setLayoutManager(dayLayoutManager);
        rvCalendarDays.setHasFixedSize(true);
        rvCalendarDays.setItemAnimator(null);

        animeAdapter = new AnimeAdapter(requireContext(), dayAnimeItems, this);
        rvCalendarDays.setAdapter(animeAdapter);

        rvCalendarDays.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
                super.onScrollStateChanged(recyclerView, newState);
                if (isDayTransitionRunning || isLoading) return;

                if (newState == RecyclerView.SCROLL_STATE_IDLE && recyclerView.canScrollVertically(1)) {
                    overscrollUpPx = 0f;
                    overscrollDownPx = 0f;
                }
            }
        });

        // Captura el gesto en todo el RecyclerView, incluso cuando inicia sobre una tarjeta.
        rvCalendarDays.addOnItemTouchListener(new RecyclerView.SimpleOnItemTouchListener() {
            @Override
            public boolean onInterceptTouchEvent(@NonNull RecyclerView rv, @NonNull MotionEvent event) {
                handleDaySwitchTouch(event);
                return false;
            }
        });
    }

    private void handleDaySwitchTouch(@NonNull MotionEvent event) {
        if (isDayTransitionRunning || isLoading) return;

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lastTouchY = event.getY();
                autoDaySwitchArmed = true;
                overscrollUpPx = 0f;
                overscrollDownPx = 0f;
                break;
            case MotionEvent.ACTION_MOVE:
                float newY = event.getY();
                float deltaY = newY - lastTouchY;
                lastTouchY = newY;

                if (autoDaySwitchArmed && deltaY < 0) {
                    overscrollDownPx = 0f;
                    if (!rvCalendarDays.canScrollVertically(1)) {
                        overscrollUpPx += -deltaY;
                        if (overscrollUpPx >= switchThresholdPx) {
                            animateToNextDay();
                        }
                    } else {
                        overscrollUpPx = 0f;
                    }
                } else if (autoDaySwitchArmed && deltaY > 0) {
                    overscrollUpPx = 0f;
                    if (!rvCalendarDays.canScrollVertically(-1)) {
                        overscrollDownPx += deltaY;
                        if (overscrollDownPx >= switchThresholdPx) {
                            animateToPreviousDay();
                        }
                    } else {
                        overscrollDownPx = 0f;
                    }
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                autoDaySwitchArmed = false;
                overscrollUpPx = 0f;
                overscrollDownPx = 0f;
                break;
            default:
                break;
        }
    }

    private void setupTabLayout() {
        tabLayoutDays.removeAllTabs();
        for (String day : DAYS) {
            tabLayoutDays.addTab(tabLayoutDays.newTab().setText(day));
        }

        tabLayoutDays.setTabMode(TabLayout.MODE_SCROLLABLE);
        tabLayoutDays.setTabGravity(TabLayout.GRAVITY_START);

        // Sin swipe horizontal del contenido; se permite tap en tabs para saltar de día.
        tabLayoutDays.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                if (!isUpdatingFromTab && !isLoading) {
                    switchToDay(tab.getPosition(), false, true);
                }
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {}

            @Override
            public void onTabReselected(TabLayout.Tab tab) {
                if (!isLoading) {
                    switchToDay(tab.getPosition(), false, true);
                }
            }
        });
    }

    private void loadFullSchedule() {
        if (isLoading) return;
        isLoading = true;
        progressCalendar.setVisibility(View.VISIBLE);

        executor.execute(() -> {
            try {
                int cachedItems = 0;
                if (cacheRepository != null) {
                    try {
                        CachedSchedule cachedSchedule = cacheRepository.peekSchedule(SCHEDULE_CACHE_KEY);
                        if (cachedSchedule != null && cachedSchedule.jsonScheduleData != null
                                && !cachedSchedule.jsonScheduleData.isEmpty()) {
                            java.lang.reflect.Type mapType = new TypeToken<Map<String, List<AnimeSchedule>>>() {}.getType();
                            Map<String, List<AnimeSchedule>> cachedMap = GsonInstance.getInstance()
                                    .fromJson(cachedSchedule.jsonScheduleData, mapType);
                            cachedItems = getTotalScheduleItems(cachedMap);
                            if (cachedMap != null && !cachedMap.isEmpty() && cachedItems > 0) {
                                final Map<String, List<AnimeSchedule>> finalCachedMap = cachedMap;
                                mainHandler.post(() -> {
                                    if (!isAdded()) return;
                                    progressCalendar.setVisibility(View.GONE);
                                    applySchedule(finalCachedMap);
                                });
                                if (cachedSchedule.isValid()) {
                                    mainHandler.post(() -> isLoading = false);
                                    return;
                                }
                            } else {
                                cacheRepository.deleteSchedule(SCHEDULE_CACHE_KEY);
                            }
                        }
                    } catch (Exception e) {
                        android.util.Log.w("CalendarFragment", "Calendar cache read failed: " + e.getMessage());
                    }
                }

                Map<String, List<AnimeSchedule>> schedule = ScheduleScraper.fetchSchedule();
                int fetchedItems = getTotalScheduleItems(schedule);
                Log.d(TAG, "fetchFullSchedule items=" + fetchedItems);
                if (cacheRepository != null && schedule != null && !schedule.isEmpty() && fetchedItems > 0) {
                    cacheRepository.cacheScheduleAsync(
                            SCHEDULE_CACHE_KEY,
                            GsonInstance.getInstance().toJson(schedule),
                            "jkanime",
                            null
                    );
                }

                mainHandler.post(() -> {
                    isLoading = false;
                    progressCalendar.setVisibility(View.GONE);
                    if (fetchedItems > 0) {
                        applySchedule(schedule);
                    } else if (fullScheduleCache != null && getTotalScheduleItems(fullScheduleCache) > 0) {
                        applySchedule(fullScheduleCache);
                    } else {
                        tryWebRendererFallback();
                    }
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    isLoading = false;
                    progressCalendar.setVisibility(View.GONE);
                    if (fullScheduleCache == null || fullScheduleCache.isEmpty()) {
                        Toast.makeText(requireContext(),
                                "Error: " + e.getMessage(),
                                Toast.LENGTH_LONG).show();
                    }
                });
            }
        });
    }

    private void applySchedule(Map<String, List<AnimeSchedule>> schedule) {
        fullScheduleCache = schedule;
        int todayIndex = getTodayIndex();
        int initialDay = resolveInitialDayIndex(todayIndex);
        switchToDay(initialDay, true, true);
    }

    private void switchToDay(int dayIndex, boolean updateTab, boolean resetScrollPosition) {
        rvCalendarDays.animate().cancel();
        rvCalendarDays.setAlpha(1f);
        rvCalendarDays.setTranslationY(0f);

        if (fullScheduleCache == null || fullScheduleCache.isEmpty()) {
            dayAnimeItems.clear();
            if (animeAdapter != null) {
                animeAdapter.updateList(new ArrayList<>());
            }
            currentDayIndex = 0;
            updateCalendarTitle(0);
            return;
        }

        int normalizedIndex = normalizeDayIndex(dayIndex);
        currentDayIndex = normalizedIndex;

        List<AnimeItem> mappedItems = toAnimeItems(getSchedulesForDay(DAYS[normalizedIndex]));
        Log.d(TAG, "switchToDay " + DAYS[normalizedIndex] + " items=" + mappedItems.size());
        dayAnimeItems.clear();
        dayAnimeItems.addAll(mappedItems);
        if (animeAdapter != null) {
            animeAdapter.updateList(mappedItems);
        }

        if (resetScrollPosition) {
            rvCalendarDays.post(() -> dayLayoutManager.scrollToPositionWithOffset(0, 0));
        }

        updateCalendarTitle(normalizedIndex);

        if (updateTab) {
            isUpdatingFromTab = true;
            TabLayout.Tab tab = tabLayoutDays.getTabAt(normalizedIndex);
            if (tab != null && !tab.isSelected()) {
                tab.select();
            }
            mainHandler.postDelayed(() -> isUpdatingFromTab = false, 220);
        }

        overscrollUpPx = 0f;
        overscrollDownPx = 0f;
    }

    private List<AnimeSchedule> getSchedulesForDay(String expectedDay) {
        List<AnimeSchedule> exact = fullScheduleCache.get(expectedDay);
        if (exact != null && !exact.isEmpty()) return exact;

        String expectedNormalized = normalizeDayName(expectedDay);

        for (Map.Entry<String, List<AnimeSchedule>> entry : fullScheduleCache.entrySet()) {
            String keyNormalized = normalizeDayName(entry.getKey());
            if (keyNormalized.equals(expectedNormalized)
                    || keyNormalized.contains(expectedNormalized)
                    || expectedNormalized.contains(keyNormalized)) {
                return entry.getValue();
            }
        }

        List<AnimeSchedule> byItemDay = new ArrayList<>();
        for (Map.Entry<String, List<AnimeSchedule>> entry : fullScheduleCache.entrySet()) {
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

        for (Map.Entry<String, List<AnimeSchedule>> entry : fullScheduleCache.entrySet()) {
            if (entry.getValue() != null && !entry.getValue().isEmpty()) {
                return entry.getValue();
            }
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
            animeItems.add(item);
        }

        return animeItems;
    }

    private void animateToNextDay() {
        if (isDayTransitionRunning) return;
        long now = SystemClock.uptimeMillis();
        if ((now - lastDaySwitchAtMs) < DAY_SWITCH_COOLDOWN_MS) return;
        lastDaySwitchAtMs = now;
        isDayTransitionRunning = true;
        autoDaySwitchArmed = false;
        overscrollUpPx = 0f;
        overscrollDownPx = 0f;

        int nextDay = normalizeDayIndex(currentDayIndex + 1);
        float shift = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                52f,
                requireContext().getResources().getDisplayMetrics()
        );

        rvCalendarDays.animate()
                .translationY(-shift)
                .alpha(0.92f)
                .setDuration(DAY_SWITCH_ANIM_OUT_MS)
                .setInterpolator(new AccelerateInterpolator())
                .withEndAction(() -> {
                    switchToDay(nextDay, true, true);
                    rvCalendarDays.setTranslationY(shift * 0.45f);
                    rvCalendarDays.setAlpha(0f);

                    rvCalendarDays.animate()
                            .translationY(0f)
                            .alpha(1f)
                            .setDuration(DAY_SWITCH_ANIM_IN_MS)
                            .setInterpolator(new DecelerateInterpolator())
                            .withEndAction(() -> isDayTransitionRunning = false)
                            .start();
                })
                .start();
    }

    private void animateToPreviousDay() {
        if (isDayTransitionRunning) return;
        long now = SystemClock.uptimeMillis();
        if ((now - lastDaySwitchAtMs) < DAY_SWITCH_COOLDOWN_MS) return;
        lastDaySwitchAtMs = now;
        isDayTransitionRunning = true;
        autoDaySwitchArmed = false;
        overscrollUpPx = 0f;
        overscrollDownPx = 0f;

        int previousDay = normalizeDayIndex(currentDayIndex - 1);
        float shift = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                52f,
                requireContext().getResources().getDisplayMetrics()
        );

        rvCalendarDays.animate()
                .translationY(shift)
                .alpha(0.92f)
                .setDuration(DAY_SWITCH_ANIM_OUT_MS)
                .setInterpolator(new AccelerateInterpolator())
                .withEndAction(() -> {
                    switchToDay(previousDay, true, true);
                    rvCalendarDays.setTranslationY(-shift * 0.45f);
                    rvCalendarDays.setAlpha(0f);

                    rvCalendarDays.animate()
                            .translationY(0f)
                            .alpha(1f)
                            .setDuration(DAY_SWITCH_ANIM_IN_MS)
                            .setInterpolator(new DecelerateInterpolator())
                            .withEndAction(() -> isDayTransitionRunning = false)
                            .start();
                })
                .start();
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
                .replace("\u00F1", "n")
                .replace("\u00C3\u00A1", "a")
                .replace("\u00C3\u00A9", "e")
                .replace("\u00C3\u00AD", "i")
                .replace("\u00C3\u00B3", "o")
                .replace("\u00C3\u00BA", "u")
                .replace("\u00C3\u00B1", "n");

        normalized = Normalizer.normalize(normalized, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replaceAll("[^a-z]", "");
        return normalized.trim();
    }

    private void updateCalendarTitle(int dayIndex) {
        String dayName = DAYS[normalizeDayIndex(dayIndex)];
        tvCalendarTitle.setText("Calendario de Emision - " + dayName);
    }

    private void tryWebRendererFallback() {
        if (!isAdded() || getActivity() == null) {
            return;
        }

        isLoading = true;
        progressCalendar.setVisibility(View.VISIBLE);

        ScheduleWebRenderer.render(requireActivity(), "https://jkanime.net/horario", 20000,
                new ScheduleWebRenderer.DataCallback() {
                    @Override
                    public void onResult(Map<String, List<AnimeSchedule>> groupedSchedule, String rawHtml) {
                        if (!isAdded()) return;
                        isLoading = false;
                        progressCalendar.setVisibility(View.GONE);

                        int total = getTotalScheduleItems(groupedSchedule);
                        if (total > 0) {
                            if (cacheRepository != null) {
                                cacheRepository.cacheScheduleAsync(
                                        SCHEDULE_CACHE_KEY,
                                        GsonInstance.getInstance().toJson(groupedSchedule),
                                        "jkanime",
                                        null
                                );
                            }
                            applySchedule(groupedSchedule);
                        } else {
                            Toast.makeText(requireContext(),
                                    "No se detectaron emisiones en el horario.",
                                    Toast.LENGTH_SHORT).show();
                        }
                    }

                    @Override
                    public void onError(Exception e) {
                        if (!isAdded()) return;
                        isLoading = false;
                        progressCalendar.setVisibility(View.GONE);
                        Toast.makeText(requireContext(),
                                "No se pudo cargar el calendario: " + e.getMessage(),
                                Toast.LENGTH_SHORT).show();
                    }
                });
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
        startActivity(intent);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        executor.shutdown();
    }
}
