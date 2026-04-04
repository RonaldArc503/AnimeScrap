package com.example.anime.adapters;

import android.content.Context;
import android.content.Intent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.anime.R;
import com.example.anime.activities.EpisodeDetailActivity;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.WatchProgress;

import java.util.List;

/**
 * Adaptador para "Continuar Viendo" mejorado
 * 
 * Muestra:
 * - Poster del anime
 * - % de progreso
 * - Tiempo desde último acceso ("5 horas atrás")
 * - Botón "Reanudar" para click rápido
 */
@androidx.media3.common.util.UnstableApi
public class ContinueWatchingAdapter extends RecyclerView.Adapter<ContinueWatchingAdapter.ViewHolder> {
    
    private final Context context;
    private final List<WatchProgress> items;
    
    public ContinueWatchingAdapter(Context context, List<WatchProgress> items) {
        this.context = context;
        this.items = items;
    }
    
    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.item_continue_watching, parent, false);
        return new ViewHolder(view);
    }
    
    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        WatchProgress progress = items.get(position);
        
        // Cargar poster
        Glide.with(context)
            .load(progress.posterUrl)
            .centerCrop()
            .into(holder.posterImageView);
        
        // Título
        holder.titleTextView.setText(progress.animeTitle);
        
        // Episodio
        holder.episodeTextView.setText("Ep. " + progress.episodeNumber);
        
        // % Progreso
        int progressPercent = progress.getProgressPercent();
        holder.progressBar.setProgress(progressPercent);
        holder.progressTextView.setText(progressPercent + "%");
        
        // Tiempo acceso
        holder.timeAgoTextView.setText(progress.getTimeAgoText());
        
        // Botón Reanudar
        holder.resumeButton.setOnClickListener(v -> {
            Intent intent = new Intent(context, EpisodeDetailActivity.class);
            intent.putExtra("url", progress.url);
            intent.putExtra("anime_title", progress.animeTitle);
            intent.putExtra("resume_position_ms", progress.progressMs);
            context.startActivity(intent);
        });
        
        // Si está casi terminado, mostrar icono de check
        if (progress.isAlmostFinished()) {
            holder.almostFinishedBadge.setVisibility(View.VISIBLE);
        } else {
            holder.almostFinishedBadge.setVisibility(View.GONE);
        }
    }
    
    @Override
    public int getItemCount() {
        return items.size();
    }
    
    public static class ViewHolder extends RecyclerView.ViewHolder {
        
        private final ImageView posterImageView;
        private final TextView titleTextView;
        private final TextView episodeTextView;
        private final TextView progressTextView;
        private final ProgressBar progressBar;
        private final TextView timeAgoTextView;
        private final TextView resumeButton;
        private final TextView almostFinishedBadge;
        
        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            posterImageView = itemView.findViewById(R.id.poster);
            titleTextView = itemView.findViewById(R.id.title);
            episodeTextView = itemView.findViewById(R.id.episode);
            progressTextView = itemView.findViewById(R.id.progress_text);
            progressBar = itemView.findViewById(R.id.progress_bar);
            timeAgoTextView = itemView.findViewById(R.id.time_ago);
            resumeButton = itemView.findViewById(R.id.resume_button);
            almostFinishedBadge = itemView.findViewById(R.id.almost_finished_badge);
        }
    }
}
