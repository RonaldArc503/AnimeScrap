package com.example.anime.player;

import android.content.Context;
import android.view.View;
import android.webkit.WebView;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.anime.R;
import com.example.anime.adapters.ServerAdapter;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.Server;

import java.util.List;

/**
 * Coordinador desacoplado para la gestión de estados visuales de servidores,
 * actualizaciones en ServerAdapter (selected, active, error), toasts informativos,
 * persistencia del servidor preferido y presentacion de resultados del orquestador.
 * Extraído quirúrgicamente de EpisodeDetailActivity (Fase 27).
 */
public class EpisodeServerUiCoordinator {

    public enum AdditionalJkState { HIDDEN, AVAILABLE, LOADING, ADDED, RETRY }

    public interface Callback {
        @Nullable Context getContext();
        @Nullable ServerAdapter getServerAdapter();
        @Nullable List<Server> getServerList();
        @Nullable AnimeItem getAnimeItem();
        boolean isFullscreenMode();
        void startLoadingAnimation();
        void stopLoadingAnimation();
        void hidePlayerControlsImmediate();
        void startTimeUpdater();
        void maybeAutoEnterFullscreen();
        void scheduleFullscreenReapply();
        void applyWebViewFullscreenStyles(boolean fullscreen);
        void triggerWebVideoFullscreenIfPossible();
        void syncPlayPauseIconFromCurrentPlayer();
        void forceWebAudioUnmuteOnce();
        void postDelayedRevealPlayback(long delayMs);
        long getPlayPauseSyncDelayMs();
    }

    private final Callback callback;
    private final EpisodePlaybackState playbackState;
    private final EpisodeUiInitializer.Views views;
    private final EpisodePlayerScheduler mainHandler;
    private final EpisodePlaybackOrchestrator.Selection selection;
    private final java.util.function.Supplier<EpisodePlaybackOrchestrator> orchestrator;
    private final EpisodeServerTimeoutController timeout;

    public EpisodeServerUiCoordinator(@NonNull Callback callback, @NonNull EpisodeUiInitializer.Views views, EpisodePlaybackState playbackState,
            EpisodePlaybackOrchestrator.Selection selection, java.util.function.Supplier<EpisodePlaybackOrchestrator> orchestrator,
            EpisodeServerTimeoutController timeout) {
        this(callback, views, playbackState, selection, orchestrator, timeout, EpisodePlayerScheduler.mainThread());
    }

    EpisodeServerUiCoordinator(Callback callback, EpisodeUiInitializer.Views views, EpisodePlaybackState playbackState,
            EpisodePlaybackOrchestrator.Selection selection, java.util.function.Supplier<EpisodePlaybackOrchestrator> orchestrator,
            EpisodeServerTimeoutController timeout, EpisodePlayerScheduler scheduler) {
        this.selection = selection;
        this.orchestrator = orchestrator;
        this.timeout = timeout;
        this.mainHandler = scheduler;
        this.callback = callback;
        this.playbackState = playbackState;
        this.views = views;
    }

    public void release() {
        mainHandler.clear();
    }

    public void setAdditionalJkState(AdditionalJkState state) {
        if (views.btnAdditionalJkServers == null) return;
        views.btnAdditionalJkServers.setVisibility(state == AdditionalJkState.HIDDEN ? View.GONE : View.VISIBLE);
        views.btnAdditionalJkServers.setEnabled(state != AdditionalJkState.LOADING && state != AdditionalJkState.ADDED);
        int label = state == AdditionalJkState.LOADING ? R.string.loading_jkanime_servers
                : state == AdditionalJkState.ADDED ? R.string.added_jkanime_servers
                : state == AdditionalJkState.RETRY ? R.string.retry_jkanime_servers : R.string.add_jkanime_servers;
        views.btnAdditionalJkServers.setText(label);
    }

