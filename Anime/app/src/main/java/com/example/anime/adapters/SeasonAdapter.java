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

    public SeasonAdapter(Context ctx, List<Season> seasons, EpisodeAdapter.OnEpisodeClick listener) {
        this.ctx = ctx; this.seasons = seasons; this.episodeClick = listener;
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(ctx).inflate(R.layout.item_season, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        Season s = seasons.get(position);
        holder.tvSeasonTitle.setText(s.getName() == null ? "" : s.getName());

        // Episode count in header
        int count = s.getEpisodes() != null ? s.getEpisodes().size() : 0;
        holder.tvSeasonEpisodeCount.setText(count + " eps");

        // setup inner RecyclerView
        holder.rvEpisodes.setLayoutManager(new LinearLayoutManager(ctx, LinearLayoutManager.VERTICAL, false));
        holder.rvEpisodes.setAdapter(new EpisodeAdapter(ctx, s.getEpisodes(), episodeClick));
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
