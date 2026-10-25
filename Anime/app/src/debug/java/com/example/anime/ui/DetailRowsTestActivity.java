package com.example.anime.ui;

import android.os.Bundle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.anime.R;
import com.example.anime.adapters.SeasonAdapter;
import com.example.anime.models.Episode;
import com.example.anime.models.Season;
import java.util.ArrayList;
import java.util.List;

/** Debug-only host: deterministic catalog, no scraper, playback, or progress writes. */
public final class DetailRowsTestActivity extends AppCompatActivity {
    public RecyclerView recycler;
    public SeasonAdapter seasons;
    public String clickedUrl;
    public List<Season> catalogs;
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        recycler = new RecyclerView(this); recycler.setId(R.id.rvSeasons);
        recycler.setLayoutManager(new LinearLayoutManager(this)); recycler.setItemAnimator(null); recycler.setSaveEnabled(false);
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(recycler, (view, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom); return insets;
        });
        setContentView(recycler);
        int count = getIntent().getIntExtra("count", 220), seasonCount = getIntent().getIntExtra("seasons", 1);
        catalogs = new ArrayList<>();
        for (int s = 0; s < seasonCount; s++) {
            Season season = new Season("Temporada " + (s + 1)); List<Episode> episodes = new ArrayList<>();
            for (int i = 1; i <= count; i++) {
                Episode episode = new Episode(); episode.setEpisodeNumber(String.valueOf(i)); episode.setTitle("Episodio " + i);
                episode.setDetailUrl("https://qa.invalid/season-" + (s + 1) + "/" + i); episodes.add(episode);
            }
            season.setEpisodes(episodes); catalogs.add(season);
        }
        seasons = new SeasonAdapter(this, catalogs, episode -> clickedUrl = episode.getDetailUrl(), url -> false, "QA", null, null);
        if (saved != null) seasons.restorePageState(saved.getBundle("pages"));
        seasons.setOnPageChangedListener(key -> recycler.post(() -> {
            int position = seasons.positionOf(key);
            if (position >= 0) ((LinearLayoutManager) recycler.getLayoutManager()).scrollToPositionWithOffset(position, 8);
        }));
        recycler.setAdapter(seasons.asAdapter());
        if (saved != null) DetailScrollPosition.restore(recycler, 0, seasons, saved.getBundle("anchor"));
    }
    @Override public void onSaveInstanceState(Bundle state) {
        state.putBundle("pages", seasons.savePageState()); state.putBundle("anchor", DetailScrollPosition.capture(recycler, 0, seasons));
        super.onSaveInstanceState(state);
    }
    @Override public void onDestroy() { seasons.close(); super.onDestroy(); }
}
