package com.example.anime;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.graphics.Typeface;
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
            {"Aventura", "aventura"},
            {"Fantasía", "fantasia"},
            {"Comedia", "comedia"},
            {"Drama", "drama"},
            {"Sci-Fi", "sci-fi"},
            {"Sobrenatural", "sobrenatural"},
            {"Isekai", "isekai"},
            {"Shounen", "shounen"},
            {"Seinen", "seinen"},
            {"Misterio", "misterio"},
            {"Terror", "terror"},
            {"Magia", "magia"},
            {"Mecha", "mecha"},
            {"Deportes", "deportes"},
            {"Militar", "militar"},
            {"Psicológico", "psicologico"},
            {"Thriller", "thriller"},
            {"Harem", "harem"},
            {"Ecchi", "ecchi"},
            {"Colegial", "colegial"},
            {"Histórico", "historico"},
            {"Demonios", "demonios"},
            {"Vampiros", "vampiros"},
            {"Super Poderes", "super-poderes"},
            {"Música", "musica"},
            {"Parodia", "parodia"},
            {"Shoujo", "shoujo"},
            {"Josei", "josei"},
            {"Space", "space"},
            {"Samurai", "samurai"},
            {"Artes Marciales", "artes-marciales"},
            {"Policial", "policial"},
            {"Dementia", "dementia"},
            {"Autos", "autos"},
            {"Juegos", "juegos"},
            {"Niños", "nios"},
            {"Shoujo Ai", "shoujo-ai"},
            {"Shounen Ai", "shounen-ai"},
            {"Yaoi", "yaoi"},
            {"Yuri", "yuri"},
            {"Cosas de la vida", "cosas-de-la-vida"},
            {"Español Latino", "latino"},
    };

    // Paleta de colores para los géneros (se repite cíclicamente)
    private static final int[] GENRE_COLORS = {
            0xFFFF4444, // Rojo
            0xFFFF69B4, // Rosa
            0xFF2196F3, // Azul
            0xFFFF9800, // Naranja
            0xFF4CAF50, // Verde
            0xFF9C27B0, // Púrpura
            0xFFE91E63, // Rosa fuerte
            0xFF00BCD4, // Cian
            0xFF8BC34A, // Verde claro
            0xFFFFEB3B, // Amarillo
            0xFF3F51B5, // Índigo
            0xFFFF5722, // Naranja oscuro
            0xFF009688, // Teal
            0xFF673AB7, // Púrpura oscuro
            0xFF795548, // Marrón
            0xFFCDDC39, // Lima
            0xFF03A9F4, // Azul claro
            0xFFFFC107, // Ámbar
            0xFF607D8B, // Gris azulado
            0xFFAA66CC, // Violeta
    };

    // Vistas del buscador
    private EditText editTextSearch;
    private MaterialButton btnSearch;
    private ProgressBar progressBar;

    // Secciones
    private LinearLayout sectionContinueWatching;
    private LinearLayout sectionRecent;
    private LinearLayout sectionSearchResults;

    // Cantidad inicial de géneros a mostrar (el resto se carga con "Ver más")
    private static final int INITIAL_GENRE_COUNT = 10;
    private static final int GENRE_BATCH_SIZE = 3;
    private static final int GENRE_BATCH_DELAY_MS = 600;

    // Secciones de género (creadas dinámicamente)
    private LinearLayout genreContainer;
    private LinearLayout[] genreSections;
    private RecyclerView[] genreRvs;
    private AnimeAdapter[] genreAdapters;
    @SuppressWarnings("unchecked")
    private List<AnimeItem>[] genreLists;
    private int genresCreatedCount = 0; // Cuántos géneros se han construido en UI
    private int genresLoadedUpTo = 0;   // Hasta dónde se ha lanzado carga de red
    private MaterialButton btnLoadMoreGenres;
    private RecyclerView.RecycledViewPool sharedPool;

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

    private final ExecutorService executor = Executors.newFixedThreadPool(4);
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

        // Build genre sections dynamically — only build INITIAL_GENRE_COUNT at startup
        genreContainer = view.findViewById(R.id.genreContainer);
        int genreCount = GENRES.length;
        genreSections = new LinearLayout[genreCount];
        genreRvs = new RecyclerView[genreCount];
        genreAdapters = new AnimeAdapter[genreCount];
        genreLists = new List[genreCount];
        sharedPool = new RecyclerView.RecycledViewPool();
        sharedPool.setMaxRecycledViews(0, 20);

        int initialCount = Math.min(INITIAL_GENRE_COUNT, genreCount);
        for (int i = 0; i < initialCount; i++) {
            createGenreSection(i, GENRES[i][0]);
        }
        genresCreatedCount = initialCount;

        // Botón "Ver más categorías"
        if (genreCount > INITIAL_GENRE_COUNT) {
            btnLoadMoreGenres = new MaterialButton(requireContext());
            btnLoadMoreGenres.setText("Ver más categorías");
            btnLoadMoreGenres.setTextColor(0xFFFFFFFF);
            btnLoadMoreGenres.setBackgroundColor(0xFF6C63FF);
            btnLoadMoreGenres.setCornerRadius(dpToPx(8));
            LinearLayout.LayoutParams btnParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            btnParams.setMargins(dpToPx(16), dpToPx(12), dpToPx(16), dpToPx(12));
            btnParams.gravity = Gravity.CENTER_HORIZONTAL;
            btnLoadMoreGenres.setLayoutParams(btnParams);
            genreContainer.addView(btnLoadMoreGenres);
            btnLoadMoreGenres.setOnClickListener(v -> loadMoreGenres());
        }
    }

    private void setupAdapters() {
        // Continuar viendo — horizontal, tarjetas pequeñas
        adapterContinue = new AnimeAdapter(requireContext(), listContinue, this);
        rvContinueWatching.setLayoutManager(
                new LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false));
        rvContinueWatching.setAdapter(adapterContinue);
        rvContinueWatching.setHasFixedSize(true);

        // Recientes — horizontal scroll
        adapterRecent = new AnimeAdapter(requireContext(), listRecent, this);
        rvRecent.setLayoutManager(
                new LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false));
        rvRecent.setAdapter(adapterRecent);
        rvRecent.setHasFixedSize(true);

        // Géneros — solo configurar los que ya se crearon
        for (int i = 0; i < genresCreatedCount; i++) {
            setupGenreRecyclerView(i);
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
     * Configura un RecyclerView de género individual.
     */
    private void setupGenreRecyclerView(int i) {
        genreLists[i] = new ArrayList<>();
        genreAdapters[i] = new AnimeAdapter(requireContext(), genreLists[i], this);
        genreRvs[i].setLayoutManager(
                new LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false));
        genreRvs[i].setAdapter(genreAdapters[i]);
        genreRvs[i].setHasFixedSize(true);
        genreRvs[i].setRecycledViewPool(sharedPool);
        genreRvs[i].setItemViewCacheSize(4);
        genreRvs[i].setNestedScrollingEnabled(false);
    }

    /**
     * Carga géneros en lotes escalonados para evitar saturar el hilo principal.
     * Solo carga hasta genresCreatedCount (los que tienen UI creada).
     */
    private void loadGenreSections() {
        int limit = Math.min(genresCreatedCount, GENRES.length);
        loadGenreBatch(0, limit);
    }

    /**
     * Carga un lote de GENRE_BATCH_SIZE géneros y programa el siguiente lote.
     */
    private void loadGenreBatch(int startIndex, int limit) {
        if (!isAdded() || startIndex >= limit) return;
        int end = Math.min(startIndex + GENRE_BATCH_SIZE, limit);

        for (int i = startIndex; i < end; i++) {
            final int index = i;
            final String genreSlug = GENRES[i][1];
            executor.execute(() -> {
                try {
                    List<AnimeItem> items = JKAnimeScraper.fetchAnimesByGenre(genreSlug);
                    mainHandler.post(() -> {
                        if (!isAdded()) return;
                        genreLists[index].clear();
                        int count = Math.min(15, items.size());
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
        genresLoadedUpTo = end;

        // Programar siguiente lote con delay
        if (end < limit) {
            mainHandler.postDelayed(() -> loadGenreBatch(end, limit), GENRE_BATCH_DELAY_MS);
        }
    }

    /**
     * Carga más categorías al presionar "Ver más categorías".
     */
    private void loadMoreGenres() {
        if (!isAdded()) return;
        int genreCount = GENRES.length;

        // Crear las secciones de UI restantes
        int newEnd = Math.min(genresCreatedCount + INITIAL_GENRE_COUNT, genreCount);
        for (int i = genresCreatedCount; i < newEnd; i++) {
            createGenreSection(i, GENRES[i][0]);
            setupGenreRecyclerView(i);
        }
        int prevCreated = genresCreatedCount;
        genresCreatedCount = newEnd;

        // Mover el botón al final del container
        if (btnLoadMoreGenres != null) {
            genreContainer.removeView(btnLoadMoreGenres);
            if (newEnd < genreCount) {
                genreContainer.addView(btnLoadMoreGenres);
                btnLoadMoreGenres.setText("Ver más categorías (" + (genreCount - newEnd) + " restantes)");
            } else {
                btnLoadMoreGenres = null; // Ya no hay más
            }
        }

        // Cargar datos de los nuevos géneros en lotes
        loadGenreBatch(prevCreated, newEnd);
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

    // ==================== CREACIÓN DINÁMICA DE SECCIONES DE GÉNERO ====================

    /**
     * Crea programáticamente una sección de género (header + RecyclerView + divider)
     * y la agrega al genreContainer.
     */
    private void createGenreSection(int index, String genreName) {
        Context ctx = requireContext();
        int accentColor = GENRE_COLORS[index % GENRE_COLORS.length];

        // Contenedor de la sección
        LinearLayout section = new LinearLayout(ctx);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        section.setVisibility(View.GONE);

        // Header row
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        int pad16 = dpToPx(16);
        header.setPadding(pad16, dpToPx(14), pad16, dpToPx(10));

        // Barra de color acento
        View bar = new View(ctx);
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(dpToPx(4), dpToPx(20));
        barParams.setMarginEnd(dpToPx(10));
        bar.setLayoutParams(barParams);
        bar.setBackgroundColor(accentColor);
        header.addView(bar);

        // Título del género
        TextView title = new TextView(ctx);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        title.setLayoutParams(titleParams);
        title.setText(genreName);
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(16);
        title.setTypeface(title.getTypeface(), Typeface.BOLD);
        header.addView(title);

        section.addView(header);

        // RecyclerView para los animes
        RecyclerView rv = new RecyclerView(ctx);
        rv.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        int pad12 = dpToPx(12);
        rv.setPadding(pad12, 0, pad12, 0);
        rv.setClipToPadding(false);
        section.addView(rv);

        // Divider
        View divider = new View(ctx);
        LinearLayout.LayoutParams divParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpToPx(1));
        divParams.setMargins(pad16, dpToPx(12), pad16, 0);
        divider.setLayoutParams(divParams);
        divider.setBackgroundColor(0xFF2A2A45);
        section.addView(divider);

        genreContainer.addView(section);
        genreSections[index] = section;
        genreRvs[index] = rv;
    }

    private int dpToPx(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density + 0.5f);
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