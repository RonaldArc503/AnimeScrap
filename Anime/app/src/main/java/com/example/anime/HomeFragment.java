package com.example.anime;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.anime.adapters.AnimeAdapter;
import com.example.anime.models.AnimeItem;
import com.example.anime.network.JKAnimeScraper;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * HomeFragment con secciones:
 * - Buscador
 * - Continuar viendo (historial local)
 * - Episodios recientes (horizontal scroll)
 * - Listas por género: Acción, Romance, Ficción, Drama, Comedia
 */
public class HomeFragment extends Fragment implements AnimeAdapter.OnAnimeClickListener {

    // Prefs para historial de "continuar viendo"
    private static final String PREFS_HISTORY = "watch_history";
    private static final String KEY_HISTORY = "history_urls";
    private static final int MAX_HISTORY = 10;

    // Géneros a mostrar: {nombre visible, slug URL}
    private static final String[][] GENRES = {
            {"Acción", "accion"},
            {"Romance", "romance"},
            {"Ficción", "sci-fi"},
            {"Drama", "drama"},
            {"Comedia", "comedia"}
    };

    // Vistas del buscador
    private EditText editTextSearch;
    private MaterialButton btnSearch;
    private ProgressBar progressBar;

    // Secciones
    private LinearLayout sectionContinueWatching;
    private LinearLayout sectionRecent;
    private LinearLayout sectionSearchResults;

    // Secciones de género
    private LinearLayout[] genreSections = new LinearLayout[5];
    private RecyclerView[] genreRvs = new RecyclerView[5];
    private AnimeAdapter[] genreAdapters = new AnimeAdapter[5];
    @SuppressWarnings("unchecked")
    private List<AnimeItem>[] genreLists = new List[5];

    // RecyclerViews
    private RecyclerView rvContinueWatching;
    private RecyclerView rvRecent;
    private RecyclerView rvSearchResults;

    // Labels
    private TextView tvClearHistory;
    private TextView tvSearchResultsTitle;
    private TextView tvCloseSearch;

    // Adapters y listas
    private AnimeAdapter adapterContinue;
    private AnimeAdapter adapterRecent;
    private AnimeAdapter adapterSearch;

    private List<AnimeItem> listContinue = new ArrayList<>();
    private List<AnimeItem> listRecent = new ArrayList<>();
    private List<AnimeItem> listSearch = new ArrayList<>();

    // Lista completa de recientes cargada
    private List<AnimeItem> allRecentItems = new ArrayList<>();

