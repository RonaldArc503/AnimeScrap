package com.example.anime.adapters;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.DiffUtil;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.load.resource.bitmap.CenterCrop;
import com.bumptech.glide.load.resource.bitmap.RoundedCorners;
import com.bumptech.glide.request.RequestOptions;
import com.example.anime.R;
import com.example.anime.models.AnimeItem;

import java.util.List;

/**
 * Adapter para resultados de búsqueda en vista de lista (horizontal).
 * Más legible que el grid cuando hay muchos resultados.
 */
public class SearchListAdapter extends RecyclerView.Adapter<SearchListAdapter.VH> {

    private static final RequestOptions GLIDE_OPTS = new RequestOptions()
            .placeholder(R.drawable.ic_launcher_foreground)
            .error(R.drawable.ic_launcher_foreground)
            .diskCacheStrategy(DiskCacheStrategy.ALL)
            .transform(new CenterCrop(), new RoundedCorners(8));

    private final Context ctx;
    private List<AnimeItem> items;
    private List<List<Object>> snapshots;
    private final AnimeAdapter.OnAnimeClickListener listener;

    public SearchListAdapter(Context ctx, List<AnimeItem> items,
                             AnimeAdapter.OnAnimeClickListener listener) {
        this.ctx = ctx;
        this.items = new java.util.ArrayList<>(items);
        this.snapshots = snapshot(items);
        this.listener = listener;
    }

    private static List<List<Object>> snapshot(List<AnimeItem> items) {
        List<List<Object>> result = new java.util.ArrayList<>();
        for (AnimeItem item : items) result.add(java.util.Arrays.asList(
                com.example.anime.search.SearchMetadata.key(item), item.getTitulo(), item.getEpisodio(), item.getImagenUrl(), item.isDublado()));
        return result;
    }

    /** Capture values before shared AnimeItem models can mutate; unchanged filter updates do no binding. */
    public void submitItems(List<AnimeItem> next) {
        List<List<Object>> before = snapshots, after = snapshot(next);
        if (before.equals(after)) { items = new java.util.ArrayList<>(next); return; }
        DiffUtil.DiffResult diff = DiffUtil.calculateDiff(new DiffUtil.Callback() {
            public int getOldListSize() { return before.size(); }
            public int getNewListSize() { return after.size(); }
            public boolean areItemsTheSame(int oldPosition, int newPosition) { return before.get(oldPosition).get(0).equals(after.get(newPosition).get(0)); }
            public boolean areContentsTheSame(int oldPosition, int newPosition) { return before.get(oldPosition).equals(after.get(newPosition)); }
        });
        items = new java.util.ArrayList<>(next); snapshots = after; diff.dispatchUpdatesTo(this);
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(ctx).inflate(R.layout.item_anime_list, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        AnimeItem item = items.get(position);

        h.tvTitle.setText(item.getTitulo() != null ? item.getTitulo() : "Sin título");
        String ep = item.getEpisodio();
        h.tvEpisode.setText(ep != null && !ep.isEmpty() ? ep : "Anime");
        
        // Mostrar indicador: Doblado o Subtitulado
        if (item.isDublado()) {
            h.tvSubtitle.setText("🎬 Audio Latino");
            h.tvSubtitle.setTextColor(ctx.getResources().getColor(R.color.purple_primary, null));
        } else {
            h.tvSubtitle.setText("📝 Subtitulado");
            h.tvSubtitle.setTextColor(ctx.getResources().getColor(R.color.pink_accent, null));
        }

        if (item.getImagenUrl() != null && !item.getImagenUrl().isEmpty()) {
            Glide.with(h.ivThumbnail)
                    .load(item.getImagenUrl())
                    .apply(GLIDE_OPTS)
                    .into(h.ivThumbnail);
        } else {
            h.ivThumbnail.setImageResource(R.drawable.ic_launcher_foreground);
        }

        h.itemView.setOnClickListener(v -> {
            int current = h.getBindingAdapterPosition();
            if (listener != null && current != RecyclerView.NO_POSITION && current < items.size()) listener.onAnimeClick(items.get(current));
        });
    }

    @Override
    public int getItemCount() { return items.size(); }

    static class VH extends RecyclerView.ViewHolder {
        ImageView ivThumbnail;
        TextView tvTitle, tvEpisode, tvSubtitle;
        VH(@NonNull View itemView) {
            super(itemView);
            ivThumbnail = itemView.findViewById(R.id.ivThumbnail);
            tvTitle     = itemView.findViewById(R.id.tvTitle);
            tvEpisode   = itemView.findViewById(R.id.tvEpisode);
            tvSubtitle  = itemView.findViewById(R.id.tvSubtitle);
        }
    }
}
