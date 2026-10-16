package com.example.anime.player;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.webkit.WebView;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.anime.R;
import com.example.anime.adapters.ServerAdapter;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.Server;

import java.util.List;
import java.util.Set;

/**
 * Coordinador desacoplado para la gestión de estados visuales de servidores,
 * actualizaciones en ServerAdapter (selected, active, error), toasts informativos,
 * resolución de mejor servidor y persistencia del servidor preferido.
 * Extraído quirúrgicamente de EpisodeDetailActivity (Fase 27).
 */
public class EpisodeServerUiCoordinator {

    public interface Callback {
        @Nullable Context getContext();
        @Nullable ServerAdapter getServerAdapter();
        @Nullable List<Server> getServerList();
        int getCurrentServerIndex();
        @Nullable AnimeItem getAnimeItem();
        @Nullable PlayerLanguageManager getLanguageManager();
        @NonNull Set<Integer> getAttemptedAutoServerIndexes();
        boolean isCurrentEpisodeAv1Playback();
        boolean isLatinoYTSource();
        boolean isPlaying();
        void setPlaying(boolean playing);
        boolean isUserPaused();
        boolean isFullscreenMode();
        @Nullable WebView getWebViewPlayer();
        @Nullable View getExoPlayerView();
        @Nullable View getLoadingOverlay();
        @Nullable View getProgressPlayer();
        @Nullable TextView getTvLoadingStatus();
        @Nullable TextView getTvCurrentServer();
        @Nullable ImageButton getBtnPlayPause();
        @Nullable View getBtnFullscreen();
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
        void cancelTimeout();
        void tryNextServer();
        void playServer(int position);
        void postDelayedRevealPlayback(long delayMs);
        long getPlayPauseSyncDelayMs();
    }

    private final Callback callback;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public EpisodeServerUiCoordinator(@NonNull Callback callback) {
        this.callback = callback;
    }

    public void release() {
        mainHandler.removeCallbacksAndMessages(null);
    }

    public void showTryingServerUi(int position, @NonNull String serverName) {
        ServerAdapter serverAdapter = callback.getServerAdapter();
        if (serverAdapter != null) serverAdapter.setSelected(position);

        Context context = callback.getContext();
        TextView tvLoadingStatus = callback.getTvLoadingStatus();
        if (tvLoadingStatus != null && context != null) {
            tvLoadingStatus.setText(String.format(context.getString(R.string.trying_server), serverName));
        }

        View loadingOverlay = callback.getLoadingOverlay();
        if (loadingOverlay != null) loadingOverlay.setVisibility(View.VISIBLE);

        View progressPlayer = callback.getProgressPlayer();
        if (progressPlayer != null) progressPlayer.setVisibility(View.VISIBLE);

        callback.startLoadingAnimation();

        View btnFullscreen = callback.getBtnFullscreen();
        if (btnFullscreen != null) btnFullscreen.setVisibility(View.GONE);

        TextView tvCurrentServer = callback.getTvCurrentServer();
        if (tvCurrentServer != null && context != null) {
            tvCurrentServer.setText(String.format(context.getString(R.string.trying_server), serverName));
            tvCurrentServer.setTextColor(ContextCompat.getColor(context, R.color.warning));
            tvCurrentServer.setVisibility(View.VISIBLE);
        }

        View exoPlayerView = callback.getExoPlayerView();
        if (exoPlayerView != null) exoPlayerView.setVisibility(View.GONE);

        WebView webViewPlayer = callback.getWebViewPlayer();
        if (webViewPlayer != null) webViewPlayer.setVisibility(View.GONE);
    }

    public void showConnectingBackupServerUi() {
        Context context = callback.getContext();
        TextView tvLoadingStatus = callback.getTvLoadingStatus();
        if (tvLoadingStatus != null) {
            tvLoadingStatus.setText("Servidores principales agotados. Conectando con servidor de respaldo...");
        }

        TextView tvCurrentServer = callback.getTvCurrentServer();
        if (tvCurrentServer != null && context != null) {
            tvCurrentServer.setText("Conectando respaldo (JKAnime)...");
            tvCurrentServer.setTextColor(ContextCompat.getColor(context, R.color.white));
        }

        View loadingOverlay = callback.getLoadingOverlay();
        if (loadingOverlay != null) loadingOverlay.setVisibility(View.VISIBLE);

        View progressPlayer = callback.getProgressPlayer();
        if (progressPlayer != null) progressPlayer.setVisibility(View.VISIBLE);

        if (context != null) {
            Toast.makeText(context, "Conectando con respaldo (JKAnime)...", Toast.LENGTH_SHORT).show();
        }
    }

