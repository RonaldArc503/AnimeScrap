package com.example.anime.adapters;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.anime.R;
import com.example.anime.models.Episode;
import com.example.anime.models.Season;

import java.util.ArrayList;
import java.util.List;

public class SeasonAdapter extends RecyclerView.Adapter<SeasonAdapter.VH> {

    /**
     * Maximum episodes shown per season initially.
     * Prevents long blocking binds when a season has a large episode count.
     */
    private static final int MAX_INITIAL_EPISODES = 30;
    private static final Object PAYLOAD_EPISODE_STATUS = "payload_episode_status";

    private final Context ctx;
    private final List<Season> seasons;
    private final EpisodeAdapter.OnEpisodeClick episodeClick;
    private final EpisodeAdapter.EpisodeWatchedChecker watchedChecker;
    private final RecyclerView.RecycledViewPool episodePool;
    private final List<Boolean> expandedStates;
    @Nullable private final String animeTitle;
    @Nullable private final String animePoster;
    @Nullable private EpisodeAdapter.OnEpisodeWatchedToggleListener watchedToggleListener;

    public SeasonAdapter(Context ctx, List<Season> seasons, EpisodeAdapter.OnEpisodeClick listener) {
        this(ctx, seasons, listener, null, null, null, null);
    }

    public SeasonAdapter(Context ctx,
                         List<Season> seasons,
                         EpisodeAdapter.OnEpisodeClick listener,
                         EpisodeAdapter.EpisodeWatchedChecker watchedChecker) {
        this(ctx, seasons, listener, watchedChecker, null, null, null);
    }

    public SeasonAdapter(Context ctx,
                         List<Season> seasons,
                         EpisodeAdapter.OnEpisodeClick listener,
                         EpisodeAdapter.EpisodeWatchedChecker watchedChecker,
                         @Nullable String animeTitle,
                         @Nullable String animePoster) {
        this(ctx, seasons, listener, watchedChecker, animeTitle, animePoster, null);
    }

    public SeasonAdapter(Context ctx,
                         List<Season> seasons,
                         EpisodeAdapter.OnEpisodeClick listener,
                         EpisodeAdapter.EpisodeWatchedChecker watchedChecker,
                         @Nullable String animeTitle,
                         @Nullable String animePoster,
                         @Nullable EpisodeAdapter.OnEpisodeWatchedToggleListener watchedToggleListener) {
        this.ctx = ctx;
        this.seasons = seasons;
        this.episodeClick = listener;
        this.watchedChecker = watchedChecker;
        this.episodePool = new RecyclerView.RecycledViewPool();
        this.expandedStates = new ArrayList<>();
        this.animeTitle = animeTitle;
        this.animePoster = animePoster;
        this.watchedToggleListener = watchedToggleListener;
        ensureExpandedCapacity(seasons != null ? seasons.size() - 1 : -1);
    }

    public void setWatchedToggleListener(@Nullable EpisodeAdapter.OnEpisodeWatchedToggleListener listener) {
        this.watchedToggleListener = listener;
    }

    public void refreshEpisodeStatuses() {
        if (getItemCount() > 0) {
            notifyItemRangeChanged(0, getItemCount(), PAYLOAD_EPISODE_STATUS);
        }
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(ctx).inflate(R.layout.item_season, parent, false);
        VH holder = new VH(v);

        LinearLayoutManager manager = new LinearLayoutManager(ctx, LinearLayoutManager.VERTICAL, false);
        manager.setInitialPrefetchItemCount(8);
        holder.rvEpisodes.setLayoutManager(manager);
        holder.rvEpisodes.setHasFixedSize(false);
        holder.rvEpisodes.setRecycledViewPool(episodePool);
        holder.rvEpisodes.setItemViewCacheSize(6);
        holder.rvEpisodes.setNestedScrollingEnabled(false);
        return holder;
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        bindSeason(holder, position);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position, @NonNull List<Object> payloads) {
        if (!payloads.isEmpty() && payloads.contains(PAYLOAD_EPISODE_STATUS)) {
            EpisodeAdapter adapter = (EpisodeAdapter) holder.rvEpisodes.getAdapter();
            if (adapter != null) {
                adapter.refreshPlaybackState();
                return;
            }
        }
        bindSeason(holder, position);
    }

