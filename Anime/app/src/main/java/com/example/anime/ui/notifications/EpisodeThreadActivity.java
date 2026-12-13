package com.example.anime.ui.notifications;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.MenuItem;
import android.view.View;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.anime.R;
import com.example.anime.WatchedManager;
import com.example.anime.activities.EpisodeDetailActivity;
import com.example.anime.comments.EpisodeCommentsSection;
import com.example.anime.models.AnimeItem;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public final class EpisodeThreadActivity extends AppCompatActivity {
    private static final String ANIME_ITEM = "anime_item";
    private static final String EPISODE_KEY = "episode_key";
    private static final String EPISODE_NUMBER = "episode_number";
    private static final String THREAD = "thread";
    private static final String REPLY = "reply";
    private static final String RESPOND = "respond";

    private EpisodeCommentsSection comments;

    static Intent openIntent(Context context, AnimeItem item, HomeInboxStore.Entry notice, boolean respond) {
        return openIntent(context, item, notice.episodeKey, notice.number, notice.thread)
                .putExtra(REPLY, notice.reply)
                .putExtra(RESPOND, respond);
    }

    public static Intent openIntent(Context context, AnimeItem item, String episodeKey, int number, String thread) {
        return new Intent(context, EpisodeThreadActivity.class)
                .putExtra(ANIME_ITEM, item)
                .putExtra(EPISODE_KEY, episodeKey)
                .putExtra(EPISODE_NUMBER, number)
                .putExtra(THREAD, thread);
    }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent intent = getIntent();
        Object item = intent.getSerializableExtra(ANIME_ITEM);
        String episodeKey = intent.getStringExtra(EPISODE_KEY);
        int number = intent.getIntExtra(EPISODE_NUMBER, -1);
        String thread = intent.getStringExtra(THREAD);
        String reply = intent.getStringExtra(REPLY);
        if (!(item instanceof AnimeItem) || number < 0 || episodeKey == null
                || !episodeKey.matches("canon_[a-z0-9_]{1,100}#ep_" + number)
                || thread == null || !thread.matches("[A-Za-z0-9_-]{1,128}")) {
            Toast.makeText(this, R.string.home_inbox_unavailable_thread, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        AnimeItem episode = (AnimeItem) item;
        setContentView(R.layout.activity_episode_thread);
        View root = findViewById(R.id.episodeThreadRoot);
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, windowInsets) -> {
            Insets safe = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            return windowInsets;
        });
        ViewCompat.requestApplyInsets(root);
        MaterialToolbar toolbar = findViewById(R.id.episodeThreadToolbar);
        toolbar.setTitle(episode.getTitulo());
        toolbar.setSubtitle(episode.getEpisodio());
        toolbar.setNavigationOnClickListener(view -> finish());

        String url = HomeInboxStore.safeEpisodeUrl(episode.getDetailUrl(), number);
        if (!url.isEmpty()) {
            boolean watched = WatchedManager.isWatched(this, url, episode.getTitulo());
            MenuItem playback = toolbar.getMenu().add(watched ? R.string.episode_thread_rewatch : R.string.episode_thread_play);
            playback.setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
            playback.setOnMenuItemClickListener(action -> {
                if (watched) {
                    new MaterialAlertDialogBuilder(this)
                            .setTitle(R.string.episode_thread_rewatch)
                            .setMessage(R.string.episode_thread_rewatch_warning)
                            .setNegativeButton(R.string.episode_thread_stay, null)
                            .setPositiveButton(R.string.episode_thread_rewatch, (dialog, which) -> play(episode))
                            .show();
                } else {
                    play(episode);
                }
                return true;
            });
        }

        String targetReply = reply != null && reply.matches("[A-Za-z0-9_-]{1,128}") ? reply : null;
        boolean respond = savedInstanceState == null && intent.getBooleanExtra(RESPOND, false);
        comments = new EpisodeCommentsSection(findViewById(R.id.episodeThreadScroll), thread,
                targetReply, respond, findViewById(R.id.episodeThreadReplyFooter));
        comments.showEpisodeByKey(episodeKey, episode.getTitulo(), url, number);
    }

    private void play(AnimeItem episode) {
        startActivity(new Intent(this, EpisodeDetailActivity.class).putExtra(ANIME_ITEM, episode));
    }

    @Override protected void onResume() {
        super.onResume();
        if (comments != null) comments.setForeground(true);
    }

    @Override protected void onPause() {
        if (comments != null) comments.setForeground(false);
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (comments != null) comments.close();
        super.onDestroy();
    }
}
