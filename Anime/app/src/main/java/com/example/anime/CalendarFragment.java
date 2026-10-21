package com.example.anime;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcelable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.anime.adapters.CalendarAnimeAdapter;
import com.example.anime.calendar.CalendarDaySwipeLayout;
import com.example.anime.calendar.ScheduleRepository;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.AnimeSchedule;
import com.example.anime.utils.BroadcastScheduleResolver;
import com.facebook.shimmer.ShimmerFrameLayout;
import com.google.android.material.tabs.TabLayout;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Fragmento de Calendario de Emisiones Semanal.
 * Caché compartida y navegación por día independiente de las actualizaciones.
 */
public class CalendarFragment extends Fragment implements CalendarAnimeAdapter.OnCalendarAnimeClickListener {
    public static Map<String, List<AnimeSchedule>> getMemoryScheduleCache() {
        return ScheduleRepository.peekMemory();
    }

    private TextView tvCalendarTitle;
    private TextView tvCalendarSubtitle;
    private TextView btnJumpToday;
    private TabLayout tabLayoutDays;
    private CalendarDaySwipeLayout daySwipeLayout;
    private RecyclerView rvCalendarDays;
    private ProgressBar progressCalendar;
    private ShimmerFrameLayout shimmerCalendarGrid;
    private LinearLayout layoutEmptyState;

