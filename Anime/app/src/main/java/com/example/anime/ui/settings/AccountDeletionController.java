package com.example.anime.ui.settings;

import android.content.Intent;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.TextView;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import com.example.anime.R;
import com.example.anime.auth.AccountModerationMonitor;
import com.example.anime.auth.AuthSecurityUtils;
import com.example.anime.auth.SupabaseRegistrationGateway;
import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;
import com.google.android.gms.auth.api.signin.GoogleSignInOptions;
import com.google.android.gms.common.api.ApiException;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.auth.*;

/** The deletion block belongs to Settings; identity verification remains mandatory. */
final class AccountDeletionController {
    private final SettingsActivity activity;
    private final FirebaseUser user;
    private final SupabaseRegistrationGateway gateway;
    private final MaterialButton button;
    private final TextView status;
    private final ActivityResultLauncher<Intent> google;
    private AlertDialog dialog;
    private boolean busy, destroyed;

    AccountDeletionController(SettingsActivity activity) {
        this.activity = activity; user = FirebaseAuth.getInstance().getCurrentUser();
        gateway = new SupabaseRegistrationGateway(activity);
        button = activity.findViewById(R.id.accountDelete); status = activity.findViewById(R.id.accountDeletionStatus);
        activity.findViewById(R.id.accountDeletionBlock).setVisibility(user != null ? View.VISIBLE : View.GONE);
        google = activity.registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
            if (!current()) return;
            try {
                GoogleSignInAccount account = GoogleSignIn.getSignedInAccountFromIntent(result.getData()).getResult(ApiException.class);
                if (account == null || account.getIdToken() == null) { finish("No se pudo verificar Google. Tu cuenta se conserva."); return; }
                reauthenticate(GoogleAuthProvider.getCredential(account.getIdToken(), null));
            } catch (Exception error) { finish("Verificación cancelada o no disponible. Tu cuenta se conserva."); }
        });
        button.setOnClickListener(v -> {
            if (busy || !current()) return;
            View content = activity.getLayoutInflater().inflate(R.layout.dialog_account_delete, null);
            AlertDialog confirmation = new MaterialAlertDialogBuilder(activity)
                    .setBackground(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
                    .setView(content).create();
            dialog = confirmation;
            content.findViewById(R.id.cancelAccountDeletion).setOnClickListener(cancel -> confirmation.dismiss());
            content.findViewById(R.id.confirmAccountDeletion).setOnClickListener(confirm -> {
                if (!current()) return;
                confirmation.dismiss();
                verify();
            });
            confirmation.show();
        });
    }
    private boolean current() {
        FirebaseUser session = FirebaseAuth.getInstance().getCurrentUser();
        return !destroyed && !activity.isFinishing() && !activity.isDestroyed() && user != null
                && session != null && user.getUid().equals(session.getUid());
    }
    private void progress(String message) { busy = true; button.setEnabled(false); status.setText(message); }
    private void finish(String message) { if (current()) { busy = false; button.setEnabled(true); status.setText(message); } }
    private void verify() {
        if (busy || !current()) return;
        if (user.getProviderData().stream().anyMatch(provider -> "password".equals(provider.getProviderId())) && user.getEmail() != null) {
            View content = activity.getLayoutInflater().inflate(R.layout.dialog_account_identity, null);
            EditText secret = content.findViewById(R.id.accountDeletionPassword);
            TextInputLayout passwordLayout = content.findViewById(R.id.accountDeletionPasswordLayout);
            AlertDialog identity = new MaterialAlertDialogBuilder(activity)
                    .setBackground(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
                    .setView(content).create();
            dialog = identity;
            content.findViewById(R.id.cancelAccountIdentity).setOnClickListener(v -> identity.dismiss());
            content.findViewById(R.id.confirmAccountIdentity).setOnClickListener(v -> {
                if (!current()) return;
                String value = secret.getText().toString();
                if (value.isEmpty()) { passwordLayout.setError(activity.getString(R.string.account_identity_password_required)); return; }
                secret.setText(""); identity.dismiss(); progress("Verificando identidad…");
                user.reauthenticate(EmailAuthProvider.getCredential(user.getEmail(), AuthSecurityUtils.hashPassword(user.getEmail(), value)))
                        .addOnSuccessListener(ignored -> deleteVerified())
                        .addOnFailureListener(error -> {
                            if (!current()) return;
                            if (error instanceof FirebaseAuthInvalidCredentialsException)
                                reauthenticate(EmailAuthProvider.getCredential(user.getEmail(), value));
                            else finish("No se pudo verificar tu identidad. Tu cuenta se conserva.");
                        });
            });
            identity.show();
            if (identity.getWindow() != null)
                identity.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        } else if (user.getProviderData().stream().anyMatch(provider -> "google.com".equals(provider.getProviderId()))) {
            progress("Verificando identidad…");
            GoogleSignInOptions options = new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                    .requestIdToken(activity.getString(R.string.default_web_client_id)).requestEmail().setAccountName(user.getEmail()).build();
            google.launch(GoogleSignIn.getClient(activity, options).getSignInIntent());
        } else finish("Este método de acceso no permite verificar la eliminación desde la app.");
    }
    private void reauthenticate(AuthCredential credential) {
        if (!current()) return;
        user.reauthenticate(credential).addOnSuccessListener(ignored -> deleteVerified())
                .addOnFailureListener(error -> finish("No se pudo verificar tu identidad. Tu cuenta se conserva."));
    }
    private void deleteVerified() {
        if (!current()) return;
        progress("Eliminando cuenta…");
        user.getIdToken(true).addOnSuccessListener(token -> {
            if (!current()) return;
            gateway.account("delete-account", token.getToken(), null, null, new SupabaseRegistrationGateway.Result() {
                @Override public void onReady(String ignored) { AccountModerationMonitor.onSelfDeleted(activity, user.getUid()); }
                @Override public void onError(String message) { finish(message); }
            });
        }).addOnFailureListener(error -> finish("No se pudo verificar la sesión. Tu cuenta se conserva."));
    }
    void destroy() { destroyed = true; if (dialog != null) dialog.dismiss(); }
}
