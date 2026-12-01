package com.example.anime.player;

import android.view.View;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;

import com.example.anime.R;
import com.example.anime.adapters.ServerAdapter;
import com.example.anime.models.Server;
import com.facebook.shimmer.ShimmerFrameLayout;

import java.util.List;

/** Presents the existing playback catalog without changing its order or selection. */
public final class EpisodeServerSection {
    private final View root;
    private final View tabs;
    private final View grid;
    private final View retry;
    private final TextView f1;
    private final TextView f2;
    private final TextView total;
    private final TextView inUse;
    private final ShimmerFrameLayout skeleton;
    private final ServerAdapter adapter;
    private final List<Server> catalog;
    private final EpisodePlaybackOrchestrator playback;
    private EpisodeServerUiCoordinator.AdditionalJkState state =
            EpisodeServerUiCoordinator.AdditionalJkState.HIDDEN;
    private boolean showingF2;

    public EpisodeServerSection(View root, ServerAdapter adapter, List<Server> catalog,
            EpisodePlaybackOrchestrator playback) {
        this.root = root;
        this.adapter = adapter;
        this.catalog = catalog;
        this.playback = playback;
        tabs = root.findViewById(R.id.episodeSourceTabs);
        grid = root.findViewById(R.id.rvServers);
        retry = root.findViewById(R.id.episodeSourceError);
        f1 = root.findViewById(R.id.episodeSourceF1);
        f2 = root.findViewById(R.id.episodeSourceF2);
        total = root.findViewById(R.id.episodeServerCount);
        inUse = root.findViewById(R.id.episodeServerInUse);
        skeleton = root.findViewById(R.id.episodeSourceSkeleton);
        f1.setOnClickListener(view -> showSource(false));
        f2.setOnClickListener(view -> {
            showSource(true);
            if (state == EpisodeServerUiCoordinator.AdditionalJkState.AVAILABLE) requestF2();
        });
        root.findViewById(R.id.episodeSourceRetry).setOnClickListener(view -> requestF2());
        adapter.registerAdapterDataObserver(new RecyclerView.AdapterDataObserver() {
            @Override public void onChanged() {
                render();
            }
        });
        adapter.filterForEpisodeGrid(server -> server != null
                && (state == EpisodeServerUiCoordinator.AdditionalJkState.HIDDEN
                    || showingF2 == playback.isAdditionalJkServer(server)));
    }

    private void requestF2() {
        playback.requestAdditionalJkServers();
        // The existing request may decline during an episode transition.
        if (state == EpisodeServerUiCoordinator.AdditionalJkState.AVAILABLE) {
            setAdditionalState(EpisodeServerUiCoordinator.AdditionalJkState.RETRY);
        }
    }

    private void showSource(boolean secondSource) {
        if (showingF2 == secondSource) return;
        showingF2 = secondSource;
        adapter.notifyDataSetChanged();
    }

    public void setAdditionalState(EpisodeServerUiCoordinator.AdditionalJkState state) {
        this.state = state;
        if (state == EpisodeServerUiCoordinator.AdditionalJkState.HIDDEN
                || state == EpisodeServerUiCoordinator.AdditionalJkState.AVAILABLE) showingF2 = false;
        adapter.notifyDataSetChanged();
    }

    private void render() {
        int firstCount = 0;
        int secondCount = 0;
        for (Server server : catalog) {
            if (server == null) continue;
            if (playback.isAdditionalJkServer(server)) secondCount++;
            else firstCount++;
        }
        int count = firstCount + secondCount;
        total.setText(Integer.toString(count));
        total.setVisibility(count > 0 ? View.VISIBLE : View.GONE);
        tabs.setVisibility(state == EpisodeServerUiCoordinator.AdditionalJkState.HIDDEN
                || firstCount == 0 ? View.GONE : View.VISIBLE);
        f1.setSelected(!showingF2);
        f2.setSelected(showingF2);
        f1.setText(tabLabel(R.string.episode_source_f1, firstCount));
        f2.setText(tabLabel(R.string.episode_source_f2, secondCount));

        boolean loading = showingF2 && state == EpisodeServerUiCoordinator.AdditionalJkState.LOADING;
        boolean failed = showingF2 && state == EpisodeServerUiCoordinator.AdditionalJkState.RETRY;
        skeleton.setVisibility(loading ? View.VISIBLE : View.GONE);
        if (loading && !skeleton.isShimmerStarted()) skeleton.startShimmer();
        else if (!loading && skeleton.isShimmerStarted()) skeleton.stopShimmer();
        retry.setVisibility(failed ? View.VISIBLE : View.GONE);
        grid.setVisibility(!loading && !failed && adapter.getItemCount() > 0 ? View.VISIBLE : View.GONE);

        int active = adapter.getActivePosition();
        Server server = active >= 0 && active < catalog.size() ? catalog.get(active) : null;
        if (server == null || adapter.isSelectingServer()) {
            inUse.setVisibility(View.GONE);
            return;
        }
        String source = playback.getServerSourceLabel(server);
        String label = server.getNombre();
        if (label == null || label.trim().isEmpty()) {
            label = root.getResources().getString(R.string.episode_server_number, active + 1);
        }
        if (!source.isEmpty()) {
            int sourceId = playback.isAdditionalJkServer(server) ? R.string.episode_short_f2 : R.string.episode_short_f1;
            label = root.getResources().getString(R.string.episode_server_with_source,
                    root.getResources().getString(sourceId), label);
        }
        if (server.getLanguage() != null && server.getLanguage().getDisplayName() != null) {
            label = root.getResources().getString(R.string.episode_server_with_language,
                    label, server.getLanguage().getDisplayName());
        }
        inUse.setText(root.getResources().getString(R.string.episode_server_in_use, label));
        inUse.setVisibility(View.VISIBLE);
    }

    private String tabLabel(int label, int count) {
        String name = root.getResources().getString(label);
        return count > 0 ? root.getResources().getString(R.string.episode_source_count, name, count) : name;
    }
}
