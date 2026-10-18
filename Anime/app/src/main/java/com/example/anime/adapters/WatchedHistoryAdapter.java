package com.example.anime.adapters;

import android.content.Context;
import android.content.Intent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.PopupMenu;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.load.resource.bitmap.CenterCrop;
import com.bumptech.glide.request.RequestOptions;
import com.example.anime.AnimeDetailActivity;
import com.example.anime.ContinueWatchingManager;
import com.example.anime.R;
import com.example.anime.WatchedHistoryManager;
import com.example.anime.WatchedManager;
import com.example.anime.models.AnimeItem;

import java.util.List;

/**
 * Adapter estilo Crunchyroll para la sección de Vistos en Perfil.
 * Grid de 2 columnas con miniaturas 16:9, barra de progreso inferior,
 * badges de estado ("Visto" / "Xm restantes") y menú contextual (3 puntos).
 */
public class WatchedHistoryAdapter extends RecyclerView.Adapter<WatchedHistoryAdapter.VH> {

    private static final RequestOptions GLIDE_OPTS = new RequestOptions()
            .placeholder(R.drawable.bg_poster_placeholder)
            .error(R.drawable.bg_poster_placeholder)
            .diskCacheStrategy(DiskCacheStrategy.ALL)
            .transform(new CenterCrop());

    private static final long ESTIMATED_DURATION_MS = 24L * 60L * 1000L;

    public interface OnHistoryActionListener {
        void onItemClick(WatchedHistoryManager.WatchedEntry entry);
        void onRemove(WatchedHistoryManager.WatchedEntry entry, int position);
    }

    private final Context ctx;
    private final List<WatchedHistoryManager.WatchedEntry> items;
    private OnHistoryActionListener actionListener;

    public WatchedHistoryAdapter(Context ctx, List<WatchedHistoryManager.WatchedEntry> items) {
        this.ctx = ctx;
        this.items = items;
    }

