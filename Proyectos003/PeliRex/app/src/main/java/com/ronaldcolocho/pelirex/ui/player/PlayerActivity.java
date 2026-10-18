package com.ronaldcolocho.pelirex.ui.player;

import android.annotation.SuppressLint;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.OptIn;
import androidx.appcompat.app.AppCompatActivity;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;

import com.ronaldcolocho.pelirex.R;

public class PlayerActivity extends AppCompatActivity {

    private static final String TAG = "PlayerActivity";

    public static final String EXTRA_STREAM_URL = "streamUrl";
    public static final String EXTRA_QUALITY = "quality";
    public static final String EXTRA_TITLE = "title";

    private PlayerView playerView;
    private WebView webView;
    private ProgressBar progressBar;
    private TextView errorText;

    private ExoPlayer exoPlayer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (getSupportActionBar() != null) {
            getSupportActionBar().hide();
        }

        // Keep screen on and go fullscreen
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);

        setContentView(R.layout.activity_player);

        playerView = findViewById(R.id.player_view);
        webView = findViewById(R.id.player_webview);
        progressBar = findViewById(R.id.player_progress);
        errorText = findViewById(R.id.player_error_text);

        String streamUrl = getIntent().getStringExtra(EXTRA_STREAM_URL);
        String quality = getIntent().getStringExtra(EXTRA_QUALITY);
        String title = getIntent().getStringExtra(EXTRA_TITLE);

        Log.d(TAG, "Título: " + title);
        Log.d(TAG, "Calidad: " + quality);
        Log.d(TAG, "URL final seleccionada: " + streamUrl);

        if (streamUrl == null || streamUrl.trim().isEmpty()) {
            showError(getString(R.string.player_no_url));
            return;
        }

        if (isDirectStream(streamUrl)) {
            Log.d(TAG, "Modo: ExoPlayer (stream directo)");
            playWithExoPlayer(streamUrl);
        } else {
            Log.d(TAG, "Modo: WebView (URL embed)");
            loadWithWebView(streamUrl);
        }
    }

    // ─── ExoPlayer ───────────────────────────────────────────────────────────

    @OptIn(markerClass = UnstableApi.class)
    private void playWithExoPlayer(String url) {
        playerView.setVisibility(View.VISIBLE);
        progressBar.setVisibility(View.VISIBLE);

        exoPlayer = new ExoPlayer.Builder(this).build();
        playerView.setPlayer(exoPlayer);
        playerView.setKeepScreenOn(true);

        MediaItem mediaItem = MediaItem.fromUri(url);
        exoPlayer.setMediaItem(mediaItem);
        exoPlayer.prepare();
        exoPlayer.setPlayWhenReady(true);

        exoPlayer.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_READY || state == Player.STATE_ENDED) {
                    progressBar.setVisibility(View.GONE);
                }
                if (state == Player.STATE_BUFFERING) {
                    progressBar.setVisibility(View.VISIBLE);
                }
            }

            @Override
            public void onPlayerError(PlaybackException error) {
                Log.e(TAG, "ExoPlayer error: " + error.getMessage());
                progressBar.setVisibility(View.GONE);
                playerView.setVisibility(View.GONE);
                // Fallback: try loading in WebView
                Log.d(TAG, "Fallback a WebView");
                loadWithWebView(url);
            }
        });
    }

    // ─── WebView ──────────────────────────────────────────────────────────────

    @SuppressLint("SetJavaScriptEnabled")
    private void loadWithWebView(String url) {
        webView.setVisibility(View.VISIBLE);
        progressBar.setVisibility(View.VISIBLE);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setUserAgentString(
                "Mozilla/5.0 (Linux; Android 12; Pixel 6) "
                        + "AppleWebKit/537.36 (KHTML, like Gecko) "
                        + "Chrome/112.0.0.0 Mobile Safari/537.36");

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                if (newProgress >= 100) {
                    progressBar.setVisibility(View.GONE);
                }
            }
        });

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
                Log.e(TAG, "WebView error " + errorCode + ": " + description + " url=" + failingUrl);
                showError(getString(R.string.player_load_error));
            }
        });

        Log.d(TAG, "Cargando WebView: " + url);
        webView.loadUrl(url);
    }

    // ─── Helpers ─────────────────────────────────────────────────────────────

    /**
     * Returns true for direct streamable media files (HLS, MP4, MKV, WebM, DASH).
     * Returns false for embed pages that require a browser environment.
     */
    private boolean isDirectStream(String url) {
        String lower = url.toLowerCase();
        return lower.contains(".m3u8")
                || lower.contains(".mp4")
                || lower.contains(".mkv")
                || lower.contains(".webm")
                || lower.contains(".mpd");
    }

    private void showError(String message) {
        progressBar.setVisibility(View.GONE);
        playerView.setVisibility(View.GONE);
        webView.setVisibility(View.GONE);
        errorText.setText(message);
        errorText.setVisibility(View.VISIBLE);
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    // ─── Lifecycle ────────────────────────────────────────────────────────────

    @Override
    protected void onPause() {
        super.onPause();
        if (exoPlayer != null) {
            exoPlayer.pause();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (exoPlayer != null) {
            exoPlayer.play();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (exoPlayer != null) {
            exoPlayer.release();
            exoPlayer = null;
        }
        if (webView != null) {
            webView.stopLoading();
            webView.destroy();
        }
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack() && webView.getVisibility() == View.VISIBLE) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }
}


