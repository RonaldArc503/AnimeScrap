package com.example.anime.adapters;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.PopupMenu;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.load.resource.bitmap.CenterCrop;
import com.bumptech.glide.request.RequestOptions;
import com.example.anime.AnimeDetailActivity;
import com.example.anime.ContinueWatchingManager;
import com.example.anime.HomeFragment;
import com.example.anime.R;
import com.example.anime.WatchedHistoryManager;
import com.example.anime.WatchedManager;
import com.example.anime.models.AnimeItem;

import java.util.List;

/**
 * Adapter estilo Netflix para la sección "Continuar viendo".
 * Card 260×180dp con thumbnail, gradiente, tiempo exacto y barra de progreso roja.
 */
public class ContinueWatchingAdapter extends RecyclerView.Adapter<ContinueWatchingAdapter.ViewHolder> {

    // Mismas constantes que EpisodeDetailActivity
    private static final String PREFS_PROGRESS = "video_progress";
    private static final String PREFIX_MS       = "progress_ms_";
    private static final String PREFIX_SEC      = "progress_sec_";

    // 24 minutos = duración estimada de un episodio de anime
    private static final long ESTIMATED_DURATION_MS = 24L * 60L * 1000L;

    private static final RequestOptions GLIDE_OPTIONS = new RequestOptions()
            .placeholder(R.drawable.bg_poster_placeholder)
            .error(R.drawable.bg_poster_placeholder)
            .diskCacheStrategy(DiskCacheStrategy.ALL)
            .transform(new CenterCrop());

    public interface OnItemClickListener { void onItemClick(AnimeItem item); }
    public interface OnWatchedListener   { void onWatched(AnimeItem item); }
    public interface OnRemoveListener    { void onRemove(AnimeItem item); }

    private final Context             context;
    private final List<AnimeItem>     items;
    private final OnItemClickListener clickListener;
    private OnWatchedListener         watchedListener;
    private OnRemoveListener          removeListener;

    public ContinueWatchingAdapter(Context context, List<AnimeItem> items,
                                   OnItemClickListener clickListener) {
        this.context       = context;
        this.items         = items;
        this.clickListener = clickListener;
    }

    public void setOnWatchedListener(OnWatchedListener listener) {
        this.watchedListener = listener;
    }

    public void setOnRemoveListener(OnRemoveListener listener) {
        this.removeListener = listener;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(context)
                .inflate(R.layout.item_continue_watching, parent, false);
        return new ViewHolder(v);
    }

    public static final String PAYLOAD_PROGRESS = "payload_progress";

