package com.example.anime.player;

/**
 * Estado compartido de una pantalla de reproduccion, actualizado en el hilo UI.
 * No contiene motores, vistas, identidad de episodio, preferencias ni generaciones.
 * La posicion de recuperacion es un snapshot; el motor sigue dando la posicion real.
 */
public final class EpisodePlaybackState {
    private boolean playing;
    private boolean webPlaybackStarting;
    private boolean userPaused;
    private boolean seeking;
    private boolean activityPaused;
    private long recoveryPositionMs;
    private boolean playingBeforePause;
    private WebPlaybackStartTracker webStart = new WebPlaybackStartTracker();
    private double webRestoreTargetSec;

    public void beginWebPlayback(long savedMs) {
        webStart = new WebPlaybackStartTracker();
        webRestoreTargetSec = Math.max(0L, savedMs) / 1000.0;
        webPlaybackStarting = false;
    }

    public boolean isWebRestoreReady(double seconds) {
        return Double.isFinite(seconds) && seconds >= Math.max(0, webRestoreTargetSec - 0.75);
    }

    public boolean observeWebPlaybackStart(double seconds, boolean candidate, long nowMs) {
        return webStart.observe(seconds, candidate && isWebRestoreReady(seconds), nowMs);
    }

    public boolean isPlaying() { return playing; }
    public void setPlaying(boolean playing) { this.playing = playing; webPlaybackStarting = false; }
    public boolean isWebPlaybackStarting() { return webPlaybackStarting; }
    public void setWebPlaybackStarting(boolean starting) { webPlaybackStarting = starting; }
    public boolean isUserPaused() { return userPaused; }
    public void setUserPaused(boolean paused) { userPaused = paused; if (paused) webPlaybackStarting = false; }
    public boolean isSeeking() { return seeking; }
    public void setSeeking(boolean seeking) { this.seeking = seeking; }
    public boolean isActivityPaused() { return activityPaused; }
    public void setActivityPaused(boolean paused) { activityPaused = paused; }
    public long getRecoveryPositionMs() { return recoveryPositionMs; }
    public void setRecoveryPositionMs(long positionMs) { recoveryPositionMs = positionMs; }
    public boolean wasPlayingBeforePause() { return playingBeforePause; }
    public void setPlayingBeforePause(boolean wasPlaying) { playingBeforePause = wasPlaying; }

    /** Copia estable para guardar/restaurar sin capturar estado mutable en callbacks. */
    public RecoverySnapshot recoverySnapshot() {
        return new RecoverySnapshot(recoveryPositionMs, playingBeforePause);
    }

    public void restoreRecovery(RecoverySnapshot snapshot) {
        recoveryPositionMs = snapshot.positionMs;
        playingBeforePause = snapshot.wasPlaying;
    }

    public static final class RecoverySnapshot {
        public final long positionMs;
        public final boolean wasPlaying;

        public RecoverySnapshot(long positionMs, boolean wasPlaying) {
            this.positionMs = positionMs;
            this.wasPlaying = wasPlaying;
        }
    }
}
