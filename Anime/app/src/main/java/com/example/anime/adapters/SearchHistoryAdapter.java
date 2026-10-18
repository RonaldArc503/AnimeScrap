package com.example.anime.adapters;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.anime.R;

import java.util.List;

/**
 * Adaptador para listar las búsquedas recientes del usuario.
 */
public class SearchHistoryAdapter extends RecyclerView.Adapter<SearchHistoryAdapter.ViewHolder> {

    public interface OnHistoryClickListener {
        void onHistorySelected(String query);
        void onHistoryRemoved(String query);
    }

    private final Context context;
    private final List<String> historyList;
    private final OnHistoryClickListener listener;

    public SearchHistoryAdapter(Context context, List<String> historyList, OnHistoryClickListener listener) {
        this.context = context;
        this.historyList = historyList;
        this.listener = listener;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(context).inflate(R.layout.item_search_history, parent, false);
        return new ViewHolder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        String item = historyList.get(position);
        holder.tvQuery.setText(item);

        holder.itemView.setOnClickListener(v -> {
            if (listener != null) {
                listener.onHistorySelected(item);
            }
        });

        holder.ibRemove.setOnClickListener(v -> {
            if (listener != null) {
                listener.onHistoryRemoved(item);
            }
        });
    }

    @Override
    public int getItemCount() {
        return historyList.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        TextView tvQuery;
        ImageButton ibRemove;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvQuery = itemView.findViewById(R.id.tvQuery);
            ibRemove = itemView.findViewById(R.id.ibRemove);
        }
    }
}