    private final ExecutorService executor = Executors.newFixedThreadPool(3);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_home, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        bindViews(view);
        setupAdapters();
        setupListeners();
        loadContent();
    }

    private void bindViews(View view) {
        editTextSearch = view.findViewById(R.id.editTextSearch);
        btnSearch = view.findViewById(R.id.btnSearch);
        progressBar = view.findViewById(R.id.progressBar);

        sectionContinueWatching = view.findViewById(R.id.sectionContinueWatching);
        sectionRecent = view.findViewById(R.id.sectionRecent);
        sectionSearchResults = view.findViewById(R.id.sectionSearchResults);

        rvContinueWatching = view.findViewById(R.id.rvContinueWatching);
        rvRecent = view.findViewById(R.id.rvRecent);
        rvSearchResults = view.findViewById(R.id.rvSearchResults);

        tvClearHistory = view.findViewById(R.id.tvClearHistory);
        tvSearchResultsTitle = view.findViewById(R.id.tvSearchResultsTitle);
        tvCloseSearch = view.findViewById(R.id.tvCloseSearch);

        // Bind genre sections
        genreSections[0] = view.findViewById(R.id.sectionGenreAccion);
        genreSections[1] = view.findViewById(R.id.sectionGenreRomance);
        genreSections[2] = view.findViewById(R.id.sectionGenreFiccion);
        genreSections[3] = view.findViewById(R.id.sectionGenreDrama);
        genreSections[4] = view.findViewById(R.id.sectionGenreComedia);

        genreRvs[0] = view.findViewById(R.id.rvGenreAccion);
        genreRvs[1] = view.findViewById(R.id.rvGenreRomance);
        genreRvs[2] = view.findViewById(R.id.rvGenreFiccion);
        genreRvs[3] = view.findViewById(R.id.rvGenreDrama);
        genreRvs[4] = view.findViewById(R.id.rvGenreComedia);
    }

    private void setupAdapters() {
        // Continuar viendo — horizontal, tarjetas pequeñas
        adapterContinue = new AnimeAdapter(requireContext(), listContinue, this);
        rvContinueWatching.setLayoutManager(
                new LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false));
        rvContinueWatching.setAdapter(adapterContinue);

        // Recientes — horizontal scroll
        adapterRecent = new AnimeAdapter(requireContext(), listRecent, this);
        rvRecent.setLayoutManager(
                new LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false));
        rvRecent.setAdapter(adapterRecent);

        // Géneros — cada uno horizontal scroll
        for (int i = 0; i < 5; i++) {
            genreLists[i] = new ArrayList<>();
            genreAdapters[i] = new AnimeAdapter(requireContext(), genreLists[i], this);
            genreRvs[i].setLayoutManager(
                    new LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false));
            genreRvs[i].setAdapter(genreAdapters[i]);
        }

        // Resultados búsqueda — grid 2 columnas
        adapterSearch = new AnimeAdapter(requireContext(), listSearch, this);
        rvSearchResults.setLayoutManager(new GridLayoutManager(requireContext(), 2));
        rvSearchResults.setAdapter(adapterSearch);
    }

    private void setupListeners() {
        btnSearch.setOnClickListener(v -> performSearch());

        editTextSearch.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                performSearch();
                return true;
            }
            return false;
        });

        tvClearHistory.setOnClickListener(v -> clearHistory());

        tvCloseSearch.setOnClickListener(v -> closeSearch());
    }

    private void loadContent() {
        // 1. Cargar historial local (instantáneo, sin red)
        loadContinueWatching();

        // 2. Cargar episodios recientes desde la red
        loadRecentEpisodes();

        // 3. Cargar listas por género
        loadGenreSections();
    }

    // ==================== CONTINUAR VIENDO ====================

    private void loadContinueWatching() {
        // El historial se guarda en SharedPreferences como "titulo|episodio|imagen|url"
        SharedPreferences prefs = requireContext()
                .getSharedPreferences(PREFS_HISTORY, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_HISTORY, "");

        listContinue.clear();
        if (!raw.isEmpty()) {
            String[] entries = raw.split("\\|\\|");
            for (String entry : entries) {
                String[] parts = entry.split("\\|");
                if (parts.length >= 4) {
                    AnimeItem item = new AnimeItem(parts[0], parts[1], parts[2], parts[3], 0);
                    listContinue.add(0, item); // más reciente primero
                }
            }
        }

        if (!listContinue.isEmpty()) {
            sectionContinueWatching.setVisibility(View.VISIBLE);
            adapterContinue.notifyDataSetChanged();
        } else {
            sectionContinueWatching.setVisibility(View.GONE);
        }
    }

    private void clearHistory() {
        requireContext().getSharedPreferences(PREFS_HISTORY, Context.MODE_PRIVATE)
                .edit().remove(KEY_HISTORY).apply();
        listContinue.clear();
        adapterContinue.notifyDataSetChanged();
        sectionContinueWatching.setVisibility(View.GONE);
        Toast.makeText(requireContext(), "Historial limpiado", Toast.LENGTH_SHORT).show();
    }

    /**
     * Guarda un episodio en el historial de "continuar viendo".
     * Solo guarda el ÚLTIMO episodio visto por anime — si ya existe una entrada
     * del mismo anime (misma URL base sin número), la reemplaza.
     */
    public static void saveToHistory(Context context, AnimeItem item) {
        if (item == null || item.getDetailUrl() == null) return;

        SharedPreferences prefs = context.getSharedPreferences(PREFS_HISTORY, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_HISTORY, "");

        // Obtener la URL base del anime (sin el número de episodio al final)
        // Ej: https://jkanime.net/bleach/367/ → https://jkanime.net/bleach/
        String animeBaseUrl = getAnimeBaseUrl(item.getDetailUrl());

        // Formato: "titulo|episodio|imagenUrl|detailUrl"
        String newEntry = (item.getTitulo() != null ? item.getTitulo() : "") + "|"
                + (item.getEpisodio() != null ? item.getEpisodio() : "") + "|"
                + (item.getImagenUrl() != null ? item.getImagenUrl() : "") + "|"
                + item.getDetailUrl();

        // Reconstruir lista eliminando CUALQUIER entrada del mismo anime (misma URL base)
        List<String> entries = new ArrayList<>();
        if (!raw.isEmpty()) {
            for (String e : raw.split("\\|\\|")) {
                if (e.trim().isEmpty()) continue;
                String[] parts = e.split("\\|");
                if (parts.length >= 4) {
                    String existingBase = getAnimeBaseUrl(parts[3]);
                    // Si la URL base es diferente, conservar la entrada
                    if (!existingBase.equals(animeBaseUrl)) {
                        entries.add(e);
                    }
                    // Si es el mismo anime, lo descartamos (lo reemplazaremos con el nuevo)
                }
            }
        }

        // Añadir la nueva entrada al final (más reciente)
        entries.add(newEntry);

        // Mantener máximo MAX_HISTORY entradas (las más recientes)
        while (entries.size() > MAX_HISTORY) {
            entries.remove(0);
        }

        prefs.edit().putString(KEY_HISTORY, String.join("||", entries)).apply();
    }

    /**
     * Extrae la URL base del anime sin el número de episodio.
     * Ej: https://jkanime.net/bleach/367/ → https://jkanime.net/bleach/
     * Ej: https://jkanime.net/bleach/ → https://jkanime.net/bleach/
     */
    private static String getAnimeBaseUrl(String url) {
        if (url == null) return "";
        try {
            // Quitar trailing slash
            String trimmed = url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
            // Intentar extraer número al final
            int lastSlash = trimmed.lastIndexOf('/');
            if (lastSlash > 0) {
                String lastSegment = trimmed.substring(lastSlash + 1);
                // Si el último segmento es solo números, es un episodio → quitar
                if (lastSegment.matches("\\d+")) {
                    return trimmed.substring(0, lastSlash + 1);
                }
            }
        } catch (Exception ignored) {}
        // Si no tiene número de episodio, devolver tal cual
        if (!url.endsWith("/")) url += "/";
        return url;
    }

    // ==================== EPISODIOS RECIENTES ====================

    private void loadRecentEpisodes() {
        showLoading(true);
        executor.execute(() -> {
            try {
                List<AnimeItem> items = JKAnimeScraper.fetchLatestEpisodes();
                mainHandler.post(() -> {
                    showLoading(false);
                    allRecentItems.clear();
                    allRecentItems.addAll(items);

                    // Mostrar los primeros 10 en la sección "Recientes"
                    listRecent.clear();
                    int recentCount = Math.min(10, items.size());
                    if (recentCount > 0) listRecent.addAll(items.subList(0, recentCount));
                    adapterRecent.notifyDataSetChanged();

                    sectionRecent.setVisibility(items.isEmpty() ? View.GONE : View.VISIBLE);
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    showLoading(false);
                    handleError(e);
                });
            }
        });
    }

    // ==================== LISTAS POR GÉNERO ====================

    /**
     * Carga las 5 listas de género en paralelo.
     * Cada género obtiene sus animes de jkanime.net/genero/{slug}/
     */
    private void loadGenreSections() {
        for (int i = 0; i < GENRES.length; i++) {
            final int index = i;
            final String genreSlug = GENRES[i][1];
            executor.execute(() -> {
                try {
                    List<AnimeItem> items = JKAnimeScraper.fetchAnimesByGenre(genreSlug);
                    mainHandler.post(() -> {
                        if (!isAdded()) return;
                        genreLists[index].clear();
                        int count = Math.min(20, items.size());
                        if (count > 0) genreLists[index].addAll(items.subList(0, count));
                        genreAdapters[index].notifyDataSetChanged();
                        genreSections[index].setVisibility(
                                genreLists[index].isEmpty() ? View.GONE : View.VISIBLE);
                    });
                } catch (Exception e) {
                    mainHandler.post(() -> {
                        if (!isAdded()) return;
                        genreSections[index].setVisibility(View.GONE);
                    });
                }
            });
        }
    }

    // ==================== BÚSQUEDA ====================

    private void performSearch() {
        String query = editTextSearch.getText().toString().trim();
        if (query.isEmpty()) {
            Toast.makeText(requireContext(), "Escribe un nombre de anime", Toast.LENGTH_SHORT).show();
            return;
        }

        // Ocultar teclado
        InputMethodManager imm = (InputMethodManager)
                requireActivity().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null && requireActivity().getCurrentFocus() != null) {
            imm.hideSoftInputFromWindow(
                    requireActivity().getCurrentFocus().getWindowToken(), 0);
        }

        // Ocultar secciones normales, mostrar resultados
        sectionRecent.setVisibility(View.GONE);
        for (LinearLayout section : genreSections) {
            if (section != null) section.setVisibility(View.GONE);
        }
        sectionContinueWatching.setVisibility(View.GONE);
        sectionSearchResults.setVisibility(View.VISIBLE);
        tvSearchResultsTitle.setText("Resultados: \"" + query + "\"");

        showLoading(true);

        executor.execute(() -> {
            try {
                List<AnimeItem> items = JKAnimeScraper.searchAnime(query);
                mainHandler.post(() -> {
                    showLoading(false);
                    listSearch.clear();
                    listSearch.addAll(items);
                    adapterSearch.notifyDataSetChanged();
                    if (items.isEmpty()) {
                        Toast.makeText(requireContext(), "Sin resultados para: " + query,
                                Toast.LENGTH_SHORT).show();
                    }
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    showLoading(false);
                    handleError(e);
                });
            }
        });
    }

    private void closeSearch() {
        // Limpiar búsqueda y volver a secciones normales
        editTextSearch.setText("");
        sectionSearchResults.setVisibility(View.GONE);
        listSearch.clear();
        adapterSearch.notifyDataSetChanged();

        // Restaurar secciones
        if (!listContinue.isEmpty()) sectionContinueWatching.setVisibility(View.VISIBLE);
        if (!listRecent.isEmpty()) sectionRecent.setVisibility(View.VISIBLE);
        for (int i = 0; i < genreSections.length; i++) {
            if (genreSections[i] != null && genreLists[i] != null && !genreLists[i].isEmpty()) {
                genreSections[i].setVisibility(View.VISIBLE);
            }
        }

        // Ocultar teclado
        InputMethodManager imm = (InputMethodManager)
                requireActivity().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null && requireActivity().getCurrentFocus() != null) {
            imm.hideSoftInputFromWindow(
                    requireActivity().getCurrentFocus().getWindowToken(), 0);
        }
    }

    // ==================== CLICK EN ANIME ====================

    @Override
    public void onAnimeClick(AnimeItem item) {
        if (item.isAnime()) {
            // Es un anime completo → abrir AnimeDetailActivity (muestra temporadas y episodios)
            Intent intent = new Intent(requireContext(), AnimeDetailActivity.class);
            intent.putExtra("detailUrl", item.getDetailUrl());
            startActivity(intent);
        } else {
            // Es un episodio → guardar en historial y abrir EpisodeDetailActivity
            saveToHistory(requireContext(), item);
            Intent intent = new Intent(requireContext(),
                    com.example.anime.activities.EpisodeDetailActivity.class);
            intent.putExtra("anime_item", item);
            startActivity(intent);
        }
    }

    // ==================== UTILS ====================

    private void showLoading(boolean show) {
        progressBar.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private void handleError(Exception e) {
        if (!isAdded()) return;
        String message = e.getMessage();
        if (message != null && message.contains("403")) {
            Toast.makeText(requireContext(), R.string.error_cloudflare, Toast.LENGTH_LONG).show();
        } else if (message != null && (message.contains("connect") || message.contains("timeout"))) {
            Toast.makeText(requireContext(), R.string.error_connection, Toast.LENGTH_LONG).show();
        } else {
            Toast.makeText(requireContext(),
                    getString(R.string.error_parsing) + "\n" + message, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        // Actualizar "continuar viendo" al volver de un episodio
        loadContinueWatching();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        executor.shutdown();
    }
}