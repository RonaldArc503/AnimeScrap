package com.example.anime;

import android.content.Intent;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;

import com.example.anime.ProfileFragment;
import com.example.anime.SearchFragment;
import com.example.anime.ui.settings.SettingsActivity;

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
                f = new SearchFragment();
            } else if (id == R.id.nav_calendar) {
                f = new CalendarFragment();
            } else if (id == R.id.nav_home) {
                f = new HomeFragment();
            } else if (id == R.id.nav_profile) {
                f = new ProfileFragment();
            }
            if (f != null) {
                getSupportFragmentManager().beginTransaction()
                        .setCustomAnimations(
                                android.R.anim.fade_in,
                                android.R.anim.fade_out)
                        .replace(R.id.fragment_container, f)
                        .commit();
                return true;
            }
            return false;
        });
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.main_menu, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == R.id.menu_settings) {
            Intent intent = new Intent(this, SettingsActivity.class);
            startActivity(intent);
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    // MainActivity sólo hospeda fragments; la lógica de lista/búsqueda está en los fragments.
}