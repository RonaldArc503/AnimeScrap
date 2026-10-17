package com.example.anime.player;

import android.content.Context;
import android.content.res.Configuration;
import android.view.View;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.anime.R;
import com.example.anime.adapters.ServerAdapter;
import com.example.anime.models.Server;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;

import java.util.List;

/**
 * Inicializador y vinculador de interfaz desacoplado (Fase 31):
 * - Vinculación e inflación estructurada de vistas (Views holder).
 * - Configuración de Toolbar con navegación hacia atrás.
 * - Configuración del RecyclerView horizontal de servidores y su ServerAdapter.
 * - Configuración de controles personalizados de reproducción y binding de listeners.
 * - Configuración del detector de gestos táctiles del reproductor (EpisodePlayerGestureController).
 * - Reajuste dinámico de dimensiones de controles según la orientación de la pantalla.
 */
public class EpisodeUiInitializer {

    public static class Views {
        public MaterialToolbar toolbar;
        public MaterialButton btnPrevEpisode;
        public MaterialButton btnNextEpisode;
        public FrameLayout playerContainer;
        public androidx.media3.ui.PlayerView exoPlayerView;
        public WebView webViewPlayer;
        public LinearLayout loadingOverlay;
        public ProgressBar progressPlayer;
        public TextView tvLoadingStatus;
        public ImageView btnFullscreen;
        public ScrollView scrollContent;
        public ImageView ivThumbnail;
        public TextView tvTitle;
        public TextView tvEpisode;
        public TextView tvSubtitle;
        public TextView tvCurrentServer;
        public TextView tvServersLabel;
        public TextView tvLatinoBadgeEpisode;
        public ProgressBar progressBar;
        public RecyclerView rvServers;
        public View customControlsContainer;
        public View playerTouchOverlay;
        public ImageButton btnPlayerBack;
        public ImageButton btnPlayerPrevEpisode;
        public ImageButton btnPlayerNextEpisode;
        public ImageButton btnPlayPause;
        public ImageButton btnSkipOpening;
        public ImageButton btnRewind;
        public ImageButton btnForward;
        public TextView tvCurrentTime;
        public TextView tvTotalTime;
        public SeekBar seekBar;
        public ImageView ivSeekFeedbackLeft;
        public ImageView ivSeekFeedbackRight;
    }

    public interface UiListeners {
        void onPlayerBackClicked();
        void onPlayerPrevEpisodeClicked();
        void onPlayerNextEpisodeClicked();
        void onToggleFullscreenClicked();
        void onAnimeDetailClicked();
    }

    public interface CustomControlsCallbacks {
        void onPlayPauseClicked();
        void onRewindClicked();
        void onForwardClicked();
        void onSkipOpeningClicked();
        void onLanguageSheetRequested();
        void onSeekToPosition(long positionMs);
        void onSeekTrackingStarted();
        void onSeekTrackingStopped();
        void onSeekProgressChanged(int progress, boolean fromUser);
        long getVideoDurationMs();
        String formatTime(long millis);
        void syncNextEpisodeUi();
        void hidePlayerControlsImmediate();
    }

    public interface GestureCallbacks {
        void onSingleTapToggleControls();
        void onSingleTapHideControlsImmediate();
        boolean areControlsVisible();
        void onDoubleTapSeek(long millis, boolean forward);
        void onDoubleTapTogglePlayPause();
    }

