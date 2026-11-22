package com.example.anime.offline;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.MenuItem;
import android.view.View;
import android.text.format.Formatter;
import android.widget.Toast;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.PopupMenu;
import androidx.media3.exoplayer.offline.Download;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.anime.MainActivity;
import com.example.anime.R;
import com.example.anime.activities.NoInternetActivity;
import com.example.anime.utils.NetworkUtils;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public final class DownloadsActivity extends AppCompatActivity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private OfflineDownloads store;
    private OfflineDownloadAdapter adapter;
    private View empty;
    private boolean redirecting;
    private final Runnable observer = this::refresh;
    private final Runnable tick = new Runnable() {
        @Override public void run() { refresh(); handler.postDelayed(this, 1000); }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (com.example.anime.maintenance.MaintenanceMonitor.guard(this)) return;
        if (getSupportActionBar() != null) getSupportActionBar().hide();
        setContentView(R.layout.activity_downloads);
        store = OfflineDownloads.get(this);
        com.google.android.material.appbar.MaterialToolbar toolbar = findViewById(R.id.downloadsToolbar);
        toolbar.setNavigationOnClickListener(view -> leave());
        empty = findViewById(R.id.downloadsEmpty);
        RecyclerView list = findViewById(R.id.downloadsList);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setItemAnimator(null);
        adapter = new OfflineDownloadAdapter(new OfflineDownloadAdapter.Actions() {
            @Override public boolean playable(Download download) { return store.playable(download); }
            @Override public boolean paused(Download download) { return download.state == Download.STATE_STOPPED || store.manager().getDownloadsPaused(); }
            @Override public String status(Download download) {
                if (store.playable(download)) return getString(R.string.offline_ready);
                if (download.state == Download.STATE_FAILED) return getString(R.string.offline_failed_short);
                if (download.state == Download.STATE_COMPLETED) return getString(R.string.offline_missing_short);
                return store.status(download);
            }
            @Override public void primary(Download download) { performAction(download); }
            @Override public void episodeMenu(View anchor, Download download) { showEpisodeMenu(anchor, download); }
            @Override public void animeMenu(View anchor, OfflineDownloadAdapter.AnimeGroup anime) { showAnimeMenu(anchor, anime); }
        });
        adapter.restoreState(state);
        list.setAdapter(adapter);
        MenuItem wifi = toolbar.getMenu().add(R.string.offline_wifi_only).setCheckable(true).setChecked(store.wifiOnly());
        wifi.setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER);
        wifi.setOnMenuItemClickListener(item -> {
            boolean enabled = !store.wifiOnly();
            store.setWifiOnly(enabled); item.setChecked(enabled); return true;
        });
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { leave(); }
        });
        store.whenReady(() -> { if (!isFinishing() && !isDestroyed()) refresh(); });
    }

    @Override protected void onStart() {
        super.onStart();
        if (store != null) store.observe(observer);
    }
    @Override protected void onResume() {
        super.onResume();
        if (store != null) handler.post(tick);
    }
    @Override protected void onPause() { handler.removeCallbacks(tick); super.onPause(); }
    @Override protected void onStop() {
        if (store != null) store.removeObserver(observer);
        super.onStop();
    }
    @Override protected void onSaveInstanceState(android.os.Bundle state) {
        if (adapter != null) adapter.saveState(state);
        super.onSaveInstanceState(state);
    }

    private void leave() {
        if (!NetworkUtils.isInternetAvailable(this)) { moveTaskToBack(true); return; }
        if (isTaskRoot()) startActivity(new Intent(this, MainActivity.class));
        finish();
    }

    private void refresh() {
        if (isFinishing() || isDestroyed() || redirecting) return;
        if (store.isReady() && !NetworkUtils.isInternetAvailable(this) && !store.hasPlayable()) {
            redirecting = true;
            startActivity(new Intent(this, NoInternetActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            finish();
            return;
        }
        adapter.submit(store.all());
        empty.setVisibility(store.isReady() && adapter.getItemCount() == 0 ? View.VISIBLE : View.GONE);
        findViewById(R.id.downloadsLoading).setVisibility(store.isReady() ? View.GONE : View.VISIBLE);
    }

    private void performAction(Download selected) {
        for (Download download : store.all()) {
            if (!download.request.id.equals(selected.request.id)) continue;
            if (download.state == Download.STATE_REMOVING || download.state == Download.STATE_RESTARTING) return;
            if (store.playable(download)) startActivity(OfflineDownloads.playbackIntent(this, download));
            else if (download.state == Download.STATE_FAILED || download.state == Download.STATE_COMPLETED)
                store.retry(download, error -> {
                    Toast.makeText(this, error == null ? getString(R.string.offline_added) : error, Toast.LENGTH_LONG).show();
                    refresh();
                });
            else store.setPaused(download.request.id, !(download.state == Download.STATE_STOPPED || store.manager().getDownloadsPaused()));
            return;
        }
    }

    private void showEpisodeMenu(View anchor, Download download) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(R.string.offline_details).setOnMenuItemClickListener(item -> {
            new AlertDialog.Builder(this).setTitle(R.string.offline_details)
                    .setMessage(getString(R.string.offline_episode_details, store.status(download),
                            Formatter.formatShortFileSize(this, download.getBytesDownloaded()), store.expirationLabel(download)))
                    .setPositiveButton(android.R.string.ok, null).show();
            return true;
        });
        menu.getMenu().add(R.string.offline_delete).setEnabled(download.state != Download.STATE_REMOVING)
                .setOnMenuItemClickListener(item -> {
                    new AlertDialog.Builder(this).setMessage(R.string.offline_delete_question)
                            .setPositiveButton(R.string.offline_delete, (dialog, which) -> store.remove(download.request.id))
                            .setNegativeButton(android.R.string.cancel, null).show(); return true;
                });
        menu.show();
    }

    private void showAnimeMenu(View anchor, OfflineDownloadAdapter.AnimeGroup anime) {
        Set<String> slots = new HashSet<>();
        for (OfflineDownloadAdapter.EpisodeRow row : anime.episodes) {
            OfflineEpisode episode = row.metadata;
            String pack = episode.packageId == null || episode.packageId.isEmpty() ? OfflineSeasonPackages.fallbackKey(episode.item) : episode.packageId;
            slots.add(OfflineAccessPolicy.id(episode.owner, pack, episode.language, 0));
        }
        List<OfflineDownloads.PackageInfo> packages = new ArrayList<>();
        for (OfflineDownloads.PackageInfo pack : store.packages()) if (slots.contains(pack.slot)) packages.add(pack);
        PopupMenu menu = new PopupMenu(this, anchor);
        if (packages.size() > 1) menu.getMenu().add(R.string.offline_remove_package).setOnMenuItemClickListener(item -> {
            String[] names = new String[packages.size()];
            for (int i = 0; i < packages.size(); i++) names[i] = packages.get(i).title;
            new AlertDialog.Builder(this).setTitle(R.string.offline_remove_package).setItems(names, (dialog, which) ->
                    new AlertDialog.Builder(this).setMessage(R.string.offline_remove_package_question)
                            .setPositiveButton(R.string.offline_delete, (confirmation, button) -> store.removePackage(packages.get(which).slot))
                            .setNegativeButton(android.R.string.cancel, null).show())
                    .setNegativeButton(android.R.string.cancel, null).show(); return true;
        });
        menu.getMenu().add(R.string.offline_delete_anime).setOnMenuItemClickListener(item -> {
            new AlertDialog.Builder(this).setMessage(getString(R.string.offline_delete_anime_question, anime.title))
                    .setPositiveButton(R.string.offline_delete, (dialog, which) -> {
                        for (OfflineDownloadAdapter.AnimeGroup current : OfflineDownloadAdapter.group(store.all()))
                            if (current.key.equals(anime.key)) for (OfflineDownloadAdapter.EpisodeRow row : current.episodes)
                                if (row.download.state != Download.STATE_REMOVING) store.remove(row.download.request.id);
                    }).setNegativeButton(android.R.string.cancel, null).show(); return true;
        });
        menu.show();
    }
}