    public void setOnHistoryActionListener(OnHistoryActionListener listener) {
        this.actionListener = listener;
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(ctx).inflate(R.layout.item_watched_history, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        WatchedHistoryManager.WatchedEntry entry = items.get(position);

        // 1. Título del anime (línea superior sutil)
        holder.tvAnimeTitle.setText(entry.title != null ? entry.title : "");

        // 2. Título del episodio
        int epNum = WatchedManager.extractEpisodeNumber(entry.detailUrl);
        String epTitle = (entry.episode != null && !entry.episode.trim().isEmpty())
                ? entry.episode.trim()
                : (epNum > 0 ? "Episodio " + epNum : "Episodio");
        holder.tvEpisodeTitle.setText(epTitle);

        // 3. Sub info: "E6 • Dob | Sub" o "E6 • Sub"
        String epLabel = epNum > 0 ? "E" + epNum : epTitle;
        boolean isLat = (entry.fuente != null && entry.fuente.toLowerCase().contains("latino"))
                || (entry.title != null && entry.title.toLowerCase().contains("latino"))
                || (entry.episode != null && entry.episode.toLowerCase().contains("latino"));
        String audioLabel = isLat ? "Dob | Sub" : "Sub";
        holder.tvSubInfo.setText(epLabel + " • " + audioLabel);

        // Badge LAT
        holder.tvLatBadge.setVisibility(isLat ? View.VISIBLE : View.GONE);

        // 4. Progreso y badge "Visto" vs "Xm restantes"
        boolean isWatched = WatchedManager.isWatched(ctx, entry.detailUrl, entry.title);
        long savedProgress = ContinueWatchingManager.getSavedProgressMs(ctx, entry.detailUrl);
        long progressMs = entry.progressMs > 0 ? entry.progressMs : savedProgress;

        if (isWatched) {
            holder.tvBadgeStatus.setText("Visto");
            holder.layoutProgress.setVisibility(View.GONE);
        } else if (progressMs > 1000L) {
            long remainingMs = Math.max(0, ESTIMATED_DURATION_MS - progressMs);
            if (remainingMs < 60000L) {
                holder.tvBadgeStatus.setText("1m restante");
            } else {
                int remMin = (int) Math.round((double) remainingMs / 60000.0);
                holder.tvBadgeStatus.setText(remMin + "m restantes");
            }
            holder.layoutProgress.setVisibility(View.VISIBLE);
            float ratio = Math.min(1.0f, (float) progressMs / ESTIMATED_DURATION_MS);
            setProgressBarWidth(holder.layoutProgress, holder.viewProgressFill, ratio);
        } else {
            holder.tvBadgeStatus.setText("En progreso");
            holder.layoutProgress.setVisibility(View.GONE);
        }

        // 5. Miniatura
        String imageUrl = entry.imageUrl;
        if (imageUrl != null) {
            imageUrl = imageUrl.trim();
            if (imageUrl.isEmpty() || "null".equalsIgnoreCase(imageUrl) || "undefined".equalsIgnoreCase(imageUrl)) {
                imageUrl = null;
            } else if (imageUrl.startsWith("//")) {
                imageUrl = "https:" + imageUrl;
            } else if (imageUrl.startsWith("/")) {
                if ("animeav1".equalsIgnoreCase(entry.fuente) || (entry.detailUrl != null && entry.detailUrl.contains("animeav1.com"))) {
                    imageUrl = "https://animeav1.com" + imageUrl;
                } else {
                    imageUrl = "https://jkanime.net" + imageUrl;
                }
            }
        }

        if (imageUrl != null && !imageUrl.isEmpty()) {
            Glide.with(holder.ivThumb)
                    .load(imageUrl)
                    .apply(GLIDE_OPTS)
                    .into(holder.ivThumb);
        } else {
            Glide.with(holder.ivThumb).clear(holder.ivThumb);
            holder.ivThumb.setImageResource(R.drawable.bg_poster_placeholder);
        }

        // 6. Clics
        holder.itemView.setOnClickListener(v -> {
            if (actionListener != null) {
                actionListener.onItemClick(entry);
            } else {
                openEpisode(entry);
            }
        });

        holder.btnMore.setOnClickListener(v -> showPopupMenu(v, entry, holder.getBindingAdapterPosition()));
    }

    private void setProgressBarWidth(View trackView, View fillView, float ratio) {
        if (trackView == null || fillView == null) return;
        int totalWidth = trackView.getWidth();
        if (totalWidth > 0) {
            ViewGroup.LayoutParams lp = fillView.getLayoutParams();
            lp.width = ratio > 0f ? Math.max(4, (int) (totalWidth * ratio)) : 0;
            fillView.setLayoutParams(lp);
        } else {
            trackView.post(() -> {
                int w = trackView.getWidth();
                if (w <= 0) return;
                ViewGroup.LayoutParams lp = fillView.getLayoutParams();
                lp.width = ratio > 0f ? Math.max(4, (int) (w * ratio)) : 0;
                fillView.setLayoutParams(lp);
            });
        }
    }

    private void showPopupMenu(View anchor, WatchedHistoryManager.WatchedEntry entry, int position) {
        PopupMenu popup = new PopupMenu(ctx, anchor);
        popup.getMenu().add(0, 0, 0, "🎬 Ir al Anime");
        popup.getMenu().add(0, 1, 1, "🗑 Quitar de vistos");

        popup.setOnMenuItemClickListener(menuItem -> {
            int id = menuItem.getItemId();
            if (id == 0) {
                String animeUrl = WatchedManager.getAnimeBaseUrl(entry.detailUrl);
                Intent intent = new Intent(ctx, AnimeDetailActivity.class);
                intent.putExtra("detailUrl", animeUrl);
                AnimeItem item = new AnimeItem(entry.title, entry.episode, entry.imageUrl, entry.detailUrl, 0);
                if (entry.fuente != null) intent.putExtra("fuente", entry.fuente);
                intent.putExtra("animeItem", item);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(intent);
            } else if (id == 1) {
                if (actionListener != null) {
                    actionListener.onRemove(entry, position);
                }
            }
            return true;
        });
        popup.show();
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    public void openEpisode(WatchedHistoryManager.WatchedEntry entry) {
        AnimeItem item = new AnimeItem(
                entry.title,
                entry.episode,
                entry.imageUrl,
                entry.detailUrl,
                0
        );
        if (entry.fuente != null && !entry.fuente.isEmpty()) {
            item.setFuente(entry.fuente);
        }
        ContinueWatchingManager.openEpisode(ctx, item);
    }

    static class VH extends RecyclerView.ViewHolder {
        ImageView ivThumb;
        TextView tvLatBadge;
        TextView tvBadgeStatus;
        View layoutProgress;
        View viewProgressFill;
        TextView tvAnimeTitle;
        TextView tvEpisodeTitle;
        TextView tvSubInfo;
        ImageButton btnMore;

        VH(@NonNull View itemView) {
            super(itemView);
            ivThumb            = itemView.findViewById(R.id.ivWatchedThumb);
            tvLatBadge         = itemView.findViewById(R.id.tvWatchedLatBadge);
            tvBadgeStatus      = itemView.findViewById(R.id.tvWatchedBadgeStatus);
            layoutProgress     = itemView.findViewById(R.id.layoutWatchedProgress);
            viewProgressFill   = itemView.findViewById(R.id.viewProgressFill);
            tvAnimeTitle       = itemView.findViewById(R.id.tvWatchedAnimeTitle);
            tvEpisodeTitle     = itemView.findViewById(R.id.tvWatchedEpisodeTitle);
            tvSubInfo          = itemView.findViewById(R.id.tvWatchedSubInfo);
            btnMore            = itemView.findViewById(R.id.btnWatchedMore);
        }
    }
}
