package com.example.anime.manga.ui;

import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.WindowManager;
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
import com.example.anime.manga.managers.AnimeMangaLinkStore;
import com.example.anime.manga.models.AnimeMangaMatcher;
import com.example.anime.manga.models.MangaItem;
import com.example.anime.manga.network.MangaDexRepository;
import com.facebook.shimmer.ShimmerFrameLayout;

import java.util.List;

public class MangaSearchActivity extends AppCompatActivity implements MangaGridAdapter.OnMangaClickListener {

    public static final String EXTRA_ANIME_TITLE = "linked_anime_title";
    public static final String EXTRA_CHOOSE_AGAIN = "choose_manga_again";
    private String linkedAnimeTitle;
    private boolean autoOpenPending;
    private boolean openingDetail;
    private boolean resumed;
    private MangaItem pendingAutoMatch;
    private int searchGeneration;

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
        // The query is restored explicitly below, without firing the watcher twice.
        etQuery.setSaveEnabled(false);
        btnClear = findViewById(R.id.btnClearSearch);
        pbLoading = findViewById(R.id.pbSearchLoading);
        shimmerMangaSearch = findViewById(R.id.shimmerMangaSearch);
        tvMessage = findViewById(R.id.tvSearchMessage);
        rvResults = findViewById(R.id.rvMangaSearchResults);

        rvResults.setLayoutManager(new GridLayoutManager(this, 3));
        adapter = new MangaGridAdapter(this);
        rvResults.setAdapter(adapter);