    public void onAdditionalServersAppended(int start, int count) {
        ServerAdapter adapter = callback.getServerAdapter();
        if (adapter != null) adapter.notifyItemRangeInserted(start, count);
        List<Server> servers = callback.getServerList();
        Context context = callback.getContext();
        if (views.tvServersLabel != null && servers != null && context != null) {
            views.tvServersLabel.setText(context.getString(R.string.servers_available) + " (" + servers.size() + ")");
        }
        setAdditionalJkState(AdditionalJkState.ADDED);
    }

    public void showTryingServerUi(int position, @NonNull String serverName) {
        ServerAdapter serverAdapter = callback.getServerAdapter();
        if (serverAdapter != null) serverAdapter.setSelected(position);

        Context context = callback.getContext();
        TextView tvLoadingStatus = views.tvLoadingStatus;
        if (tvLoadingStatus != null && context != null) {
            tvLoadingStatus.setText(String.format(context.getString(R.string.trying_server), serverName));
        }

        View loadingOverlay = views.loadingOverlay;
        if (loadingOverlay != null) loadingOverlay.setVisibility(View.VISIBLE);

        View progressPlayer = views.progressPlayer;
        if (progressPlayer != null) progressPlayer.setVisibility(View.VISIBLE);

        callback.startLoadingAnimation();

        View btnFullscreen = views.btnFullscreen;
        if (btnFullscreen != null) btnFullscreen.setVisibility(View.GONE);

        TextView tvCurrentServer = views.tvCurrentServer;
        if (tvCurrentServer != null && context != null) {
            tvCurrentServer.setText(String.format(context.getString(R.string.trying_server), serverName));
            tvCurrentServer.setTextColor(ContextCompat.getColor(context, R.color.warning));
            tvCurrentServer.setVisibility(View.VISIBLE);
        }

        View exoPlayerView = views.exoPlayerView;
        if (exoPlayerView != null) exoPlayerView.setVisibility(View.GONE);

        WebView webViewPlayer = views.webViewPlayer;
        if (webViewPlayer != null) webViewPlayer.setVisibility(View.GONE);
    }

    public void showConnectingBackupServerUi() {
        Context context = callback.getContext();
        TextView tvLoadingStatus = views.tvLoadingStatus;
        if (tvLoadingStatus != null) {
            tvLoadingStatus.setText(R.string.sources_loading);
        }

        TextView tvCurrentServer = views.tvCurrentServer;
        if (tvCurrentServer != null && context != null) {
            tvCurrentServer.setVisibility(View.GONE);
            tvCurrentServer.setTextColor(ContextCompat.getColor(context, R.color.white));
        }

        View loadingOverlay = views.loadingOverlay;
        if (loadingOverlay != null) loadingOverlay.setVisibility(View.VISIBLE);

        View progressPlayer = views.progressPlayer;
        if (progressPlayer != null) progressPlayer.setVisibility(View.VISIBLE);

        callback.startLoadingAnimation();
    }

    public void showAllServersFailedUi() {
        callback.stopLoadingAnimation();

        Context context = callback.getContext();
        TextView tvLoadingStatus = views.tvLoadingStatus;
        if (tvLoadingStatus != null && context != null) {
            tvLoadingStatus.setText(R.string.sources_waiting);
        }

        TextView tvCurrentServer = views.tvCurrentServer;
        if (tvCurrentServer != null && context != null) {
            tvCurrentServer.setVisibility(View.GONE);
        }

        View loadingOverlay = views.loadingOverlay;
        if (loadingOverlay != null) loadingOverlay.setVisibility(View.VISIBLE);

        View progressPlayer = views.progressPlayer;
        if (progressPlayer != null) progressPlayer.setVisibility(View.VISIBLE);

        callback.startLoadingAnimation();
    }

    public void onServerLoadSuccess() {
        int currentServerIndex = selection.getCurrentServerIndex();
        List<Server> serverList = callback.getServerList();
        if (currentServerIndex < 0 || serverList == null || currentServerIndex >= serverList.size()) return;

        playbackState.setPlaying(true);
        WebView webViewPlayer = views.webViewPlayer;
        if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
            webViewPlayer.postDelayed(callback::forceWebAudioUnmuteOnce, 300);
            webViewPlayer.postDelayed(callback::forceWebAudioUnmuteOnce, 1000);
            webViewPlayer.postDelayed(callback::forceWebAudioUnmuteOnce, 2200);
        }
        saveSuccessfulServerPreference();

