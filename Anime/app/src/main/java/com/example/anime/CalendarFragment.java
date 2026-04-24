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
import com.example.anime.models.AnimeItem;
import com.example.anime.models.AnimeSchedule;
import com.example.anime.network.JKAnimeScraper;
import com.google.android.material.tabs.TabLayout;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class CalendarFragment extends Fragment implements CalendarPagerAdapter.OnAnimeClickListener {

    private TabLayout tabLayoutDays;
    private TextView tvCalendarTitle;
    private ProgressBar progressCalendar;
    private RecyclerView rvCalendarDays;
    private CalendarPagerAdapter pagerAdapter;
    
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    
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
                Map<String, List<AnimeSchedule>> schedule = JKAnimeScraper.fetchFullSchedule();
                
                mainHandler.post(() -> {
                    fullScheduleCache = schedule;
                    isLoading = false;
                    progressCalendar.setVisibility(View.GONE);
                    buildCalendarPages();
                    
                    int todayIndex = getTodayIndex();
                    scrollToDay(todayIndex);
                    TabLayout.Tab tab = tabLayoutDays.getTabAt(todayIndex);
                    if (tab != null) tab.select();
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    isLoading = false;
                    progressCalendar.setVisibility(View.GONE);
                    Toast.makeText(requireContext(), 
                            "Error: " + e.getMessage(), 
                            Toast.LENGTH_LONG).show();
                });
            }
        });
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