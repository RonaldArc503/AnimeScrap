package com.example.anime.adapters;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.PopupMenu;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.load.resource.bitmap.CenterCrop;
import com.bumptech.glide.request.RequestOptions;
import com.example.anime.ContinueWatchingManager;
import com.example.anime.R;
import com.example.anime.WatchedManager;
import com.example.anime.models.Episode;
import com.google.android.material.card.MaterialCardView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public class EpisodeAdapter extends RecyclerView.Adapter<EpisodeAdapter.VH> {

    private static final Object PAYLOAD_PLAYBACK_STATE = "payload_playback_state";
    private static final long MIN_PROGRESS_MS = 5_000L;
    private static final long ESTIMATED_EPISODE_DURATION_MS = 24L * 60L * 1_000L;

    private static final RequestOptions THUMBNAIL_OPTIONS = new RequestOptions()
            .placeholder(R.drawable.ic_launcher_foreground)
            .error(R.drawable.ic_launcher_foreground)
            .diskCacheStrategy(DiskCacheStrategy.AUTOMATIC)
            .transform(new CenterCrop());

    public interface OnEpisodeClick {
        void onEpisodeClick(Episode episode);
    }

    public interface EpisodeWatchedChecker {
        boolean isWatched(String episodeUrl);
    }

    public interface OnEpisodeWatchedToggleListener {
        void onToggleWatched(Episode episode, boolean markAsWatched);
    }

    public interface DownloadActions {
        String status(Episode episode);
        boolean canPlay(Episode episode);
        void download(Episode episode);
        void play(Episode episode);
    }
    @Nullable private DownloadActions downloadActions;
    public void setDownloadActions(@Nullable DownloadActions actions) { downloadActions = actions; }

    private final Context ctx;
    private final LayoutInflater inflater;
    private List<Episode> episodes;
    private int episodePositionOffset;
    private int horizontalInsetDp;

    /** Detail's flat list keeps the inset formerly supplied by the enclosing season RecyclerView. */
    public void setHorizontalInsetDp(int inset) { horizontalInsetDp = Math.max(0, inset); }
    private final OnEpisodeClick listener;
    private final EpisodeWatchedChecker watchedChecker;
    @Nullable private String animeTitle;
    @Nullable private String fallbackPosterUrl;
    @Nullable private OnEpisodeWatchedToggleListener watchedToggleListener;
    private Set<String> watchedUrls = new HashSet<>();

    public EpisodeAdapter(Context ctx, List<Episode> episodes, OnEpisodeClick listener) {
        this(ctx, episodes, listener, null, null, null, null);
    }

    public EpisodeAdapter(Context ctx,
                          List<Episode> episodes,
                          OnEpisodeClick listener,
                          EpisodeWatchedChecker watchedChecker) {
        this(ctx, episodes, listener, watchedChecker, null, null, null);
    }

    public EpisodeAdapter(Context ctx,
                          List<Episode> episodes,
                          OnEpisodeClick listener,
                          EpisodeWatchedChecker watchedChecker,
                          @Nullable String animeTitle,
                          @Nullable String fallbackPosterUrl) {
        this(ctx, episodes, listener, watchedChecker, animeTitle, fallbackPosterUrl, null);
    }

    public EpisodeAdapter(Context ctx,
                          List<Episode> episodes,
                          OnEpisodeClick listener,
                          EpisodeWatchedChecker watchedChecker,
                          @Nullable String animeTitle,
                          @Nullable String fallbackPosterUrl,
                          @Nullable OnEpisodeWatchedToggleListener watchedToggleListener) {
        this.ctx = ctx;
        this.inflater = LayoutInflater.from(ctx);
        this.episodes = episodes != null ? new ArrayList<>(episodes) : new ArrayList<>();
        this.listener = listener;
        this.watchedChecker = watchedChecker;
        this.animeTitle = animeTitle;
        this.fallbackPosterUrl = fallbackPosterUrl;
        this.watchedToggleListener = watchedToggleListener;
        refreshWatchedSnapshot();
        setHasStableIds(true);
    }

    public void setOnEpisodeWatchedToggleListener(@Nullable OnEpisodeWatchedToggleListener listener) {
        this.watchedToggleListener = listener;
    }

    public void setFallbackPosterUrl(@Nullable String fallbackPosterUrl) {
        this.fallbackPosterUrl = fallbackPosterUrl;
    }

    public void setAnimeTitle(@Nullable String animeTitle) {
        this.animeTitle = animeTitle;
    }

    public void setEpisodePositionOffset(int offset) {
        episodePositionOffset = Math.max(0, offset);
    }

    public void updateEpisodes(List<Episode> newEpisodes) {
        List<Episode> safeNewEpisodes = newEpisodes != null ? new ArrayList<>(newEpisodes) : new ArrayList<>();
        DiffUtil.DiffResult diff = DiffUtil.calculateDiff(new EpisodeDiffCallback(this.episodes, safeNewEpisodes));
        this.episodes = safeNewEpisodes;
        diff.dispatchUpdatesTo(this);
    }

    public void refreshPlaybackState() {
        refreshWatchedSnapshot();
        if (getItemCount() > 0) {
            notifyItemRangeChanged(0, getItemCount(), PAYLOAD_PLAYBACK_STATE);
        }
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = inflater.inflate(R.layout.item_episode, parent, false);
        if (horizontalInsetDp > 0 && v.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) v.getLayoutParams();
            int extra = Math.round(horizontalInsetDp * ctx.getResources().getDisplayMetrics().density);
            params.setMarginStart(params.getMarginStart() + extra); params.setMarginEnd(params.getMarginEnd() + extra);
        }
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        bindFull(holder, episodes.get(position), position);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position, @NonNull List<Object> payloads) {
        Episode episode = episodes.get(position);
        if (!payloads.isEmpty() && payloads.contains(PAYLOAD_PLAYBACK_STATE)) {
            bindPlaybackState(holder, episode);
            return;
        }
        bindFull(holder, episode, position);
    }

    private void bindFull(@NonNull VH holder, @NonNull Episode episode, int position) {
        String episodeNumber = resolveEpisodeNumber(episode, position);
        String episodeLabel = "Ep. " + episodeNumber;

        if (animeTitle != null && !animeTitle.trim().isEmpty()) {
            holder.tvAnimeName.setText(animeTitle.trim());
            holder.tvAnimeName.setVisibility(View.VISIBLE);
        } else {
            holder.tvAnimeName.setVisibility(View.GONE);
        }

        holder.tvEpisodeLabel.setText(episodeLabel);

        String episodeTitle = episode.getTitle();
        if (episodeTitle == null || episodeTitle.trim().isEmpty()) {
            episodeTitle = episodeLabel;
        }
        holder.tvEpisodeTitle.setText(episodeTitle.trim());

        bindThumbnail(holder, episode);
        bindPlaybackState(holder, episode);

        holder.itemView.setOnClickListener(v -> {
            if (listener != null) listener.onEpisodeClick(episode);
        });

        if (holder.btnEpisodeMore != null) {
            holder.btnEpisodeMore.setOnClickListener(v -> showEpisodePopupMenu(v, episode));
        }
    }

    private void showEpisodePopupMenu(View anchor, Episode episode) {
        if (episode == null || anchor == null) return;
        boolean watched = isWatched(episode.getDetailUrl());
        PopupMenu popup = new PopupMenu(ctx, anchor);
        if (watched) {
            popup.getMenu().add(0, 1, 0, "✕ Desmarcar como visto");
        } else {
            popup.getMenu().add(0, 2, 0, "✓ Marcar como visto");
        }
        if (downloadActions != null) {
            boolean available = downloadActions.canPlay(episode);
            if (available) popup.getMenu().add(0, 4, 1, R.string.offline_view);
            popup.getMenu().add(0, 3, 2, available ? R.string.offline_download_other_language : R.string.offline_download);
        }
        popup.setOnMenuItemClickListener(menuItem -> {
            if (menuItem.getItemId() == 3 && downloadActions != null) downloadActions.download(episode);
            else if (menuItem.getItemId() == 4 && downloadActions != null) downloadActions.play(episode);
            else if (watchedToggleListener != null) {
                watchedToggleListener.onToggleWatched(episode, !watched);
            }
            return true;
        });
        popup.show();
    }

    private void bindThumbnail(@NonNull VH holder, @NonNull Episode episode) {
        String rawThumb = episode.getThumbnail();
        if (rawThumb != null && rawThumb.contains("jkvideo_") && !rawThumb.contains("cdn.jkdesa.com")) {
            int idx = rawThumb.lastIndexOf("jkvideo_");
            rawThumb = "https://cdn.jkdesa.com/assets/images/animes/video/image_thumb/" + rawThumb.substring(idx);
        }

        String imageUrl = firstNonEmpty(rawThumb, fallbackPosterUrl);
        if (imageUrl == null || imageUrl.isEmpty()) {
            holder.ivEpisodeThumb.setImageResource(R.drawable.ic_launcher_foreground);
            return;
        }

        com.bumptech.glide.RequestBuilder<android.graphics.drawable.Drawable> errorReq = null;
        if (fallbackPosterUrl != null && !fallbackPosterUrl.trim().isEmpty() && !fallbackPosterUrl.equals(imageUrl)) {
            errorReq = Glide.with(holder.ivEpisodeThumb)
                    .load(fallbackPosterUrl)
                    .apply(THUMBNAIL_OPTIONS);
        }

        com.bumptech.glide.RequestBuilder<android.graphics.drawable.Drawable> builder = Glide.with(holder.ivEpisodeThumb)
                .load(imageUrl)
                .thumbnail(0.25f)
                .apply(THUMBNAIL_OPTIONS);
        if (errorReq != null) {
            builder = builder.error(errorReq);
        }
        builder.into(holder.ivEpisodeThumb);
    }

    private void bindPlaybackState(@NonNull VH holder, @NonNull Episode episode) {
        String downloadStatus = downloadActions == null ? "" : downloadActions.status(episode);
        holder.tvDownloadState.setText(downloadStatus);
        holder.tvDownloadState.setVisibility(downloadStatus.isEmpty() ? View.GONE : View.VISIBLE);
        holder.tvDownloadState.setTextColor(ctx.getColor(downloadActions != null && downloadActions.canPlay(episode)
                ? R.color.success : R.color.text_secondary));
        String detailUrl = episode.getDetailUrl();
        com.example.anime.data.local.entity.ContinueWatchingEntity replay =
                ContinueWatchingManager.findActiveReplay(ctx, animeTitle, detailUrl);
        boolean replaying = replay != null && WatchedManager.normalize(replay.getEpisodeUrl())
                .equals(WatchedManager.normalize(detailUrl));
        boolean watched = !replaying && isWatched(detailUrl);
        long progressMs = replaying ? replay.getProgressMs() : ContinueWatchingManager.getSavedProgressMs(ctx, detailUrl);
        long durationMs = replaying && replay.getDurationMs() > 0L
                ? replay.getDurationMs() : ESTIMATED_EPISODE_DURATION_MS;
        int progressPercent = resolveProgressPercent(watched, replaying || progressMs >= MIN_PROGRESS_MS ? progressMs : 0L, durationMs);

        holder.viewWatchedOverlay.setVisibility(watched ? View.VISIBLE : View.GONE);
        holder.ivEpisodeThumb.setAlpha(watched ? 0.72f : 1f);

        if (watched) {
            holder.cardEpisode.setCardBackgroundColor(ctx.getColor(R.color.surface_dark));
            holder.cardEpisode.setStrokeColor(ctx.getColor(R.color.divider));
            holder.ivStateIcon.setImageResource(R.drawable.ic_episode_watched);
            holder.ivStateIcon.setAlpha(1f);
            holder.progressBar.setVisibility(View.VISIBLE);
            holder.progressBar.setProgress(100);
            holder.tvEpisodeTitle.setTextColor(ctx.getColor(R.color.text_secondary));
            holder.tvEpisodeLabel.setTextColor(ctx.getColor(R.color.text_secondary));
            holder.tvStateBadge.setText("Visto");
            holder.tvStateBadge.setTextColor(ctx.getColor(R.color.success));
            holder.tvTimeLeft.setVisibility(View.GONE);
            holder.tvProgressBadge.setVisibility(View.GONE);
        } else if (replaying || progressPercent > 0) {
            holder.cardEpisode.setCardBackgroundColor(ctx.getColor(R.color.card_dark));
            holder.cardEpisode.setStrokeColor(ctx.getColor(R.color.purple_primary));
            holder.ivStateIcon.setImageResource(R.drawable.ic_play_arrow_small);
            holder.ivStateIcon.setAlpha(1f);
            holder.progressBar.setVisibility(View.VISIBLE);
            holder.progressBar.setProgress(progressPercent);
            holder.tvEpisodeTitle.setTextColor(ctx.getColor(R.color.text_primary));
            holder.tvEpisodeLabel.setTextColor(ctx.getColor(R.color.text_secondary));
            holder.tvStateBadge.setText(replaying ? ctx.getString(R.string.detail_episode_replaying) : "En progreso");
            holder.tvStateBadge.setTextColor(ctx.getColor(R.color.badge_info_text));
            long remainingMs = Math.max(0L, durationMs - Math.max(0L, progressMs));
            holder.tvTimeLeft.setText(ContinueWatchingManager.formatTime(remainingMs) + " restantes");
            holder.tvTimeLeft.setVisibility(View.VISIBLE);
            holder.tvProgressBadge.setText(progressPercent + "%");
            holder.tvProgressBadge.setVisibility(View.VISIBLE);
        } else {
            holder.cardEpisode.setCardBackgroundColor(ctx.getColor(R.color.card_dark));
            holder.cardEpisode.setStrokeColor(ctx.getColor(R.color.divider));
            holder.ivStateIcon.setImageResource(R.drawable.ic_play_arrow_small);
            holder.ivStateIcon.setAlpha(0.9f);
            holder.progressBar.setVisibility(View.GONE);
            holder.progressBar.setProgress(0);
            holder.tvEpisodeTitle.setTextColor(ctx.getColor(R.color.text_primary));
            holder.tvEpisodeLabel.setTextColor(ctx.getColor(R.color.text_secondary));
            holder.tvStateBadge.setText("Sin empezar");
            holder.tvStateBadge.setTextColor(ctx.getColor(R.color.text_tertiary));
            holder.tvTimeLeft.setVisibility(View.GONE);
            holder.tvProgressBadge.setVisibility(View.GONE);
        }

        holder.tvAnimeName.setTextColor(ctx.getColor(R.color.text_tertiary));
    }

    private void refreshWatchedSnapshot() {
        watchedUrls = WatchedManager.getWatchedUrls(ctx);
    }

    private boolean isWatched(@Nullable String detailUrl) {
        if (detailUrl == null || detailUrl.trim().isEmpty()) return false;

        String clean = WatchedManager.cleanUrl(detailUrl);
        boolean cached = watchedUrls.contains(detailUrl)
                || watchedUrls.contains(clean)
                || watchedUrls.contains(WatchedManager.normalize(clean));
        if (cached) return true;

        return watchedChecker != null && watchedChecker.isWatched(detailUrl);
    }

    private int resolveProgressPercent(boolean watched, long progressMs, long durationMs) {
        if (watched) return 100;
        if (progressMs <= 0L) return 0;

        int estimated = (int) ((progressMs * 100L) / durationMs);
        if (estimated <= 0) return 1;
        return Math.min(estimated, 99);
    }

    @Nullable
    private String firstNonEmpty(@Nullable String preferred, @Nullable String fallback) {
        if (preferred != null && !preferred.trim().isEmpty()) return preferred.trim();
        if (fallback != null && !fallback.trim().isEmpty()) return fallback.trim();
        return null;
    }

    private String resolveEpisodeNumber(@NonNull Episode episode, int position) {
        String epNumber = episode.getEpisodeNumber();
        if (epNumber == null || epNumber.trim().isEmpty()) {
            if (episode.getEpisodeNumberInt() > 0) {
                return String.valueOf(episode.getEpisodeNumberInt());
            }
            return String.valueOf(episodePositionOffset + position + 1);
        }
        return epNumber.trim();
    }

    @Override
    public long getItemId(int position) {
        Episode e = episodes.get(position);
        String key = e.getDetailUrl();
        if (key == null || key.isEmpty()) {
            key = (e.getEpisodeNumber() == null ? "" : e.getEpisodeNumber())
                    + "|" + (e.getTitle() == null ? "" : e.getTitle())
                    + "|" + position;
        }
        return key.hashCode();
    }

    @Override
    public int getItemCount() {
        return episodes.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        final MaterialCardView cardEpisode;
        final ImageView ivEpisodeThumb;
        final ImageView ivStateIcon;
        final View viewWatchedOverlay;
        final ProgressBar progressBar;
        final TextView tvAnimeName;
        final TextView tvEpisodeLabel;
        final TextView tvEpisodeTitle;
        final TextView tvStateBadge;
        final TextView tvTimeLeft;
        final TextView tvProgressBadge;
        final TextView tvDownloadState;
        final ImageButton btnEpisodeMore;

        VH(@NonNull View itemView) {
            super(itemView);
            cardEpisode = itemView.findViewById(R.id.cardEpisode);
            ivEpisodeThumb = itemView.findViewById(R.id.ivEpisodeThumb);
            ivStateIcon = itemView.findViewById(R.id.ivEpisodeState);
            viewWatchedOverlay = itemView.findViewById(R.id.viewWatchedOverlay);
            progressBar = itemView.findViewById(R.id.pbThumbProgress);
            tvAnimeName = itemView.findViewById(R.id.tvEpisodeAnime);
            tvEpisodeLabel = itemView.findViewById(R.id.tvEpisodeNumber);
            tvEpisodeTitle = itemView.findViewById(R.id.tvEpisodeTitle);
            tvStateBadge = itemView.findViewById(R.id.tvEpisodeStateBadge);
            tvTimeLeft = itemView.findViewById(R.id.tvEpisodeTimeLeft);
            tvProgressBadge = itemView.findViewById(R.id.tvProgressBadge);
            tvDownloadState = itemView.findViewById(R.id.tvEpisodeDownloadState);
            btnEpisodeMore = itemView.findViewById(R.id.btnEpisodeMore);
        }
    }

    private static class EpisodeDiffCallback extends DiffUtil.Callback {
        private final List<Episode> oldList;
        private final List<Episode> newList;

        EpisodeDiffCallback(List<Episode> oldList, List<Episode> newList) {
            this.oldList = oldList;
            this.newList = newList;
        }

        @Override
        public int getOldListSize() {
            return oldList.size();
        }

        @Override
        public int getNewListSize() {
            return newList.size();
        }

        @Override
        public boolean areItemsTheSame(int oldItemPosition, int newItemPosition) {
            Episode oldItem = oldList.get(oldItemPosition);
            Episode newItem = newList.get(newItemPosition);

            String oldUrl = oldItem.getDetailUrl();
            String newUrl = newItem.getDetailUrl();
            if (oldUrl != null && !oldUrl.isEmpty() && newUrl != null && !newUrl.isEmpty()) {
                return oldUrl.equals(newUrl);
            }

            return Objects.equals(oldItem.getEpisodeNumber(), newItem.getEpisodeNumber())
                    && oldItem.getEpisodeNumberInt() == newItem.getEpisodeNumberInt();
        }

        @Override
        public boolean areContentsTheSame(int oldItemPosition, int newItemPosition) {
            Episode oldItem = oldList.get(oldItemPosition);
            Episode newItem = newList.get(newItemPosition);
            return Objects.equals(oldItem.getTitle(), newItem.getTitle())
                    && Objects.equals(oldItem.getEpisodeNumber(), newItem.getEpisodeNumber())
                    && Objects.equals(oldItem.getDetailUrl(), newItem.getDetailUrl())
                    && Objects.equals(oldItem.getThumbnail(), newItem.getThumbnail())
                    && oldItem.getEpisodeNumberInt() == newItem.getEpisodeNumberInt();
        }
    }
}

