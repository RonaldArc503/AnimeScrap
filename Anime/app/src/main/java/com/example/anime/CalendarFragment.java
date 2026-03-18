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
import android.widget.Spinner;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.anime.adapters.AnimeAdapter;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.AnimeSchedule;
import com.example.anime.network.JKAnimeScraper;
import com.example.anime.AnimeDetailActivity;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class CalendarFragment extends Fragment implements AnimeAdapter.OnAnimeClickListener {

    private Spinner spinnerDay;
    private TextView tvCalendarTitle;
    private ProgressBar progressCalendar;
    private RecyclerView rvCalendar;
    private AnimeAdapter adapter;
    private final List<AnimeItem> animeList = new ArrayList<>();
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    // Cache del calendario completo
    private Map<String, List<AnimeSchedule>> fullScheduleCache;
    private boolean isLoading = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_calendar_week, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        tvCalendarTitle = view.findViewById(R.id.tvCalendarTitle);
        progressCalendar = view.findViewById(R.id.progressCalendar);
        rvCalendar = view.findViewById(R.id.rvCalendar);
        spinnerDay = view.findViewById(R.id.spinnerDay);

        adapter = new AnimeAdapter(requireContext(), animeList, this);
        rvCalendar.setLayoutManager(new GridLayoutManager(requireContext(), 2));
        rvCalendar.setAdapter(adapter);

        tvCalendarTitle.setText("Calendario de Emisión");

        // Configurar spinner con días de la semana
        String[] dias = {"Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo"};
        ArrayAdapter<String> dayAdapter = new ArrayAdapter<>(requireContext(), android.R.layout.simple_spinner_item, dias);
        dayAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinnerDay.setAdapter(dayAdapter);

        spinnerDay.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (!isLoading) {
                    loadScheduleForDay(position);
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        // Seleccionar el día real de la semana
        spinnerDay.setSelection(getTodayIndex());

        // Cargar el calendario completo al iniciar
        loadFullSchedule();
    }

    /**
     * Carga el calendario completo una sola vez y cachea
     */
    private void loadFullSchedule() {
        if (isLoading) return;

        isLoading = true;
        progressCalendar.setVisibility(View.VISIBLE);

        executor.execute(() -> {
            try {
                // Usar el nuevo método que obtiene el calendario real
                Map<String, List<AnimeSchedule>> schedule = JKAnimeScraper.fetchFullSchedule();

                mainHandler.post(() -> {
                    fullScheduleCache = schedule;
                    isLoading = false;
                    progressCalendar.setVisibility(View.GONE);

                    // Cargar el día seleccionado actualmente
                    int currentDay = spinnerDay.getSelectedItemPosition();
                    displayDaySchedule(currentDay);
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    isLoading = false;
                    progressCalendar.setVisibility(View.GONE);
                    Toast.makeText(requireContext(),
                            "Error cargando calendario: " + e.getMessage(),
                            Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    /**
     * Carga el calendario para un día específico (callback del spinner)
     */
    private void loadScheduleForDay(int dayIndex) {
        if (fullScheduleCache != null) {
            // Si ya tenemos el cache, mostrar directamente
            displayDaySchedule(dayIndex);
        } else {
            // Si no, mostrar loading y esperar
            progressCalendar.setVisibility(View.VISIBLE);
            // loadFullSchedule() ya está corriendo o se llamará
        }
    }

    /**
     * Muestra el calendario para un día específico usando el cache
     */
    private void displayDaySchedule(int dayIndex) {
        if (fullScheduleCache == null || fullScheduleCache.isEmpty()) {
            animeList.clear();
            adapter.notifyDataSetChanged();
            return;
        }

        String[] dayNames = {"Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo"};
        String selectedDay = dayNames[dayIndex];

        List<AnimeSchedule> dayAnimes = fullScheduleCache.get(selectedDay);

        // Convertir AnimeSchedule a AnimeItem para el adapter
        List<AnimeItem> items = new ArrayList<>();
        if (dayAnimes != null && !dayAnimes.isEmpty()) {
            for (AnimeSchedule as : dayAnimes) {
                AnimeItem item = new AnimeItem();
                item.setTitulo(as.title);
                item.setImagenUrl(as.imageUrl);
                item.setDetailUrl(as.detailUrl);
                item.setDayOfWeek(dayIndex);
                item.setAnime(true); // Son animes del calendario, no episodios
                items.add(item);
            }
        }

        // Actualizar UI
        animeList.clear();
        animeList.addAll(items);
        adapter.notifyDataSetChanged();

        // Mostrar mensaje si no hay animes
        if (items.isEmpty()) {
            Toast.makeText(requireContext(),
                    "No hay animes programados para " + selectedDay,
                    Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onAnimeClick(AnimeItem item) {
        // Abrir detalle del anime (temporadas/episodios), no detalle de episodio
        Intent intent = new Intent(requireContext(), AnimeDetailActivity.class);
        intent.putExtra("detailUrl", item.getDetailUrl());
        intent.putExtra("animeItem", item);  // Pasar el item completo con seasonUrls
        startActivity(intent);
    }

    /**
     * Convierte Calendar.DAY_OF_WEEK (1=Dom..7=Sáb) al índice del spinner (0=Lun..6=Dom).
     */
    private int getTodayIndex() {
        int dow = Calendar.getInstance().get(Calendar.DAY_OF_WEEK);
        // Calendar: 1=Sun,2=Mon,...,7=Sat  →  Spinner: 0=Lun,1=Mar,...,5=Sáb,6=Dom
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
    public void onDestroyView() {
        super.onDestroyView();
        executor.shutdown();
    }
}