package com.example.anime.adapters;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.anime.ProgressManager;
import com.example.anime.R;
import com.example.anime.WatchedManager;
import com.example.anime.models.Episode;

import java.util.List;

public class EpisodeAdapter extends RecyclerView.Adapter<EpisodeAdapter.VH> {

    public interface OnEpisodeClick {
        void onEpisodeClick(Episode episode);
    }

    public interface EpisodeWatchedChecker {
        boolean isWatched(String episodeUrl);
    }

    private final Context ctx;
    private List<Episode> episodes;
    private final OnEpisodeClick listener;
    private final EpisodeWatchedChecker watchedChecker;

    public EpisodeAdapter(Context ctx, List<Episode> episodes, OnEpisodeClick listener) {
        this(ctx, episodes, listener, null);
    }

    public EpisodeAdapter(Context ctx, List<Episode> episodes, OnEpisodeClick listener, EpisodeWatchedChecker watchedChecker) {
        this.ctx = ctx;
        this.episodes = episodes;
        this.listener = listener;
        this.watchedChecker = watchedChecker;
    }

    /**
     * Actualiza la lista de episodios y refresca el adapter.
     */
    public void updateEpisodes(List<Episode> newEpisodes) {
        this.episodes = newEpisodes;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(ctx).inflate(R.layout.item_episode, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        Episode e = episodes.get(position);

        // Number badge
        String num = e.getEpisodeNumber();
        if (num == null || num.trim().isEmpty()) {
            num = String.valueOf(position + 1);
        }
        holder.tvNumber.setText(num);

        // Title
        String title = e.getTitle();
        if (title == null || title.trim().isEmpty()) {
            title = "Episodio " + num;
        }
        holder.tvTitle.setText(title);

        // Watched state and progress
        boolean watched = (watchedChecker != null && e.getDetailUrl() != null)
            ? watchedChecker.isWatched(e.getDetailUrl())
            : WatchedManager.isWatched(ctx, e.getDetailUrl());
        int progressPercent = ProgressManager.getProgressPercent(ctx, e.getDetailUrl());

        if (watched) {
            // Completamente visto
            holder.tvTitle.setTextColor(ctx.getColor(R.color.text_secondary));
            holder.tvNumber.setAlpha(0.45f);
            holder.ivEpAction.setImageResource(R.drawable.ic_episode_watched);
            holder.ivEpAction.setVisibility(View.VISIBLE);
            holder.progressCircular.setVisibility(View.GONE);
        } else if (progressPercent > 0) {
            // En progreso - mostrar círculo con progreso
            holder.tvTitle.setTextColor(ctx.getColor(R.color.white));
            holder.tvNumber.setAlpha(1.0f);
            holder.ivEpAction.setVisibility(View.GONE);
            holder.progressCircular.setProgress(progressPercent);
            holder.progressCircular.setVisibility(View.VISIBLE);
        } else {
            // No iniciado
            holder.tvTitle.setTextColor(ctx.getColor(R.color.white));
            holder.tvNumber.setAlpha(1.0f);
            holder.ivEpAction.setImageResource(R.drawable.ic_play_arrow_small);
            holder.ivEpAction.setVisibility(View.VISIBLE);
            holder.progressCircular.setVisibility(View.GONE);
        }

        holder.itemView.setOnClickListener(v -> {
            if (listener != null) listener.onEpisodeClick(e);
        });
    }

    @Override public int getItemCount() { return episodes.size(); }

    static class VH extends RecyclerView.ViewHolder {
        TextView tvTitle, tvNumber;
        ImageView ivEpAction;
        ProgressBar progressCircular;
        VH(@NonNull View itemView) {
            super(itemView);
            tvTitle = itemView.findViewById(R.id.tvEpTitle);
            tvNumber = itemView.findViewById(R.id.tvEpNumber);
            ivEpAction = itemView.findViewById(R.id.ivEpAction);
            progressCircular = itemView.findViewById(R.id.progressCircular);
        }
    }
}