        linkedAnimeTitle = getIntent().getStringExtra(EXTRA_ANIME_TITLE);
        autoOpenPending = linkedAnimeTitle != null
                && !getIntent().getBooleanExtra(EXTRA_CHOOSE_AGAIN, false)
                && (savedInstanceState == null || savedInstanceState.getBoolean("auto_open_manga"));
        String initialQuery = savedInstanceState != null
                ? savedInstanceState.getString("manga_query", "")
                : AnimeMangaMatcher.searchTitle(linkedAnimeTitle);
        // Seed before the watcher: editing the query later always requires a user choice.
        etQuery.setText(initialQuery);
        btnClear.setVisibility(initialQuery.isEmpty() ? View.GONE : View.VISIBLE);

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
            tvMessage.setText(R.string.manga_search_hint_message);
        });

        etQuery.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                autoOpenPending = false;
                pendingAutoMatch = null;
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

        if (linkedAnimeTitle != null) {
            getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
            etQuery.clearFocus();
        } else {
            etQuery.requestFocus();
        }
        if (!initialQuery.isEmpty()) performSearch(initialQuery);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putString("manga_query", etQuery.getText().toString());
        outState.putBoolean("auto_open_manga", autoOpenPending);
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        openingDetail = false;
        if (pendingAutoMatch != null) {
            MangaItem match = pendingAutoMatch;
            pendingAutoMatch = null;
            onMangaClick(match);
        }
    }

    @Override
    protected void onPause() {
        resumed = false;
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        searchGeneration++;
        pendingAutoMatch = null;
        debounceHandler.removeCallbacksAndMessages(null);
        if (shimmerMangaSearch != null) shimmerMangaSearch.stopShimmer();
        super.onDestroy();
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
        // Invalidate immediately, including during the debounce and after clearing.
        searchGeneration++;
        adapter.setItems(null);
        rvResults.setVisibility(View.GONE);
        tvMessage.setVisibility(View.GONE);
        if (searchRunnable != null) {
            debounceHandler.removeCallbacks(searchRunnable);
        }
        if (query.isEmpty()) {
            adapter.setItems(null);
            setSearchLoading(false);
            tvMessage.setVisibility(View.VISIBLE);
            tvMessage.setText(R.string.manga_search_hint_message);
            return;
        }

        searchRunnable = () -> performSearch(query);
        debounceHandler.postDelayed(searchRunnable, DEBOUNCE_MS);
    }

    private void performSearch(String query) {
        if (query.isEmpty()) return;

        if (searchRunnable != null) debounceHandler.removeCallbacks(searchRunnable);
        final int requestId = ++searchGeneration;
        final boolean mayOpenAutomatically = autoOpenPending;

        setSearchLoading(true);
        adapter.setItems(null);
        if (linkedAnimeTitle != null) {
            tvMessage.setText(getString(R.string.anime_manga_searching, linkedAnimeTitle));
            tvMessage.setVisibility(View.VISIBLE);
        } else {
            tvMessage.setVisibility(View.GONE);
        }

        // Prioridad #1: Buscar en ONF Mangas (fuente primaria en español con más capítulos)
        onfMangasRepository.searchManga(query, new com.example.anime.manga.network.OnfMangasRepository.Callback<List<MangaItem>>() {
            @Override
            public void onSuccess(List<MangaItem> onfResults) {
                if (!isCurrentSearch(requestId)) return;
                if (onfResults != null && !onfResults.isEmpty()) {
                    showResults(onfResults, query, requestId, mayOpenAutomatically, false);
                } else {
                    searchLectorMangasLat(query, requestId, mayOpenAutomatically, false);
                }
            }

            @Override
            public void onError(Exception error) {
                if (!isCurrentSearch(requestId)) return;
                searchLectorMangasLat(query, requestId, mayOpenAutomatically, true);
            }
        });
    }

    private void searchLectorMangasLat(String query, int requestId, boolean mayOpenAutomatically, boolean hadError) {
        lectorMangasLatRepository.searchManga(query, new com.example.anime.manga.network.LectorMangasLatRepository.Callback<List<MangaItem>>() {
            @Override
            public void onSuccess(List<MangaItem> latResults) {
                if (!isCurrentSearch(requestId)) return;
                if (latResults != null && !latResults.isEmpty()) {
                    showResults(latResults, query, requestId, mayOpenAutomatically, false);
                } else {
                    searchLectorTmo(query, requestId, mayOpenAutomatically, hadError);
                }
            }

            @Override
            public void onError(Exception error) {
                if (!isCurrentSearch(requestId)) return;
                searchLectorTmo(query, requestId, mayOpenAutomatically, true);
            }
        });
    }

    private void searchLectorTmo(String query, int requestId, boolean mayOpenAutomatically, boolean hadError) {
        lectorTmoRepository.searchManga(query, new com.example.anime.manga.network.LectorTmoRepository.Callback<List<MangaItem>>() {
            @Override
            public void onSuccess(List<MangaItem> tmoResults) {
                if (!isCurrentSearch(requestId)) return;
                if (tmoResults != null && !tmoResults.isEmpty()) {
                    showResults(tmoResults, query, requestId, mayOpenAutomatically, false);
                } else {
                    searchMangaDexFallback(query, requestId, mayOpenAutomatically, hadError);
                }
            }

            @Override
            public void onError(Exception error) {
                if (!isCurrentSearch(requestId)) return;
                searchMangaDexFallback(query, requestId, mayOpenAutomatically, true);
            }
        });
    }

    private void searchMangaDexFallback(String query, int requestId, boolean mayOpenAutomatically, boolean hadError) {
        repository.searchManga(query, 30, 0, new MangaDexRepository.Callback<List<MangaItem>>() {
            @Override
            public void onSuccess(List<MangaItem> result) {
                showResults(result, query, requestId, mayOpenAutomatically, hadError);
            }

            @Override
            public void onError(Exception error) {
                showResults(null, query, requestId, mayOpenAutomatically, true);
            }
        });
    }

    private boolean isCurrentSearch(int requestId) {
        return requestId == searchGeneration && !isFinishing() && !isDestroyed() && !openingDetail;
    }

    private void showResults(List<MangaItem> result, String query, int requestId,
                             boolean mayOpenAutomatically, boolean hadError) {
        if (!isCurrentSearch(requestId)) return;
        setSearchLoading(false);
        autoOpenPending = false;
        MangaItem match = mayOpenAutomatically
                ? AnimeMangaMatcher.findUnambiguousMatch(linkedAnimeTitle, result) : null;
        if (match != null) {
            // A network response must never launch a screen while the app is in the background.
            if (resumed) onMangaClick(match);
            else pendingAutoMatch = match;
            return;
        }
        adapter.setItems(result);
        if (result == null || result.isEmpty()) {
            tvMessage.setVisibility(View.VISIBLE);
            if (hadError) {
                tvMessage.setText(R.string.manga_search_connection_error);
            } else if (linkedAnimeTitle != null) {
                tvMessage.setText(R.string.anime_manga_not_found);
            } else {
                tvMessage.setText(getString(R.string.manga_search_empty, query));
            }
        } else if (linkedAnimeTitle != null) {
            tvMessage.setVisibility(View.VISIBLE);
            tvMessage.setText(getString(R.string.anime_manga_choose, linkedAnimeTitle));
        } else {
            tvMessage.setVisibility(View.GONE);
        }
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
        if (openingDetail || isFinishing() || item == null || item.getId() == null
                || item.getId().trim().isEmpty()) return;
        openingDetail = true;
        autoOpenPending = false;
        searchGeneration++;
        debounceHandler.removeCallbacksAndMessages(null);
        if (linkedAnimeTitle != null) new AnimeMangaLinkStore(this).save(linkedAnimeTitle, item);
        hideKeyboard();
        startActivity(AnimeMangaNavigator.detailIntent(this, item));
        // Back from a linked manga returns directly to the anime.
        if (linkedAnimeTitle != null) finish();
    }
}
