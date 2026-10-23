package com.example.anime.manga.ui;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.anime.R;
import com.example.anime.manga.adapters.MangaGridAdapter;
import com.example.anime.manga.models.MangaItem;
import com.example.anime.manga.network.MangaDexRepository;
import com.facebook.shimmer.ShimmerFrameLayout;

import java.util.List;

public class MangaSearchActivity extends AppCompatActivity implements MangaGridAdapter.OnMangaClickListener {

    private EditText etQuery;
    private ImageButton btnClear;
    private ProgressBar pbLoading;
    private ShimmerFrameLayout shimmerMangaSearch;
    private TextView tvMessage;
    private RecyclerView rvResults;
    private MangaGridAdapter adapter;

    private MangaDexRepository repository;
    private com.example.anime.manga.network.OnfMangasRepository onfMangasRepository;
    private com.example.anime.manga.network.LectorMangasLatRepository lectorMangasLatRepository;
    private com.example.anime.manga.network.LectorTmoRepository lectorTmoRepository;
    private final Handler debounceHandler = new Handler(Looper.getMainLooper());
    private Runnable searchRunnable;
    private static final long DEBOUNCE_MS = 500;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_manga_search);

        repository = MangaDexRepository.getInstance();
        onfMangasRepository = com.example.anime.manga.network.OnfMangasRepository.getInstance();
        lectorMangasLatRepository = com.example.anime.manga.network.LectorMangasLatRepository.getInstance();
        lectorTmoRepository = com.example.anime.manga.network.LectorTmoRepository.getInstance();

        ImageButton btnBack = findViewById(R.id.btnSearchBack);
        btnBack.setOnClickListener(v -> finish());

        etQuery = findViewById(R.id.etMangaSearchQuery);
        btnClear = findViewById(R.id.btnClearSearch);
        pbLoading = findViewById(R.id.pbSearchLoading);
        shimmerMangaSearch = findViewById(R.id.shimmerMangaSearch);
        tvMessage = findViewById(R.id.tvSearchMessage);
        rvResults = findViewById(R.id.rvMangaSearchResults);

        rvResults.setLayoutManager(new GridLayoutManager(this, 3));
        adapter = new MangaGridAdapter(this);
        rvResults.setAdapter(adapter);

        // ── Ajuste de márgenes seguros del sistema (WindowInsets / Edge-to-Edge) ──
        View root = findViewById(R.id.layoutMangaSearchRoot);
        View layoutHeader = findViewById(R.id.layoutMangaSearchHeader);
        if (root != null) {
            final int baseHeaderTop = (layoutHeader != null) ? layoutHeader.getPaddingTop() : 0;
            final int baseRvBottom = (rvResults != null) ? rvResults.getPaddingBottom() : 0;
            ViewCompat.setOnApplyWindowInsetsListener(root, (v, windowInsets) -> {
                Insets topInsets = windowInsets.getInsets(
                        WindowInsetsCompat.Type.statusBars() | WindowInsetsCompat.Type.displayCutout()
                );
                Insets navInsets = windowInsets.getInsets(WindowInsetsCompat.Type.navigationBars());

                if (layoutHeader != null) {
                    layoutHeader.setPaddingRelative(
                            layoutHeader.getPaddingStart(),
                            baseHeaderTop + topInsets.top,
                            layoutHeader.getPaddingEnd(),
                            layoutHeader.getPaddingBottom()
                    );
                }

                if (rvResults != null) {
                    rvResults.setPadding(
                            rvResults.getPaddingLeft(),
                            rvResults.getPaddingTop(),
                            rvResults.getPaddingRight(),
                            baseRvBottom + navInsets.bottom
                    );
                }
                return windowInsets;
            });
            ViewCompat.requestApplyInsets(root);
        }

        btnClear.setOnClickListener(v -> {
            etQuery.setText("");
            adapter.setItems(null);
            setSearchLoading(false);
            tvMessage.setVisibility(View.VISIBLE);
            tvMessage.setText("Escribe el nombre de un manga para buscar");
        });

        etQuery.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                btnClear.setVisibility(s.length() > 0 ? View.VISIBLE : View.GONE);
                debounceSearch(s.toString().trim());
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        etQuery.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                hideKeyboard();
                performSearch(etQuery.getText().toString().trim());
                return true;
            }
            return false;
        });

        etQuery.requestFocus();
    }

    private void setSearchLoading(boolean loading) {
        if (pbLoading != null) pbLoading.setVisibility(View.GONE);
        if (shimmerMangaSearch != null) {
            if (loading) {
                shimmerMangaSearch.setVisibility(View.VISIBLE);
                shimmerMangaSearch.startShimmer();
                if (rvResults != null) rvResults.setVisibility(View.GONE);
            } else {
                shimmerMangaSearch.stopShimmer();
                shimmerMangaSearch.setVisibility(View.GONE);
                if (rvResults != null) rvResults.setVisibility(View.VISIBLE);
            }
        }
    }

    private void debounceSearch(String query) {
        if (searchRunnable != null) {
            debounceHandler.removeCallbacks(searchRunnable);
        }
        if (query.isEmpty()) {
            adapter.setItems(null);
            setSearchLoading(false);
            tvMessage.setVisibility(View.VISIBLE);
            tvMessage.setText("Escribe el nombre de un manga para buscar");
            return;
        }

        searchRunnable = () -> performSearch(query);
        debounceHandler.postDelayed(searchRunnable, DEBOUNCE_MS);
    }

    private void performSearch(String query) {
        if (query.isEmpty()) return;

        setSearchLoading(true);
        tvMessage.setVisibility(View.GONE);

        // Prioridad #1: Buscar en ONF Mangas (fuente primaria en español con más capítulos)
        onfMangasRepository.searchManga(query, new com.example.anime.manga.network.OnfMangasRepository.Callback<List<MangaItem>>() {
            @Override
            public void onSuccess(List<MangaItem> onfResults) {
                if (onfResults != null && !onfResults.isEmpty()) {
                    setSearchLoading(false);
                    tvMessage.setVisibility(View.GONE);
                    adapter.setItems(onfResults);
                } else {
                    searchLectorMangasLat(query);
                }
            }

            @Override
            public void onError(Exception error) {
                searchLectorMangasLat(query);
            }
        });
    }

    private void searchLectorMangasLat(String query) {
        lectorMangasLatRepository.searchManga(query, new com.example.anime.manga.network.LectorMangasLatRepository.Callback<List<MangaItem>>() {
            @Override
            public void onSuccess(List<MangaItem> latResults) {
                if (latResults != null && !latResults.isEmpty()) {
                    setSearchLoading(false);
                    tvMessage.setVisibility(View.GONE);
                    adapter.setItems(latResults);
                } else {
                    searchLectorTmo(query);
                }
            }

            @Override
            public void onError(Exception error) {
                searchLectorTmo(query);
            }
        });
    }

    private void searchLectorTmo(String query) {
        lectorTmoRepository.searchManga(query, new com.example.anime.manga.network.LectorTmoRepository.Callback<List<MangaItem>>() {
            @Override
            public void onSuccess(List<MangaItem> tmoResults) {
                if (tmoResults != null && !tmoResults.isEmpty()) {
                    setSearchLoading(false);
                    tvMessage.setVisibility(View.GONE);
                    adapter.setItems(tmoResults);
                } else {
                    searchMangaDexFallback(query);
                }
            }

            @Override
            public void onError(Exception error) {
                searchMangaDexFallback(query);
            }
        });
    }

    private void searchMangaDexFallback(String query) {
        repository.searchManga(query, 30, 0, new MangaDexRepository.Callback<List<MangaItem>>() {
            @Override
            public void onSuccess(List<MangaItem> result) {
                setSearchLoading(false);
                if (result == null || result.isEmpty()) {
                    adapter.setItems(null);
                    tvMessage.setVisibility(View.VISIBLE);
                    tvMessage.setText("No se encontraron mangas para \"" + query + "\"");
                } else {
                    tvMessage.setVisibility(View.GONE);
                    adapter.setItems(result);
                }
            }

            @Override
            public void onError(Exception error) {
                setSearchLoading(false);
                tvMessage.setVisibility(View.VISIBLE);
                tvMessage.setText("Error al buscar. Revisa tu conexión a internet.");
            }
        });
    }

    private void hideKeyboard() {
        View view = getCurrentFocus();
        if (view != null) {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
        }
    }

    @Override
    public void onMangaClick(MangaItem item) {
        if (item == null || item.getId() == null) return;
        Intent intent = new Intent(this, MangaDetailActivity.class);
        intent.putExtra("manga_id", item.getId());
        intent.putExtra("manga_title", item.getTitle());
        intent.putExtra("manga_cover", item.getCoverUrl());
        startActivity(intent);
    }
}
