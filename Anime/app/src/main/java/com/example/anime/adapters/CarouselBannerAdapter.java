package com.example.anime.adapters;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.RequestManager;
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions;
import com.example.anime.R;
import com.example.anime.models.AnimeItem;
import com.example.anime.utils.ArtworkUrls;
import android.graphics.drawable.Drawable;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.engine.GlideException;
import com.bumptech.glide.request.RequestListener;
import com.bumptech.glide.request.target.Target;

import java.util.List;

/**
 * Adapter para el carousel de animes populares/destacados (ViewPager2).
 * Estilo Crunchyroll: imagen a pantalla completa, overlay degradado,
 * título + descripción abajo, sin botón "Ver Ahora".
 * El click en cualquier parte del banner abre el anime.
 */
public class CarouselBannerAdapter extends RecyclerView.Adapter<CarouselBannerAdapter.BannerViewHolder> {

    public static final Object ARTWORK_PAYLOAD = new Object();

    private static final int DOT_ACTIVE_W_DP  = 24;
    private static final int DOT_INACTIVE_W_DP = 7;
    private static final int DOT_H_DP          = 4;
    private static final int DOT_MARGIN_DP     = 3;
    private static final int DOT_ACTIVE_COLOR  = 0xFFFF6600;
    private static final int DOT_INACTIVE_COLOR = 0x55FFFFFF;

    private final Context  context;
    private final List<AnimeItem> animeList;
    private final OnBannerClickListener listener;
    private final RequestManager imageRequests;
    private ArtworkListener artworkListener;

    public interface ArtworkListener {
        void onFailed(AnimeItem item, String url);
        void onReady(AnimeItem item, String url);
    }

    public void setArtworkListener(ArtworkListener listener) { artworkListener = listener; }

    public interface OnBannerClickListener {
        void onBannerClick(AnimeItem anime);
        // onWatchNowClick eliminado — ya no hay botón Ver Ahora
    }

    public CarouselBannerAdapter(Context context, List<AnimeItem> animeList,
                                 OnBannerClickListener listener) {
        this.context   = context;
        this.animeList = animeList;
        this.listener  = listener;
        this.imageRequests = Glide.with(context);
    }