    @NonNull
    public static Views bindViews(@NonNull AppCompatActivity activity, @NonNull UiListeners listeners) {
        Views views = new Views();

        views.toolbar = activity.findViewById(R.id.toolbar);
        views.btnPrevEpisode = activity.findViewById(R.id.btnPrevEpisode);
        views.btnNextEpisode = activity.findViewById(R.id.btnNextEpisode);
        views.playerContainer = activity.findViewById(R.id.playerContainer);
        views.exoPlayerView = activity.findViewById(R.id.exoPlayerView);
        views.webViewPlayer = activity.findViewById(R.id.webViewPlayer);
        views.loadingOverlay = activity.findViewById(R.id.loadingOverlay);
        views.progressPlayer = activity.findViewById(R.id.progressPlayer);
        views.tvLoadingStatus = activity.findViewById(R.id.tvLoadingStatus);
        views.btnFullscreen = activity.findViewById(R.id.btnFullscreen);
        views.scrollContent = activity.findViewById(R.id.scrollContent);
        views.ivThumbnail = activity.findViewById(R.id.ivThumbnail);
        views.tvTitle = activity.findViewById(R.id.tvTitle);
        views.tvEpisode = activity.findViewById(R.id.tvEpisode);
        views.tvSubtitle = activity.findViewById(R.id.tvSubtitle);
        views.tvCurrentServer = activity.findViewById(R.id.tvCurrentServer);
        views.tvServersLabel = activity.findViewById(R.id.tvServersLabel);
        views.tvLatinoBadgeEpisode = activity.findViewById(R.id.tvLatinoBadgeEpisode);
        views.progressBar = activity.findViewById(R.id.progressBar);
        views.rvServers = activity.findViewById(R.id.rvServers);

        views.ivSeekFeedbackLeft = activity.findViewById(R.id.ivSeekFeedbackLeft);
        views.ivSeekFeedbackRight = activity.findViewById(R.id.ivSeekFeedbackRight);
        views.playerTouchOverlay = activity.findViewById(R.id.playerTouchOverlay);
        views.customControlsContainer = activity.findViewById(R.id.customControlsContainer);

        views.btnPlayPause = activity.findViewById(R.id.btnPlayPause);
        views.btnPlayerBack = activity.findViewById(R.id.btnPlayerBack);
        views.btnPlayerPrevEpisode = activity.findViewById(R.id.btnPlayerPrevEpisode);
        views.btnPlayerNextEpisode = activity.findViewById(R.id.btnPlayerNextEpisode);
        views.btnSkipOpening = activity.findViewById(R.id.btnSkipOpening);
        views.btnRewind = activity.findViewById(R.id.btnRewind);
        views.btnForward = activity.findViewById(R.id.btnForward);
        views.tvCurrentTime = activity.findViewById(R.id.tvCurrentTime);
        views.tvTotalTime = activity.findViewById(R.id.tvTotalTime);
        views.seekBar = activity.findViewById(R.id.seekBar);

        if (views.loadingOverlay != null) {
            views.loadingOverlay.setVisibility(View.GONE);
        }

        // Configuración de listeners de navegación directa
        if (views.btnPlayerBack != null) {
            views.btnPlayerBack.setOnClickListener(v -> listeners.onPlayerBackClicked());
        }
        if (views.btnPlayerPrevEpisode != null) {
            views.btnPlayerPrevEpisode.setOnClickListener(v -> listeners.onPlayerPrevEpisodeClicked());
        }
        if (views.btnPlayerNextEpisode != null) {
            views.btnPlayerNextEpisode.setOnClickListener(v -> listeners.onPlayerNextEpisodeClicked());
        }

        // Controles de pantalla
        if (views.btnFullscreen != null) {
            views.btnFullscreen.setOnClickListener(v -> listeners.onToggleFullscreenClicked());
        }

        // Accesos directos a detalle de anime
        if (views.ivThumbnail != null) {
            views.ivThumbnail.setClickable(true);
            views.ivThumbnail.setOnClickListener(v -> listeners.onAnimeDetailClicked());
        }
        if (views.tvTitle != null) {
            views.tvTitle.setClickable(true);
            views.tvTitle.setOnClickListener(v -> listeners.onAnimeDetailClicked());
        }

        return views;
    }

    public static void setupToolbar(@NonNull AppCompatActivity activity, @Nullable MaterialToolbar toolbar) {
        if (toolbar == null) {
            toolbar = activity.findViewById(R.id.toolbar);
        }
        if (toolbar != null) {
            activity.setSupportActionBar(toolbar);
            if (activity.getSupportActionBar() != null) {
                activity.getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            }
            toolbar.setNavigationOnClickListener(v -> activity.getOnBackPressedDispatcher().onBackPressed());
        }
    }

