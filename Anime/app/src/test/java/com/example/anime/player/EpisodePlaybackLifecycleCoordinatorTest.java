package com.example.anime.player;

import com.example.anime.models.Server;
import org.junit.Test;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.*;
import static com.example.anime.player.EpisodeControlsTestSupport.*;

/** Ejecuta el ciclo de vida real, sin WebView ni tracker Android. */
public class EpisodePlaybackLifecycleCoordinatorTest {
    private final Playback motor = new Playback();
    private final EpisodePlaybackState state = motor.state;
    private final List<String> events = new ArrayList<>();
    private final List<EpisodePlaybackState.RecoverySnapshot> saves = new ArrayList<>();
    private List<Server> servers;
    private final EpisodePlaybackOrchestrator.Selection selection = new EpisodePlaybackOrchestrator.Selection();
    private String directUrl;
    private long now = 5_000L;
    private final EpisodePlaybackLifecycleCoordinator.Host host =
            (EpisodePlaybackLifecycleCoordinator.Host) Proxy.newProxyInstance(
                    EpisodePlaybackLifecycleCoordinator.Host.class.getClassLoader(),
                    new Class<?>[] { EpisodePlaybackLifecycleCoordinator.Host.class }, (proxy, method, args) -> {
                        switch (method.getName()) {
                            case "getExoPlayer": return motor.player;
                            case "getServerList": return servers;
                            case "getCurrentServerDirectUrl": return directUrl;
                            case "saveCurrentProgressSnapshot": saves.add(state.recoverySnapshot()); break;
                        }
                        if (method.getReturnType() != void.class) {
                            throw new AssertionError("Unexpected Host read: " + method.getName());
                        }
                        events.add(method.getName());
                        return null;
                    });
    private final EpisodePlaybackLifecycleCoordinator lifecycle = new EpisodePlaybackLifecycleCoordinator(
            host, new WebJsExecutionGate(), new EpisodeUiInitializer.Views(), state,
            active -> events.add("session:" + active), selection,
            EpisodeControlsTestSupport.progress(
                    () -> { saves.add(state.recoverySnapshot()); events.add("saveCurrentProgressSnapshot"); },
                    force -> events.add("syncCloudPlaybackProgress"), () -> events.add("stopProgressAutoSave")),
            new Scheduler(), () -> now);

    @Test public void quickReturnKeepsTheSamePlayerPositionAndRestartsAutosave() {
        lifecycle.onStart();
        motor.position = 123_000;
        lifecycle.onPause(); lifecycle.onStop();
        events.clear();
        now += 59_999;
        lifecycle.onStart(); lifecycle.onResume();
        assertEquals(123_000, motor.position);
        assertTrue(motor.playing);
        assertTrue(events.contains("startProgressAutoSave"));
        assertFalse(events.contains("returnToHome"));
        assertFalse(events.contains("playWithExoPlayer"));
    }

    @Test public void minuteInBackgroundReturnsHomeBeforeRestartingPlayback() {
        lifecycle.onStart(); lifecycle.onPause(); lifecycle.onStop();
        events.clear(); motor.events.clear();
        now += 60_000;
        lifecycle.onStart(); lifecycle.onResume();
        assertEquals(Arrays.asList("returnToHome"), events);
        assertTrue(motor.events.isEmpty());
        assertFalse(motor.playing);
    }

    @Test public void eachBackgroundVisitGetsItsOwnMinute() {
        lifecycle.onPause(); lifecycle.onStop(); now += 59_000;
        lifecycle.onStart(); lifecycle.onResume();
        lifecycle.onPause(); lifecycle.onStop(); now += 59_000;
        lifecycle.onStart(); lifecycle.onResume();
        assertFalse(events.contains("returnToHome"));
        assertTrue(motor.playing);
    }

    @Test public void pauseWithoutHidingThePlayerDoesNotExpireTheSession() {
        lifecycle.onPause(); now += 90_000;
        lifecycle.onResume();
        assertTrue(motor.playing);
        assertFalse(events.contains("returnToHome"));
    }

    @Test public void timeoutHandlesNewSessionsTheBoundaryAndDeviceReboots() {
        assertFalse(EpisodePlaybackLifecycleCoordinator.hasBackgroundTimedOut(-1, 100_000));
        assertFalse(EpisodePlaybackLifecycleCoordinator.hasBackgroundTimedOut(5_000, 64_999));
        assertTrue(EpisodePlaybackLifecycleCoordinator.hasBackgroundTimedOut(5_000, 65_000));
        assertTrue(EpisodePlaybackLifecycleCoordinator.hasBackgroundTimedOut(5_000, 500));
    }

    @Test public void pauseCapturesRealPositionBeforePlayerPauseAndSaving() {
        motor.position = 123_000;
        state.setRecoveryPositionMs(1);
        lifecycle.onPause();
        assertTrue(state.isActivityPaused());
        assertEquals(123_000, state.getRecoveryPositionMs());
        assertTrue(state.wasPlayingBeforePause());
        assertFalse(motor.playing);
        assertEquals(1, saves.size());
        assertEquals(123_000, saves.get(0).positionMs);
        assertTrue(saves.get(0).wasPlaying);
        assertTrue(events.indexOf("stopTimeUpdater") < events.indexOf("saveCurrentProgressSnapshot"));
        assertTrue(events.indexOf("saveCurrentProgressSnapshot") < events.indexOf("syncCloudPlaybackProgress"));
    }

