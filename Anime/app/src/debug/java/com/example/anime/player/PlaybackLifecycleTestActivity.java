package com.example.anime.player;

import android.app.Activity;
import android.os.Bundle;
import android.widget.FrameLayout;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;
import java.lang.reflect.Proxy;
import java.util.*;
import java.util.concurrent.*;

/** Real local decoder and Android lifecycle, without personal progress, network or cloud writes. Debug only. */
@UnstableApi
public class PlaybackLifecycleTestActivity extends Activity {
    public ExoPlayer player;
    public android.webkit.WebView web;
    public boolean webMode, lastKnownWebPaused;
    public long webPositionMs;
    public long savedWebPositionMs;
    public int monitorStarts;
    public boolean returnedHome;
    public boolean pictureInPictureEnabled;
    public EpisodePlaybackLifecycleCoordinator coordinator() { return lifecycle; }
    public final EpisodePlaybackState state = new EpisodePlaybackState();
    public final List<EpisodePlaybackState.RecoverySnapshot> snapshots = new ArrayList<>();
    private EpisodePlaybackLifecycleCoordinator lifecycle;
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        FrameLayout root = new FrameLayout(this); setContentView(root);
        webMode = getIntent().getBooleanExtra("web", false);
        EpisodeUiInitializer.Views views = new EpisodeUiInitializer.Views();
        if (webMode) {
            web = new android.webkit.WebView(this); web.getSettings().setJavaScriptEnabled(true);
            web.getSettings().setAllowFileAccess(true); web.getSettings().setMediaPlaybackRequiresUserGesture(false);
            web.addJavascriptInterface(new Object() {
                @android.webkit.JavascriptInterface public void report(boolean paused, double millis) {
                    runOnUiThread(() -> { lastKnownWebPaused = paused; webPositionMs = Math.max(0, Math.round(millis));
                    });
                }
            }, "FixturePlayback");
            root.addView(web); views.webViewPlayer = web;
        } else {
            player = new ExoPlayer.Builder(this).build(); player.setVolume(0); player.setRepeatMode(Player.REPEAT_MODE_ALL);
            player.setAudioAttributes(new androidx.media3.common.AudioAttributes.Builder().setUsage(androidx.media3.common.C.USAGE_MEDIA)
                    .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MOVIE).build(), true);
            PlayerView view = new PlayerView(this); view.setPlayer(player); root.addView(view); views.exoPlayerView = view;
        }
        state.setPlayingBeforePause(true);
        EpisodeProgressSyncCoordinator progress = new EpisodeProgressSyncCoordinator(null, null, state, null,
                EpisodePlayerScheduler.mainThread(), EpisodePlayerScheduler.mainThread(), work, System::currentTimeMillis, (level,message)->{}) {
            @Override public void saveCurrentProgressSnapshot() { snapshots.add(state.recoverySnapshot()); savedWebPositionMs = webPositionMs; }
            @Override public void syncCloudPlaybackProgress(boolean force) { }
            @Override public void stopProgressAutoSave() { }
            @Override public long getSavedProgressMs() { return savedWebPositionMs; }
        };
        EpisodePlaybackLifecycleCoordinator.Host host = (EpisodePlaybackLifecycleCoordinator.Host) Proxy.newProxyInstance(
                EpisodePlaybackLifecycleCoordinator.Host.class.getClassLoader(), new Class<?>[]{EpisodePlaybackLifecycleCoordinator.Host.class}, (proxy,method,args)-> {
                    switch(method.getName()) {
                        case "isPictureInPictureEnabled": return pictureInPictureEnabled;
                        case "getExoPlayer": return player;
                        case "getServerList": return Collections.singletonList(null);
                        case "getCurrentServerDirectUrl": return "file:///android_asset/phase5-video.mp4";
                        case "playWithExoPlayer": throw new AssertionError("An existing WebView must not restart through native playback");
                        case "returnToHome": returnedHome = true; return null;
                        case "isLastKnownWebPaused": return lastKnownWebPaused;
                        case "isHostFinishingOrDestroyed": return isFinishing() || isDestroyed();
                        case "startWebViewEndDetector": monitorStarts++; return null;
                    }
                    if(method.getReturnType()==boolean.class)return false;
                    return null;
                });
        EpisodePlaybackOrchestrator.Selection selection = new EpisodePlaybackOrchestrator.Selection();
        selection.setCurrentServerIndex(0);
        lifecycle = new EpisodePlaybackLifecycleCoordinator(host,new WebJsExecutionGate(),views,state,active->{},selection,progress);
        if(saved!=null) {
            lifecycle.onRestoreInstanceState(saved); webPositionMs = saved.getLong("qa_web_position", 0);
            savedWebPositionMs = webPositionMs;
            lastKnownWebPaused = saved.getBoolean("qa_web_paused", false);
        }
        if (webMode) {
            String autoplay = state.wasPlayingBeforePause() ? "autoplay" : "";
            web.loadDataWithBaseURL("file:///android_asset/", "<html><body style='margin:0;background:black'><video id='fixtureVideo' "
                    + autoplay + " muted loop playsinline style='width:100%;height:100%'><source src='phase5-video.mp4' type='video/mp4'></video>"
                    + "<script>var video=document.querySelector('video');setInterval(function(){FixturePlayback.report(video.paused,video.currentTime*1000);},100);</script></body></html>", "text/html", "UTF-8", null);
        } else { player.setMediaItem(MediaItem.fromUri("asset:///phase5-video.mp4")); player.prepare(); }
    }
    @Override protected void onStart(){super.onStart();if(lifecycle!=null)lifecycle.onStart();}
    @Override protected void onResume(){super.onResume();if(lifecycle!=null)lifecycle.onResume();}
    @Override protected void onPause(){if(lifecycle!=null)lifecycle.onPause();super.onPause();}
    @Override protected void onStop(){if(lifecycle!=null)lifecycle.onStop();super.onStop();}
    @Override protected void onSaveInstanceState(Bundle out){if(lifecycle!=null)lifecycle.onSaveInstanceState(out);out.putLong("qa_web_position",webPositionMs);out.putBoolean("qa_web_paused",lastKnownWebPaused);super.onSaveInstanceState(out);}
    @Override protected void onDestroy(){if(lifecycle!=null)lifecycle.close();if(player!=null)player.release();if(web!=null){web.removeJavascriptInterface("FixturePlayback");web.destroy();}work.shutdownNow();super.onDestroy();}
}
