package com.example.anime.activities;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.method.LinkMovementMethod;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.NestedScrollView;

import com.example.anime.R;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.tabs.TabLayout;

/** Local documents available before registration and from Settings. Reading never grants consent. */
public class TermsPrivacyActivity extends AppCompatActivity {
    private static final String STATE_TAB = "legal_tab";
    private TabLayout tabs;
    private NestedScrollView scroll;
    private TextView body;
    private TextView sectionTitle;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (getSupportActionBar() != null) getSupportActionBar().hide();
        setContentView(R.layout.activity_terms_privacy);

        View root = findViewById(R.id.legalRoot);
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, windowInsets) -> {
            Insets bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return windowInsets;
        });
        ViewCompat.requestApplyInsets(root);

        MaterialToolbar toolbar = findViewById(R.id.legalToolbar);
        toolbar.setNavigationOnClickListener(v -> finish());
        scroll = findViewById(R.id.legalScroll);
        body = findViewById(R.id.legalBody);
        sectionTitle = findViewById(R.id.legalSectionTitle);
        body.setMovementMethod(LinkMovementMethod.getInstance());
        tabs = findViewById(R.id.legalTabs);

        int selected = state != null && state.getInt(STATE_TAB, 0) == 1 ? 1 : 0;
        TabLayout.Tab initialTab = tabs.getTabAt(selected);
        if (initialTab != null) initialTab.select();
        showDocument(selected);
        tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override public void onTabSelected(TabLayout.Tab tab) {
                showDocument(tab.getPosition());
                scroll.scrollTo(0, 0);
            }
            @Override public void onTabUnselected(TabLayout.Tab tab) { }
            @Override public void onTabReselected(TabLayout.Tab tab) { }
        });
        findViewById(R.id.legalContact).setOnClickListener(v -> contactDeveloper());
    }

    private void showDocument(int tab) {
        sectionTitle.setText(tab == 1 ? R.string.legal_privacy_title : R.string.legal_terms_title);
        body.setText(tab == 1 ? R.string.legal_privacy_body : R.string.legal_terms_body);
    }

    private void contactDeveloper() {
        Intent email = new Intent(Intent.ACTION_SENDTO,
                Uri.fromParts("mailto", getString(R.string.legal_contact_email), null));
        email.putExtra(Intent.EXTRA_SUBJECT, getString(R.string.legal_contact_subject));
        try {
            startActivity(email);
        } catch (ActivityNotFoundException missingEmailApp) {
            Toast.makeText(this, getString(R.string.legal_no_email_app,
                    getString(R.string.legal_contact_email)), Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        outState.putInt(STATE_TAB, tabs.getSelectedTabPosition());
        super.onSaveInstanceState(outState);
    }
}
