package com.example.anime.data.sync;

import android.util.Log;

import com.example.anime.data.local.entity.ContinueWatchingEntity;
import com.example.anime.data.local.entity.FavoriteAnimeEntity;
import com.example.anime.data.local.entity.WatchHistoryEntity;
import com.example.anime.data.local.entity.WatchedEpisodeEntity;

public class ConflictResolver {

    private static final String TAG = "ConflictResolver";

    public static class MergeResult<T> {
        public T resolved;
        public boolean localWins;
        public boolean cloudWins;

        MergeResult(T resolved, boolean localWins, boolean cloudWins) {
            this.resolved = resolved;
            this.localWins = localWins;
            this.cloudWins = cloudWins;
        }
    }

    public static MergeResult<WatchHistoryEntity> resolveWatchHistory(
            WatchHistoryEntity local, WatchHistoryEntity cloud) {
        if (local == null && cloud == null) return null;
        if (local == null) return new MergeResult<>(cloud, false, true);
        if (cloud == null) return new MergeResult<>(local, true, false);

        if (cloud.isCompleted() && !local.isCompleted()) {
            return new MergeResult<>(cloud, false, true);
        }
        if (local.isCompleted() && !cloud.isCompleted()) {
            return new MergeResult<>(local, true, false);
        }

        if (cloud.getEpisodeNumber() > local.getEpisodeNumber()) {
            return new MergeResult<>(cloud, false, true);
        }
        if (local.getEpisodeNumber() > cloud.getEpisodeNumber()) {
            return new MergeResult<>(local, true, false);
        }

        if (cloud.getProgressPercent() > local.getProgressPercent()) {
            return new MergeResult<>(cloud, false, true);
        }
        if (local.getProgressPercent() > cloud.getProgressPercent()) {
            return new MergeResult<>(local, true, false);
        }

        if (cloud.getProgressMs() > local.getProgressMs()) {
            return new MergeResult<>(cloud, false, true);
        }
        if (local.getProgressMs() > cloud.getProgressMs()) {
            return new MergeResult<>(local, true, false);
        }

        if (cloud.getWatchedAt() > local.getWatchedAt()) {
            return new MergeResult<>(cloud, false, true);
        }
        if (local.getWatchedAt() > cloud.getWatchedAt()) {
            return new MergeResult<>(local, true, false);
        }

        if (cloud.getVersion() > local.getVersion()) {
            return new MergeResult<>(cloud, false, true);
        }
        return new MergeResult<>(local, true, false);
    }

    public static MergeResult<WatchedEpisodeEntity> resolveWatchedEpisode(
            WatchedEpisodeEntity local, WatchedEpisodeEntity cloud) {
        if (local == null && cloud == null) return null;
        if (local == null) return new MergeResult<>(cloud, false, true);
        if (cloud == null) return new MergeResult<>(local, true, false);

        if (cloud.isCompleted() && !local.isCompleted()) {
            return new MergeResult<>(cloud, false, true);
        }
        if (local.isCompleted() && !cloud.isCompleted()) {
            return new MergeResult<>(local, true, false);
        }

        if (cloud.getProgressMs() > local.getProgressMs()) {
            return new MergeResult<>(cloud, false, true);
        }
        if (local.getProgressMs() > cloud.getProgressMs()) {
            return new MergeResult<>(local, true, false);
        }

        if (cloud.getWatchedAt() > local.getWatchedAt()) {
            return new MergeResult<>(cloud, false, true);
        }
        if (local.getWatchedAt() > cloud.getWatchedAt()) {
            return new MergeResult<>(local, true, false);
        }

        if (cloud.getVersion() > local.getVersion()) {
            return new MergeResult<>(cloud, false, true);
        }
        return new MergeResult<>(local, true, false);
    }

    public static MergeResult<ContinueWatchingEntity> resolveContinueWatching(
            ContinueWatchingEntity local, ContinueWatchingEntity cloud) {
        if (local == null && cloud == null) return null;
        if (local == null) return new MergeResult<>(cloud, false, true);
        if (cloud == null) return new MergeResult<>(local, true, false);

        if (cloud.getEpisodeNumber() > 0
                && local.getEpisodeNumber() > 0
                && cloud.getEpisodeNumber() != local.getEpisodeNumber()) {
            if (cloud.getEpisodeNumber() < local.getEpisodeNumber()) {
                return new MergeResult<>(cloud, false, true);
            }
            return new MergeResult<>(local, true, false);
        }

        if (cloud.getEpisodeNumber() > local.getEpisodeNumber()) {
            return new MergeResult<>(cloud, false, true);
        }
        if (local.getEpisodeNumber() > cloud.getEpisodeNumber()) {
            return new MergeResult<>(local, true, false);
        }

        if (cloud.getProgressMs() > local.getProgressMs()) {
            return new MergeResult<>(cloud, false, true);
        }
        if (local.getProgressMs() > cloud.getProgressMs()) {
            return new MergeResult<>(local, true, false);
        }

        if (cloud.getLastWatchedAt() > local.getLastWatchedAt()) {
            return new MergeResult<>(cloud, false, true);
        }
        if (local.getLastWatchedAt() > cloud.getLastWatchedAt()) {
            return new MergeResult<>(local, true, false);
        }

        if (cloud.getVersion() > local.getVersion()) {
            return new MergeResult<>(cloud, false, true);
        }
        return new MergeResult<>(local, true, false);
    }

    public static MergeResult<FavoriteAnimeEntity> resolveFavorite(
            FavoriteAnimeEntity local, FavoriteAnimeEntity cloud) {
        if (local == null && cloud == null) return null;
        if (local == null) return new MergeResult<>(cloud, false, true);
        if (cloud == null) return new MergeResult<>(local, true, false);

        if (cloud.getVersion() > local.getVersion()) {
            String localId = local.getAnimeId();
            String cloudId = cloud.getAnimeId();
            if (localId != null && localId.equals(cloudId)) {
                return new MergeResult<>(cloud, false, true);
            }
            return new MergeResult<>(cloud, false, true);
        }
        if (local.getVersion() > cloud.getVersion()) {
            return new MergeResult<>(local, true, false);
        }

        if (cloud.getAddedAt() > local.getAddedAt()) {
            return new MergeResult<>(cloud, false, true);
        }
        return new MergeResult<>(local, true, false);
    }
}
