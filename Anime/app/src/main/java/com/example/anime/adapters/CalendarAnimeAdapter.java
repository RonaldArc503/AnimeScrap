package com.example.anime.adapters;

import android.content.Context;
import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.load.resource.bitmap.CenterCrop;
import com.bumptech.glide.load.resource.bitmap.RoundedCorners;
import com.example.anime.calendar.CalendarPosterStore;
import com.bumptech.glide.request.RequestOptions;
import com.example.anime.FavoritesManager;
import com.example.anime.R;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.AnimeSchedule;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Adaptador especializado para las tarjetas del Calendario de Emisiones.
 * Proporciona renderizado instantáneo, caching agresivo de Glide (DiskCacheStrategy.ALL)
 * y preloading proactivo de imágenes para eliminar pantallas de carga y parpadeos.
 */
public class CalendarAnimeAdapter extends RecyclerView.Adapter<CalendarAnimeAdapter.CalendarViewHolder> {
    private static final Object FAVORITE_PAYLOAD = new Object();

    private static final RequestOptions GLIDE_OPTIONS = new RequestOptions()
            .placeholder(R.drawable.bg_poster_placeholder)
            .error(R.drawable.bg_poster_placeholder)
            .diskCacheStrategy(DiskCacheStrategy.ALL)
            .transform(new CenterCrop(), new RoundedCorners(14));

    public interface OnCalendarAnimeClickListener {
        void onAnimeClick(AnimeItem anime);
        void onCalendarFavoriteClick(AnimeItem anime);
        boolean isCalendarFavorite(AnimeItem anime);
    }

    public static RequestOptions posterPreloadOptions(int width, int height) {
        return GLIDE_OPTIONS.clone().override(Math.max(1, width), Math.max(1, height));
    }

    public static int posterWidth(RecyclerView list) {
        int spans = list.getLayoutManager() instanceof androidx.recyclerview.widget.GridLayoutManager
                ? ((androidx.recyclerview.widget.GridLayoutManager) list.getLayoutManager()).getSpanCount() : 2;
        int viewport = list.getWidth() > 0 ? list.getWidth() : list.getResources().getDisplayMetrics().widthPixels;
        return Math.max(1, (viewport - list.getPaddingLeft() - list.getPaddingRight()) / spans
                - Math.round(12 * list.getResources().getDisplayMetrics().density));
    }

    public static int posterHeight(Context context) {
        return Math.max(1, Math.round(252 * context.getResources().getDisplayMetrics().density));
    }

    private final Context context;
    private final List<AnimeItem> items;
    private final OnCalendarAnimeClickListener listener;

    public CalendarAnimeAdapter(Context context, List<AnimeItem> items, OnCalendarAnimeClickListener listener) {
        this.context = context;
        this.items = items != null ? new ArrayList<>(items) : new ArrayList<>();
        this.listener = listener;
    }

