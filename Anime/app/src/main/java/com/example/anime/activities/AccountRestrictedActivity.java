package com.example.anime.activities;

import android.content.Intent;
import android.content.SharedPreferences;
import android.app.ActivityManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.TextView;
import com.google.android.material.button.MaterialButton;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;

import com.example.anime.R;
import com.example.anime.auth.AccountModerationMonitor;

/** The old task is cleared, including playback; Back cannot restore the suspended session. */
public class AccountRestrictedActivity extends AppCompatActivity {
    private com.google.firebase.firestore.ListenerRegistration deletion;
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (getSupportActionBar() != null) getSupportActionBar().hide();
        setContentView(R.layout.activity_account_restricted);
        SharedPreferences notice = AccountModerationMonitor.notice(this);
        ((TextView) findViewById(R.id.restrictionTitle)).setText(notice.getString("title", "Acceso suspendido"));
        ((TextView) findViewById(R.id.restrictionReason)).setText(notice.getString("reason", "Contacta con el administrador."));
        MaterialButton login = findViewById(R.id.restrictionLogin);
        if (notice.getBoolean("deleted", false)) {
            ((TextView) findViewById(R.id.restrictionDescription)).setText(R.string.restriction_deletion_description);
            login.setText(R.string.restriction_cleaning);
            login.setEnabled(false);
            // Android clears this application's private data and stops its process, like Settings > Clear storage.
            // The persistent notice retries after reopening if the process is stopped before this runs.
            new Handler(Looper.getMainLooper()).postDelayed(() -> clearDeletedAccountData(login), 2500L);
        } else if (notice.getBoolean("deleting", false)) {
            ((TextView) findViewById(R.id.restrictionDescription)).setText("La eliminación está en curso en el servidor. Cuando finalice se limpiarán los datos de esta instalación. Puedes cerrar y volver a abrir la app para consultar su estado.");
            login.setText("Eliminación en curso…"); login.setEnabled(false);
            String uid = notice.getString("uid", "");
            deletion = com.google.firebase.firestore.FirebaseFirestore.getInstance().collection("adminModeration").document(uid)
                    .addSnapshotListener((snapshot, error) -> {
                        if (snapshot != null && !snapshot.getMetadata().isFromCache() && Boolean.TRUE.equals(snapshot.getBoolean("deleted")))
                            AccountModerationMonitor.onSelfDeleted(this, uid);
                    });
        } else login.setOnClickListener(view -> {
            notice.edit().remove("pending").apply();
            startActivity(new Intent(this, LoginActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        });
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { finishAndRemoveTask(); }
        });
    }

    @Override protected void onDestroy() {
        if (deletion != null) deletion.remove();
        super.onDestroy();
    }

    private void clearDeletedAccountData(MaterialButton button) {
        ActivityManager manager = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
        boolean requested = false;
        try { requested = manager != null && manager.clearApplicationUserData(); }
        catch (SecurityException ignored) { /* Keep the restricted screen and offer a retry. */ }
        if (!requested && !isDestroyed()) {
            button.setText(R.string.restriction_retry_cleaning);
            button.setEnabled(true);
            button.setOnClickListener(view -> clearDeletedAccountData(button));
        }
    }
}
