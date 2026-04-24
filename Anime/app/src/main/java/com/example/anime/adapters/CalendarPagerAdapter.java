package com.example.anime.adapters;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.anime.R;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.AnimeSchedule;

import java.util.ArrayList;
import java.util.List;

public class CalendarPagerAdapter extends RecyclerView.Adapter<CalendarPagerAdapter.DayViewHolder> {

    private final List<DayData> days = new ArrayList<>();
    private final OnAnimeClickListener listener;

    public interface OnAnimeClickListener {
        void onAnimeClick(AnimeItem anime);
    }

    public static class DayData {
        public String dayName;
        public List<AnimeSchedule> animes;

        public DayData(String dayName, List<AnimeSchedule> animes) {
            this.dayName = dayName;
            this.animes = animes;
        }
    }

    public CalendarPagerAdapter(OnAnimeClickListener listener) {
        this.listener = listener;
    }

    public void setDays(List<DayData> days) {
        this.days.clear();
        this.days.addAll(days);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public DayViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_calendar_day, parent, false);
        return new DayViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull DayViewHolder holder, int position) {
        DayData dayData = days.get(position);
        holder.bind(dayData);
    }

    @Override
    public int getItemCount() {
        return days.size();
    }

    class DayViewHolder extends RecyclerView.ViewHolder {
        private final RecyclerView rvAnimes;
        private AnimeAdapter animeAdapter;

        public DayViewHolder(@NonNull View itemView) {
            super(itemView);
            rvAnimes = itemView.findViewById(R.id.rvAnimes);
            
            // Grid responsivo: 2 columnas en portrait, 3 en landscape
            int spanCount = itemView.getContext().getResources().getConfiguration().orientation == 
                    android.content.res.Configuration.ORIENTATION_LANDSCAPE ? 3 : 2;
            rvAnimes.setLayoutManager(new GridLayoutManager(itemView.getContext(), spanCount));
        }

        public void bind(DayData dayData) {
            // Convertir AnimeSchedule a AnimeItem para el adapter
            List<AnimeItem> animeItems = new ArrayList<>();
            if (dayData.animes != null) {
                for (AnimeSchedule schedule : dayData.animes) {
                    AnimeItem item = new AnimeItem();
                    item.setTitulo(schedule.title);
                    item.setImagenUrl(schedule.imageUrl);
                    item.setDetailUrl(schedule.detailUrl);
                    item.setAnime(true);
                    animeItems.add(item);
                }
            }

            if (animeAdapter == null) {
                animeAdapter = new AnimeAdapter(itemView.getContext(), animeItems, 
                    item -> {
                        if (listener != null) {
                            listener.onAnimeClick(item);
                        }
                    });
                rvAnimes.setAdapter(animeAdapter);
            } else {
                animeAdapter.updateList(animeItems);
            }
        }
    }
}