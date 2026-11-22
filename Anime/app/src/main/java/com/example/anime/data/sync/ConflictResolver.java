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

        WatchHistoryEntity progress = resolveHistoryProgress(local, cloud);
        WatchHistoryEntity decision = completionDecision(local, cloud);
        WatchHistoryEntity merged = new WatchHistoryEntity(progress.getAnimeId(), progress.getTitulo(),
                progress.getImagenUrl(), progress.getDetailUrl(), progress.getFuente());
        merged.setLastEpisodeUrl(progress.getLastEpisodeUrl());
        merged.setLastEpisodeNumber(progress.getLastEpisodeNumber());
        merged.setEpisodeNumber(progress.getEpisodeNumber());
        merged.setProgressMs(progress.getProgressMs());
        merged.setDurationMs(progress.getDurationMs());
        merged.setProgressPercent(progress.getProgressPercent());
        merged.setWatchedAt(progress.getWatchedAt());
        merged.setUpdatedAt(Math.max(local.getUpdatedAt(), cloud.getUpdatedAt()));
        merged.setVersion(Math.max(local.getVersion(), cloud.getVersion()));
        merged.setCompleted(decision.isCompleted());
        merged.setCompletedAt(decision.getCompletedAt());
        merged.setCompletionUpdatedAt(decision.getCompletionUpdatedAt());
        merged.setCompletionEvidenceJson(decision.getCompletionEvidenceJson());
        return new MergeResult<>(merged, !sameHistory(merged, cloud), !sameHistory(merged, local));
    }

    /** Completion has its own clock: a later progress write cannot resurrect an old completed flag. */
    public static WatchHistoryEntity completionDecision(WatchHistoryEntity local, WatchHistoryEntity cloud) {
        if (cloud.getCompletionUpdatedAt() > local.getCompletionUpdatedAt()) return cloud;
        if (local.getCompletionUpdatedAt() > cloud.getCompletionUpdatedAt()) return local;
        if (local.getCompletionUpdatedAt() > 0 && local.isCompleted() != cloud.isCompleted()) {
            return local.isCompleted() ? cloud : local;
        }
        if (local.getCompletionUpdatedAt() == 0 && cloud.isCompleted() != local.isCompleted()) {
            return cloud.isCompleted() ? cloud : local; // Retain legacy candidates for revalidation, never as proof.
        }
        return cloud.getUpdatedAt() > local.getUpdatedAt() ? cloud : local;
    }

    private static boolean sameHistory(WatchHistoryEntity a, WatchHistoryEntity b) {
        return a.isCompleted() == b.isCompleted()
                && a.getCompletionUpdatedAt() == b.getCompletionUpdatedAt()
                && java.util.Objects.equals(a.getCompletionEvidenceJson(), b.getCompletionEvidenceJson())
                && a.getEpisodeNumber() == b.getEpisodeNumber() && a.getProgressMs() == b.getProgressMs()
                && a.getDurationMs() == b.getDurationMs() && a.getProgressPercent() == b.getProgressPercent()
                && a.getWatchedAt() == b.getWatchedAt() && a.getVersion() == b.getVersion();
    }

    private static WatchHistoryEntity resolveHistoryProgress(WatchHistoryEntity local, WatchHistoryEntity cloud) {

        if (cloud.getEpisodeNumber() > local.getEpisodeNumber()) {
            return cloud;
        }
        if (local.getEpisodeNumber() > cloud.getEpisodeNumber()) {
            return local;
        }

        if (cloud.getProgressPercent() > local.getProgressPercent()) {
            return cloud;
        }
        if (local.getProgressPercent() > cloud.getProgressPercent()) {
            return local;
        }

        if (cloud.getProgressMs() > local.getProgressMs()) {
            return cloud;
        }
        if (local.getProgressMs() > cloud.getProgressMs()) {
            return local;
        }

        if (cloud.getWatchedAt() > local.getWatchedAt()) {
            return cloud;
        }
        if (local.getWatchedAt() > cloud.getWatchedAt()) {
            return local;
        }

        if (cloud.getVersion() > local.getVersion()) {
            return cloud;
        }
        return local;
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

        // Elegir el dispositivo con progreso más avanzado o más reciente
        boolean useCloud;
        boolean cloudPartial = cloud.getProgressMs() >= 15_000L;
        boolean localPartial = local.getProgressMs() >= 15_000L;
        if (local.getReplayStartedAt() > 0L && cloud.getReplayStartedAt() > 0L
                && local.getEpisodeNumber() == cloud.getEpisodeNumber()
                && local.getReplayStartedAt() != cloud.getReplayStartedAt()) {
            useCloud = cloud.getReplayStartedAt() > local.getReplayStartedAt();
        } else if (local.getReplayStartedAt() > 0L || cloud.getReplayStartedAt() > 0L) {
            useCloud = cloud.getLastWatchedAt() >= local.getLastWatchedAt();
        } else if (cloudPartial != localPartial) {
            useCloud = cloudPartial;
        } else if (cloud.getEpisodeNumber() != local.getEpisodeNumber()) {
            useCloud = cloud.getLastWatchedAt() != local.getLastWatchedAt()
                    ? cloud.getLastWatchedAt() > local.getLastWatchedAt()
                    : cloud.getEpisodeNumber() > local.getEpisodeNumber();
        } else {
            // Mismo episodio
            boolean cloudHasProgress = cloud.getProgressMs() >= 15_000L;
            boolean localHasProgress = local.getProgressMs() >= 15_000L;
            if (cloudHasProgress && !localHasProgress) {
                useCloud = true;
            } else if (localHasProgress && !cloudHasProgress) {
                useCloud = false;
            } else if (cloud.getProgressMs() != local.getProgressMs()) {
                useCloud = cloud.getProgressMs() > local.getProgressMs();
            } else {
                useCloud = cloud.getLastWatchedAt() >= local.getLastWatchedAt();
            }
        }

        MergeResult<ContinueWatchingEntity> result;
        if (useCloud) {
            result = new MergeResult<>(cloud, false, true);
        } else {
            result = new MergeResult<>(local, true, false);
        }

        // Novelty is derived from per-episode tracking events by SyncEngine.
        // Never transfer the previous episode's boolean to another episode.

        if (local.getEpisodeNumber() > 0 && local.getEpisodeNumber() == cloud.getEpisodeNumber()) {
            long localDetectedAt = local.getNewEpisodeDetectedAt();
            long cloudDetectedAt = cloud.getNewEpisodeDetectedAt();
            result.resolved.setNewEpisodeDetectedAt(localDetectedAt > 0 && cloudDetectedAt > 0
                    ? Math.min(localDetectedAt, cloudDetectedAt) : Math.max(localDetectedAt, cloudDetectedAt));
        }

        // Preservar el updatedAt más reciente
        result.resolved.setUpdatedAt(Math.max(local.getUpdatedAt(), cloud.getUpdatedAt()));

        return result;
    }

    public static MergeResult<FavoriteAnimeEntity> resolveFavorite(
            FavoriteAnimeEntity local, FavoriteAnimeEntity cloud) {
        if (local == null && cloud == null) return null;
        if (local == null) return new MergeResult<>(cloud, false, true);
        if (cloud == null) return new MergeResult<>(local, true, false);

        if (cloud.getVersion() > local.getVersion()) {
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
