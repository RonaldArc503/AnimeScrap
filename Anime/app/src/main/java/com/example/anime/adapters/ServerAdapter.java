package com.example.anime.adapters;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.anime.R;
import com.example.anime.models.Server;
import com.google.android.material.card.MaterialCardView;

import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * Adapter para servidores de video.
 * Mantiene los estados de reproducción al filtrar la cuadrícula por fuente.
 */
public class ServerAdapter extends RecyclerView.Adapter<ServerAdapter.ServerViewHolder> {

    private static final String LATINO_LABEL =
            "(?:(?:espa[nñ]ol\\s+)?latino(?:\\s*\\(doblado\\))?|lat|dub|doblado)";
    private static final String SUBTITLE_LABEL =
            "(?:(?:japon[eé]s\\s+)?sub(?:titulado)?|sub\\.?\\s+espa[nñ]ol|japon[eé]s\\s*\\(subtitulado\\))";
    private static final Pattern LATINO_SUFFIX = languageSuffix(LATINO_LABEL);
    private static final Pattern SUBTITLE_SUFFIX = languageSuffix(SUBTITLE_LABEL);
    private static final Pattern MIXED_SUFFIX = languageSuffix(
            LATINO_LABEL + "\\s*/\\s*" + SUBTITLE_LABEL + "|" + SUBTITLE_LABEL + "\\s*/\\s*" + LATINO_LABEL);

    /** Estados posibles de un servidor */
    public enum ServerState {
        NORMAL,     // No probado aún
        SELECTED,   // Seleccionado por el usuario (cargando)
        ACTIVE,     // Reproduciendo correctamente
        ERROR       // Falló al cargar
    }

    private final Context context;
    private final List<Server> serverList;
    private final OnServerClickListener listener;
    private Function<Server, String> sourceLabelProvider = server -> "";
    private Predicate<Server> displayFilter;
    private int selectedPosition = -1;
    private int activePosition = -1;
    private final java.util.Set<Integer> errorPositions = new java.util.HashSet<>();

    /**
     * Interface simplificada: solo click en el chip del servidor
     */
    public interface OnServerClickListener {
        void onServerClick(Server server, int position);
    }

    // Backwards compatibility interface
    public interface OnServerActionListener {
        void onWatchClick(Server server);
        void onDownloadClick(Server server);
    }

    public ServerAdapter(Context context, List<Server> serverList, OnServerClickListener listener) {
        this.context = context;
        this.serverList = serverList;
        this.listener = listener;
    }

    public void setSourceLabelProvider(Function<Server, String> provider) {
        sourceLabelProvider = provider;
    }

    /** The player and its state always use the unfiltered catalog positions. */
    public void filterForEpisodeGrid(Predicate<Server> filter) {
        displayFilter = filter;
        notifyDataSetChanged();
    }

    private int catalogPosition(int position) {
        if (position == RecyclerView.NO_POSITION || displayFilter == null) return position;
        for (int i = 0; i < serverList.size(); i++) {
            if (displayFilter.test(serverList.get(i)) && position-- == 0) return i;
        }
        return RecyclerView.NO_POSITION;
    }

    private void notifyStateChanged(int previous, int current) {
        if (displayFilter != null) {
            notifyDataSetChanged();
            return;
        }
        if (previous >= 0 && previous < serverList.size() && previous != current) notifyItemChanged(previous);
        if (current >= 0 && current < serverList.size()) notifyItemChanged(current);
    }

    // Backwards compatible constructor
    public ServerAdapter(Context context, List<Server> serverList, OnServerActionListener legacyListener) {
        this.context = context;
        this.serverList = serverList;
        this.listener = (server, position) -> legacyListener.onWatchClick(server);
    }

