package com.example.anime;

import android.os.Bundle;
import android.widget.ProgressBar;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.anime.adapters.CalendarAdapter;
import com.example.anime.network.ScheduleScraper;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;

public class CalendarioActivity extends AppCompatActivity {
    private RecyclerView recyclerView;
    private ProgressBar progressBar;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_calendario);

        recyclerView = findViewById(R.id.recyclerView);
        progressBar = findViewById(R.id.progressBar);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        progressBar.setVisibility(android.view.View.VISIBLE);

        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                Map<String, List<com.example.anime.models.AnimeSchedule>> schedule = ScheduleScraper.fetchSchedule();
                runOnUiThread(() -> {
                    progressBar.setVisibility(android.view.View.GONE);
                    recyclerView.setAdapter(new CalendarAdapter(schedule));
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    progressBar.setVisibility(android.view.View.GONE);
                    Toast.makeText(this, "Error de conexión o parsing", Toast.LENGTH_LONG).show();
                });
            }
        });
    }
}
