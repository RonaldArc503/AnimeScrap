package com.example.anime.qa;

import android.app.Application;
import android.os.Bundle;

import androidx.test.runner.AndroidJUnitRunner;

import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;

public final class AnimeTestRunner extends AndroidJUnitRunner {
    static final String DEMO_PROJECT = "demo-anime-account-switch";
    private boolean useAccountEmulators;

    @Override
    public void onCreate(Bundle arguments) {
        useAccountEmulators = "true".equals(arguments.getString("accountSwitchEmulators"));
        super.onCreate(arguments);
    }

    @Override
    public void callApplicationOnCreate(Application app) {
        if (useAccountEmulators) {
            FirebaseApp.getInstance().delete();
            FirebaseApp.initializeApp(app, new FirebaseOptions.Builder()
                    .setApplicationId("1:123456789:android:0123456789abcdef")
                    .setApiKey("demo-api-key")
                    .setProjectId(DEMO_PROJECT)
                    .build());
            FirebaseAuth.getInstance().useEmulator("10.0.2.2", 19109);
            FirebaseFirestore.getInstance().useEmulator("10.0.2.2", 18081);
        }
        super.callApplicationOnCreate(app);
    }
}