    private static Pattern languageSuffix(String label) {
        return Pattern.compile("\\s*\\((?:" + label + ")\\)\\s*$", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }

    static String compactServerName(String name) {
        String compact = MIXED_SUFFIX.matcher(name).replaceFirst(" (Lat/Sub)");
        compact = LATINO_SUFFIX.matcher(compact).replaceFirst(" (Lat)");
        return SUBTITLE_SUFFIX.matcher(compact).replaceFirst(" (Sub)");
    }

    @NonNull
    @Override
    public ServerViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.item_server, parent, false);
        return new ServerViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ServerViewHolder holder, int position) {
        int catalogIndex = catalogPosition(position);
        Server server = serverList.get(catalogIndex);

        // Nombre del servidor
        String name = server.getNombre() != null && !server.getNombre().trim().isEmpty()
                ? server.getNombre() : context.getString(R.string.episode_server_number, position + 1);
        name = compactServerName(name);
        String source = displayFilter == null ? sourceLabelProvider.apply(server) : "";
        holder.tvServerName.setText(source.isEmpty() ? name : source + " · " + name);

        // FIX ERROR 4 & 5: Determinar estado visual - respeta prioridad: ERROR > ACTIVE > SELECTED > NORMAL
        ServerState state;
        if (errorPositions.contains(catalogIndex)) {
            state = ServerState.ERROR;
        } else if (catalogIndex == activePosition) {
            state = ServerState.ACTIVE;
        } else if (catalogIndex == selectedPosition) {
            state = ServerState.SELECTED;
        } else {
            state = ServerState.NORMAL;
        }

        // Aplicar estilos según estado
        applyState(holder, state);

        // Click → seleccionar servidor
        holder.cardServer.setOnClickListener(v -> {
            int pos = catalogPosition(holder.getBindingAdapterPosition());
            if (pos == RecyclerView.NO_POSITION) return;
            if (listener != null) {
                listener.onServerClick(serverList.get(pos), pos);
            }
        });
    }

    /**
     * Aplica estilos visuales al chip según su estado
     */
    private void applyState(ServerViewHolder holder, ServerState state) {
        switch (state) {
            case ACTIVE:
                holder.cardServer.setCardBackgroundColor(
                        ContextCompat.getColor(context, R.color.episode_detail_active));
                holder.cardServer.setStrokeColor(
                        ContextCompat.getColor(context, R.color.episode_detail_active_border));
                holder.cardServer.setStrokeWidth(dpToPx(2));
                holder.tvServerName.setTextColor(
                        ContextCompat.getColor(context, R.color.episode_detail_green));
                holder.viewStatus.setVisibility(View.VISIBLE);
                holder.viewStatus.setBackgroundTintList(
                        ColorStateList.valueOf(ContextCompat.getColor(context, R.color.episode_detail_green)));
                break;

            case SELECTED:
                holder.cardServer.setCardBackgroundColor(
                        ContextCompat.getColor(context, R.color.chip_selected_bg));
                holder.cardServer.setStrokeColor(
                        ContextCompat.getColor(context, R.color.chip_selected_stroke));
                holder.cardServer.setStrokeWidth(dpToPx(2));
                holder.tvServerName.setTextColor(
                        ContextCompat.getColor(context, R.color.white));
                holder.viewStatus.setVisibility(View.GONE);
                break;

            case ERROR:
                holder.cardServer.setCardBackgroundColor(
                        ContextCompat.getColor(context, R.color.chip_error_bg));
                holder.cardServer.setStrokeColor(
                        ContextCompat.getColor(context, R.color.chip_error_stroke));
                holder.cardServer.setStrokeWidth(dpToPx(1));
                holder.tvServerName.setTextColor(
                        ContextCompat.getColor(context, R.color.error));
                holder.viewStatus.setVisibility(View.GONE);
                break;

            default: // NORMAL
                holder.cardServer.setCardBackgroundColor(
                        ContextCompat.getColor(context, R.color.episode_detail_surface));
                holder.cardServer.setStrokeColor(
                        ContextCompat.getColor(context, R.color.episode_detail_border));
                holder.cardServer.setStrokeWidth(dpToPx(1));
                holder.tvServerName.setTextColor(
                        ContextCompat.getColor(context, R.color.white));
                holder.viewStatus.setVisibility(View.GONE);
                break;
        }
    }

    // ================== Control de estado público ==================

    /** Marca un servidor como seleccionado (cargando) */
    public void setSelected(int position) {
        int prev = selectedPosition;
        selectedPosition = position;
        if (displayFilter != null) activePosition = -1;
        // Permitir reintento manual del mismo servidor aunque estuviera en ERROR.
        if (position >= 0) errorPositions.remove(position);
        notifyStateChanged(prev, position);
    }

    /** Marca un servidor como activo (reproduciendo) */
    public void setActive(int position) {
        int prevActive = activePosition;
        activePosition = position;
        int previousSelection = selectedPosition;
        selectedPosition = -1;
        notifyStateChanged(prevActive, position);
        if (displayFilter == null && previousSelection != prevActive && previousSelection != position) {
            notifyStateChanged(-1, previousSelection);
        }
    }

    /** Marca un servidor como fallido - con notificación visual mejorada */
    public void setError(int position) {
        // FIX ERROR 5: Marcar como error y limpiar selección
        errorPositions.add(position);
        if (position == selectedPosition) selectedPosition = -1;
        if (position == activePosition) activePosition = -1;
        notifyStateChanged(-1, position);

        // Log para debugging
        android.util.Log.d("ServerAdapter", "Server " + position + " marked as ERROR");
    }

    /** Resetea todos los estados */
    public void resetStates() {
        selectedPosition = -1;
        activePosition = -1;
        errorPositions.clear();
        notifyDataSetChanged();
    }

    @Override
    public int getItemCount() {
        if (displayFilter == null) return serverList.size();
        int count = 0;
        for (Server server : serverList) if (displayFilter.test(server)) count++;
        return count;
    }

    private int dpToPx(int dp) {
        return (int) (dp * context.getResources().getDisplayMetrics().density);
    }

    /**
     * ViewHolder para chip de servidor
     */
    static class ServerViewHolder extends RecyclerView.ViewHolder {
        MaterialCardView cardServer;
        View viewStatus;
        TextView tvServerName;

        ServerViewHolder(@NonNull View itemView) {
            super(itemView);
            cardServer = itemView.findViewById(R.id.cardServer);
            viewStatus = itemView.findViewById(R.id.viewStatus);
            tvServerName = itemView.findViewById(R.id.tvServerName);
        }
    }
}
