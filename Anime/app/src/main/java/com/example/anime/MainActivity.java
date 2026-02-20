package com.example.anime;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.anime.adapters.AnimeAdapter;
import com.example.anime.models.AnimeItem;
import com.example.anime.network.JKAnimeScraper;
import com.google.android.material.appbar.MaterialToolbar;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Actividad principal: muestra últimos episodios de jkanime.net y permite buscar anime.
 *
 * ADVERTENCIA LEGAL:
 * Uso personal y educativo únicamente. No redistribuir.
 * Respeta los términos de servicio de jkanime.net.
 * Esta app puede dejar de funcionar si el sitio cambia su estructura HTML.
 * Puede romperse si cambian el sitio o activan protección Cloudflare agresiva.
 */
public class MainActivity extends AppCompatActivity implements AnimeAdapter.OnAnimeClickListener {

    // Vistas de la interfaz
    private EditText editTextSearch;
    private Button btnSearch;
    private TextView tvSectionTitle;
    private ProgressBar progressBar;
    private RecyclerView recyclerView;

    // Datos y adapter
    private AnimeAdapter adapter;
    private List<AnimeItem> animeList;

    // Ejecución en background (reemplazo moderno de AsyncTask)
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // Configurar Toolbar
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);

        // Inicializar vistas
        editTextSearch = findViewById(R.id.editTextSearch);
        btnSearch = findViewById(R.id.btnSearch);
        tvSectionTitle = findViewById(R.id.tvSectionTitle);
        progressBar = findViewById(R.id.progressBar);
        recyclerView = findViewById(R.id.recyclerView);

        // Configurar RecyclerView con grid de 2 columnas
        animeList = new ArrayList<>();
        adapter = new AnimeAdapter(this, animeList, this);
        recyclerView.setLayoutManager(new GridLayoutManager(this, 2));
        recyclerView.setAdapter(adapter);

        // Listener del botón buscar
        btnSearch.setOnClickListener(v -> performSearch());

        // Listener para buscar con teclado (acción "Enter" / "Search")
        editTextSearch.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                performSearch();
                return true;
            }
            return false;
        });

        // Cargar últimos episodios al iniciar la app
        loadLatestEpisodes();
    }

    /**
     * Carga los últimos episodios desde la página principal de jkanime.net.
     * Se ejecuta en un hilo de background para no bloquear la UI.
     */
    private void loadLatestEpisodes() {
        showLoading(true);
        tvSectionTitle.setText(R.string.latest_episodes);

        executor.execute(() -> {
            try {
                List<AnimeItem> items = JKAnimeScraper.fetchLatestEpisodes();
                mainHandler.post(() -> {
                    showLoading(false);
                    if (items.isEmpty()) {
                        Toast.makeText(this, R.string.no_results, Toast.LENGTH_SHORT).show();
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

    /**
     * Realiza búsqueda de anime por nombre.
     * Valida que el campo no esté vacío y oculta el teclado.
     */
    private void performSearch() {
        String query = editTextSearch.getText().toString().trim();
        if (query.isEmpty()) {
            Toast.makeText(this, "Escribe un nombre de anime", Toast.LENGTH_SHORT).show();
            return;
        }

        // Ocultar teclado
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null && getCurrentFocus() != null) {
            imm.hideSoftInputFromWindow(getCurrentFocus().getWindowToken(), 0);
        }

        showLoading(true);
        tvSectionTitle.setText(getString(R.string.search_results) + ": " + query);

        executor.execute(() -> {
            try {
                List<AnimeItem> items = JKAnimeScraper.searchAnime(query);
                mainHandler.post(() -> {
                    showLoading(false);
                    if (items.isEmpty()) {
                        Toast.makeText(this, R.string.no_results, Toast.LENGTH_SHORT).show();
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

    /**
     * Click en un item de anime → abre la pantalla de detalle del episodio.
     */
    @Override
    public void onAnimeClick(AnimeItem item) {
        Intent intent = new Intent(this, com.example.anime.activities.EpisodeDetailActivity.class);
        intent.putExtra("anime_item", item);
        startActivity(intent);
    }

    /**
     * Muestra u oculta el indicador de carga.
     */
    private void showLoading(boolean show) {
        progressBar.setVisibility(show ? View.VISIBLE : View.GONE);
        recyclerView.setVisibility(show ? View.GONE : View.VISIBLE);
    }

    /**
     * Manejo de errores con mensajes descriptivos según el tipo de error.
     * - 403: Posible bloqueo de Cloudflare
     * - Timeout/conexión: Problema de red
     * - Otro: El sitio pudo haber cambiado su estructura
     */
    private void handleError(Exception e) {
        String message = e.getMessage();
        if (message != null && message.contains("403")) {
            Toast.makeText(this, R.string.error_cloudflare, Toast.LENGTH_LONG).show();
        } else if (message != null && (message.contains("connect") || message.contains("timeout"))) {
            Toast.makeText(this, R.string.error_connection, Toast.LENGTH_LONG).show();
        } else {
            Toast.makeText(this,
                    getString(R.string.error_parsing) + "\n" + message,
                    Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdown();
    }
}