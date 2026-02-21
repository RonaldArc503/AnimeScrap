package com.example.anime;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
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

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * HomeFragment: muestra los últimos episodios (migrado desde MainActivity).
 */
public class HomeFragment extends Fragment implements AnimeAdapter.OnAnimeClickListener {

    private EditText editTextSearch;
    private Button btnSearch;
    private TextView tvSectionTitle;
    private ProgressBar progressBar;
    private RecyclerView recyclerView;

    private AnimeAdapter adapter;
    private List<AnimeItem> animeList;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_home, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        editTextSearch = view.findViewById(R.id.editTextSearch);
        btnSearch = view.findViewById(R.id.btnSearch);
        tvSectionTitle = view.findViewById(R.id.tvSectionTitle);
        progressBar = view.findViewById(R.id.progressBar);
        recyclerView = view.findViewById(R.id.recyclerView);

        animeList = new ArrayList<>();
        adapter = new AnimeAdapter(requireContext(), animeList, this);
        recyclerView.setLayoutManager(new GridLayoutManager(requireContext(), 2));
        recyclerView.setAdapter(adapter);

        btnSearch.setOnClickListener(v -> performSearch());

        editTextSearch.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                performSearch();
                return true;
            }
            return false;
        });

        loadLatestEpisodes();
    }

    private void loadLatestEpisodes() {
        showLoading(true);
        tvSectionTitle.setText(R.string.latest_episodes);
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
                    handleError(e);
                });
            }
        });
    }

    private void performSearch() {
        String query = editTextSearch.getText().toString().trim();
        if (query.isEmpty()) {
            Toast.makeText(requireContext(), "Escribe un nombre de anime", Toast.LENGTH_SHORT).show();
            return;
        }
        InputMethodManager imm = (InputMethodManager) requireActivity().getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
        if (imm != null && requireActivity().getCurrentFocus() != null) {
            imm.hideSoftInputFromWindow(requireActivity().getCurrentFocus().getWindowToken(), 0);
        }

        showLoading(true);
        tvSectionTitle.setText(getString(R.string.search_results) + ": " + query);

        executor.execute(() -> {
            try {
                List<AnimeItem> items = JKAnimeScraper.searchAnime(query);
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
                    handleError(e);
                });
            }
        });
    }

    @Override
    public void onAnimeClick(AnimeItem item) {
        Intent intent = new Intent(requireContext(), com.example.anime.activities.EpisodeDetailActivity.class);
        intent.putExtra("anime_item", item);
        startActivity(intent);
    }

    private void showLoading(boolean show) {
        progressBar.setVisibility(show ? View.VISIBLE : View.GONE);
        recyclerView.setVisibility(show ? View.GONE : View.VISIBLE);
    }

    private void handleError(Exception e) {
        String message = e.getMessage();
        if (message != null && message.contains("403")) {
            Toast.makeText(requireContext(), R.string.error_cloudflare, Toast.LENGTH_LONG).show();
        } else if (message != null && (message.contains("connect") || message.contains("timeout"))) {
            Toast.makeText(requireContext(), R.string.error_connection, Toast.LENGTH_LONG).show();
        } else {
            Toast.makeText(requireContext(), getString(R.string.error_parsing) + "\n" + message, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        executor.shutdown();
    }
}