    @NonNull
    @Override
    public CalendarViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_calendar_anime_card, parent, false);
        CalendarViewHolder holder = new CalendarViewHolder(view);
        holder.posterWidth = parent instanceof RecyclerView ? posterWidth((RecyclerView) parent)
                : Math.max(1, parent.getResources().getDisplayMetrics().widthPixels / 2);
        return holder;
    }

    @Override
    public void onBindViewHolder(@NonNull CalendarViewHolder holder, int position) {
        AnimeItem item = items.get(position);

        // Título del anime
        String title = item.getTitulo() != null ? item.getTitulo() : "Sin título";
        holder.tvTitle.setText(title);

        // Subtítulo / día o estado
        if (item.getEpisodio() != null && !item.getEpisodio().isEmpty()) {
            holder.tvSubtitle.setText(item.getEpisodio());
        } else {
            holder.tvSubtitle.setText("📅 Emisión Semanal");
        }

        // Estado (badge)
        if (title.toLowerCase().contains("concluido") || (item.getEpisodio() != null && item.getEpisodio().toLowerCase().contains("concluido"))) {
            holder.tvStatusBadge.setText("FINALIZADO");
            holder.tvStatusBadge.setTextColor(Color.parseColor("#FFAB91"));
        } else {
            holder.tvStatusBadge.setText("anilist".equals(item.getFuente()) ? "EMISIÓN PREVISTA" : "EN EMISIÓN");
            holder.tvStatusBadge.setTextColor(Color.parseColor("#A5D6A7"));
        }

        // Estado del botón de favoritos
        holder.btnFavorite.animate().cancel();
        holder.btnFavorite.setScaleX(1.0f);
        holder.btnFavorite.setScaleY(1.0f);
        boolean isFav = "anilist".equals(item.getFuente()) && listener != null
                ? listener.isCalendarFavorite(item) : FavoritesManager.isFavorite(context, item);
        bindFavorite(holder, isFav);

        holder.btnFavorite.setOnClickListener(v -> {
            if ("anilist".equals(item.getFuente())) {
                if (listener != null) listener.onCalendarFavoriteClick(item);
                return;
            }
            boolean wasFav = FavoritesManager.isFavorite(context, item);
            boolean newFavState = !wasFav;
            if (wasFav) {
                FavoritesManager.removeFavorite(context, item);
                Toast.makeText(context, "Quitado de favoritos", Toast.LENGTH_SHORT).show();
            } else {
                FavoritesManager.addFavorite(context, item);
                Toast.makeText(context, "❤️ Agregado a favoritos", Toast.LENGTH_SHORT).show();
            }

            // Animación pop elástica
            holder.btnFavorite.animate()
                    .scaleX(0.7f).scaleY(0.7f)
                    .setDuration(90)
                    .withEndAction(() -> {
                        bindFavorite(holder, newFavState);
                        holder.btnFavorite.animate()
                                .scaleX(1.3f).scaleY(1.3f)
                                .setDuration(160)
                                .setInterpolator(new android.view.animation.OvershootInterpolator(2.8f))
                                .withEndAction(() -> holder.btnFavorite.animate()
                                        .scaleX(1.0f).scaleY(1.0f)
                                        .setDuration(100)
                                        .start())
                                .start();
                    })
                    .start();
        });

        Object posterRequest = new Object();
        holder.posterRequest = posterRequest;
        Glide.with(holder.ivThumbnail).clear(holder.ivThumbnail);
        holder.ivThumbnail.setImageResource(R.drawable.bg_poster_placeholder);
        CalendarPosterStore.getInstance(context).get(item.getImagenUrl(), file -> {
            if (holder.posterRequest != posterRequest || file == null) return;
            if (context instanceof android.app.Activity && ((android.app.Activity) context).isDestroyed()) return;
            int width = holder.itemView.getParent() instanceof RecyclerView
                    ? posterWidth((RecyclerView) holder.itemView.getParent()) : holder.posterWidth;
            Glide.with(holder.ivThumbnail).load(file).apply(posterPreloadOptions(width, posterHeight(context)))
                    .dontAnimate().into(holder.ivThumbnail);
        });

        // Clic en la tarjeta
        holder.itemView.setOnClickListener(v -> {
            if (listener != null) {
                listener.onAnimeClick(item);
            }
        });
    }

    @Override public void onBindViewHolder(@NonNull CalendarViewHolder holder, int position, @NonNull List<Object> payloads) {
        if (payloads.contains(FAVORITE_PAYLOAD)) {
            AnimeItem item = items.get(position);
            boolean favorite = "anilist".equals(item.getFuente()) && listener != null
                    ? listener.isCalendarFavorite(item) : FavoritesManager.isFavorite(context, item);
            bindFavorite(holder, favorite);
        } else onBindViewHolder(holder, position);
    }

    public void refreshFavoriteButtons() {
        if (!items.isEmpty()) notifyItemRangeChanged(0, items.size(), FAVORITE_PAYLOAD);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    public void updateList(List<AnimeItem> newItems) {
        this.items.clear();
        if (newItems != null) {
            this.items.addAll(newItems);
        }
        notifyDataSetChanged();
    }

    @Override public void onViewRecycled(@NonNull CalendarViewHolder holder) {
        holder.posterRequest = null;
        // Fragment teardown can recycle cards after their Activity has been destroyed.
        Glide.with(context.getApplicationContext()).clear(holder.ivThumbnail);
        super.onViewRecycled(holder);
    }

    /**
     * Pre-carga de posters en la caché de Glide (disco y memoria)
     * para que al cambiar de día las imágenes aparezcan de inmediato.
     */
    public static void preloadAllWeekPosters(Context appContext, Map<String, List<AnimeSchedule>> fullSchedule) {
        if (appContext == null || fullSchedule == null) return;
        try {
            for (List<AnimeSchedule> dayList : fullSchedule.values()) {
                if (dayList == null) continue;
                for (AnimeSchedule schedule : dayList) {
                    if (schedule != null && schedule.imageUrl != null && !schedule.imageUrl.isEmpty()) {
                        CalendarPosterStore.getInstance(appContext).get(schedule.imageUrl, null);
                    }
                }
            }
        } catch (Exception ignored) {}
    }

    private void bindFavorite(CalendarViewHolder holder, boolean isFav) {
        if (holder.favoriteBound && holder.favorite == isFav) return;
        holder.favoriteBound = true;
        holder.favorite = isFav;
        ImageButton btn = holder.btnFavorite;
        btn.setImageResource(isFav ? R.drawable.ic_favorite : R.drawable.ic_favorite_border);
        int tint = isFav ? Color.parseColor("#FF6584") : Color.parseColor("#D0D0E2");
        btn.setImageTintList(android.content.res.ColorStateList.valueOf(tint));
    }

    static class CalendarViewHolder extends RecyclerView.ViewHolder {
        final ImageView ivThumbnail;
        final TextView tvTitle;
        final TextView tvSubtitle;
        final TextView tvStatusBadge;
        final ImageButton btnFavorite;
        boolean favoriteBound;
        boolean favorite;
        Object posterRequest;
        int posterWidth;

        CalendarViewHolder(@NonNull View itemView) {
            super(itemView);
            ivThumbnail = itemView.findViewById(R.id.ivThumbnail);
            tvTitle = itemView.findViewById(R.id.tvTitle);
            tvSubtitle = itemView.findViewById(R.id.tvSubtitle);
            tvStatusBadge = itemView.findViewById(R.id.tvStatusBadge);
            btnFavorite = itemView.findViewById(R.id.btnFavorite);
        }
    }
}
