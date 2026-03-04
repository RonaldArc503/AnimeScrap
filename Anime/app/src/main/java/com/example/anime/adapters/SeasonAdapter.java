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
import com.example.anime.models.Season;

import java.util.List;

public class SeasonAdapter extends RecyclerView.Adapter<SeasonAdapter.VH> {

    private final Context ctx;
    private final List<Season> seasons;
    private final EpisodeAdapter.OnEpisodeClick episodeClick;
    private final RecyclerView.RecycledViewPool episodePool;

    public SeasonAdapter(Context ctx, List<Season> seasons, EpisodeAdapter.OnEpisodeClick listener) {
        this.ctx = ctx; this.seasons = seasons; this.episodeClick = listener;
        this.episodePool = new RecyclerView.RecycledViewPool();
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

        // Episode count in header
        List<com.example.anime.models.Episode> episodes = s.getEpisodes();
        int totalCount = episodes != null ? episodes.size() : 0;
        holder.tvSeasonEpisodeCount.setText(totalCount + " eps");

        // Reusar adapter si es posible, no recrear en cada bind
        EpisodeAdapter existingAdapter = (EpisodeAdapter) holder.rvEpisodes.getAdapter();
        if (existingAdapter != null) {
            existingAdapter.updateEpisodes(episodes);
        } else {
            holder.rvEpisodes.setAdapter(new EpisodeAdapter(ctx, episodes, episodeClick));
        }
    }

    @Override public int getItemCount() { return seasons.size(); }

    static class VH extends RecyclerView.ViewHolder {
        TextView tvSeasonTitle, tvSeasonEpisodeCount;
        RecyclerView rvEpisodes;
        VH(@NonNull View itemView) {
            super(itemView);
            tvSeasonTitle = itemView.findViewById(R.id.tvSeasonTitle);
            tvSeasonEpisodeCount = itemView.findViewById(R.id.tvSeasonEpisodeCount);
            rvEpisodes = itemView.findViewById(R.id.rvEpisodes);
        }
    }
}
