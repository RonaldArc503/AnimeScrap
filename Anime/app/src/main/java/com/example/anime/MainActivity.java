package com.example.anime;

import android.os.Bundle;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import android.content.Intent;

import com.example.anime.SearchFragment;
import com.example.anime.ProfileFragment;
import com.example.anime.SearchActivity;

import com.google.android.material.bottomnavigation.BottomNavigationView;

/**
 * MainActivity ahora actúa como contenedor de fragments con BottomNavigationView.
 */
public class MainActivity extends AppCompatActivity {

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        BottomNavigationView bottom = findViewById(R.id.bottom_navigation);

        // Cargar HomeFragment por defecto
        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.fragment_container, new HomeFragment())
                    .commit();
            bottom.setSelectedItemId(R.id.nav_home);
        }

        bottom.setOnItemSelectedListener(item -> {
            Fragment f = null;
            int id = item.getItemId();
            if (id == R.id.nav_search) {
                // Abrir SearchActivity en lugar de usar el fragment vacío
                Intent i = new Intent(MainActivity.this, SearchActivity.class);
                startActivity(i);
                return true;
            } else if (id == R.id.nav_calendar) {
                f = new CalendarFragment();
            } else if (id == R.id.nav_home) {
                f = new HomeFragment();
            } else if (id == R.id.nav_profile) {
                f = new ProfileFragment();
            }
            if (f != null) {
                getSupportFragmentManager().beginTransaction()
                        .replace(R.id.fragment_container, f)
                        .commit();
                return true;
            }
            return false;
        });
    }

    // MainActivity sólo hospeda fragments; la lógica de lista/búsqueda está en los fragments.
}