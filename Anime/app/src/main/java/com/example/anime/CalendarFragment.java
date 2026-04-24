package com.example.anime;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import android.view.MotionEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.PagerSnapHelper;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.SnapHelper;

import com.example.anime.adapters.CalendarPagerAdapter;
import com.example.anime.database.entities.CachedSchedule;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.AnimeSchedule;
import com.example.anime.network.JKAnimeScraper;
import com.example.anime.repository.CacheRepository;
import com.example.anime.utils.GsonInstance;
import com.google.android.material.tabs.TabLayout;
import com.google.gson.reflect.TypeToken;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class CalendarFragment extends Fragment implements CalendarPagerAdapter.OnAnimeClickListener {

    private static final String SCHEDULE_CACHE_KEY = "schedule_week_jkanime";

    private TabLayout tabLayoutDays;
    private TextView tvCalendarTitle;
    private ProgressBar progressCalendar;
    private RecyclerView rvCalendarDays;
    private CalendarPagerAdapter pagerAdapter;
    
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private CacheRepository cacheRepository;
    
    private Map<String, List<AnimeSchedule>> fullScheduleCache;
    private boolean isLoading = false;
    private boolean isUpdatingFromTab = false;
    
    private final String[] DAYS = {"Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo"};

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_calendar_week, container, false);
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
    }


      private void setupRecyclerView() {
    // LayoutManager horizontal
    LinearLayoutManager layoutManager = new LinearLayoutManager(requireContext(), 
            LinearLayoutManager.HORIZONTAL, false);
    rvCalendarDays.setLayoutManager(layoutManager);
    
    // Snap helper para efecto de página
    SnapHelper snapHelper = new PagerSnapHelper();
    snapHelper.attachToRecyclerView(rvCalendarDays);
    
    pagerAdapter = new CalendarPagerAdapter(this);
    rvCalendarDays.setAdapter(pagerAdapter);
    
    // Detectar cambio de página
    rvCalendarDays.addOnScrollListener(new RecyclerView.OnScrollListener() {
        @Override
        public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
            if (newState == RecyclerView.SCROLL_STATE_IDLE && !isUpdatingFromTab) {
                updateTabFromScroll();
            }
        }
    });
}

    private void setupTabLayout() {
        for (String day : DAYS) {
            tabLayoutDays.addTab(tabLayoutDays.newTab().setText(day));
        }
        
        tabLayoutDays.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                if (!isUpdatingFromTab && !isLoading) {
                    scrollToDay(tab.getPosition());
                }
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {}

            @Override
            public void onTabReselected(TabLayout.Tab tab) {
                if (!isLoading) {
                    scrollToDay(tab.getPosition());
                }
            }
        });
    }

    private void scrollToDay(int dayIndex) {
        if (pagerAdapter.getItemCount() > dayIndex) {
            isUpdatingFromTab = true;
            rvCalendarDays.smoothScrollToPosition(dayIndex);
            mainHandler.postDelayed(() -> isUpdatingFromTab = false, 500);
        }
    }

    private void updateTabFromScroll() {
        LinearLayoutManager layoutManager = (LinearLayoutManager) rvCalendarDays.getLayoutManager();
        int firstVisiblePosition = layoutManager.findFirstVisibleItemPosition();
        if (firstVisiblePosition >= 0 && firstVisiblePosition < DAYS.length) {
            isUpdatingFromTab = true;
            TabLayout.Tab tab = tabLayoutDays.getTabAt(firstVisiblePosition);
            if (tab != null && !tab.isSelected()) {
                tab.select();
            }
            mainHandler.postDelayed(() -> isUpdatingFromTab = false, 500);
        }
    }

    private void loadFullSchedule() {
        if (isLoading) return;
        isLoading = true;
        progressCalendar.setVisibility(View.VISIBLE);

        executor.execute(() -> {
            try {
                boolean hasCachedUi = false;
                if (cacheRepository != null) {
                    try {
                        CachedSchedule cachedSchedule = cacheRepository.peekSchedule(SCHEDULE_CACHE_KEY);
                        if (cachedSchedule != null && cachedSchedule.jsonScheduleData != null
                                && !cachedSchedule.jsonScheduleData.isEmpty()) {
                            java.lang.reflect.Type mapType = new TypeToken<Map<String, List<AnimeSchedule>>>() {}.getType();
                            Map<String, List<AnimeSchedule>> cachedMap = GsonInstance.getInstance()
                                    .fromJson(cachedSchedule.jsonScheduleData, mapType);
                            if (cachedMap != null && !cachedMap.isEmpty()) {
                                hasCachedUi = true;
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
                            }
                        }
                    } catch (Exception e) {
                        android.util.Log.w("CalendarFragment", "Calendar cache read failed: " + e.getMessage());
                    }
                }

                final boolean hasCachedUiFinal = hasCachedUi;
                Map<String, List<AnimeSchedule>> schedule = JKAnimeScraper.fetchFullSchedule();
                if (cacheRepository != null && schedule != null && !schedule.isEmpty()) {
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
                    applySchedule(schedule);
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
        buildCalendarPages();

        int todayIndex = getTodayIndex();
        scrollToDay(todayIndex);
        TabLayout.Tab tab = tabLayoutDays.getTabAt(todayIndex);
        if (tab != null) tab.select();
    }

    private void buildCalendarPages() {
        if (fullScheduleCache == null || fullScheduleCache.isEmpty()) {
            pagerAdapter.setDays(new ArrayList<>());
            return;
        }
        
        List<CalendarPagerAdapter.DayData> days = new ArrayList<>();
        
        for (String dayName : DAYS) {
            List<AnimeSchedule> animes = fullScheduleCache.get(dayName);
            if (animes == null) animes = new ArrayList<>();
            days.add(new CalendarPagerAdapter.DayData(dayName, animes));
        }
        
        pagerAdapter.setDays(days);
    }

    private int getTodayIndex() {
        int dow = Calendar.getInstance().get(Calendar.DAY_OF_WEEK);
        switch (dow) {
            case Calendar.MONDAY:    return 0;
            case Calendar.TUESDAY:   return 1;
            case Calendar.WEDNESDAY: return 2;
            case Calendar.THURSDAY:  return 3;
            case Calendar.FRIDAY:    return 4;
            case Calendar.SATURDAY:  return 5;
            case Calendar.SUNDAY:    return 6;
            default:                 return 0;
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
