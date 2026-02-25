package com.example.anime.adapters;

import android.content.Intent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.recyclerview.widget.RecyclerView;
import com.bumptech.glide.Glide;
import com.example.anime.R;
import com.example.anime.models.AnimeSchedule;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class CalendarAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
    private static final int TYPE_HEADER = 0;
    private static final int TYPE_ITEM = 1;
    private final List<Object> items;

    public CalendarAdapter(Map<String, List<AnimeSchedule>> scheduleMap) {
        items = new ArrayList<>();
        for (Map.Entry<String, List<AnimeSchedule>> entry : scheduleMap.entrySet()) {
            items.add(entry.getKey()); // Header (día)
            items.addAll(entry.getValue()); // Items (animes)
        }
    }

    @Override
    public int getItemViewType(int position) {
        return items.get(position) instanceof String ? TYPE_HEADER : TYPE_ITEM;
    }

    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
        if (viewType == TYPE_HEADER) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_calendar_header, parent, false);
            return new HeaderViewHolder(v);
        } else {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_calendar_anime, parent, false);
            return new AnimeViewHolder(v);
        }
    }

    @Override
    public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {
        if (getItemViewType(position) == TYPE_HEADER) {
            ((HeaderViewHolder) holder).bind((String) items.get(position));
        } else {
            ((AnimeViewHolder) holder).bind((AnimeSchedule) items.get(position));
        }
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    public static class HeaderViewHolder extends RecyclerView.ViewHolder {
        public HeaderViewHolder(View itemView) { super(itemView); }
        public void bind(String day) {
            ((TextView) itemView.findViewById(R.id.tvDayHeader)).setText(day);
        }
    }

    public static class AnimeViewHolder extends RecyclerView.ViewHolder {
        public AnimeViewHolder(View itemView) { super(itemView); }
        public void bind(AnimeSchedule anime) {
            ((TextView) itemView.findViewById(R.id.tvAnimeTitle)).setText(anime.title);
            ImageView img = itemView.findViewById(R.id.imgAnime);
            Glide.with(itemView.getContext()).load(anime.imageUrl).into(img);
            itemView.setOnClickListener(v -> {
                Intent intent = new Intent(itemView.getContext(), com.example.anime.AnimeDetailActivity.class);
                intent.putExtra("detailUrl", anime.detailUrl);
                itemView.getContext().startActivity(intent);
            });
        }
    }
}
