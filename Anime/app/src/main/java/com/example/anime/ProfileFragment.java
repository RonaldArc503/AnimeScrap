package com.example.anime;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.anime.activities.LoginActivity;
import com.example.anime.adapters.AnimeAdapter;
import com.example.anime.adapters.FavoritesAdapter;
import com.example.anime.adapters.WatchedHistoryAdapter;
import com.example.anime.auth.FirebaseAuthService;
import com.example.anime.data.local.LocalPersistenceManager;
import com.example.anime.data.local.entity.FavoriteAnimeEntity;
import com.example.anime.data.local.entity.WatchHistoryEntity;
import com.example.anime.data.local.entity.WatchedEpisodeEntity;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.User;
import com.example.anime.repository.CacheRepository;
import com.example.anime.ui.settings.SettingsActivity;
import com.example.anime.utils.UnifiedCacheManager;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.auth.FirebaseUser;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Perfil del usuario: estadísticas, favoritos, historial y autenticación.
 */
public class ProfileFragment extends Fragment implements FavoritesAdapter.OnFavoriteActionListener {

    private static final int SECTION_HISTORIAL = 0;
    private static final int SECTION_FAVORITOS = 1;
    private static final int SECTION_TERMINADOS = 2;

    // ─── Authentication ───
    private FirebaseAuthService authService;

    // ─── Login Section Views ───
    private LinearLayout loginSection;
    private LinearLayout userProfileSection;
    private LinearLayout profileContentSection;
    private Button btnLoginSignup;
    private ImageButton btnLogout;
    private TextView tvUserEmail;
    private TextView tvUserName;
    private TextView tvAvatarInitial;

    // ─── UI ───
    private TextView tvStatFavorites, tvStatWatched, tvStatFinished, tvClearHistory;
    private RecyclerView rvFavorites, rvHistoryProfile, rvFinished;
    private View emptyFavorites, emptyHistory, emptyFinished;
    private View statCardHistorial, statCardFavoritos, statCardTerminados;
    private LinearLayout sectionHistorial, sectionFavoritos, sectionTerminados;
    private int activeSection = SECTION_HISTORIAL;

    // ─── Datos ───
    private final List<AnimeItem> favoritesList = new ArrayList<>();
    private final List<WatchedHistoryManager.WatchedEntry> watchedHistoryList = new ArrayList<>();
    private final List<AnimeItem> finishedList  = new ArrayList<>();
    private FavoritesAdapter favoritesAdapter;
    private WatchedHistoryAdapter watchedHistoryAdapter;
    private AnimeAdapter finishedAdapter;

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

        authService = FirebaseAuthService.getInstance(requireContext());

        // ── Ajuste de margen superior seguro (Status Bar / Recorte de cámara) ──
        View layoutProfileHeader = view.findViewById(R.id.layoutProfileHeader);
        if (layoutProfileHeader != null) {
            final int basePaddingTop = layoutProfileHeader.getPaddingTop();
            final int basePaddingStart = layoutProfileHeader.getPaddingStart();
            final int basePaddingEnd = layoutProfileHeader.getPaddingEnd();
            final int basePaddingBottom = layoutProfileHeader.getPaddingBottom();

            ViewCompat.setOnApplyWindowInsetsListener(layoutProfileHeader, (v, windowInsets) -> {
                Insets topInsets = windowInsets.getInsets(
                        WindowInsetsCompat.Type.statusBars() | WindowInsetsCompat.Type.displayCutout()
                );
                v.setPaddingRelative(
                        basePaddingStart,
                        basePaddingTop + topInsets.top,
                        basePaddingEnd,
                        basePaddingBottom
                );
                return windowInsets;
            });
            ViewCompat.requestApplyInsets(layoutProfileHeader);
        }

        // Bind login section views
        loginSection = view.findViewById(R.id.loginSection);
        userProfileSection = view.findViewById(R.id.userProfileSection);
        profileContentSection = view.findViewById(R.id.profileContentSection);
        btnLoginSignup = view.findViewById(R.id.btnLoginSignup);
        btnLogout = view.findViewById(R.id.btnLogout);
        tvUserEmail = view.findViewById(R.id.tvUserEmail);
        tvUserName = view.findViewById(R.id.tvUserName);
        tvAvatarInitial = view.findViewById(R.id.tvAvatarInitial);

