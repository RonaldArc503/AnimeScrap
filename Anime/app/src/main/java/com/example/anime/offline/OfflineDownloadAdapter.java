package com.example.anime.offline;

import android.os.Bundle;
import android.text.format.Formatter;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.appcompat.widget.AppCompatImageButton;
import androidx.core.view.ViewCompat;
import androidx.media3.common.C;
import androidx.media3.exoplayer.offline.Download;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;
import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.bitmap.RoundedCorners;
import com.example.anime.R;
import com.example.anime.WatchedManager;
import com.example.anime.utils.CanonicalAnimeUtil;
import com.example.anime.utils.NetworkUtils;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** One expandable card per anime; package and episode order never follows download callbacks. */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public final class OfflineDownloadAdapter extends RecyclerView.Adapter<OfflineDownloadAdapter.AnimeRow> {
    public interface Actions {
        boolean playable(Download download);
        boolean paused(Download download);
        String status(Download download);
        void primary(Download download);
        void episodeMenu(View anchor, Download download);
        void animeMenu(View anchor, AnimeGroup anime);
    }
    public static final class EpisodeRow {
        public final Download download;
        public final OfflineEpisode metadata;
        final String pack;
        final int number;
        EpisodeRow(Download download, OfflineEpisode metadata) {
            this.download = download; this.metadata = metadata;
            pack = (metadata.packageId == null ? OfflineSeasonPackages.fallbackKey(metadata.item) : metadata.packageId)
                    + "\n" + metadata.language;
            int parsed = WatchedManager.extractEpisodeNumber(metadata.item.getDetailUrl());
            number = parsed > 0 ? parsed : Integer.MAX_VALUE;
        }
    }
    public static final class AnimeGroup {
        public final String key, title, poster;
        public final List<EpisodeRow> episodes = new ArrayList<>();
        AnimeGroup(String key, OfflineEpisode episode) {
            this.key = key;
            title = CanonicalAnimeUtil.normalizeAnimeTitle(episode.item.getTitulo());
            String cover = episode.item.getAnimePosterUrl();
            poster = cover == null || cover.isEmpty() ? episode.item.getImagenUrl() : cover;
        }
    }
    private final Actions actions;
    private final Set<String> expanded = new HashSet<>();
    private List<AnimeGroup> groups = new ArrayList<>();

    public OfflineDownloadAdapter(Actions actions) { this.actions = actions; }

    public static List<AnimeGroup> group(List<Download> downloads) {
        Map<String, AnimeGroup> groups = new LinkedHashMap<>();
        for (Download download : downloads) {
            OfflineEpisode episode = OfflineEpisode.decode(download.request.data);
            if (episode == null) continue;
            String key = episode.owner + "\n" + CanonicalAnimeUtil.getCanonicalAnimeId(episode.item.getTitulo(), episode.item.getDetailUrl());
            AnimeGroup anime = groups.computeIfAbsent(key, ignored -> new AnimeGroup(key, episode));
            anime.episodes.add(new EpisodeRow(download, episode));
        }
        List<AnimeGroup> result = new ArrayList<>(groups.values());
        for (AnimeGroup anime : result) {
            Map<String, Integer> firstEpisode = new LinkedHashMap<>();
            for (EpisodeRow episode : anime.episodes) firstEpisode.merge(episode.pack, episode.number, Math::min);
            anime.episodes.sort(Comparator.comparingInt((EpisodeRow row) -> firstEpisode.get(row.pack))
                    .thenComparing(row -> row.pack).thenComparingInt(row -> row.number)
                    .thenComparing(row -> row.download.request.id));
        }
        result.sort(Comparator.comparing((AnimeGroup anime) -> anime.title, String.CASE_INSENSITIVE_ORDER).thenComparing(anime -> anime.key));
        return result;
    }

    public void submit(List<Download> downloads) {
        List<AnimeGroup> previous = groups, next = group(downloads);
        DiffUtil.DiffResult changes = DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override public int getOldListSize() { return previous.size(); }
            @Override public int getNewListSize() { return next.size(); }
            @Override public boolean areItemsTheSame(int oldPosition, int newPosition) { return previous.get(oldPosition).key.equals(next.get(newPosition).key); }
            @Override public boolean areContentsTheSame(int oldPosition, int newPosition) { return false; }
        });
        groups = next;
        changes.dispatchUpdatesTo(this);
    }
    public void saveState(Bundle state) { state.putStringArrayList("expanded_download_animes", new ArrayList<>(expanded)); }
    public void restoreState(Bundle state) {
        if (state != null && state.getStringArrayList("expanded_download_animes") != null)
            expanded.addAll(state.getStringArrayList("expanded_download_animes"));
    }
    @Override public int getItemCount() { return groups.size(); }
    @NonNull @Override public AnimeRow onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        return new AnimeRow(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_download_anime, parent, false));
    }
    @Override public void onBindViewHolder(@NonNull AnimeRow row, int position) {
        AnimeGroup anime = groups.get(position);
        android.content.Context context = row.itemView.getContext();
        String title = anime.title.isEmpty() ? context.getString(R.string.offline_anime) : anime.title;
        setText(row.title, title);
        if (!java.util.Objects.equals(row.poster.getTag(), anime.poster)) {
            Glide.with(row.poster).load(anime.poster).onlyRetrieveFromCache(!NetworkUtils.isInternetAvailable(context))
                    .transform(new com.bumptech.glide.load.resource.bitmap.CenterCrop(), new RoundedCorners(dp(row.itemView, 8)))
                    .placeholder(R.drawable.bg_poster_placeholder).error(R.drawable.bg_poster_placeholder).into(row.poster);
            row.poster.setTag(anime.poster);
        }
        int available = 0, failed = 0, percentage = 0;
        long bytes = 0;
        Download active = null, pending = null;
        for (EpisodeRow episode : anime.episodes) {
            Download download = episode.download;
            boolean playable = actions.playable(download);
            if (playable) available++;
            else if (download.state == Download.STATE_FAILED || download.state == Download.STATE_COMPLETED) failed++;
            else if (pending == null) pending = download;
            if (download.state == Download.STATE_DOWNLOADING) active = download;
            float percent = download.getPercentDownloaded();
            percentage += playable ? 100 : percent == C.PERCENTAGE_UNSET ? 0 : Math.max(0, Math.min(100, Math.round(percent)));
            bytes += download.getBytesDownloaded();
        }
        setText(row.summary, context.getString(R.string.offline_anime_summary, available, anime.episodes.size(), Formatter.formatShortFileSize(context, bytes)));
        String state = active != null ? actions.status(active) : failed > 0
                ? context.getResources().getQuantityString(R.plurals.offline_anime_errors, failed, failed)
                : pending != null ? actions.status(pending) : "";
        row.state.setVisibility(state.isEmpty() ? View.GONE : View.VISIBLE);
        setText(row.state, state);
        row.state.setTextColor(context.getColor(failed > 0 && active == null ? R.color.error : R.color.text_secondary));
        row.progress.setVisibility(pending == null ? View.GONE : View.VISIBLE);
        row.progress.setIndeterminate(active != null && active.getPercentDownloaded() == C.PERCENTAGE_UNSET);
        if (!row.progress.isIndeterminate()) row.progress.setProgressCompat(percentage / anime.episodes.size(), false);
        boolean open = expanded.contains(anime.key);
        row.chevron.setRotation(open ? 90 : 0);
        row.body.setVisibility(open ? View.VISIBLE : View.GONE);
        row.toggle.setContentDescription(context.getString(open ? R.string.offline_collapse_anime : R.string.offline_expand_anime, title));
        row.toggle.setOnClickListener(view -> {
            if (!expanded.remove(anime.key)) expanded.add(anime.key);
            int current = row.getBindingAdapterPosition();
            if (current != RecyclerView.NO_POSITION) notifyItemChanged(current);
        });
        row.more.setContentDescription(context.getString(R.string.offline_options_for, title));
        row.more.setOnClickListener(view -> actions.animeMenu(view, anime));
        if (open) bindEpisodes(row, anime);
    }

    private void bindEpisodes(AnimeRow row, AnimeGroup anime) {
        StringBuilder structure = new StringBuilder(anime.key);
        for (EpisodeRow episode : anime.episodes) structure.append('|').append(episode.pack).append(':')
                .append(episode.metadata.packageLabel).append(':').append(episode.download.request.id);
        if (!structure.toString().equals(row.structure)) {
            row.body.removeAllViews(); row.episodeViews.clear();
            String previousPack = null;
            for (EpisodeRow episode : anime.episodes) {
                if (!episode.pack.equals(previousPack)) {
                    TextView heading = (TextView) LayoutInflater.from(row.body.getContext()).inflate(R.layout.item_download_package_heading, row.body, false);
                    String label = episode.metadata.packageLabel;
                    heading.setText(row.body.getContext().getString(R.string.offline_package_language,
                            label == null || label.isEmpty() ? row.body.getContext().getString(R.string.offline_episodes) : label,
                            row.body.getContext().getString("es".equals(episode.metadata.language) ? R.string.offline_language_spanish : R.string.offline_language_japanese)));
                    ViewCompat.setAccessibilityHeading(heading, true);
                    row.body.addView(heading); previousPack = episode.pack;
                }
                View view = LayoutInflater.from(row.body.getContext()).inflate(R.layout.item_download, row.body, false);
                row.body.addView(view); row.episodeViews.add(view);
            }
            row.structure = structure.toString();
        }
        for (int i = 0; i < anime.episodes.size(); i++) {
            EpisodeRow episode = anime.episodes.get(i);
            Download download = episode.download;
            View view = row.episodeViews.get(i);
            TextView title = view.findViewById(R.id.downloadTitle), status = view.findViewById(R.id.downloadStatus);
            String label = episode.number == Integer.MAX_VALUE ? episode.metadata.item.getEpisodio()
                    : view.getContext().getString(R.string.offline_episode_number, episode.number);
            setText(title, label);
            setText(status, actions.status(download));
            status.setTextColor(view.getContext().getColor(actions.playable(download) ? R.color.success
                    : download.state == Download.STATE_FAILED ? R.color.error : R.color.text_secondary));
            boolean playable = actions.playable(download), retry = download.state == Download.STATE_FAILED || download.state == Download.STATE_COMPLETED;
            boolean paused = actions.paused(download);
            AppCompatImageButton action = view.findViewById(R.id.downloadAction);
            action.setImageResource(playable ? R.drawable.ic_play_arrow : retry ? R.drawable.ic_refresh
                    : paused ? R.drawable.ic_download : R.drawable.ic_pause);
            int description = playable ? R.string.offline_play : retry ? R.string.offline_retry : paused ? R.string.offline_resume : R.string.offline_pause;
            action.setContentDescription(view.getContext().getString(R.string.offline_episode_action, view.getContext().getString(description), label));
            action.setEnabled(download.state != Download.STATE_REMOVING && download.state != Download.STATE_RESTARTING
                    && (playable || !retry || NetworkUtils.isInternetAvailable(view.getContext())));
            action.setOnClickListener(ignored -> actions.primary(download));
            AppCompatImageButton more = view.findViewById(R.id.downloadMore);
            more.setContentDescription(view.getContext().getString(R.string.offline_options_for, label));
            more.setOnClickListener(ignored -> actions.episodeMenu(more, download));
        }
    }
    private static void setText(TextView view, CharSequence value) {
        if (!android.text.TextUtils.equals(view.getText(), value)) view.setText(value);
    }
    private static int dp(View view, int value) { return Math.round(value * view.getResources().getDisplayMetrics().density); }
    static final class AnimeRow extends RecyclerView.ViewHolder {
        final TextView title, summary, state;
        final ImageView poster, chevron;
        final View toggle, more;
        final LinearLayout body;
        final LinearProgressIndicator progress;
        final List<View> episodeViews = new ArrayList<>();
        String structure;
        AnimeRow(View view) {
            super(view);
            title = view.findViewById(R.id.downloadAnimeTitle); summary = view.findViewById(R.id.downloadAnimeSummary);
            state = view.findViewById(R.id.downloadAnimeState); poster = view.findViewById(R.id.downloadAnimePoster);
            chevron = view.findViewById(R.id.downloadAnimeChevron); toggle = view.findViewById(R.id.downloadAnimeToggle);
            more = view.findViewById(R.id.downloadAnimeMore); body = view.findViewById(R.id.downloadAnimeEpisodes);
            progress = view.findViewById(R.id.downloadAnimeProgress);
            ViewCompat.setAccessibilityHeading(title, true);
        }
    }
}
