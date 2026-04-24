package com.example.anime.adapters;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import android.widget.TextView;

import com.example.anime.R;
import com.example.anime.models.Episode;
import com.example.anime.models.Season;

import java.util.ArrayList;
import java.util.List;

public class SeasonAdapter extends RecyclerView.Adapter<SeasonAdapter.VH> {

    /**
     * Maximum episodes shown per season initially.
     * Prevents ANR when RecyclerView inside NestedScrollView inflates ALL items at once.
     */
    private static final int MAX_INITIAL_EPISODES = 30;

    private final Context ctx;
    private final List<Season> seasons;
    private final EpisodeAdapter.OnEpisodeClick episodeClick;
    private final EpisodeAdapter.EpisodeWatchedChecker watchedChecker;
    private final RecyclerView.RecycledViewPool episodePool;
    /** Track which seasons have been expanded to show all episodes */
    private final boolean[] expanded;

    public SeasonAdapter(Context ctx, List<Season> seasons, EpisodeAdapter.OnEpisodeClick listener) {
        this(ctx, seasons, listener, null);
    }

    public SeasonAdapter(Context ctx, List<Season> seasons, EpisodeAdapter.OnEpisodeClick listener,
                         EpisodeAdapter.EpisodeWatchedChecker watchedChecker) {
        this.ctx = ctx; this.seasons = seasons; this.episodeClick = listener;
        this.watchedChecker = watchedChecker;
        this.episodePool = new RecyclerView.RecycledViewPool();
        this.expanded = new boolean[seasons.size()];
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(ctx).inflate(R.layout.item_season, parent, false);
        VH holder = new VH(v);
        // Configurar inner RecyclerView una sola vez en create, no en bind
        holder.rvEpisodes.setLayoutManager(new LinearLayoutManager(ctx, LinearLayoutManager.VERTICAL, false));
        holder.rvEpisodes.setHasFixedSize(true);
        holder.rvEpisodes.setRecycledViewPool(episodePool);
        holder.rvEpisodes.setItemViewCacheSize(4);
        holder.rvEpisodes.setNestedScrollingEnabled(false);
        return holder;
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        Season s = seasons.get(position);
        holder.tvSeasonTitle.setText(s.getName() == null ? "" : s.getName());

        List<Episode> allEpisodes = s.getEpisodes();
        int totalCount = allEpisodes != null ? allEpisodes.size() : 0;
        holder.tvSeasonEpisodeCount.setText(totalCount + " eps");

        // Determine which episodes to show
        boolean isExpanded = expanded[position];
        boolean needsCap = totalCount > MAX_INITIAL_EPISODES && !isExpanded;
        List<Episode> visibleEpisodes = needsCap
                ? new ArrayList<>(allEpisodes.subList(0, MAX_INITIAL_EPISODES))
                : (allEpisodes != null ? allEpisodes : new ArrayList<>());

        // Reusar adapter si es posible, no recrear en cada bind
        EpisodeAdapter existingAdapter = (EpisodeAdapter) holder.rvEpisodes.getAdapter();
        if (existingAdapter != null) {
            existingAdapter.updateEpisodes(visibleEpisodes);
        } else {
            holder.rvEpisodes.setAdapter(new EpisodeAdapter(ctx, visibleEpisodes, episodeClick, watchedChecker));
        }

        // Show/hide "Ver todos" button
        if (needsCap) {
            int remaining = totalCount - MAX_INITIAL_EPISODES;
            holder.tvShowAll.setText("▼ Ver todos los " + totalCount + " episodios (" + remaining + " más)");
            holder.tvShowAll.setVisibility(View.VISIBLE);
            holder.tvShowAll.setOnClickListener(v -> {
                expanded[position] = true;
                notifyItemChanged(position);
            });
        } else if (isExpanded && totalCount > MAX_INITIAL_EPISODES) {
            holder.tvShowAll.setText("▲ Mostrar menos");
            holder.tvShowAll.setVisibility(View.VISIBLE);
            holder.tvShowAll.setOnClickListener(v -> {
                expanded[position] = false;
                notifyItemChanged(position);
            });
        } else {
            holder.tvShowAll.setVisibility(View.GONE);
        }
    }

    @Override public int getItemCount() { return seasons.size(); }

    static class VH extends RecyclerView.ViewHolder {
        TextView tvSeasonTitle, tvSeasonEpisodeCount, tvShowAll;
        RecyclerView rvEpisodes;
        VH(@NonNull View itemView) {
            super(itemView);
            tvSeasonTitle = itemView.findViewById(R.id.tvSeasonTitle);
            tvSeasonEpisodeCount = itemView.findViewById(R.id.tvSeasonEpisodeCount);
            rvEpisodes = itemView.findViewById(R.id.rvEpisodes);
            tvShowAll = itemView.findViewById(R.id.tvShowAllEpisodes);
        }
    }
}