        // Bind other views
        tvStatFavorites  = view.findViewById(R.id.tvStatFavorites);
        tvStatWatched    = view.findViewById(R.id.tvStatWatched);
        tvStatFinished   = view.findViewById(R.id.tvStatFinished);
        tvClearHistory   = view.findViewById(R.id.tvClearHistory);
        rvFavorites      = view.findViewById(R.id.rvFavorites);
        rvHistoryProfile = view.findViewById(R.id.rvHistoryProfile);
        rvFinished       = view.findViewById(R.id.rvFinished);
        emptyFavorites   = view.findViewById(R.id.emptyFavorites);
        emptyHistory     = view.findViewById(R.id.emptyHistory);
        emptyFinished    = view.findViewById(R.id.emptyFinished);

        statCardHistorial  = view.findViewById(R.id.statCardHistorial);
        statCardFavoritos  = view.findViewById(R.id.statCardFavoritos);
        statCardTerminados = view.findViewById(R.id.statCardTerminados);
        sectionHistorial   = view.findViewById(R.id.sectionHistorial);
        sectionFavoritos   = view.findViewById(R.id.sectionFavoritos);
        sectionTerminados  = view.findViewById(R.id.sectionTerminados);

        // ─── Setup Login Listeners ───
        btnLoginSignup.setOnClickListener(v -> navigateToLogin());
        if (btnLogout != null) {
            btnLogout.setOnClickListener(v -> handleLogout());
        }
        
        // ─── Settings Button ───
        ImageButton btnSettingsProfile = view.findViewById(R.id.btnSettingsProfile);
        btnSettingsProfile.setOnClickListener(v -> navigateToSettings());

        if (statCardHistorial != null) {
            statCardHistorial.setOnClickListener(v -> setActiveSection(SECTION_HISTORIAL));
        }
        if (statCardFavoritos != null) {
            statCardFavoritos.setOnClickListener(v -> setActiveSection(SECTION_FAVORITOS));
        }
        if (statCardTerminados != null) {
            statCardTerminados.setOnClickListener(v -> setActiveSection(SECTION_TERMINADOS));
        }

        // ─── Favorites RecyclerView (grid 2 columnas) ───
        favoritesAdapter = new FavoritesAdapter(requireContext(), favoritesList, this);
        rvFavorites.setLayoutManager(new GridLayoutManager(requireContext(), 2));
        rvFavorites.setAdapter(favoritesAdapter);
        rvFavorites.setHasFixedSize(false);
        rvFavorites.setItemAnimator(null);

        // ─── Historial de vistos (grilla 2 columnas estilo Crunchyroll) ───
        watchedHistoryAdapter = new WatchedHistoryAdapter(requireContext(), watchedHistoryList);
        watchedHistoryAdapter.setOnHistoryActionListener(new WatchedHistoryAdapter.OnHistoryActionListener() {
            @Override
            public void onItemClick(WatchedHistoryManager.WatchedEntry entry) {
                watchedHistoryAdapter.openEpisode(entry);
            }

            @Override
            public void onRemove(WatchedHistoryManager.WatchedEntry entry, int position) {
                if (position >= 0 && position < watchedHistoryList.size()) {
                    WatchedHistoryManager.removeWatchedEpisode(requireContext(), entry.detailUrl, entry.title);
                    watchedHistoryList.remove(position);
                    watchedHistoryAdapter.notifyItemRemoved(position);
                    tvStatWatched.setText(String.valueOf(watchedHistoryList.size()));
                    if (watchedHistoryList.isEmpty()) {
                        emptyHistory.setVisibility(View.VISIBLE);
                        rvHistoryProfile.setVisibility(View.GONE);
                    }
                    android.widget.Toast.makeText(requireContext(), "Episodio quitado del historial", android.widget.Toast.LENGTH_SHORT).show();
                }
            }
        });
        rvHistoryProfile.setLayoutManager(new GridLayoutManager(requireContext(), 2));
        rvHistoryProfile.setAdapter(watchedHistoryAdapter);
        rvHistoryProfile.setHasFixedSize(false);
        rvHistoryProfile.setItemAnimator(null);