    private CalendarAnimeAdapter animeAdapter;
    private GridLayoutManager dayLayoutManager;
    private final List<AnimeItem> currentDayAnimeList = new ArrayList<>();

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private ScheduleRepository scheduleRepository;
    private Map<String, List<AnimeSchedule>> fullScheduleMap;
    private final Parcelable[] dayScrollStates = new Parcelable[7];
    private int currentDayIndex;
    private int labeledToday = -1;
    private boolean isUpdatingFromCode, resetTodayOnEntry, foreground;
    private final Runnable checkFreshness = new Runnable() {
        @Override public void run() {
            if (!foreground || isHidden() || getView() == null) return;
            if (labeledToday != getTodayIndex()) jumpToToday();
            scheduleRepository.refreshIfNeeded(getActivity());
            mainHandler.postDelayed(this, 60_000);
        }
    };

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
        scheduleRepository = ScheduleRepository.getInstance(requireContext());
        if (savedInstanceState != null) {
            currentDayIndex = normalizeDayIndex(savedInstanceState.getInt("calendar_day", getTodayIndex()));
            for (int i = 0; i < DAYS.length; i++) dayScrollStates[i] = savedInstanceState.getParcelable("calendar_scroll_" + i);
        } else currentDayIndex = getTodayIndex();
        initViews(view);
        setupRecyclerView();
        setupTabLayout();
        btnJumpToday.setOnClickListener(v -> jumpToToday());
        daySwipeLayout.bind(rvCalendarDays, view.findViewById(R.id.tvCalendarEdgeHint),
                direction -> selectDay(currentDayIndex + direction, true));
        selectDay(currentDayIndex, false);
        setCalendarLoading(true);
        scheduleRepository.state().observe(getViewLifecycleOwner(), state -> {
            if (state.schedule != null && fullScheduleMap != state.schedule) applySchedule(state.schedule, false);
            setCalendarLoading(state.loading && fullScheduleMap == null);
            daySwipeLayout.setAvailable(fullScheduleMap != null);
            if (!state.loading && fullScheduleMap == null) handleEmptyStateIfNeeded();
        });
        scheduleRepository.refreshIfNeeded(requireActivity());
    }

    private void initViews(View view) {
        tvCalendarTitle = view.findViewById(R.id.tvCalendarTitle);
        tvCalendarSubtitle = view.findViewById(R.id.tvCalendarSubtitle);
        btnJumpToday = view.findViewById(R.id.btnJumpToday);
        tabLayoutDays = view.findViewById(R.id.tabLayoutDays);
        daySwipeLayout = view.findViewById(R.id.calendarDaySwipe);
        rvCalendarDays = view.findViewById(R.id.rvCalendarDays);
        progressCalendar = view.findViewById(R.id.progressCalendar);
        shimmerCalendarGrid = view.findViewById(R.id.shimmerCalendarGrid);
        layoutEmptyState = view.findViewById(R.id.layoutEmptyState);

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
        labeledToday = todayIndex;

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
                    selectDay(tab.getPosition(), true);
                }
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {}

            @Override
            public void onTabReselected(TabLayout.Tab tab) {
                if (!isUpdatingFromCode) {
                    selectDay(tab.getPosition(), true);
                }
            }
        });
    }

    private void jumpToToday() {
        labeledToday = getTodayIndex();
        for (int i = 0; i < DAYS.length; i++) {
            TabLayout.Tab tab = tabLayoutDays.getTabAt(i);
            if (tab != null) tab.setText(DAYS[i] + (i == labeledToday ? " (Hoy)" : ""));
        }
        selectDay(labeledToday, false);
    }

    private void selectDay(int index, boolean animate) {
        daySwipeLayout.reset();
        int target = normalizeDayIndex(index);
        boolean changed = currentDayIndex != target;
        if (changed && dayLayoutManager != null) dayScrollStates[currentDayIndex] = dayLayoutManager.onSaveInstanceState();
        isUpdatingFromCode = true;
        TabLayout.Tab tab = tabLayoutDays.getTabAt(target);
        if (tab != null && !tab.isSelected()) tab.select();
        isUpdatingFromCode = false;
        if (changed || currentDayAnimeList.isEmpty()) switchToDay(target, animate);
        daySwipeLayout.setDays(DAYS[normalizeDayIndex(target - 1)], DAYS[normalizeDayIndex(target + 1)]);
    }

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

    private void handleEmptyStateIfNeeded() {
        if (fullScheduleMap == null || fullScheduleMap.isEmpty()) {
            layoutEmptyState.setVisibility(View.VISIBLE);
            rvCalendarDays.setVisibility(View.GONE);
            tvCalendarSubtitle.setText("Sin datos de emisión. Se reintentará automáticamente.");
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
        Parcelable position = fullScheduleMap == null ? dayScrollStates[currentDayIndex] : dayLayoutManager.onSaveInstanceState();
        fullScheduleMap = schedule;
        BroadcastScheduleResolver.populateFromScheduleMap(schedule);
        switchToDay(currentDayIndex, animate);
        if (position != null) dayLayoutManager.onRestoreInstanceState(position);
        triggerBackgroundPreload(schedule);
    }

    private void switchToDay(int dayIndex, boolean animate) {
        rvCalendarDays.stopScroll();
        rvCalendarDays.animate().cancel();
        rvCalendarDays.setAlpha(1f);
        rvCalendarDays.animate().translationY(0).setDuration(160).start();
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
                rvCalendarDays.animate().translationY(0).alpha(1f).setDuration(160).start();
            }
        }

        if (animeAdapter != null) {
            animeAdapter.updateList(items);
        }

        updateSubtitle(dayName, items.size());
        if (dayScrollStates[currentDayIndex] != null) dayLayoutManager.onRestoreInstanceState(dayScrollStates[currentDayIndex]);
        else rvCalendarDays.scrollToPosition(0);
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
            if (!keyNormalized.isEmpty() && (keyNormalized.equals(expectedNormalized)
                    || keyNormalized.contains(expectedNormalized)
                    || expectedNormalized.contains(keyNormalized))) {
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

    private List<AnimeItem> toAnimeItems(List<AnimeSchedule> schedules) {
        List<AnimeItem> animeItems = new ArrayList<>();
        if (schedules == null) return animeItems;

        for (AnimeSchedule schedule : schedules) {
            if (schedule == null) continue;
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
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (hidden) {
            resetTodayOnEntry = true;
            mainHandler.removeCallbacks(checkFreshness);
            if (daySwipeLayout != null) daySwipeLayout.reset();
        } else if (getView() != null) {
            jumpToToday();
            resetTodayOnEntry = false;
            if (foreground) { mainHandler.removeCallbacks(checkFreshness); mainHandler.post(checkFreshness); }
        }
    }

    @Override public void onResume() {
        super.onResume();
        foreground = true;
        if (!isHidden()) {
            if (resetTodayOnEntry || labeledToday != getTodayIndex()) jumpToToday();
            resetTodayOnEntry = false;
            mainHandler.removeCallbacks(checkFreshness);
            mainHandler.post(checkFreshness);
        }
        if (animeAdapter != null) animeAdapter.notifyDataSetChanged();
    }

    @Override public void onPause() {
        foreground = false;
        mainHandler.removeCallbacks(checkFreshness);
        if (daySwipeLayout != null) daySwipeLayout.reset();
        super.onPause();
    }

    @Override public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (dayLayoutManager != null) dayScrollStates[currentDayIndex] = dayLayoutManager.onSaveInstanceState();
        outState.putInt("calendar_day", currentDayIndex);
        for (int i = 0; i < DAYS.length; i++) outState.putParcelable("calendar_scroll_" + i, dayScrollStates[i]);
    }

    @Override public void onDestroyView() {
        mainHandler.removeCallbacksAndMessages(null);
        if (shimmerCalendarGrid != null) shimmerCalendarGrid.stopShimmer();
        if (rvCalendarDays != null) {
            dayScrollStates[currentDayIndex] = dayLayoutManager.onSaveInstanceState();
            rvCalendarDays.animate().cancel();
            rvCalendarDays.setAdapter(null);
        }
        fullScheduleMap = null;
        currentDayAnimeList.clear();
        animeAdapter = null;
        dayLayoutManager = null;
        rvCalendarDays = null;
        daySwipeLayout = null;
        tabLayoutDays = null;
        shimmerCalendarGrid = null;
        progressCalendar = null;
        layoutEmptyState = null;
        tvCalendarSubtitle = null;
        tvCalendarTitle = null;
        btnJumpToday = null;
        super.onDestroyView();
    }
}