    public void updateItems(List<AnimeItem> newItems) {
        final List<AnimeItem> incoming = newItems != null ? new java.util.ArrayList<>(newItems) : new java.util.ArrayList<>();
        DiffUtil.DiffResult diffResult = DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override
            public int getOldListSize() {
                return items.size();
            }

            @Override
            public int getNewListSize() {
                return incoming.size();
            }

            @Override
            public boolean areItemsTheSame(int oldItemPosition, int newItemPosition) {
                AnimeItem oldItem = items.get(oldItemPosition);
                AnimeItem newItem = incoming.get(newItemPosition);
                if (oldItem == null || newItem == null) return false;
                String oldUrl = WatchedManager.cleanUrl(oldItem.getDetailUrl());
                String newUrl = WatchedManager.cleanUrl(newItem.getDetailUrl());
                return oldUrl.equals(newUrl);
            }

            @Override
            public boolean areContentsTheSame(int oldItemPosition, int newItemPosition) {
                AnimeItem oldItem = items.get(oldItemPosition);
                AnimeItem newItem = incoming.get(newItemPosition);
                if (oldItem == null || newItem == null) return false;
                if (oldItem.isNewEpisode() != newItem.isNewEpisode()) return false;
                if (Math.abs(oldItem.getProgressMs() - newItem.getProgressMs()) > 2000L) return false;
                if (oldItem.getDurationMs() != newItem.getDurationMs()) return false;
                String oldTitle = oldItem.getTitulo() != null ? oldItem.getTitulo() : "";
                String newTitle = newItem.getTitulo() != null ? newItem.getTitulo() : "";
                if (!oldTitle.equals(newTitle)) return false;
                String oldEp = oldItem.getEpisodio() != null ? oldItem.getEpisodio() : "";
                String newEp = newItem.getEpisodio() != null ? newItem.getEpisodio() : "";
                if (!oldEp.equals(newEp)) return false;
                String oldImg = oldItem.getImagenUrl() != null ? oldItem.getImagenUrl() : "";
                String newImg = newItem.getImagenUrl() != null ? newItem.getImagenUrl() : "";
                return oldImg.equals(newImg);
            }

            @Nullable
            @Override
            public Object getChangePayload(int oldItemPosition, int newItemPosition) {
                AnimeItem oldItem = items.get(oldItemPosition);
                AnimeItem newItem = incoming.get(newItemPosition);
                if (oldItem != null && newItem != null) {
                    if (oldItem.getProgressMs() != newItem.getProgressMs() || oldItem.getDurationMs() != newItem.getDurationMs()) {
                        return PAYLOAD_PROGRESS;
                    }
                }
                return null;
            }
        });

        items.clear();
        items.addAll(incoming);
        diffResult.dispatchUpdatesTo(this);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position, @NonNull List<Object> payloads) {
        if (!payloads.isEmpty()) {
            for (Object p : payloads) {
                if (PAYLOAD_PROGRESS.equals(p)) {
                    bindProgress(holder, items.get(position));
                    return;
                }
            }
        }
        super.onBindViewHolder(holder, position, payloads);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        AnimeItem item = items.get(position);

        holder.tvTitle.setText(item.getTitulo() != null ? item.getTitulo() : "");
        holder.tvEpisode.setText(item.getEpisodio() != null ? item.getEpisodio() : "");

        if (holder.tvContinueBadge != null) {
            holder.tvContinueBadge.setVisibility(item.isNewEpisode() ? View.GONE : View.VISIBLE);
        }
        if (holder.tvContinueSource != null) {
            String source = item.getFuente() != null && !item.getFuente().isEmpty()
                    ? item.getFuente()
                    : com.example.anime.tracking.WatchTrackingRepository.source(item.getDetailUrl());
            if (source != null && !source.isEmpty()) {
                holder.tvContinueSource.setVisibility(View.VISIBLE);
                holder.tvContinueSource.setText("animeav1".equalsIgnoreCase(source) ? "AV1"
                        : "jkanime".equalsIgnoreCase(source) ? "JKAnime"
                        : "animev1".equalsIgnoreCase(source) ? "AnimeV1"
                        : "latinoyt".equalsIgnoreCase(source) ? "LatinoYT" : source);
            } else {
                holder.tvContinueSource.setVisibility(View.GONE);
            }
        }

        if (holder.tvNewBadge != null) {
            holder.tvNewBadge.setVisibility(item.isNewEpisode() ? View.VISIBLE : View.GONE);
        }

        if (holder.tvEpisode != null) {
            String subtitle = item.getEpisodio();
            holder.tvEpisode.setVisibility(
                    subtitle != null && !subtitle.isEmpty() ? View.VISIBLE : View.GONE);
            holder.tvEpisode.setText(subtitle);
        }

        if (holder.tvLatBadge != null) {
            holder.tvLatBadge.setVisibility(View.GONE);
        }

        // Thumbnail
        String imageUrl = item.getImagenUrl();
        if (imageUrl != null) {
            imageUrl = imageUrl.trim();
            if (imageUrl.isEmpty() || imageUrl.equalsIgnoreCase("null") || imageUrl.equalsIgnoreCase("undefined")) {
                imageUrl = null;
            } else if (imageUrl.startsWith("//")) {
                imageUrl = "https:" + imageUrl;
            } else if (imageUrl.startsWith("/")) {
                if ("animeav1".equalsIgnoreCase(item.getFuente()) || (item.getDetailUrl() != null && item.getDetailUrl().contains("animeav1.com"))) {
                    imageUrl = "https://animeav1.com" + imageUrl;
                } else {
                    imageUrl = "https://jkanime.net" + imageUrl;
                }
            }
        }

        if (imageUrl != null && !imageUrl.isEmpty()) {
            Glide.with(holder.ivThumbnail)
                    .load(imageUrl)
                    .apply(GLIDE_OPTIONS)
                    .into(holder.ivThumbnail);
        } else {
            holder.ivThumbnail.setImageResource(R.drawable.bg_poster_placeholder);
        }

        // Progreso en memoria sin I/O en UI thread
        bindProgress(holder, item);

        holder.itemView.setOnClickListener(v -> {
            if (clickListener != null) clickListener.onItemClick(item);
        });

        if (holder.btnMore != null) {
            holder.btnMore.setOnClickListener(v -> showPopupMenu(v, item));
        }
    }

    private void bindProgress(ViewHolder holder, AnimeItem item) {
        long progressMs = item.getProgressMs();
        long actualDurationMs = item.getDurationMs();
        long effectiveDuration = actualDurationMs > 0L ? actualDurationMs : ESTIMATED_DURATION_MS;

        if (progressMs > 1000L) {
            holder.tvTime.setVisibility(View.VISIBLE);
            String currentStr = ContinueWatchingManager.formatTime(progressMs);
            String totalStr = ContinueWatchingManager.formatTime(effectiveDuration);
            int percent = (int) Math.min(100L, (progressMs * 100L) / effectiveDuration);
            if (percent > 0) {
                holder.tvTime.setText(currentStr + " / " + totalStr + " (" + percent + "%)");
            } else {
                holder.tvTime.setText(currentStr + " / " + totalStr);
            }
            float ratio = Math.min(1f, (float) progressMs / effectiveDuration);
            setProgressBarWidth(holder.viewProgressFill, ratio);
        } else {
            holder.tvTime.setVisibility(View.GONE);
            setProgressBarWidth(holder.viewProgressFill, 0f);
        }
    }

    @Override
    public int getItemCount() { return items.size(); }

    // ─────────────────────────────────────────────────────────────
    // Popup menu
    // ─────────────────────────────────────────────────────────────

    private void showPopupMenu(View anchor, AnimeItem item) {
        PopupMenu popup = new PopupMenu(context, anchor);
        popup.getMenu().add(0, 0, 0, "✓ Marcar como visto");
        popup.getMenu().add(0, 1, 1, "🗑 Quitar de la lista");
        popup.getMenu().add(0, 2, 2, "🎬 Ir al Anime");

        popup.setOnMenuItemClickListener(menuItem -> {
            int id = menuItem.getItemId();
            if (id == 0) {
                WatchedManager.markWatched(context, item.getDetailUrl(), item.getTitulo());
                WatchedHistoryManager.addWatchedEpisode(
                        context,
                        item,
                        ContinueWatchingManager.getSavedProgressMs(context, item.getDetailUrl())
                );
                HomeFragment.removeFromHistory(context, item);
                Toast.makeText(context, "✓ Marcado como visto", Toast.LENGTH_SHORT).show();
                if (watchedListener != null) watchedListener.onWatched(item);
            } else if (id == 1) {
                HomeFragment.dismissFromHistory(context, item);
                Toast.makeText(context, "Quitado de la lista", Toast.LENGTH_SHORT).show();
                if (removeListener != null) removeListener.onRemove(item);
            } else {
                String animeUrl = getAnimeBaseUrl(item.getDetailUrl());
                Intent intent = new Intent(context, AnimeDetailActivity.class);
                intent.putExtra("detailUrl", animeUrl);
                intent.putExtra("animeItem", item);
                if (item.getFuente() != null) intent.putExtra("fuente", item.getFuente());
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(intent);
            }
            return true;
        });
        popup.show();
    }

    // ─────────────────────────────────────────────────────────────
    // Lectura de progreso
    // Replica exactamente getNormalizedEpisodeIdentity() de EpisodeDetailActivity
    // ─────────────────────────────────────────────────────────────

    /**
     * Lee el progreso guardado usando la misma lógica de claves que EpisodeDetailActivity.
     *
     * EpisodeDetailActivity guarda con getProgressMsKey(url) que usa
     * getNormalizedEpisodeIdentity(url):
     *   → trim → quita query → quita hash → quita trailing slashes
     *
     * Fallbacks para datos guardados en formatos anteriores.
     */
    private long getSavedProgressMs(String detailUrl) {
        if (detailUrl == null || detailUrl.trim().isEmpty()) return 0L;

        SharedPreferences prefs = context.getSharedPreferences(PREFS_PROGRESS, Context.MODE_PRIVATE);

        // ── Limpiar URL primero (quita " animeav1", espacios, etc.) ──
        String cleanUrl  = WatchedManager.cleanUrl(detailUrl);
        String identity  = normalizeIdentity(cleanUrl);   // = getNormalizedEpisodeIdentity

        // 1. Clave principal (la que usa EpisodeDetailActivity al guardar)
        if (identity != null && !identity.isEmpty()) {
            long ms = prefs.getLong(PREFIX_MS + identity, 0L);
            if (ms > 0) return ms;
        }

        // 2. Legacy: clave con URL limpia tal cual (sin trailing slash)
        if (!cleanUrl.isEmpty()) {
            long ms = prefs.getLong(PREFIX_MS + cleanUrl, 0L);
            if (ms > 0) return ms;
        }

        // 3. Clave con URL original (por si se guardó antes del fix)
        long ms = prefs.getLong(PREFIX_MS + detailUrl, 0L);
        if (ms > 0) return ms;

        // 4. Segundos con identity normalizada
        if (identity != null && !identity.isEmpty()) {
            float sec = prefs.getFloat(PREFIX_SEC + identity, 0f);
            if (sec > 0) return (long)(sec * 1000f);
        }

        // 5. Segundos con URL limpia
        if (!cleanUrl.isEmpty()) {
            float sec = prefs.getFloat(PREFIX_SEC + cleanUrl, 0f);
            if (sec > 0) return (long)(sec * 1000f);
        }

        // 6. Float directo por URL (formato muy antiguo)
        float secDirect = prefs.getFloat(cleanUrl.isEmpty() ? detailUrl : cleanUrl, 0f);
        if (secDirect > 0) return (long)(secDirect * 1000f);

        // 7. Float directo con URL original como última opción
        secDirect = prefs.getFloat(detailUrl, 0f);
        if (secDirect > 0) return (long)(secDirect * 1000f);

        return 0L;
    }

    /**
     * Replica getNormalizedEpisodeIdentity(String) de EpisodeDetailActivity:
     * trim → quita query → quita hash → quita trailing slash(es).
     * NO convierte a minúsculas (EpisodeDetailActivity tampoco lo hace).
     */
    private String normalizeIdentity(String url) {
        if (url == null) return null;
        String clean = url.trim();
        int q = clean.indexOf('?'); if (q >= 0) clean = clean.substring(0, q);
        int h = clean.indexOf('#'); if (h >= 0) clean = clean.substring(0, h);
        while (clean.endsWith("/")) clean = clean.substring(0, clean.length() - 1);
        return clean;
    }

    // ─────────────────────────────────────────────────────────────
    // UI helpers
    // ─────────────────────────────────────────────────────────────

    private void setProgressBarWidth(View fillView, float ratio) {
        if (fillView == null) return;
        ViewGroup parent = (ViewGroup) fillView.getParent();
        if (parent != null && parent.getWidth() > 0) {
            int total = parent.getWidth();
            ViewGroup.LayoutParams lp = fillView.getLayoutParams();
            int newWidth = ratio > 0f ? Math.max(4, (int)(total * ratio)) : 0;
            if (lp.width != newWidth) {
                lp.width = newWidth;
                fillView.setLayoutParams(lp);
            }
        } else {
            fillView.post(() -> {
                ViewGroup p = (ViewGroup) fillView.getParent();
                if (p == null) return;
                int total = p.getWidth();
                if (total <= 0) return;
                ViewGroup.LayoutParams lp = fillView.getLayoutParams();
                int newWidth = ratio > 0f ? Math.max(4, (int)(total * ratio)) : 0;
                if (lp.width != newWidth) {
                    lp.width = newWidth;
                    fillView.setLayoutParams(lp);
                }
            });
        }
    }

    private String formatTime(long ms) {
        long s = ms / 1000, m = s / 60, h = m / 60;
        s %= 60; m %= 60;
        return h > 0
                ? String.format("%d:%02d:%02d", h, m, s)
                : String.format("%02d:%02d", m, s);
    }

    private String getAnimeBaseUrl(String detailUrl) {
        return WatchedManager.getAnimeBaseUrl(detailUrl);
    }

    // ─────────────────────────────────────────────────────────────
    // ViewHolder
    // ─────────────────────────────────────────────────────────────

    static class ViewHolder extends RecyclerView.ViewHolder {
        ImageView   ivThumbnail;
        TextView    tvTitle;
        TextView    tvEpisode;
        TextView    tvTime;
        TextView    tvNewBadge;
        TextView    tvLatBadge;
        TextView    tvContinueBadge;
        TextView    tvContinueSource;
        View        viewProgressFill;
        ImageButton btnMore;

        ViewHolder(@NonNull View v) {
            super(v);
            ivThumbnail      = v.findViewById(R.id.ivContinueThumbnail);
            tvTitle          = v.findViewById(R.id.tvContinueTitle);
            tvEpisode        = v.findViewById(R.id.tvContinueEpisode);
            tvTime           = v.findViewById(R.id.tvContinueTime);
            tvNewBadge       = v.findViewById(R.id.tvNewBadge);
            tvLatBadge       = v.findViewById(R.id.tvContinueLatBadge);
            tvContinueBadge  = v.findViewById(R.id.tvContinueBadge);
            tvContinueSource = v.findViewById(R.id.tvContinueSource);
            viewProgressFill = v.findViewById(R.id.viewProgressFill);
            btnMore          = v.findViewById(R.id.btnContinueMore);
        }
    }
}
