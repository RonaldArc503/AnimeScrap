package com.example.anime.player;
import android.content.Intent;
import android.os.SystemClock;
import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class PlaybackLifecycleDeviceTest {
    @Test public void enabledPreferenceIgnoresSavedTimeoutWithoutRequiringAVisibleFloatingWindow() {
        for (boolean web : new boolean[]{false, true}) {
            Intent intent = new Intent(InstrumentationRegistry.getInstrumentation().getTargetContext(), PlaybackLifecycleTestActivity.class).putExtra("web", web);
            try (ActivityScenario<PlaybackLifecycleTestActivity> scenario = ActivityScenario.launch(intent)) {
                if (web) waitWeb(scenario, false); else waitPlaying(scenario);
                scenario.moveToState(Lifecycle.State.CREATED);
                scenario.onActivity(a -> {
                    android.os.Bundle saved = new android.os.Bundle();
                    a.coordinator().onSaveInstanceState(saved);
                    saved.putLong("playbackBackgroundedAt", SystemClock.elapsedRealtime() - 60_001);
                    a.pictureInPictureEnabled = true;
                    a.coordinator().onRestoreInstanceState(saved);
                    android.os.Bundle updated = new android.os.Bundle();
                    a.coordinator().onSaveInstanceState(updated);
                    assertEquals(-1, updated.getLong("playbackBackgroundedAt"));
                });
                scenario.moveToState(Lifecycle.State.RESUMED);
                if (web) waitWeb(scenario, false); else waitPlaying(scenario);
                scenario.onActivity(a -> assertFalse(a.returnedHome));
            }
        }
    }

    @Test public void nativeQuickReturnReusesThePlayerAndPreparesItsExistingSourceWhenIdle() {
        Intent intent = new Intent(InstrumentationRegistry.getInstrumentation().getTargetContext(), PlaybackLifecycleTestActivity.class);
        java.util.concurrent.atomic.AtomicReference<androidx.media3.exoplayer.ExoPlayer> original = new java.util.concurrent.atomic.AtomicReference<>();
        try (ActivityScenario<PlaybackLifecycleTestActivity> scenario = ActivityScenario.launch(intent)) {
            waitPlaying(scenario);
            scenario.onActivity(a -> original.set(a.player));
            scenario.moveToState(Lifecycle.State.CREATED);
            scenario.onActivity(a -> a.player.stop());
            scenario.moveToState(Lifecycle.State.RESUMED);
            waitPlaying(scenario);
            scenario.onActivity(a -> { assertSame(original.get(), a.player); assertFalse(a.returnedHome); });
        }
    }

    @Test public void savedBackgroundTimeoutPreventsNativeAndWebPlaybackFromRestarting() {
        for (boolean web : new boolean[]{false, true}) {
            Intent intent = new Intent(InstrumentationRegistry.getInstrumentation().getTargetContext(), PlaybackLifecycleTestActivity.class).putExtra("web", web);
            try (ActivityScenario<PlaybackLifecycleTestActivity> scenario = ActivityScenario.launch(intent)) {
                if (web) waitWeb(scenario, false); else waitPlaying(scenario);
                scenario.onActivity(a -> {
                    android.os.Bundle savedBeforePause = new android.os.Bundle();
                    a.coordinator().onSaveInstanceState(savedBeforePause);
                    assertTrue("Saving before onPause must also retain the timeout timestamp",
                            savedBeforePause.getLong("playbackBackgroundedAt", -1) >= 0);
                });
                scenario.moveToState(Lifecycle.State.CREATED);
                scenario.onActivity(a -> {
                    android.os.Bundle saved = new android.os.Bundle();
                    a.coordinator().onSaveInstanceState(saved);
                    assertFalse(EpisodePlaybackLifecycleCoordinator.isBackgroundSessionExpired(saved, false));
                    saved.putLong("playbackBackgroundedAt", SystemClock.elapsedRealtime() - 60_001);
                    assertTrue(EpisodePlaybackLifecycleCoordinator.isBackgroundSessionExpired(saved, false));
                    assertFalse(EpisodePlaybackLifecycleCoordinator.isBackgroundSessionExpired(saved, true));
                    a.coordinator().onRestoreInstanceState(saved);
                });
                scenario.moveToState(Lifecycle.State.RESUMED);
                scenario.onActivity(a -> { assertTrue(a.returnedHome); if (!web) assertFalse(a.player.getPlayWhenReady()); });
                if (web) waitWeb(scenario, true);
            }
        }
    }

    @Test public void webResumeKeepsTheLivePositionInsteadOfSeekingToAnOlderSavedPosition() {
        Intent intent = new Intent(InstrumentationRegistry.getInstrumentation().getTargetContext(), PlaybackLifecycleTestActivity.class).putExtra("web", true);
        try (ActivityScenario<PlaybackLifecycleTestActivity> scenario = ActivityScenario.launch(intent)) {
            waitWeb(scenario, false);
            AtomicBoolean checked = new AtomicBoolean();
            scenario.onActivity(a -> {
                String script = "var before=document.querySelector('video').currentTime;"
                        + WebPlayerScriptProvider.buildResumeOnResumeScript(1, 0.001, true)
                        + ";document.querySelector('video').currentTime>=before";
                a.web.evaluateJavascript(script, value -> checked.set("true".equals(value)));
            });
            long deadline = SystemClock.uptimeMillis() + 3000;
            while (!checked.get() && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(50);
            assertTrue("Returning should keep the live video position", checked.get());
        }
    }

    @Test public void nativeFullLifecycleKeepsIntentAndResumesTheActualDecoder() {
        Intent intent = new Intent(InstrumentationRegistry.getInstrumentation().getTargetContext(),PlaybackLifecycleTestActivity.class);
        try(ActivityScenario<PlaybackLifecycleTestActivity> scenario=ActivityScenario.launch(intent)) {
            waitPlaying(scenario);
            scenario.moveToState(Lifecycle.State.CREATED);
            scenario.onActivity(activity->{assertTrue("onStop lost the intent captured by onPause",activity.state.wasPlayingBeforePause());assertFalse(activity.player.getPlayWhenReady());});
            scenario.moveToState(Lifecycle.State.RESUMED);waitPlaying(scenario);
            scenario.onActivity(a->a.setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE));
            SystemClock.sleep(1200);waitPlaying(scenario);
            scenario.onActivity(a->a.setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT));
            SystemClock.sleep(1000);waitPlaying(scenario);
        }
    }
    private void waitPlaying(ActivityScenario<PlaybackLifecycleTestActivity> scenario) {
        AtomicBoolean playing=new AtomicBoolean();long end=SystemClock.uptimeMillis()+10000;
        while(SystemClock.uptimeMillis()<end) {
            scenario.onActivity(activity->playing.set(activity.player.isPlaying()&&activity.player.getCurrentPosition()>300));
            if(playing.get())return;SystemClock.sleep(100);
        }
        fail("Local video did not play");
    }

    @Test public void explicitNativePauseSurvivesStopStartAndRecreation() {
        Intent intent=new Intent(InstrumentationRegistry.getInstrumentation().getTargetContext(),PlaybackLifecycleTestActivity.class);
        try(ActivityScenario<PlaybackLifecycleTestActivity> scenario=ActivityScenario.launch(intent)) {
            waitPlaying(scenario);scenario.onActivity(a->{a.player.pause();a.state.setUserPaused(true);});
            scenario.moveToState(Lifecycle.State.CREATED);scenario.moveToState(Lifecycle.State.RESUMED);scenario.recreate();
            SystemClock.sleep(500);scenario.onActivity(a->{assertFalse(a.player.getPlayWhenReady());assertTrue(a.state.isUserPaused());});
        }
    }
    @Test public void webVideoResumesAndAnExplicitPauseSurvivesTheSameSequence() {
        Intent intent=new Intent(InstrumentationRegistry.getInstrumentation().getTargetContext(),PlaybackLifecycleTestActivity.class).putExtra("web",true);
        try(ActivityScenario<PlaybackLifecycleTestActivity> scenario=ActivityScenario.launch(intent)) {
            waitWeb(scenario,false);
            scenario.moveToState(Lifecycle.State.CREATED);scenario.onActivity(a->assertTrue(a.state.wasPlayingBeforePause()));
            scenario.moveToState(Lifecycle.State.RESUMED);waitWeb(scenario,false);
            scenario.onActivity(a->a.setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE));
            SystemClock.sleep(1300);waitWeb(scenario,false);
            scenario.onActivity(a->a.setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT));
            SystemClock.sleep(1300);waitWeb(scenario,false);
            scenario.onActivity(a->{a.state.setUserPaused(true);a.web.evaluateJavascript("document.querySelector('video').pause();",null);});
            waitWeb(scenario,true);scenario.moveToState(Lifecycle.State.CREATED);scenario.moveToState(Lifecycle.State.RESUMED);
            SystemClock.sleep(1100);waitWeb(scenario,true);
            scenario.recreate();SystemClock.sleep(1200);waitWeb(scenario,true);
        }
    }
    @Test public void nativeTransientAudioFocusLossKeepsThePlayRequest() {
        Intent intent=new Intent(InstrumentationRegistry.getInstrumentation().getTargetContext(),PlaybackLifecycleTestActivity.class);
        try(ActivityScenario<PlaybackLifecycleTestActivity> scenario=ActivityScenario.launch(intent)) {
            waitPlaying(scenario);
            java.util.concurrent.atomic.AtomicReference<android.media.AudioFocusRequest> focus=new java.util.concurrent.atomic.AtomicReference<>();
            scenario.onActivity(a->{
                android.media.AudioManager manager=(android.media.AudioManager)a.getSystemService(android.content.Context.AUDIO_SERVICE);
                android.media.AudioFocusRequest request=new android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                        .setAudioAttributes(new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).build())
                        .setOnAudioFocusChangeListener(change->{}).build();
                focus.set(request);assertEquals(android.media.AudioManager.AUDIOFOCUS_REQUEST_GRANTED,manager.requestAudioFocus(request));
            });
            AtomicBoolean suppressed=new AtomicBoolean();long end=SystemClock.uptimeMillis()+4000;
            while(SystemClock.uptimeMillis()<end&&!suppressed.get()) {
                scenario.onActivity(a->suppressed.set(!a.player.isPlaying()&&a.player.getPlayWhenReady()));SystemClock.sleep(100);
            }
            try { assertTrue("Native transient focus did not suppress playback",suppressed.get()); }
            finally { scenario.onActivity(a->((android.media.AudioManager)a.getSystemService(android.content.Context.AUDIO_SERVICE)).abandonAudioFocusRequest(focus.get())); }
            waitPlaying(scenario);scenario.onActivity(a->assertFalse(a.state.isUserPaused()));
        }
    }
    @Test public void rapidWebResumeThenStopCannotStartDelayedMonitors() {
        Intent intent=new Intent(InstrumentationRegistry.getInstrumentation().getTargetContext(),PlaybackLifecycleTestActivity.class).putExtra("web",true);
        try(ActivityScenario<PlaybackLifecycleTestActivity> scenario=ActivityScenario.launch(intent)) {
            waitWeb(scenario,false);scenario.moveToState(Lifecycle.State.CREATED);
            scenario.onActivity(a->a.monitorStarts=0);
            scenario.moveToState(Lifecycle.State.RESUMED);scenario.moveToState(Lifecycle.State.CREATED);
            SystemClock.sleep(1200);scenario.onActivity(a->assertEquals(0,a.monitorStarts));
            scenario.moveToState(Lifecycle.State.RESUMED);waitWeb(scenario,false);
        }
    }
    @Test public void webPauseDuringTheResumeDelayIsNotOverridden() {
        Intent intent=new Intent(InstrumentationRegistry.getInstrumentation().getTargetContext(),PlaybackLifecycleTestActivity.class).putExtra("web",true);
        try(ActivityScenario<PlaybackLifecycleTestActivity> scenario=ActivityScenario.launch(intent)) {
            waitWeb(scenario,false);scenario.moveToState(Lifecycle.State.CREATED);scenario.moveToState(Lifecycle.State.RESUMED);
            scenario.onActivity(a->{a.state.setUserPaused(true);a.web.evaluateJavascript("document.querySelector('video').pause();",null);});
            SystemClock.sleep(1400);waitWeb(scenario,true);
        }
    }
    @Test public void finalWebProgressSnapshotSurvivesStoppingTheMonitors() {
        Intent intent=new Intent(InstrumentationRegistry.getInstrumentation().getTargetContext(),PlaybackLifecycleTestActivity.class).putExtra("web",true);
        try(ActivityScenario<PlaybackLifecycleTestActivity> scenario=ActivityScenario.launch(intent)) {
            waitWeb(scenario,false);java.util.concurrent.atomic.AtomicLong saved=new java.util.concurrent.atomic.AtomicLong();
            scenario.onActivity(a->{
                EpisodeWebTimingCoordinator.Callback callback=(EpisodeWebTimingCoordinator.Callback)java.lang.reflect.Proxy.newProxyInstance(
                        EpisodeWebTimingCoordinator.Callback.class.getClassLoader(),new Class<?>[]{EpisodeWebTimingCoordinator.Callback.class},(proxy,method,args)->{
                            if(method.getName().equals("onSaveProgressMs")){saved.set((Long)args[0]);return null;}
                            if(method.getName().equals("shouldPersistProgress"))return true;
                            return method.getReturnType()==boolean.class?false:null;
                        });
                EpisodeWebTimingCoordinator timing=new EpisodeWebTimingCoordinator(callback,new WebJsExecutionGate());
                timing.saveWebViewProgress(a.web,"https://qa.invalid/episode");timing.stopAllMonitors();
            });
            long end=SystemClock.uptimeMillis()+3000;while(saved.get()==0&&SystemClock.uptimeMillis()<end)SystemClock.sleep(50);
            assertTrue("Final real WebView timestamp was discarded",saved.get()>0);
        }
    }
    private void waitWeb(ActivityScenario<PlaybackLifecycleTestActivity> scenario, boolean paused) {
        AtomicBoolean observed=new AtomicBoolean();long end=SystemClock.uptimeMillis()+10000;
        while(SystemClock.uptimeMillis()<end) {
            scenario.onActivity(a->a.web.evaluateJavascript("(function(){var v=document.querySelector('video');return !!v&&v.paused==="+paused+"&&(v.paused||v.currentTime>0.3);})()",value->observed.set("true".equals(value))));
            if(observed.get())return;SystemClock.sleep(150);
        }
        fail("Web video did not reach paused="+paused);
    }
}