        // ─── Finished RecyclerView (grid 2 columnas) ───
        finishedAdapter = new AnimeAdapter(requireContext(), finishedList, item -> {
            Intent intent = new Intent(requireContext(), AnimeDetailActivity.class);
            intent.putExtra("detailUrl", item.getDetailUrl());
            intent.putExtra("animeItem", item);
            if (item.getFuente() != null) intent.putExtra("fuente", item.getFuente());
            startActivity(intent);
        });
        rvFinished.setLayoutManager(new GridLayoutManager(requireContext(), 2));
        rvFinished.setAdapter(finishedAdapter);
        rvFinished.setHasFixedSize(false);
        rvFinished.setItemAnimator(null);

        // Limpiar historial
        tvClearHistory.setOnClickListener(v -> clearHistory());
        LocalPersistenceManager.getInstance(requireContext()).getWatchHistoryLive().observe(getViewLifecycleOwner(), history -> {
            if (isAdded() && getView() != null && authService.isLoggedIn()) loadData();
        });
        LocalPersistenceManager.getInstance(requireContext()).getWatchedEpisodesLive().observe(getViewLifecycleOwner(), episodes -> {
            if (isAdded() && getView() != null && authService.isLoggedIn()) loadData();
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        updateAuthenticationUI();
        if (authService.isLoggedIn()) {
            loadData();
            setActiveSection(activeSection);
        } else {
            resetProfileDataViews();
        }
    }

    @Override public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && isAdded() && getView() != null && authService.isLoggedIn()) loadData();
    }

    /**
     * Update UI based on authentication state
     */
    private void updateAuthenticationUI() {
        FirebaseUser firebaseUser = authService.getCurrentUser();
        if (firebaseUser != null) {
            showLoggedInState();
            bindUserFallback(firebaseUser);

            User cachedUser = authService.getCachedUserProfile(firebaseUser.getUid());
            if (cachedUser != null) {
                bindUserData(cachedUser.displayName, cachedUser.email);
            }

            if (!authService.isUserProfileCacheFresh(firebaseUser.getUid(), FirebaseAuthService.USER_PROFILE_CACHE_TTL_MS)) {
                // Load user data from Firebase only when local cache is stale.
                authService.loadUserFromDatabase(firebaseUser.getUid(), new FirebaseAuthService.OnAuthCompleteListener() {
                    @Override
                    public void onSuccess(User user) {
                        if (!isAdded()) return;
                        if (user != null) {
                            bindUserData(user.displayName, user.email);
                        }
                    }

                    @Override
                    public void onError(String error) {
                        if (!isAdded() || cachedUser != null) return;
                        Toast.makeText(requireContext(), "No se pudo actualizar el perfil", Toast.LENGTH_SHORT).show();
                    }
                });
            }
        } else {
            showLoggedOutState();
        }
    }

    private void showLoggedInState() {
        loginSection.setVisibility(View.GONE);
        userProfileSection.setVisibility(View.VISIBLE);
        profileContentSection.setVisibility(View.VISIBLE);
        setActiveSection(activeSection);
    }

    private void showLoggedOutState() {
        activeSection = SECTION_HISTORIAL;
        loginSection.setVisibility(View.VISIBLE);
        userProfileSection.setVisibility(View.GONE);
        profileContentSection.setVisibility(View.GONE);
    }

    private void bindUserFallback(FirebaseUser firebaseUser) {
        String fallbackName = firebaseUser.getDisplayName();
        if (fallbackName == null || fallbackName.trim().isEmpty()) {
            fallbackName = "Usuario";
        }
        String fallbackEmail = firebaseUser.getEmail() != null ? firebaseUser.getEmail() : "";
        bindUserData(fallbackName, fallbackEmail);
    }

    private void bindUserData(String name, String email) {
        String safeName = (name == null || name.trim().isEmpty()) ? "Usuario" : name.trim();
        String safeEmail = (email == null) ? "" : email.trim();

        tvUserName.setText(safeName);
        tvUserEmail.setText(safeEmail);

        if (tvAvatarInitial != null) {
            tvAvatarInitial.setText(safeName.substring(0, 1).toUpperCase());
        }
    }

    private void navigateToLogin() {
        Intent intent = new Intent(requireActivity(), LoginActivity.class);
        startActivity(intent);
    }

    private void navigateToSettings() {
        Intent intent = new Intent(requireActivity(), SettingsActivity.class);
        startActivity(intent);
    }

    private void handleLogout() {
        if (!isAdded()) return;
        final Context appContext = requireContext().getApplicationContext();
        final androidx.fragment.app.FragmentActivity hostActivity = getActivity();

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Cerrar sesion")
                .setMessage("Se cerrara tu sesion en este dispositivo.\n\nPuedes volver a entrar cuando quieras.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Cerrar sesion", (dialog, which) -> {
                    authService.logout();
                    showLoggedOutState();
                    resetProfileDataViews();

                    AnimeApp.APP_IO.execute(() -> {
                        // 1. Room: user data tables
                        LocalPersistenceManager.getInstance(appContext).clearAllUserData();

                        // 2. Room: network cache tables
                        CacheRepository.getInstance(appContext).clearAllCache();

                        // 3. SharedPreferences: all user-specific prefs
                        String[] prefNames = {
                            "anime_favorites", "anime_completed", "watched_episodes",
                            "watched_history", "watch_history", "continue_watching_new_episodes",
                            "video_progress", "episode_progress", "episode_position",
                            "watch_progress", "pending_next_episodes", "local_json_cache",
                            "anime_settings"
                        };
                        for (String name : prefNames) {
                            appContext.getSharedPreferences(name, Context.MODE_PRIVATE)
                                .edit().clear().apply();
                        }

                        // 4. In-memory cache
                        try {
                            UnifiedCacheManager.getInstance(appContext).clearAllMemoryCache();
                        } catch (Exception ignored) {}

                        new Handler(Looper.getMainLooper()).post(() -> {
                            Toast.makeText(appContext, "Sesion cerrada", Toast.LENGTH_SHORT).show();
                            Intent intent = new Intent(appContext, LoginActivity.class);
                            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                            appContext.startActivity(intent);
                            if (hostActivity != null && !hostActivity.isFinishing()) {
                                hostActivity.finish();
                            }
                        });
                    });
                })
                .show();
    }

    /** Carga favoritos e historial y actualiza la UI. */
    private void loadData() {
        if (!isAdded()) return;
        Context context = requireContext().getApplicationContext();
        LocalPersistenceManager.getInstance(context).executeAsync(() -> {
            LocalPersistenceManager persistence = LocalPersistenceManager.getInstance(context);
            List<FavoriteAnimeEntity> roomFavorites = persistence.getFavorites();
            List<WatchHistoryEntity> roomHistory = persistence.getWatchHistory();
            List<WatchedEpisodeEntity> roomWatchedEpisodes = persistence.getWatchedEpisodes();
            List<WatchedHistoryManager.WatchedEntry> spHistory = WatchedHistoryManager.getWatchedHistory(context);
            List<AnimeItem> completed = CompletedManager.getCompleted(context);
            if (getActivity() == null) return;
            getActivity().runOnUiThread(() -> applyRoomUserData(roomFavorites, roomHistory, roomWatchedEpisodes, spHistory, completed));
        });
    }

    /** Applies Room data after its background query; no database work happens on UI. */
    private void applyRoomUserData(List<FavoriteAnimeEntity> roomFavorites,
                                   List<WatchHistoryEntity> roomHistory,
                                   List<WatchedEpisodeEntity> roomWatchedEpisodes,
                                   List<WatchedHistoryManager.WatchedEntry> spHistory,
                                   List<AnimeItem> completed) {
        if (!isAdded() || getView() == null || !authService.isLoggedIn()) return;
        favoritesList.clear();
        if (roomFavorites != null) {
            for (FavoriteAnimeEntity entry : roomFavorites) {
                if (entry == null) continue;
                AnimeItem item = new AnimeItem(entry.getTitulo(), entry.getEpisodio(),
                        entry.getImagenUrl(), entry.getDetailUrl(), 0);
                item.setSinopsis(entry.getSinopsis());
                item.setAnime(true);
                boolean exists = false;
                for (AnimeItem f : favoritesList) {
                    if (com.example.anime.utils.CanonicalAnimeUtil.isSameAnime(
                            f.getTitulo(), f.getDetailUrl(), item.getTitulo(), item.getDetailUrl())) {
                        exists = true;
                        break;
                    }
                }
                if (!exists) {
                    favoritesList.add(item);
                }
            }
        }
        favoritesAdapter.notifyDataSetChanged();
        tvStatFavorites.setText(String.valueOf(favoritesList.size()));
        emptyFavorites.setVisibility(favoritesList.isEmpty() ? View.VISIBLE : View.GONE);
        rvFavorites.setVisibility(favoritesList.isEmpty() ? View.GONE : View.VISIBLE);

        watchedHistoryList.clear();
        Map<String, WatchedHistoryManager.WatchedEntry> entryMap = new LinkedHashMap<>();

        // 1. SharedPreferences history (usually has complete UI fields like title, episode, thumbnail)
        if (spHistory != null) {
            for (WatchedHistoryManager.WatchedEntry entry : spHistory) {
                if (entry == null || entry.detailUrl == null) continue;
                String clean = WatchedManager.cleanUrl(entry.detailUrl);
                if (!clean.isEmpty()) {
                    entryMap.put(clean, entry);
                }
            }
        }

        // 2. Room lookup for anime metadata fallback
        Map<String, WatchHistoryEntity> animeMeta = new HashMap<>();
        if (roomHistory != null) {
            for (WatchHistoryEntity h : roomHistory) {
                if (h != null) {
                    if (h.getAnimeId() != null) animeMeta.put(h.getAnimeId(), h);
                    if (h.getDetailUrl() != null) animeMeta.put(WatchedManager.cleanUrl(h.getDetailUrl()), h);
                }
            }
        }

        // 3. Room watched episodes (synced from Firestore)
        if (roomWatchedEpisodes != null) {
            for (WatchedEpisodeEntity ep : roomWatchedEpisodes) {
                if (ep == null || ep.getEpisodeUrl() == null) continue;
                String clean = WatchedManager.cleanUrl(ep.getEpisodeUrl());
                if (clean.isEmpty()) continue;

                WatchedHistoryManager.WatchedEntry existing = entryMap.get(clean);
                String title = ep.getAnimeTitle() != null && !ep.getAnimeTitle().trim().isEmpty()
                        ? ep.getAnimeTitle()
                        : (existing != null && existing.title != null ? existing.title : "");
                String image = ep.getImageUrl() != null && !ep.getImageUrl().trim().isEmpty()
                        ? ep.getImageUrl()
                        : (existing != null && existing.imageUrl != null ? existing.imageUrl : "");
                String fuente = existing != null && existing.fuente != null ? existing.fuente : "";

                if ((title.isEmpty() || image.isEmpty()) && ep.getAnimeDetailUrl() != null) {
                    WatchHistoryEntity meta = animeMeta.get(WatchedManager.cleanUrl(ep.getAnimeDetailUrl()));
                    if (meta != null) {
                        if (title.isEmpty() && meta.getTitulo() != null) title = meta.getTitulo();
                        if (image.isEmpty() && meta.getImagenUrl() != null) image = meta.getImagenUrl();
                        if (fuente.isEmpty() && meta.getFuente() != null) fuente = meta.getFuente();
                    }
                }
                if (fuente.isEmpty()) {
                    fuente = (clean != null && clean.contains("animeav1.com")) ? "AnimeOnlineNinja" : "JKAnime";
                }

                int epNum = ep.getEpisodeNumber() > 0 ? ep.getEpisodeNumber() : WatchedManager.extractEpisodeNumber(clean);
                String epLabel = epNum > 0 ? "Episodio " + epNum : (existing != null ? existing.episode : "Episodio");
                long watchedAt = ep.getWatchedAt() > 0 ? ep.getWatchedAt()
                        : (existing != null && existing.watchedAt > 0 ? existing.watchedAt : System.currentTimeMillis());
                long progressMs = ep.getProgressMs() > 0 ? ep.getProgressMs()
                        : (existing != null ? existing.progressMs : ContinueWatchingManager.getSavedProgressMs(requireContext(), clean));

                entryMap.put(clean, new WatchedHistoryManager.WatchedEntry(
                        title, epLabel, image, clean, fuente, progressMs, watchedAt
                ));
            }
        }

        // 4. Any roomHistory anime with lastEpisodeUrl not yet in entryMap
        if (roomHistory != null) {
            for (WatchHistoryEntity h : roomHistory) {
                if (h == null) continue;
                String epUrl = h.getLastEpisodeUrl() != null && !h.getLastEpisodeUrl().trim().isEmpty()
                        ? h.getLastEpisodeUrl() : h.getDetailUrl();
                if (epUrl == null) continue;
                String clean = WatchedManager.cleanUrl(epUrl);
                if (!clean.isEmpty() && !entryMap.containsKey(clean)) {
                    int epNum = h.getEpisodeNumber() > 0 ? h.getEpisodeNumber() : WatchedManager.extractEpisodeNumber(clean);
                    String epLabel = epNum > 0 ? "Episodio " + epNum : "Episodio";
                    entryMap.put(clean, new WatchedHistoryManager.WatchedEntry(
                            h.getTitulo(), epLabel, h.getImagenUrl(), clean, h.getFuente(), h.getProgressMs(), h.getWatchedAt()
                    ));
                }
            }
        }

        watchedHistoryList.addAll(entryMap.values());
        Collections.sort(watchedHistoryList, (a, b) -> Long.compare(b.watchedAt, a.watchedAt));

        watchedHistoryAdapter.notifyDataSetChanged();
        tvStatWatched.setText(String.valueOf(watchedHistoryList.size()));
        emptyHistory.setVisibility(watchedHistoryList.isEmpty() ? View.VISIBLE : View.GONE);
        rvHistoryProfile.setVisibility(watchedHistoryList.isEmpty() ? View.GONE : View.VISIBLE);

        finishedList.clear();
        if (completed != null) {
            finishedList.addAll(completed);
        }
        finishedAdapter.notifyDataSetChanged();
        int finishedCount = finishedList.size();
        tvStatFinished.setText(String.valueOf(finishedCount));
        emptyFinished.setVisibility(finishedCount == 0 ? View.VISIBLE : View.GONE);
        rvFinished.setVisibility(finishedCount == 0 ? View.GONE : View.VISIBLE);
    }

    private void resetProfileDataViews() {
        favoritesList.clear();
        watchedHistoryList.clear();
        finishedList.clear();

        if (favoritesAdapter != null) favoritesAdapter.notifyDataSetChanged();
        if (watchedHistoryAdapter != null) watchedHistoryAdapter.notifyDataSetChanged();
        if (finishedAdapter != null) finishedAdapter.notifyDataSetChanged();

        tvStatFavorites.setText("0");
        tvStatWatched.setText("0");
        tvStatFinished.setText("0");

        emptyFavorites.setVisibility(View.VISIBLE);
        rvFavorites.setVisibility(View.GONE);
        emptyHistory.setVisibility(View.VISIBLE);
        rvHistoryProfile.setVisibility(View.GONE);
        emptyFinished.setVisibility(View.VISIBLE);
        rvFinished.setVisibility(View.GONE);
    }

    /** Limpia el historial de reproducción. */
    private void clearHistory() {
        Context context = requireContext();
        WatchedHistoryManager.clearHistory(context);
        LocalPersistenceManager.getInstance(context.getApplicationContext()).clearWatchHistory();

        watchedHistoryList.clear();
        if (watchedHistoryAdapter != null) watchedHistoryAdapter.notifyDataSetChanged();
        tvStatWatched.setText("0");
        emptyHistory.setVisibility(View.VISIBLE);
        rvHistoryProfile.setVisibility(View.GONE);
        Toast.makeText(context, "Historial limpiado", Toast.LENGTH_SHORT).show();
    }

    // ─── FavoritesAdapter.OnFavoriteActionListener ───

    @Override
    public void onItemClick(AnimeItem item) {
        Intent intent = new Intent(requireContext(), AnimeDetailActivity.class);
        intent.putExtra("detailUrl", item.getDetailUrl());
        intent.putExtra("animeItem", item);
        if (item.getFuente() != null) intent.putExtra("fuente", item.getFuente());
        startActivity(intent);
    }

    @Override
    public void onRemove(AnimeItem item, int position) {
        int favCount = favoritesList.size();
        tvStatFavorites.setText(String.valueOf(favCount));
        if (favCount == 0) {
            emptyFavorites.setVisibility(View.VISIBLE);
            rvFavorites.setVisibility(View.GONE);
        }
        Toast.makeText(requireContext(), "Quitado de favoritos", Toast.LENGTH_SHORT).show();
    }

    private void setActiveSection(int section) {
        activeSection = section;
        if (sectionHistorial != null) {
            sectionHistorial.setVisibility(section == SECTION_HISTORIAL ? View.VISIBLE : View.GONE);
        }
        if (sectionFavoritos != null) {
            sectionFavoritos.setVisibility(section == SECTION_FAVORITOS ? View.VISIBLE : View.GONE);
        }
        if (sectionTerminados != null) {
            sectionTerminados.setVisibility(section == SECTION_TERMINADOS ? View.VISIBLE : View.GONE);
        }
    }

}

