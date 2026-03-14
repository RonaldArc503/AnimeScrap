package com.example.anime;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.anime.activities.EpisodeDetailActivity;
import com.example.anime.adapters.AnimeAdapter;
import com.example.anime.adapters.FavoritesAdapter;
import com.example.anime.models.AnimeItem;

import java.util.ArrayList;
import java.util.List;

/**
 * Perfil del usuario: estadísticas, favoritos y historial de reproducción.
 */
public class ProfileFragment extends Fragment implements FavoritesAdapter.OnFavoriteActionListener {

    // ─── SharedPreferences de historial (mismas keys que HomeFragment) ───
    private static final String PREFS_HISTORY = "watch_history";
    private static final String KEY_HISTORY   = "history_urls";

    // ─── UI ───
    private TextView tvStatFavorites, tvStatWatched, tvFavCount, tvClearHistory;
    private RecyclerView rvFavorites, rvHistoryProfile;
    private View emptyFavorites, emptyHistory;

    // ─── Datos ───
    private final List<AnimeItem> favoritesList = new ArrayList<>();
    private final List<AnimeItem> historyList   = new ArrayList<>();
    private FavoritesAdapter favoritesAdapter;
    private AnimeAdapter historyAdapter;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_profile, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        // Bind views
        tvStatFavorites  = view.findViewById(R.id.tvStatFavorites);
        tvStatWatched    = view.findViewById(R.id.tvStatWatched);
        tvFavCount       = view.findViewById(R.id.tvFavCount);
        tvClearHistory   = view.findViewById(R.id.tvClearHistory);
        rvFavorites      = view.findViewById(R.id.rvFavorites);
        rvHistoryProfile = view.findViewById(R.id.rvHistoryProfile);
        emptyFavorites   = view.findViewById(R.id.emptyFavorites);
        emptyHistory     = view.findViewById(R.id.emptyHistory);

        // ─── Favorites RecyclerView (grid 2 columnas) ───
        favoritesAdapter = new FavoritesAdapter(requireContext(), favoritesList, this);
        rvFavorites.setLayoutManager(new GridLayoutManager(requireContext(), 2));
        rvFavorites.setAdapter(favoritesAdapter);
        rvFavorites.setHasFixedSize(false);
        rvFavorites.setItemAnimator(null);

        // ─── History RecyclerView (horizontal) ───
        historyAdapter = new AnimeAdapter(requireContext(), historyList, item -> {
            // Abrir EpisodeDetailActivity desde historial
            saveToHistoryStatic(requireContext(), item);
            Intent intent = new Intent(requireContext(), EpisodeDetailActivity.class);
            intent.putExtra("anime_item", item);
            startActivity(intent);
        });
        rvHistoryProfile.setLayoutManager(
                new LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false));
        rvHistoryProfile.setAdapter(historyAdapter);
        rvHistoryProfile.setHasFixedSize(true);
        rvHistoryProfile.setItemAnimator(null);

        // Limpiar historial
        tvClearHistory.setOnClickListener(v -> clearHistory());
    }

    @Override
    public void onResume() {
        super.onResume();
        loadData();
    }

    /** Carga favoritos e historial y actualiza la UI. */
    private void loadData() {
        // ─── Favoritos ───
        favoritesList.clear();
        favoritesList.addAll(FavoritesManager.getFavorites(requireContext()));
        favoritesAdapter.notifyDataSetChanged();
        int favCount = favoritesList.size();
        tvStatFavorites.setText(String.valueOf(favCount));
        tvFavCount.setText(favCount > 0 ? String.valueOf(favCount) : "");
        emptyFavorites.setVisibility(favCount == 0 ? View.VISIBLE : View.GONE);
        rvFavorites.setVisibility(favCount == 0 ? View.GONE : View.VISIBLE);

        // ─── Historial ───
        historyList.clear();
        SharedPreferences prefs = requireContext()
                .getSharedPreferences(PREFS_HISTORY, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_HISTORY, "");
        if (!raw.isEmpty()) {
            String[] entries = raw.split("\\|\\|");
            // Más reciente primero (reverse order)
            for (int i = entries.length - 1; i >= 0; i--) {
                String[] parts = entries[i].split("\\|");
                if (parts.length >= 4) {
                    historyList.add(new AnimeItem(parts[0], parts[1], parts[2], parts[3], 0));
                }
            }
        }
        historyAdapter.notifyDataSetChanged();
        int histCount = historyList.size();
        tvStatWatched.setText(String.valueOf(histCount));
        emptyHistory.setVisibility(histCount == 0 ? View.VISIBLE : View.GONE);
        rvHistoryProfile.setVisibility(histCount == 0 ? View.GONE : View.VISIBLE);
    }

    /** Limpia el historial de reproducción. */
    private void clearHistory() {
        requireContext().getSharedPreferences(PREFS_HISTORY, Context.MODE_PRIVATE)
                .edit().remove(KEY_HISTORY).apply();
        historyList.clear();
        historyAdapter.notifyDataSetChanged();
        tvStatWatched.setText("0");
        emptyHistory.setVisibility(View.VISIBLE);
        rvHistoryProfile.setVisibility(View.GONE);
        Toast.makeText(requireContext(), "Historial limpiado", Toast.LENGTH_SHORT).show();
    }

    // ─── FavoritesAdapter.OnFavoriteActionListener ───

    @Override
    public void onItemClick(AnimeItem item) {
        Intent intent = new Intent(requireContext(), AnimeDetailActivity.class);
        intent.putExtra("detailUrl", item.getDetailUrl());
        startActivity(intent);
    }

    @Override
    public void onRemove(AnimeItem item, int position) {
        int favCount = favoritesList.size();
        tvStatFavorites.setText(String.valueOf(favCount));
        tvFavCount.setText(favCount > 0 ? String.valueOf(favCount) : "");
        if (favCount == 0) {
            emptyFavorites.setVisibility(View.VISIBLE);
            rvFavorites.setVisibility(View.GONE);
        }
        Toast.makeText(requireContext(), "Quitado de favoritos", Toast.LENGTH_SHORT).show();
    }

    /** Delega al método estático de HomeFragment para guardar en historial. */
    private static void saveToHistoryStatic(Context ctx, AnimeItem item) {
        HomeFragment.saveToHistory(ctx, item);
    }
}