        View loadingOverlay = views.loadingOverlay;
        if (loadingOverlay != null) loadingOverlay.setVisibility(View.VISIBLE);

        callback.postDelayedRevealPlayback(300L);

        ServerAdapter serverAdapter = callback.getServerAdapter();
        if (serverAdapter != null) serverAdapter.setActive(currentServerIndex);

        TextView tvCurrentServer = views.tvCurrentServer;
        Context context = callback.getContext();
        if (tvCurrentServer != null && context != null) {
            tvCurrentServer.setText(String.format(context.getString(R.string.playing_server), serverList.get(currentServerIndex).getNombre()));
            tvCurrentServer.setTextColor(ContextCompat.getColor(context, R.color.success));
            tvCurrentServer.setVisibility(View.VISIBLE);
        }

        ImageButton btnPlayPause = views.btnPlayPause;
        if (btnPlayPause != null) {
            btnPlayPause.setImageResource(android.R.drawable.ic_media_pause);
        }

        if (callback.isFullscreenMode() && webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
            callback.applyWebViewFullscreenStyles(true);
            callback.triggerWebVideoFullscreenIfPossible();
        }

        callback.hidePlayerControlsImmediate();
        callback.startTimeUpdater();
        callback.maybeAutoEnterFullscreen();
        if (callback.isFullscreenMode()) {
            callback.scheduleFullscreenReapply();
        }
        callback.syncPlayPauseIconFromCurrentPlayer();
        mainHandler.postDelayed(callback::syncPlayPauseIconFromCurrentPlayer, callback.getPlayPauseSyncDelayMs());
    }

    public void onServerLoadFailed() {
        int currentServerIndex = selection.getCurrentServerIndex();
        List<Server> serverList = callback.getServerList();
        if (currentServerIndex < 0 || playbackState.isPlaying() || playbackState.isUserPaused() || serverList == null || currentServerIndex >= serverList.size()) {
            return;
        }
        timeout.cancelTimeout();
        ServerAdapter serverAdapter = callback.getServerAdapter();
        if (serverAdapter != null) {
            serverAdapter.resetStates();
        }
        if (!orchestrator.get().isAdditionalJkServer(serverList.get(currentServerIndex))
                && getSavedSuccessfulServerIndex() == currentServerIndex) {
            clearSuccessfulServerPreference();
        }
        orchestrator.get().tryNextServer();
    }

    public void saveSuccessfulServerPreference() {
        Context context = callback.getContext();
        AnimeItem animeItem = callback.getAnimeItem();
        int currentServerIndex = selection.getCurrentServerIndex();
        List<Server> serverList = callback.getServerList();
        if (context == null || animeItem == null || serverList == null || currentServerIndex < 0 || currentServerIndex >= serverList.size()) return;
        // Testing a manually added JK source must not replace the episode's AV1 preference.
        if (orchestrator.get().isAdditionalJkServer(serverList.get(currentServerIndex))) return;
        EpisodePlaybackStorageHelper.saveSuccessfulServerPreference(context, animeItem.getDetailUrl(), serverList.get(currentServerIndex));
    }

    public void clearSuccessfulServerPreference() {
        Context context = callback.getContext();
        AnimeItem animeItem = callback.getAnimeItem();
        if (context == null || animeItem == null) return;
        EpisodePlaybackStorageHelper.clearSuccessfulServerPreference(context, animeItem.getDetailUrl());
    }

    public int getSavedSuccessfulServerIndex() {
        Context context = callback.getContext();
        AnimeItem animeItem = callback.getAnimeItem();
        List<Server> serverList = callback.getServerList();
        if (context == null || animeItem == null || serverList == null || serverList.isEmpty()) return -1;
        return EpisodePlaybackStorageHelper.getSavedSuccessfulServerIndex(context, animeItem.getDetailUrl(), serverList);
    }

}