    @NonNull
    @Override
    public BannerViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context)
                .inflate(R.layout.item_carousel_banner, parent, false);
        return new BannerViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull BannerViewHolder holder, int position) {
        if (animeList == null || animeList.isEmpty()) return;

        // Índice real usando módulo para el infinite scroll
        int realIndex = position % animeList.size();
        AnimeItem anime = animeList.get(realIndex);
        bindArtwork(holder, anime);

        // ── Título ──────────────────────────────────────────────
        String title = anime.getTitulo() != null ? anime.getTitulo() : "";
        holder.tvBannerTitle.setText(title);

        // ── Descripción ─────────────────────────────────────────
        String desc = "";
        if (anime.getSinopsis() != null && !anime.getSinopsis().isEmpty()) {
            desc = anime.getSinopsis().length() > 100
                    ? anime.getSinopsis().substring(0, 100).trim() + "…"
                    : anime.getSinopsis();
        }
        holder.tvBannerDesc.setText(desc);
        holder.tvBannerDesc.setVisibility(desc.isEmpty() ? View.GONE : View.VISIBLE);

        // ── Badge de géneros (si el AnimeItem tiene géneros) ────
        String generos = buildGenreBadge(anime);
        if (!generos.isEmpty()) {
            holder.tvBannerGenres.setText(generos);
            holder.tvBannerGenres.setVisibility(View.VISIBLE);
        } else {
            holder.tvBannerGenres.setVisibility(View.GONE);
        }

        // ── Ocultar dots individuales (ahora son fijos en HomeFragment) ──
        if (holder.dotsContainer != null) {
            holder.dotsContainer.setVisibility(View.GONE);
        }

        // ── Click en todo el banner ─────────────────────────────
        holder.itemView.setOnClickListener(v -> {
            if (listener != null) listener.onBannerClick(anime);
        });
    }

    @Override
    public void onBindViewHolder(@NonNull BannerViewHolder holder, int position,
            @NonNull List<Object> payloads) {
        if (payloads.contains(ARTWORK_PAYLOAD) && !animeList.isEmpty()) {
            bindArtwork(holder, animeList.get(position % animeList.size()));
        } else onBindViewHolder(holder, position);
    }

    private void bindArtwork(BannerViewHolder holder, AnimeItem anime) {
        final String imageUrl = anime.getImagenUrl() == null ? "" : anime.getImagenUrl();
        holder.boundAnime = anime;
        holder.boundUrl = imageUrl;
        // ── Imagen (HD 32 bits y cache) ─────────────────────────
        holder.ivBanner.setScaleType(ImageView.ScaleType.CENTER_CROP);

        if (!ArtworkUrls.isUsable(imageUrl)) {
            imageRequests.clear(holder.ivBanner);
            holder.ivBanner.setImageResource(R.color.background_dark);
            reportArtwork(holder, anime, imageUrl, false);
        } else {
            imageRequests
                    .load(imageUrl)
                    .format(com.bumptech.glide.load.DecodeFormat.PREFER_ARGB_8888)
                    .diskCacheStrategy(com.bumptech.glide.load.engine.DiskCacheStrategy.ALL)
                    .priority(com.bumptech.glide.Priority.HIGH)
                    .centerCrop()
                    .transition(DrawableTransitionOptions.withCrossFade(250))
                    .placeholder(R.color.background_dark)
                    .error(R.color.background_dark)
                    .listener(new RequestListener<Drawable>() {
                        @Override public boolean onLoadFailed(@Nullable GlideException error, Object model,
                                Target<Drawable> target, boolean first) {
                            reportArtwork(holder, anime, imageUrl, false);
                            return false;
                        }
                        @Override public boolean onResourceReady(Drawable image, Object model, Target<Drawable> target,
                                DataSource source, boolean first) {
                            reportArtwork(holder, anime, imageUrl, true);
                            return false;
                        }
                    })
                    .into(holder.ivBanner);
        }

    }

    @Override
    public void onViewRecycled(@NonNull BannerViewHolder holder) {
        holder.boundAnime = null;
        holder.boundUrl = "";
        imageRequests.clear(holder.ivBanner);
        super.onViewRecycled(holder);
    }

    private void reportArtwork(BannerViewHolder holder, AnimeItem item, String url, boolean ready) {
        // Glide disallows starting another request from inside a completion listener.
        holder.ivBanner.post(() -> {
            if (artworkListener == null || holder.boundAnime != item || !url.equals(holder.boundUrl)) return;
            if (ready) artworkListener.onReady(item, url);
            else artworkListener.onFailed(item, url);
        });
    }

    @Override
    public int getItemCount() {
        if (animeList == null || animeList.isEmpty()) return 0;
        return Integer.MAX_VALUE; // Infinite scroll
    }

    // ── Helpers ─────────────────────────────────────────────────────────────

    private String buildGenreBadge(AnimeItem anime) {
        // Si AnimeItem tiene campo géneros úsalo; sino construimos algo a partir
        // del episodio o dejamos vacío para no mostrar nada forzado.
        if (anime.getEpisodio() != null && !anime.getEpisodio().isEmpty()) {
            // Mostrar el episodio como badge secundario si no hay géneros
            return anime.getEpisodio().toUpperCase();
        }
        return "";
    }

    private void buildDots(LinearLayout container, int realIndex) {
        container.removeAllViews();
        if (animeList == null || animeList.size() <= 1) return;

        float density = context.getResources().getDisplayMetrics().density;
        int dotH   = (int)(DOT_H_DP   * density);
        int margin = (int)(DOT_MARGIN_DP * density);

        int total = Math.min(animeList.size(), 8); // máximo 8 dots visibles
        int active = realIndex % total;

        for (int i = 0; i < total; i++) {
            boolean isActive = (i == active);
            int dotW = (int)((isActive ? DOT_ACTIVE_W_DP : DOT_INACTIVE_W_DP) * density);

            View dot = new View(context);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dotW, dotH);
            lp.setMargins(margin, 0, margin, 0);
            dot.setLayoutParams(lp);

            GradientDrawable shape = new GradientDrawable();
            shape.setShape(GradientDrawable.RECTANGLE);
            shape.setCornerRadius(dotH / 2f);
            shape.setColor(isActive ? DOT_ACTIVE_COLOR : DOT_INACTIVE_COLOR);
            dot.setBackground(shape);

            container.addView(dot);
        }
    }

    // ── ViewHolder ───────────────────────────────────────────────────────────

    public static class BannerViewHolder extends RecyclerView.ViewHolder {
        AnimeItem boundAnime;
        String boundUrl = "";
        ImageView   ivBanner;
        TextView    tvBannerTitle;
        TextView    tvBannerDesc;
        TextView    tvBannerGenres;
        LinearLayout dotsContainer;

        public BannerViewHolder(@NonNull View itemView) {
            super(itemView);
            ivBanner       = itemView.findViewById(R.id.ivBanner);
            tvBannerTitle  = itemView.findViewById(R.id.tvBannerTitle);
            tvBannerDesc   = itemView.findViewById(R.id.tvBannerDesc);
            tvBannerGenres = itemView.findViewById(R.id.tvBannerGenres);
            dotsContainer  = itemView.findViewById(R.id.dotsContainer);
        }
    }
}
