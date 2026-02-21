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

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.anime.adapters.AnimeAdapter;
import com.example.anime.models.AnimeItem;
import com.example.anime.network.JKAnimeScraper;
import com.example.anime.activities.EpisodeDetailActivity;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class CalendarFragment extends Fragment implements AnimeAdapter.OnAnimeClickListener {

    private TextView tvCalendarTitle;
    private ProgressBar progressCalendar;
    private RecyclerView rvCalendar;

    private AnimeAdapter adapter;
    private final List<AnimeItem> animeList = new ArrayList<>();
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_calendar, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        tvCalendarTitle = view.findViewById(R.id.tvCalendarTitle);
        progressCalendar = view.findViewById(R.id.progressCalendar);
        rvCalendar = view.findViewById(R.id.rvCalendar);

        adapter = new AnimeAdapter(requireContext(), animeList, this);
        rvCalendar.setLayoutManager(new GridLayoutManager(requireContext(), 2));
        rvCalendar.setAdapter(adapter);

        if (tvCalendarTitle != null) {
            tvCalendarTitle.setText("Calendario");
        }

        loadCalendar();
    }

    private void loadCalendar() {
        showLoading(true);
        executor.execute(() -> {
            try {
                List<AnimeItem> items = JKAnimeScraper.fetchLatestEpisodes();
                mainHandler.post(() -> {
                    showLoading(false);
                    if (items.isEmpty()) {
                        Toast.makeText(requireContext(), R.string.no_results, Toast.LENGTH_SHORT).show();
                    }
                    animeList.clear();
                    animeList.addAll(items);
                    adapter.notifyDataSetChanged();
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    showLoading(false);
                    String message = e.getMessage();
                    if (message != null && message.contains("403")) {
                        Toast.makeText(requireContext(), R.string.error_cloudflare, Toast.LENGTH_LONG).show();
                    } else if (message != null && (message.contains("connect") || message.contains("timeout"))) {
                        Toast.makeText(requireContext(), R.string.error_connection, Toast.LENGTH_LONG).show();
                    } else {
                        Toast.makeText(requireContext(), getString(R.string.error_parsing) + "\n" + message, Toast.LENGTH_LONG).show();
                    }
                });
            }
        });
    }

    private void showLoading(boolean show) {
        progressCalendar.setVisibility(show ? View.VISIBLE : View.GONE);
        rvCalendar.setVisibility(show ? View.GONE : View.VISIBLE);
    }

    @Override
    public void onAnimeClick(AnimeItem item) {
        Intent intent = new Intent(requireContext(), EpisodeDetailActivity.class);
        intent.putExtra("anime_item", item);
        startActivity(intent);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        executor.shutdown();
    }
}
