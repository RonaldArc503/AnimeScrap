package com.example.anime.adapters;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.anime.R;
import com.example.anime.models.AnimeItem;
import com.google.android.material.button.MaterialButton;

import java.util.List;

/**
 * Adapter para el carousel de animes populares/destacados (ViewPager2)
 */
public class CarouselBannerAdapter extends RecyclerView.Adapter<CarouselBannerAdapter.BannerViewHolder> {

    private final Context context;
    private final List<AnimeItem> animeList;
    private final OnBannerClickListener listener;

    public interface OnBannerClickListener {
        void onBannerClick(AnimeItem anime);
        void onWatchNowClick(AnimeItem anime);
    }

    public CarouselBannerAdapter(Context context, List<AnimeItem> animeList, OnBannerClickListener listener) {
        this.context = context;
        this.animeList = animeList;
        this.listener = listener;
    }

    @NonNull
    @Override
    public BannerViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.item_carousel_banner, parent, false);
        return new BannerViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull BannerViewHolder holder, int position) {
        if (animeList == null || animeList.isEmpty()) return;

        // Usar modulo para infinite scroll
        AnimeItem anime = animeList.get(position % animeList.size());

        // Cargar imagen del banner/poster
        Glide.with(context)
                .load(anime.getImagenUrl())
                .centerCrop()
                .into(holder.ivBanner);

        // Configurar textos
        String title = anime.getTitulo() != null ? anime.getTitulo() : "Anime";
        holder.tvBannerTitle.setText(title);

        // Descripción: si tiene sinopsis, usarla; sino, mostrar "Nuevo episodio disponible"
        String desc = "Nuevo episodio disponible";
        if (anime.getSinopsis() != null && !anime.getSinopsis().isEmpty()) {
            desc = anime.getSinopsis().length() > 80 
                    ? anime.getSinopsis().substring(0, 80) + "..." 
                    : anime.getSinopsis();
        }
        holder.tvBannerDesc.setText(desc);

        // Click en el banner
        holder.ivBanner.setOnClickListener(v -> {
            if (listener != null) listener.onBannerClick(anime);
        });

        // Click en el botón "Ver Ahora"
        holder.btnWatchNow.setOnClickListener(v -> {
            if (listener != null) listener.onWatchNowClick(anime);
        });
    }

    @Override
    public int getItemCount() {
        // Si hay animes, retornar un número grande para infinite scroll
        // En la práctica, usaremos modulo en onBindViewHolder
        if (animeList == null || animeList.isEmpty()) return 0;
        return Integer.MAX_VALUE;  // Infinite scroll
    }

    public static class BannerViewHolder extends RecyclerView.ViewHolder {
        ImageView ivBanner;
        TextView tvBannerTitle;
        TextView tvBannerDesc;
        MaterialButton btnWatchNow;

        public BannerViewHolder(@NonNull View itemView) {
            super(itemView);
            ivBanner = itemView.findViewById(R.id.ivBanner);
            tvBannerTitle = itemView.findViewById(R.id.tvBannerTitle);
            tvBannerDesc = itemView.findViewById(R.id.tvBannerDesc);
            btnWatchNow = itemView.findViewById(R.id.btnWatchNow);
        }
    }
}