    public void showAllServersFailedUi() {
        callback.stopLoadingAnimation();

        Context context = callback.getContext();
        TextView tvLoadingStatus = callback.getTvLoadingStatus();
        if (tvLoadingStatus != null && context != null) {
            tvLoadingStatus.setText(R.string.all_servers_failed);
        }

        TextView tvCurrentServer = callback.getTvCurrentServer();
        if (tvCurrentServer != null && context != null) {
            tvCurrentServer.setText(R.string.all_servers_failed);
            tvCurrentServer.setTextColor(ContextCompat.getColor(context, R.color.error));
        }

        View loadingOverlay = callback.getLoadingOverlay();
        if (loadingOverlay != null) loadingOverlay.setVisibility(View.VISIBLE);

        View progressPlayer = callback.getProgressPlayer();
        if (progressPlayer != null) progressPlayer.setVisibility(View.GONE);

        if (context != null) {
            Toast.makeText(context, R.string.all_servers_failed, Toast.LENGTH_LONG).show();
        }
    }

    public void onServerLoadSuccess() {
        int currentServerIndex = callback.getCurrentServerIndex();
        List<Server> serverList = callback.getServerList();
        if (currentServerIndex < 0 || serverList == null || currentServerIndex >= serverList.size()) return;

        callback.setPlaying(true);
        WebView webViewPlayer = callback.getWebViewPlayer();
        if (webViewPlayer != null && webViewPlayer.getVisibility() == View.VISIBLE) {
            webViewPlayer.postDelayed(callback::forceWebAudioUnmuteOnce, 300);
            webViewPlayer.postDelayed(callback::forceWebAudioUnmuteOnce, 1000);
            webViewPlayer.postDelayed(callback::forceWebAudioUnmuteOnce, 2200);
        }
        saveSuccessfulServerPreference();

        View loadingOverlay = callback.getLoadingOverlay();
        if (loadingOverlay != null) loadingOverlay.setVisibility(View.VISIBLE);

        callback.postDelayedRevealPlayback(300L);

        ServerAdapter serverAdapter = callback.getServerAdapter();
        if (serverAdapter != null) serverAdapter.setActive(currentServerIndex);

        TextView tvCurrentServer = callback.getTvCurrentServer();
        Context context = callback.getContext();
        if (tvCurrentServer != null && context != null) {
            tvCurrentServer.setText(String.format(context.getString(R.string.playing_server), serverList.get(currentServerIndex).getNombre()));
            tvCurrentServer.setTextColor(ContextCompat.getColor(context, R.color.success));
            tvCurrentServer.setVisibility(View.VISIBLE);
        }

        ImageButton btnPlayPause = callback.getBtnPlayPause();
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
        int currentServerIndex = callback.getCurrentServerIndex();
        List<Server> serverList = callback.getServerList();
        if (currentServerIndex < 0 || callback.isPlaying() || callback.isUserPaused() || serverList == null || currentServerIndex >= serverList.size()) {
            return;
        }
        callback.cancelTimeout();
        ServerAdapter serverAdapter = callback.getServerAdapter();
        if (serverAdapter != null) {
            serverAdapter.setError(currentServerIndex);
        }
        if (getSavedSuccessfulServerIndex() == currentServerIndex) {
            clearSuccessfulServerPreference();
        }
        Context context = callback.getContext();
        if (context != null) {
            Toast.makeText(context, String.format(context.getString(R.string.server_failed), serverList.get(currentServerIndex).getNombre()), Toast.LENGTH_SHORT).show();
        }
        callback.tryNextServer();
    }

    public void saveSuccessfulServerPreference() {
        Context context = callback.getContext();
        AnimeItem animeItem = callback.getAnimeItem();
        int currentServerIndex = callback.getCurrentServerIndex();
        List<Server> serverList = callback.getServerList();
        if (context == null || animeItem == null || serverList == null || currentServerIndex < 0 || currentServerIndex >= serverList.size()) return;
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

    public void autoPlayBestServer() {
        List<Server> serverList = callback.getServerList();
        if (serverList == null || serverList.isEmpty()) return;
        int savedIndex = getSavedSuccessfulServerIndex();
        PlayerLanguageManager languageManager = callback.getLanguageManager();
        String langCode = languageManager != null ? languageManager.getCurrentLanguage() : "es";
        int targetIndex = EpisodeServerPriorityManager.resolveBestServerIndex(
                serverList,
                callback.getAttemptedAutoServerIndexes(),
                savedIndex,
                callback.isCurrentEpisodeAv1Playback(),
                langCode,
                callback.isLatinoYTSource()
        );
        callback.playServer(targetIndex >= 0 ? targetIndex : 0);
    }

    public int resolveNextServerIndex() {
        List<Server> serverList = callback.getServerList();
        if (serverList == null) return -1;
        return EpisodeServerPriorityManager.resolveNextServerIndex(
                serverList,
                callback.getAttemptedAutoServerIndexes(),
                callback.isCurrentEpisodeAv1Playback(),
                callback.isLatinoYTSource()
        );
    }

    public List<Server> sortServersByPriority(List<Server> servers) {
        PlayerLanguageManager languageManager = callback.getLanguageManager();
        String langCode = languageManager != null ? languageManager.getCurrentLanguage() : "es";
        return EpisodeServerPriorityManager.sortServersByPriority(servers, callback.isCurrentEpisodeAv1Playback(), langCode);
    }
}
