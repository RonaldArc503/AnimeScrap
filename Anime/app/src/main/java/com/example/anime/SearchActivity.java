package com.example.anime;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;



import androidx.annotation.Nullable;


import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.anime.models.AnimeSearchResult;
import com.example.anime.network.SearchScraper;

import java.util.ArrayList;
import java.util.List;

public class SearchActivity extends AppCompatActivity {
    private EditText etQuery; private Button btnSearch; private RecyclerView rv; private ProgressBar progress; private TextView tvEmpty;
    private SearchResultsAdapter adapter; private List<AnimeSearchResult> items = new ArrayList<>();

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_search);

        etQuery = findViewById(R.id.etQuery);
        btnSearch = findViewById(R.id.btnSearch);
        rv = findViewById(R.id.rvResults);
        progress = findViewById(R.id.progress);
        tvEmpty = findViewById(R.id.tvEmpty);

        rv.setLayoutManager(new LinearLayoutManager(this));
        adapter = new SearchResultsAdapter(this, items, r -> {
            // open detail
            Intent i = new Intent(SearchActivity.this, AnimeDetailActivity.class);
            i.putExtra("detailUrl", r.detailUrl);
            startActivity(i);
        });
        rv.setAdapter(adapter);

        btnSearch.setOnClickListener(v -> doSearch());
    }

    private void doSearch() {
        String q = etQuery.getText().toString().trim();
        if (q.isEmpty()) return;
        progress.setVisibility(View.VISIBLE);
        tvEmpty.setVisibility(View.GONE);
        items.clear(); adapter.notifyDataSetChanged();

        SearchScraper.search(this, q, new SearchScraper.SearchCallback() {
            @Override
            public void onResult(List<AnimeSearchResult> results) {
                runOnUiThread(() -> {
                    progress.setVisibility(View.GONE);
                    if (results.isEmpty()) {
                        tvEmpty.setVisibility(View.VISIBLE);
                    } else {
                        items.clear(); items.addAll(results); adapter.notifyDataSetChanged();
                    }
                });
            }

            @Override
            public void onError(Exception e) {
                runOnUiThread(() -> {
                    progress.setVisibility(View.GONE);
                    Toast.makeText(SearchActivity.this, "Error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }
}
