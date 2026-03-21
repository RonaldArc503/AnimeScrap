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
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.NestedScrollView;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import androidx.viewpager2.widget.ViewPager2;

import com.google.android.material.floatingactionbutton.FloatingActionButton;

import com.facebook.shimmer.ShimmerFrameLayout;

import com.example.anime.adapters.AnimeAdapter;
import com.example.anime.adapters.CarouselBannerAdapter;
import com.example.anime.models.AnimeItem;
import com.example.anime.network.JKAnimeScraper;
import com.example.anime.network.LatinoYTScraper;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.List;
import java.util.Timer;
import java.util.TimerTask;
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
    private static final String KEY_RECENT_CACHE = "home_cache_recent";
    private static final int MAX_HISTORY = 30;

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
    private ProgressBar progressBar;

    // Pull-to-refresh, scroll-to-top FAB, error view
    private SwipeRefreshLayout swipeRefresh;
    private FloatingActionButton fabScrollTop;
    private NestedScrollView nestedScrollView;
    private LinearLayout errorView;
    private TextView tvErrorMessage;
    private MaterialButton btnRetry;
    private ShimmerFrameLayout shimmerRecent;
    private ShimmerFrameLayout shimmerDublados;
    private ShimmerFrameLayout shimmerDubladosGeneral;

    // Secciones
    private LinearLayout sectionContinueWatching;
    private LinearLayout sectionRecent;
    private LinearLayout sectionDublados;
    private LinearLayout sectionDubladosGeneral;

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
    private RecyclerView rvDublados;
    private RecyclerView rvDubladosGeneral;

    // Carousel ViewPager2
    private ViewPager2 vpCarousel;
    private CarouselBannerAdapter carouselAdapter;
    private List<AnimeItem> carouselItems = new ArrayList<>();
    private Timer carouselAutoScrollTimer;
    private static final long CAROUSEL_AUTO_SCROLL_INTERVAL_MS = 7000L; // 7 segundos

    // Labels
    private TextView tvClearHistory;

    // Adapters y listas
    private AnimeAdapter adapterContinue;
    private AnimeAdapter adapterRecent;
    private AnimeAdapter adapterDublados;
    private AnimeAdapter adapterDubladosGeneral;

    private List<AnimeItem> listContinue = new ArrayList<>();
    private List<AnimeItem> listRecent = new ArrayList<>();
    private List<AnimeItem> listDublados = new ArrayList<>();
    private List<AnimeItem> listDubladosGeneral = new ArrayList<>();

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
        shimmerDubladosGeneral = view.findViewById(R.id.shimmerDubladosGeneral);
        progressBar = view.findViewById(R.id.progressBar);
        swipeRefresh = view.findViewById(R.id.swipeRefresh);
        fabScrollTop = view.findViewById(R.id.fabScrollTop);
        nestedScrollView = view.findViewById(R.id.nestedScrollView);
        errorView = view.findViewById(R.id.errorView);
        tvErrorMessage = view.findViewById(R.id.tvErrorMessage);
        btnRetry = view.findViewById(R.id.btnRetry);
        shimmerRecent = view.findViewById(R.id.shimmerRecent);
        shimmerDublados = view.findViewById(R.id.shimmerDublados);
        shimmerDubladosGeneral = view.findViewById(R.id.shimmerDubladosGeneral);

        sectionContinueWatching = view.findViewById(R.id.sectionContinueWatching);
        sectionRecent = view.findViewById(R.id.sectionRecent);
        sectionDublados = view.findViewById(R.id.sectionDublados);
        sectionDubladosGeneral = view.findViewById(R.id.sectionDubladosGeneral);

        rvContinueWatching = view.findViewById(R.id.rvContinueWatching);
        rvRecent = view.findViewById(R.id.rvRecent);
        rvDublados = view.findViewById(R.id.rvDublados);
        rvDubladosGeneral = view.findViewById(R.id.rvDubladosGeneral);

        tvClearHistory = view.findViewById(R.id.tvClearHistory);
        tvClearHistory.setVisibility(View.GONE);  // Ocultar botón "Limpiar" en Home

        // Carousel init
        vpCarousel = view.findViewById(R.id.vpCarousel);
        carouselAdapter = new CarouselBannerAdapter(requireContext(), carouselItems, new CarouselBannerAdapter.OnBannerClickListener() {
            @Override
            public void onBannerClick(AnimeItem anime) {
                // Click en el banner
                HomeFragment.this.onAnimeClick(anime);
            }

            @Override
            public void onWatchNowClick(AnimeItem anime) {
                // Click en el botón "Ver Ahora" — ir a detalles del episodio
                HomeFragment.this.onAnimeClick(anime);
            }
        });
        vpCarousel.setAdapter(carouselAdapter);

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
        adapterContinue.setOnWatchedListener(item -> {
            // Cuando se marca un episodio como visto, recargar la lista
            loadContinueWatching();
        });
        LinearLayoutManager llmContinue = new LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false);
        llmContinue.setInitialPrefetchItemCount(4);
        rvContinueWatching.setLayoutManager(llmContinue);
        rvContinueWatching.setAdapter(adapterContinue);
        rvContinueWatching.setHasFixedSize(true);
        rvContinueWatching.setItemAnimator(null);

        // Recientes — horizontal scroll
        adapterRecent = new AnimeAdapter(requireContext(), listRecent, this);
        LinearLayoutManager llmRecent = new LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false);
        llmRecent.setInitialPrefetchItemCount(4);
        rvRecent.setLayoutManager(llmRecent);
        rvRecent.setAdapter(adapterRecent);
        rvRecent.setHasFixedSize(true);
        rvRecent.setItemAnimator(null);

        // Doblados — horizontal scroll
        adapterDublados = new AnimeAdapter(requireContext(), listDublados, this);
        LinearLayoutManager llmDublados = new LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false);
        llmDublados.setInitialPrefetchItemCount(4);
        rvDublados.setLayoutManager(llmDublados);
        rvDublados.setAdapter(adapterDublados);
        rvDublados.setHasFixedSize(true);
        rvDublados.setItemAnimator(null);

        // Doblados general — grid 2 columnas
        adapterDubladosGeneral = new AnimeAdapter(requireContext(), listDubladosGeneral, this);
        GridLayoutManager glmDubladosGeneral = new GridLayoutManager(requireContext(), 2);
        rvDubladosGeneral.setLayoutManager(glmDubladosGeneral);
        rvDubladosGeneral.setAdapter(adapterDubladosGeneral);
        rvDubladosGeneral.setHasFixedSize(false);
        rvDubladosGeneral.setItemAnimator(null);

        // Géneros — solo configurar los que ya se crearon
        for (int i = 0; i < genresCreatedCount; i++) {
            setupGenreRecyclerView(i);
        }
    }

    private void setupListeners() {
        tvClearHistory.setOnClickListener(v -> clearHistory());

        // Pull-to-refresh: clear caches and reload
        swipeRefresh.setColorSchemeResources(R.color.purple_primary);
        swipeRefresh.setOnRefreshListener(() -> {
            JKAnimeScraper.clearDetailCache();
            errorView.setVisibility(View.GONE);
            loadContent();
            mainHandler.postDelayed(() -> swipeRefresh.setRefreshing(false), 3000);
        });

        // Scroll-to-top FAB visibility
        nestedScrollView.setOnScrollChangeListener(
                (NestedScrollView.OnScrollChangeListener) (v, scrollX, scrollY, oldX, oldY) -> {
                    fabScrollTop.setVisibility(scrollY > 600 ? View.VISIBLE : View.GONE);
                });
        fabScrollTop.setOnClickListener(v ->
                nestedScrollView.smoothScrollTo(0, 0));

        // Retry button
        btnRetry.setOnClickListener(v -> {
            errorView.setVisibility(View.GONE);
            loadContent();
        });
    }

    private void loadContent() {
        // 0. Cargar carousel de animes populares/recientes
        loadCarouselBanners();
        startCarouselAutoScroll();

        // 1. Cargar historial local (instantáneo, sin red)
        loadContinueWatching();

        // 2. Mostrar recientes desde caché de disco mientras carga la red
        loadCachedRecents();

        // 3. Cargar episodios recientes de la red (actualiza lo anterior)
        loadRecentEpisodes();

        // 4. Cargar animes doblados de latinoyt.com
        loadDubladosPopulares();
        loadDubladosGeneral();

        // 5. Cargar listas por género
        loadGenreSections();
    }

    // ==================== CAROUSEL BANNERS ====================

    private void loadCarouselBanners() {
        // Cargar animes populares/recientes para el carousel
        // Usaremos los primeros animes de "Episodios recientes" cuando estén disponibles
        executor.execute(() -> {
            try {
                // Cargar recientes de JKAnime
                List<AnimeItem> jkAnimes = JKAnimeScraper.fetchLatestEpisodes();
                
                // Limitar a los primeros 8 animes para el carousel
                if (jkAnimes != null && !jkAnimes.isEmpty()) {
                    carouselItems.clear();
                    int limit = Math.min(8, jkAnimes.size());
                    carouselItems.addAll(jkAnimes.subList(0, limit));
                    
                    mainHandler.post(() -> {
                        if (carouselAdapter != null) {
                            carouselAdapter.notifyDataSetChanged();
                        }
                    });
                }
            } catch (Exception e) {
                // Silenciar erro de carousel para no bloquear otras secciones
            }
        });
    }

    private void startCarouselAutoScroll() {
        // Iniciar auto-scroll del carousel cada 5 segundos
        stopCarouselAutoScroll(); // Detener si ya está activo
        
        carouselAutoScrollTimer = new Timer();
        carouselAutoScrollTimer.scheduleAtFixedRate(new TimerTask() {
            @Override
            public void run() {
                if (vpCarousel != null && carouselItems != null && !carouselItems.isEmpty()) {
                    mainHandler.post(() -> {
                        int nextItem = vpCarousel.getCurrentItem() + 1;
                        vpCarousel.setCurrentItem(nextItem, true);
                    });
                }
            }
        }, CAROUSEL_AUTO_SCROLL_INTERVAL_MS, CAROUSEL_AUTO_SCROLL_INTERVAL_MS);
    }

    private void stopCarouselAutoScroll() {
        // Detener el auto-scroll
        if (carouselAutoScrollTimer != null) {
            carouselAutoScrollTimer.cancel();
            carouselAutoScrollTimer = null;
        }
    }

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
     * Remueve un episodio específico del historial de "continuar viendo".
     */
    public static void removeFromHistory(Context context, AnimeItem item) {
        if (item == null || item.getDetailUrl() == null) return;

        SharedPreferences prefs = context.getSharedPreferences(PREFS_HISTORY, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_HISTORY, "");

        List<String> entries = new ArrayList<>();
        if (!raw.isEmpty()) {
            for (String e : raw.split("\\|\\|")) {
                if (e.trim().isEmpty()) continue;
                String[] parts = e.split("\\|");
                if (parts.length >= 4) {
                    // Comparar URLs exactas o URLs base si son del mismo anime
                    String existingUrl = parts[3];
                    String itemUrl = item.getDetailUrl();
                    String existingBase = getAnimeBaseUrl(existingUrl);
                    String itemBase = getAnimeBaseUrl(itemUrl);
                    // Si NO es el mismo episodio/anime, conservar
                    if (!existingBase.equals(itemBase) && !existingUrl.equals(itemUrl)) {
                        entries.add(e);
                    }
                }
            }
        }

        prefs.edit().putString(KEY_HISTORY, String.join("||", entries)).apply();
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
     * Detecta varios patrones de episodios:
     * - Ej: https://jkanime.net/bleach/367/ → https://jkanime.net/bleach/
     * - Ej: https://latinoyt.com/anime/nina-capitulo-1/ → https://latinoyt.com/anime/nina/
     * - Ej: https://jkanime.net/bleach/ → https://jkanime.net/bleach/
     */
    private static String getAnimeBaseUrl(String url) {
        if (url == null) return "";
        try {
            // Limpiar query/hash y trailing slash
            String clean = url.trim();
            int qIndex = clean.indexOf('?');
            if (qIndex >= 0) clean = clean.substring(0, qIndex);
            int hIndex = clean.indexOf('#');
            if (hIndex >= 0) clean = clean.substring(0, hIndex);
            String trimmed = clean.endsWith("/") ? clean.substring(0, clean.length() - 1) : clean;

            // LatinoYT/otros: slug-capitulo-12, slug-episodio-12, slug-ep-12
            String withoutEpisode = trimmed.replaceFirst("(?i)-(?:cap(?:i|í)?tulo|episodio|ep)-\\d+$", "");
            if (!withoutEpisode.equals(trimmed)) {
                if (!withoutEpisode.endsWith("/")) withoutEpisode += "/";
                return withoutEpisode;
            }

            // JKAnime: https://jkanime.net/bleach/367/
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

    // ==================== CACHÉ DE RECIENTES EN DISCO ====================

    /** Carga episodios recientes desde SharedPreferences para mostrarlos al instante. */
    private void loadCachedRecents() {
        SharedPreferences prefs = requireContext().getSharedPreferences(PREFS_HISTORY, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_RECENT_CACHE, "");
        if (raw.isEmpty()) return;
        List<AnimeItem> cached = new ArrayList<>();
        for (String entry : raw.split("\\|\\|")) {
            String[] p = entry.split("\\|");
            if (p.length >= 4) cached.add(new AnimeItem(p[0], p[1], p[2], p[3], 0));
        }
        if (!cached.isEmpty()) {
            listRecent.clear();
            listRecent.addAll(cached.subList(0, Math.min(30, cached.size())));
            adapterRecent.notifyDataSetChanged();
            sectionRecent.setVisibility(View.VISIBLE);
        }
    }

    /** Guarda la lista de recientes en SharedPreferences para la próxima apertura. */
    private void saveRecentCache(List<AnimeItem> items) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(30, items.size()); i++) {
            AnimeItem it = items.get(i);
            if (i > 0) sb.append("||");
            sb.append(it.getTitulo() != null ? it.getTitulo() : "").append("|");
            sb.append(it.getEpisodio() != null ? it.getEpisodio() : "").append("|");
            sb.append(it.getImagenUrl() != null ? it.getImagenUrl() : "").append("|");
            sb.append(it.getDetailUrl() != null ? it.getDetailUrl() : "");
        }
        requireContext().getSharedPreferences(PREFS_HISTORY, Context.MODE_PRIVATE)
                .edit().putString(KEY_RECENT_CACHE, sb.toString()).apply();
    }

    // ==================== EPISODIOS RECIENTES ====================

    private void loadRecentEpisodes() {
        showLoading(true);
        // Show shimmer while loading
        if (shimmerRecent != null) {
            shimmerRecent.setVisibility(View.VISIBLE);
            shimmerRecent.startShimmer();
            rvRecent.setVisibility(View.GONE);
        }
        executor.execute(() -> {
            try {
                List<AnimeItem> items = JKAnimeScraper.fetchLatestEpisodes();
                mainHandler.post(() -> {
                    showLoading(false);
                    if (shimmerRecent != null) {
                        shimmerRecent.stopShimmer();
                        shimmerRecent.setVisibility(View.GONE);
                        rvRecent.setVisibility(View.VISIBLE);
                    }
                    allRecentItems.clear();
                    allRecentItems.addAll(items);

                    // Persistir en disco para próxima apertura (respuesta instantánea)
                    // Check if fragment is still attached before accessing context
                    if (isAdded()) {
                        saveRecentCache(items);
                    }

                    // Mostrar los primeros 30 en la sección "Recientes"
                    listRecent.clear();
                    int recentCount = Math.min(30, items.size());
                    if (recentCount > 0) listRecent.addAll(items.subList(0, recentCount));
                    adapterRecent.notifyDataSetChanged();

                    sectionRecent.setVisibility(items.isEmpty() ? View.GONE : View.VISIBLE);
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    showLoading(false);
                    if (shimmerRecent != null) {
                        shimmerRecent.stopShimmer();
                        shimmerRecent.setVisibility(View.GONE);
                        rvRecent.setVisibility(View.VISIBLE);
                    }
                    handleError(e);
                });
            }
        });
    }

    // ==================== ANIMES DOBLADOS (LATINO) ====================

    private void loadDubladosPopulares() {
        if (shimmerDublados != null) {
            shimmerDublados.setVisibility(View.VISIBLE);
            shimmerDublados.startShimmer();
            rvDublados.setVisibility(View.GONE);
        }
        executor.execute(() -> {
            try {
                List<AnimeItem> items = LatinoYTScraper.fetchPopularDublados();
                mainHandler.post(() -> {
                    if (shimmerDublados != null) {
                        shimmerDublados.stopShimmer();
                        shimmerDublados.setVisibility(View.GONE);
                        rvDublados.setVisibility(View.VISIBLE);
                    }
                    listDublados.clear();
                    if (!items.isEmpty()) {
                        int dubladosCount = Math.min(30, items.size());
                        listDublados.addAll(items.subList(0, dubladosCount));
                        adapterDublados.notifyDataSetChanged();
                        sectionDublados.setVisibility(View.VISIBLE);
                    } else {
                        sectionDublados.setVisibility(View.GONE);
                    }
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    if (shimmerDublados != null) {
                        shimmerDublados.stopShimmer();
                        shimmerDublados.setVisibility(View.GONE);
                        rvDublados.setVisibility(View.VISIBLE);
                    }
                    // No mostrar error, solo ocultar la sección
                    sectionDublados.setVisibility(View.GONE);
                    android.util.Log.w("HomeFragment", "Error loading popular dubbed animes: " + e.getMessage());
                });
            }
        });
    }

    private void loadDubladosGeneral() {
        if (shimmerDubladosGeneral != null) {
            shimmerDubladosGeneral.setVisibility(View.VISIBLE);
            shimmerDubladosGeneral.startShimmer();
            rvDubladosGeneral.setVisibility(View.GONE);
        }
        executor.execute(() -> {
            try {
                List<AnimeItem> items = LatinoYTScraper.fetchGeneralDublados();
                mainHandler.post(() -> {
                    if (shimmerDubladosGeneral != null) {
                        shimmerDubladosGeneral.stopShimmer();
                        shimmerDubladosGeneral.setVisibility(View.GONE);
                        rvDubladosGeneral.setVisibility(View.VISIBLE);
                    }
                    listDubladosGeneral.clear();
                    if (!items.isEmpty()) {
                        listDubladosGeneral.addAll(items);
                        adapterDubladosGeneral.notifyDataSetChanged();
                        sectionDubladosGeneral.setVisibility(View.VISIBLE);
                    } else {
                        sectionDubladosGeneral.setVisibility(View.GONE);
                    }
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    if (shimmerDubladosGeneral != null) {
                        shimmerDubladosGeneral.stopShimmer();
                        shimmerDubladosGeneral.setVisibility(View.GONE);
                        rvDubladosGeneral.setVisibility(View.VISIBLE);
                    }
                    sectionDubladosGeneral.setVisibility(View.GONE);
                    android.util.Log.w("HomeFragment", "Error loading general dubbed animes: " + e.getMessage());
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
        LinearLayoutManager llm = new LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false);
        llm.setInitialPrefetchItemCount(4);
        genreRvs[i].setLayoutManager(llm);
        genreRvs[i].setAdapter(genreAdapters[i]);
        genreRvs[i].setHasFixedSize(true);
        genreRvs[i].setRecycledViewPool(sharedPool);
        genreRvs[i].setItemViewCacheSize(4);
        genreRvs[i].setNestedScrollingEnabled(false);
        genreRvs[i].setItemAnimator(null);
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

    // ==================== CLICK EN ANIME ====================

    @Override
    public void onAnimeClick(AnimeItem item) {
        if (item.isAnime()) {
            // Es un anime completo → abrir AnimeDetailActivity (muestra temporadas y episodios)
            Intent intent = new Intent(requireContext(), AnimeDetailActivity.class);
            intent.putExtra("detailUrl", item.getDetailUrl());
            intent.putExtra("animeItem", item);  // Pasar el item completo con seasonUrls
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
        if (!show && swipeRefresh != null) swipeRefresh.setRefreshing(false);
        progressBar.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private void handleError(Exception e) {
        if (!isAdded()) return;
        String message = e.getMessage();
        String userMsg;
        if (message != null && message.contains("403")) {
            userMsg = getString(R.string.error_cloudflare);
        } else if (message != null && (message.contains("connect") || message.contains("timeout"))) {
            userMsg = getString(R.string.error_connection);
        } else {
            userMsg = getString(R.string.error_parsing) + (message != null ? ": " + message : "");
        }
        // Show inline error view with retry button
        if (errorView != null) {
            tvErrorMessage.setText(userMsg);
            errorView.setVisibility(View.VISIBLE);
        } else {
            Toast.makeText(requireContext(), userMsg, Toast.LENGTH_LONG).show();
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
        stopCarouselAutoScroll(); // Detener auto-scroll del carousel
        executor.shutdown();
    }
}