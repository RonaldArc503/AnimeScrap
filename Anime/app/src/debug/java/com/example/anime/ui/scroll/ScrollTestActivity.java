package com.example.anime.ui.scroll;

import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.NestedScrollView;
import androidx.recyclerview.widget.ConcatAdapter;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import androidx.viewpager2.widget.ViewPager2;
import com.example.anime.R;
import com.example.anime.manga.adapters.MangaChapterAdapter;
import com.example.anime.manga.models.MangaChapter;
import com.example.anime.ui.DetailContentRows;
import java.util.ArrayList;
import java.util.List;

/** Debug-only deterministic scroll surface; no catalog requests or progress writes. */
public final class ScrollTestActivity extends AppCompatActivity {
    public RecyclerView list;
    public NestedScrollView scroll;
    public SwipeRefreshLayout refresh;
    public DetailContentRows header;
    public ViewPager2 pager;
    public int distance, clicks, refreshes, binds;
    public String clickedChapter;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        String kind = getIntent().getStringExtra("kind");
        boolean nativePhysics = getIntent().getBooleanExtra("native", false);
        boolean horizontal = getIntent().getBooleanExtra("horizontal", false);
        if ("pager".equals(kind)) {
            pager = new ViewPager2(this);
            if (!nativePhysics) ScrollPhysics.configurePagerTouch(pager);
            pager.setAdapter(new RecyclerView.Adapter<RecyclerView.ViewHolder>() {
                @Override public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int type) {
                    TextView text = row(0); text.setLayoutParams(new ViewGroup.LayoutParams(-1, -1));
                    return new RecyclerView.ViewHolder(text) { };
                }
                @Override public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) { ((TextView) holder.itemView).setText("Page " + position); }
                @Override public int getItemCount() { return 5; }
            });
            setContentView(pager);
        } else if ("manga".equals(kind)) {
            setContentView(R.layout.activity_manga_detail);
            list = findViewById(R.id.rvMangaChapters);
            list.setLayoutManager(new LinearLayoutManager(this));
            header = new DetailContentRows((ViewGroup) getLayoutInflater()
                    .inflate(R.layout.manga_detail_content_rows, list, false));
            header.<TextView>findView(R.id.tvDetailTitle).setText("Scroll QA");
            header.findView(R.id.btnStartReading).setOnClickListener(v -> clicks++);
            MangaChapterAdapter chapters = new MangaChapterAdapter(ch -> clickedChapter = ch.getId());
            List<MangaChapter> items = new ArrayList<>();
            for (int i = 0; i < 5000; i++) {
                MangaChapter chapter = new MangaChapter(); chapter.setId("chapter-" + i);
                chapter.setChapterNumber(String.valueOf(i + 1)); items.add(chapter);
            }
            chapters.setItems(items);
            list.setItemAnimator(null);
            list.setAdapter(new ConcatAdapter(header, chapters));
        } else if ("nested".equals(kind)) {
            scroll = nativePhysics ? new NestedScrollView(this) : new NaturalNestedScrollView(this);
            LinearLayout content = new LinearLayout(this); content.setOrientation(LinearLayout.VERTICAL);
            for (int i = 0; i < 100; i++) content.addView(row(i), new LinearLayout.LayoutParams(-1, dp(96)));
            scroll.addView(content);
            scroll.setOnScrollChangeListener((NestedScrollView.OnScrollChangeListener)
                    (v, x, y, oldX, oldY) -> distance += y - oldY);
            refresh = new SwipeRefreshLayout(this); refresh.addView(scroll);
            refresh.setOnRefreshListener(() -> { refreshes++; refresh.setRefreshing(false); });
            setContentView(refresh);
        } else {
            list = nativePhysics ? new RecyclerView(this) : new NaturalRecyclerView(this);
            list.setLayoutManager(new LinearLayoutManager(this, horizontal ? RecyclerView.HORIZONTAL : RecyclerView.VERTICAL, false));
            list.setItemAnimator(null);
            list.setAdapter(new RecyclerView.Adapter<RecyclerView.ViewHolder>() {
                @Override public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int type) {
                    TextView text = row(0); text.setLayoutParams(new RecyclerView.LayoutParams(horizontal ? dp(96) : -1, horizontal ? -1 : dp(96)));
                    return new RecyclerView.ViewHolder(text) { };
                }
                @Override public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) { binds++; ((TextView) holder.itemView).setText("Row " + position); }
                @Override public int getItemCount() { return 5000; }
            });
            list.addOnScrollListener(new RecyclerView.OnScrollListener() {
                @Override public void onScrolled(RecyclerView view, int dx, int dy) { distance += horizontal ? dx : dy; }
            });
            setContentView(list);
        }
    }

    private TextView row(int index) {
        TextView text = new TextView(this); text.setText("Row " + index); text.setTextColor(0xFFFFFFFF);
        text.setBackgroundColor(index % 2 == 0 ? 0xFF292333 : 0xFF15131D);
        text.setOnClickListener(v -> clicks++); return text;
    }
    public int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
