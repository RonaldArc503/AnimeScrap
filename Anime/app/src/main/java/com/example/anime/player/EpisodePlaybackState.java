package com.example.anime.player;

/**
 * Estado compartido de una pantalla de reproduccion, actualizado en el hilo UI.
 * No contiene motores, vistas, identidad de episodio, preferencias ni generaciones.
 * La posicion de recuperacion es un snapshot; el motor sigue dando la posicion real.
 */
public final class EpisodePlaybackState {
    private boolean playing;
    private boolean userPaused;
    private boolean seeking;
    private boolean activityPaused;
    private long recoveryPositionMs;
    private boolean playingBeforePause;

    public boolean isPlaying() { return playing; }
    public void setPlaying(boolean playing) { this.playing = playing; }
    public boolean isUserPaused() { return userPaused; }
    public void setUserPaused(boolean paused) { userPaused = paused; }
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