    @NonNull
    public static ServerAdapter setupServerRecyclerView(
            @NonNull Context context,
            @NonNull RecyclerView rvServers,
            @NonNull List<Server> serverList,
            @NonNull ServerAdapter.OnServerClickListener listener) {
        ServerAdapter serverAdapter = new ServerAdapter(context, serverList, listener);
        rvServers.setLayoutManager(new LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false));
        rvServers.setAdapter(serverAdapter);
        return serverAdapter;
    }

    public static void setupCustomControls(
            @NonNull AppCompatActivity activity,
            @NonNull Views views,
            @Nullable EpisodePlaybackActionCoordinator playbackActionCoordinator,
            @NonNull CustomControlsCallbacks callbacks) {

        if (views.customControlsContainer == null) {
            views.customControlsContainer = activity.findViewById(R.id.customControlsContainer);
        }

        if (views.customControlsContainer != null) {
            if (playbackActionCoordinator != null) {
                playbackActionCoordinator.bindViews(
                        views.customControlsContainer,
                        views.playerContainer,
                        views.btnPlayerBack,
                        views.btnPlayerPrevEpisode,
                        views.btnPlayerNextEpisode
                );
            }

            views.btnPlayPause = activity.findViewById(R.id.btnPlayPause);
            views.btnSkipOpening = activity.findViewById(R.id.btnSkipOpening);
            views.btnRewind = activity.findViewById(R.id.btnRewind);
            views.btnForward = activity.findViewById(R.id.btnForward);
            views.tvCurrentTime = activity.findViewById(R.id.tvCurrentTime);
            views.tvTotalTime = activity.findViewById(R.id.tvTotalTime);
            views.seekBar = activity.findViewById(R.id.seekBar);

            adjustControlSizesForOrientation(activity, views);

            if (views.btnPlayerBack != null) {
                views.btnPlayerBack.setVisibility(View.VISIBLE);
            }

            callbacks.syncNextEpisodeUi();

            ImageButton btnSettings = activity.findViewById(R.id.btnSettings);
            ImageButton btnLanguage = activity.findViewById(R.id.btnLanguage);

            EpisodeControlsBinder.bindPlaybackControls(
                    views.btnPlayPause,
                    views.btnRewind,
                    views.btnForward,
                    views.btnSkipOpening,
                    btnSettings,
                    btnLanguage,
                    views.seekBar,
                    views.tvCurrentTime,
                    new EpisodeControlsBinder.ControlCallbacks() {
                        @Override public void onPlayPauseClicked() { callbacks.onPlayPauseClicked(); }
                        @Override public void onRewindClicked() { callbacks.onRewindClicked(); }
                        @Override public void onForwardClicked() { callbacks.onForwardClicked(); }
                        @Override public void onSkipOpeningClicked() { callbacks.onSkipOpeningClicked(); }
                        @Override public void onLanguageSheetRequested() { callbacks.onLanguageSheetRequested(); }
                        @Override public void onSeekToPosition(long positionMs) { callbacks.onSeekToPosition(positionMs); }
                        @Override public void onSeekTrackingStarted() { callbacks.onSeekTrackingStarted(); }
                        @Override public void onSeekTrackingStopped() { callbacks.onSeekTrackingStopped(); }
                        @Override public void onSeekProgressChanged(int progress, boolean fromUser) { callbacks.onSeekProgressChanged(progress, fromUser); }
                        @Override public long getVideoDurationMs() { return callbacks.getVideoDurationMs(); }
                        @Override public String formatTime(long millis) { return callbacks.formatTime(millis); }
                    }
            );

            callbacks.hidePlayerControlsImmediate();
        }
    }

    public static void adjustControlSizesForOrientation(@NonNull Context context, @NonNull Views views) {
        boolean isLandscape = context.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        float density = context.getResources().getDisplayMetrics().density;
        EpisodeControlsBinder.adjustControlSizesForOrientation(
                isLandscape,
                density,
                views.btnSkipOpening,
                views.btnRewind,
                views.btnPlayPause,
                views.btnForward,
                views.tvCurrentTime,
                views.tvTotalTime
        );
    }

    @NonNull
    public static EpisodePlayerGestureController setupGestureDetector(
            @NonNull Views views,
            @Nullable EpisodePlaybackActionCoordinator playbackActionCoordinator,
            @NonNull GestureCallbacks callbacks) {

        EpisodePlayerGestureController gestureController = new EpisodePlayerGestureController(
                views.playerContainer,
                views.playerTouchOverlay,
                views.customControlsContainer,
                views.ivSeekFeedbackLeft,
                views.ivSeekFeedbackRight,
                new EpisodePlayerGestureController.GestureListener() {
                    @Override public void onSingleTapToggleControls() { callbacks.onSingleTapToggleControls(); }
                    @Override public void onSingleTapHideControlsImmediate() { callbacks.onSingleTapHideControlsImmediate(); }
                    @Override public boolean areControlsVisible() { return callbacks.areControlsVisible(); }
                    @Override public void onDoubleTapSeek(long millis, boolean forward) { callbacks.onDoubleTapSeek(millis, forward); }
                    @Override public void onDoubleTapTogglePlayPause() { callbacks.onDoubleTapTogglePlayPause(); }
                }
        );
        gestureController.setupTouchListeners();
        return gestureController;
    }
}