    private void bindSeason(@NonNull VH holder, int position) {
        ensureExpandedCapacity(position);

        Season season = seasons.get(position);
        boolean isSingleSeason = (seasons.size() <= 1);
        String rawName = season.getName() != null ? season.getName().trim() : "";
        boolean isDefaultName = rawName.isEmpty() ||
                "Episodios".equalsIgnoreCase(rawName) ||
                "Temporada 1".equalsIgnoreCase(rawName);

        if (isSingleSeason && isDefaultName) {
            // Si solo hay una temporada y su nombre es genérico ("Episodios"), ocultar para no duplicar con el título de sección
            if (holder.layoutSeasonHeader != null) holder.layoutSeasonHeader.setVisibility(View.GONE);
            if (holder.viewSeasonDivider != null) holder.viewSeasonDivider.setVisibility(View.GONE);
        } else {
            if (holder.layoutSeasonHeader != null) holder.layoutSeasonHeader.setVisibility(View.VISIBLE);
            if (holder.viewSeasonDivider != null) holder.viewSeasonDivider.setVisibility(View.VISIBLE);
            String displayName = !rawName.isEmpty() ? rawName : ("Temporada " + (position + 1));
            if ("Episodios".equalsIgnoreCase(displayName) && seasons.size() > 1) {
                displayName = "Temporada " + (position + 1);
            }
            holder.tvSeasonTitle.setText(displayName);
        }

        List<Episode> allEpisodes = season.getEpisodes() != null
                ? season.getEpisodes()
                : new ArrayList<>();

        int totalCount = allEpisodes.size();
        holder.tvSeasonEpisodeCount.setText(totalCount + " eps");

        boolean isExpanded = expandedStates.get(position);
        boolean needsCap = totalCount > MAX_INITIAL_EPISODES && !isExpanded;

        List<Episode> visibleEpisodes = needsCap
                ? new ArrayList<>(allEpisodes.subList(0, MAX_INITIAL_EPISODES))
                : new ArrayList<>(allEpisodes);

        EpisodeAdapter existingAdapter = (EpisodeAdapter) holder.rvEpisodes.getAdapter();
        if (existingAdapter != null) {
            existingAdapter.setOnEpisodeWatchedToggleListener(watchedToggleListener);
            existingAdapter.setAnimeTitle(animeTitle);
            existingAdapter.setFallbackPosterUrl(animePoster);
            existingAdapter.updateEpisodes(visibleEpisodes);
        } else {
            holder.rvEpisodes.setAdapter(new EpisodeAdapter(
                    ctx,
                    visibleEpisodes,
                    episodeClick,
                    watchedChecker,
                    animeTitle,
                    animePoster,
                    watchedToggleListener
            ));
        }

        bindShowAllToggle(holder, position, totalCount, needsCap, isExpanded);
    }

    private void bindShowAllToggle(@NonNull VH holder,
                                   int position,
                                   int totalCount,
                                   boolean needsCap,
                                   boolean isExpanded) {
        if (needsCap) {
            int remaining = totalCount - MAX_INITIAL_EPISODES;
            holder.tvShowAll.setText("v Ver todos los " + totalCount + " episodios (" + remaining + " mas)");
            holder.tvShowAll.setVisibility(View.VISIBLE);
            holder.tvShowAll.setOnClickListener(v -> {
                expandedStates.set(position, true);
                notifyItemChanged(position);
            });
            return;
        }

        if (isExpanded && totalCount > MAX_INITIAL_EPISODES) {
            holder.tvShowAll.setText("^ Mostrar menos");
            holder.tvShowAll.setVisibility(View.VISIBLE);
            holder.tvShowAll.setOnClickListener(v -> {
                expandedStates.set(position, false);
                notifyItemChanged(position);
            });
            return;
        }

        holder.tvShowAll.setVisibility(View.GONE);
        holder.tvShowAll.setOnClickListener(null);
    }

    private void ensureExpandedCapacity(int targetIndex) {
        while (targetIndex >= 0 && expandedStates.size() <= targetIndex) {
            expandedStates.add(false);
        }
    }

    @Override
    public int getItemCount() {
        return seasons != null ? seasons.size() : 0;
    }

    static class VH extends RecyclerView.ViewHolder {
        final View layoutSeasonHeader;
        final View viewSeasonDivider;
        final TextView tvSeasonTitle;
        final TextView tvSeasonEpisodeCount;
        final TextView tvShowAll;
        final RecyclerView rvEpisodes;

        VH(@NonNull View itemView) {
            super(itemView);
            layoutSeasonHeader = itemView.findViewById(R.id.layoutSeasonHeader);
            viewSeasonDivider = itemView.findViewById(R.id.viewSeasonDivider);
            tvSeasonTitle = itemView.findViewById(R.id.tvSeasonTitle);
            tvSeasonEpisodeCount = itemView.findViewById(R.id.tvSeasonEpisodeCount);
            rvEpisodes = itemView.findViewById(R.id.rvEpisodes);
            tvShowAll = itemView.findViewById(R.id.tvShowAllEpisodes);
        }
    }
}