    @Test public void resumeRestoresPositionAndPlayingIntent() {
        state.restoreRecovery(new EpisodePlaybackState.RecoverySnapshot(123_000, true));
        state.setActivityPaused(true);
        state.setUserPaused(true);
        motor.position = 0;
        motor.playing = false;
        lifecycle.onResume();
        assertFalse(state.isActivityPaused());
        assertFalse(state.isUserPaused());
        assertEquals(123_000, motor.position);
        assertTrue(motor.playing);
        assertTrue(events.contains("startExoStallMonitor"));
        assertTrue(events.contains("startTimeUpdater"));
    }

    @Test public void manualPauseIsPreservedAcrossPauseAndResume() {
        motor.playing = false;
        state.setPlaying(false);
        state.setUserPaused(true);
        lifecycle.onPause();
        lifecycle.onResume();
        assertFalse(state.wasPlayingBeforePause());
        assertFalse(motor.playing);
        assertTrue(state.isUserPaused());
        assertFalse(events.contains("startExoStallMonitor"));
    }

    @Test public void smallPositionDifferenceDoesNotSeek() {
        state.restoreRecovery(new EpisodePlaybackState.RecoverySnapshot(51_500, true));
        lifecycle.onResume();
        assertEquals(50_000, motor.position);
        assertFalse(motor.events.stream().anyMatch(event -> event.startsWith("seek:")));
    }

    @Test public void zeroRecoveryDoesNotResetCurrentMotorPosition() {
        state.restoreRecovery(new EpisodePlaybackState.RecoverySnapshot(0, false));
        lifecycle.onResume();
        assertEquals(50_000, motor.position);
        assertFalse(motor.playing);
        assertTrue(state.isUserPaused());
    }

    @Test public void stopCapturesCurrentMotorStateAndSavesWithoutChangingOrder() {
        lifecycle.onStart();
        events.clear();
        motor.position = 140_000;
        motor.playing = false;
        lifecycle.onStop();
        assertTrue(events.indexOf("syncCloudPlaybackProgress") < events.indexOf("session:false"));
        assertEquals(140_000, state.getRecoveryPositionMs());
        assertFalse(state.wasPlayingBeforePause());
        assertEquals(140_000, saves.get(0).positionMs);
    }

    @Test public void stopAndCloseReleaseTheSameSessionOnlyOnce() {
        lifecycle.onStart();
        lifecycle.onStart();
        lifecycle.onStop();
        lifecycle.close();
        assertEquals(1, events.stream().filter("session:true"::equals).count());
        assertEquals(1, events.stream().filter("session:false"::equals).count());
    }

    @Test public void startUsesRecoveryIntentWithoutRecreatingExistingPlayer() {
        state.setPlayingBeforePause(true);
        motor.playing = false;
        lifecycle.onStart();
        assertTrue(motor.playing);
        assertEquals("session:true", events.get(0));
        assertTrue(events.contains("requestAudioFocus"));
        assertFalse(events.contains("playWithExoPlayer"));
    }

    @Test public void startCanRecoverMissingMotorFromCurrentServer() {
        motor.player = null;
        servers = Arrays.asList((Server) null);
        selection.setCurrentServerIndex(0);
        directUrl = "https://example.test/video.mp4";
        state.setPlayingBeforePause(true);
        lifecycle.onStart();
        assertTrue(events.contains("playWithExoPlayer"));
        assertFalse(events.contains("requestAudioFocus"));
    }

    @Test public void missingMotorOrServerDoesNotInventRecovery() {
        motor.player = null;
        state.setPlayingBeforePause(true);
        lifecycle.onStart();
        assertFalse(events.contains("playWithExoPlayer"));
        lifecycle.onPause();
        assertTrue(state.wasPlayingBeforePause());
    }

    @Test public void stopKeepsTheIntentCapturedBeforeTheSystemPause() {
        motor.playing = true;
        lifecycle.onPause();
        assertTrue(state.wasPlayingBeforePause());
        lifecycle.onStop();
        assertTrue(state.wasPlayingBeforePause());
        assertEquals(2, saves.size());
        assertTrue(saves.get(0).wasPlaying);
        assertTrue(saves.get(1).wasPlaying);
        lifecycle.onStart(); lifecycle.onResume(); assertTrue(motor.playing);
    }

    @Test public void userPauseSurvivesTheCompleteBackgroundSequence() {
        motor.playing = false; state.setUserPaused(true);
        lifecycle.onPause(); lifecycle.onStop(); lifecycle.onStart(); lifecycle.onResume();
        assertFalse(motor.playing); assertTrue(state.isUserPaused());
        assertFalse(motor.events.contains("play"));
    }
    @Test public void bufferingPlayIntentSurvivesTheSystemPause() {
        motor.playing = false; motor.requestedPlay = true;
        lifecycle.onPause(); lifecycle.onStop();
        assertTrue(state.wasPlayingBeforePause());
        lifecycle.onStart(); lifecycle.onResume(); assertTrue(motor.playing);
    }
    @Test public void repeatedPauseDoesNotOverwriteTheFirstSnapshotButANewUserPauseDoes() {
        lifecycle.onPause(); lifecycle.onPause(); lifecycle.onStop(); assertTrue(state.wasPlayingBeforePause());
        lifecycle.onResume(); motor.playing = false; state.setUserPaused(true);
        lifecycle.onPause(); lifecycle.onStop(); assertFalse(state.wasPlayingBeforePause());
    }
    @Test public void closedCoordinatorCannotRestartPlayback() {
        lifecycle.close(); lifecycle.onStart(); lifecycle.onResume(); assertTrue(events.isEmpty());
    }
}
