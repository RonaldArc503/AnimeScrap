package com.example.anime.ui.profile;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import com.example.anime.R;
import com.example.anime.auth.FirebaseAuthService;
import com.example.anime.auth.SupabaseRegistrationGateway;
import com.example.anime.auth.UsernameEditState;
import com.example.anime.auth.UsernamePolicy;
import com.example.anime.models.User;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.button.MaterialButton;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

public class UsernameEditBottomSheet extends BottomSheetDialogFragment {
    public static final String RESULT = "profile_username_updated";
    private static final int NEUTRAL = Color.rgb(190, 190, 240), GREEN = Color.rgb(74, 222, 128), RED = Color.rgb(255, 120, 120);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final UsernameEditState state = new UsernameEditState();
    private EditText input;
    private TextView status;
    private ImageButton generate;
    private MaterialButton update;
    private SupabaseRegistrationGateway gateway;
    private Context appContext;
    private String uid;
    private boolean saving, generating;

    @Nullable @Override public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle saved) {
        return inflater.inflate(R.layout.bottom_sheet_username, container, false);
    }

    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle saved) {
        super.onViewCreated(view, saved);
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) { dismiss(); return; }
        uid = user.getUid(); appContext = requireContext().getApplicationContext();
        gateway = new SupabaseRegistrationGateway(appContext);
        input = view.findViewById(R.id.newUsername); status = view.findViewById(R.id.usernameAvailability);
        generate = view.findViewById(R.id.generateNewUsername); update = view.findViewById(R.id.updateUsername);
        generate.setOnClickListener(v -> generateUsername());
        update.setOnClickListener(v -> updateUsername());
        status.setOnClickListener(v -> { if (!saving && !generating && UsernamePolicy.isValid(state.username())) check(state.edit(state.username())); });
        input.setOnEditorActionListener((v, action, event) -> {
            if (action == EditorInfo.IME_ACTION_DONE) { updateUsername(); return true; }
            return false;
        });
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable value) {
                int revision = state.edit(value.toString());
                main.removeCallbacksAndMessages(null); update.setEnabled(false);
                if (value.length() == 0) render(getString(R.string.username_edit_help), NEUTRAL);
                else if (!UsernamePolicy.isValid(value.toString())) render(UsernamePolicy.ERROR, RED);
                else {
                    render(getString(R.string.username_checking), NEUTRAL);
                    main.postDelayed(() -> check(revision), 500);
                }
            }
        });
    }

    private FirebaseUser session() {
        FirebaseUser current = FirebaseAuth.getInstance().getCurrentUser();
        return current != null && current.getUid().equals(uid) ? current : null;
    }
    private boolean live(int revision) { return isAdded() && getView() != null && state.current(revision) && session() != null; }
    private void render(String message, int color) {
        if (getView() == null) return;
        status.setText(message); status.setTextColor(color);
        input.setTextColor(color == NEUTRAL ? Color.WHITE : color);
        ViewCompat.setBackgroundTintList(input, ColorStateList.valueOf(color));
    }
    private void check(int revision) {
        if (!live(revision) || !UsernamePolicy.isValid(state.username()) || saving) return;
        String requested = state.username();
        render(getString(R.string.username_checking), NEUTRAL); update.setEnabled(false);
        session().getIdToken(false).addOnSuccessListener(token -> {
            if (!live(revision)) return;
            gateway.account("username-available", token.getToken(), requested, null, new SupabaseRegistrationGateway.Result() {
                @Override public void onReady(String ignored) {
                    if (!live(revision)) return;
                    state.checked(revision, true); render(getString(R.string.username_available), GREEN); update.setEnabled(!generating);
                }
                @Override public void onUsernameTaken() {
                    if (!live(revision)) return;
                    state.checked(revision, false); render(getString(R.string.username_taken), RED); update.setEnabled(false);
                }
                @Override public void onError(String message) {
                    if (!live(revision)) return;
                    state.checked(revision, false); render(message + " Toca aquí para reintentar.", NEUTRAL); update.setEnabled(false);
                }
            });
        }).addOnFailureListener(error -> { if (live(revision)) render("No se pudo verificar la sesión. Toca aquí para reintentar.", NEUTRAL); });
    }
    private void generateUsername() {
        if (saving || generating || session() == null) return;
        int revision = state.edit(state.username());
        generating = true; generate.setEnabled(false); update.setEnabled(false);
        render(getString(R.string.username_generating), NEUTRAL);
        gateway.suggestUsername(state.username(), new SupabaseRegistrationGateway.Result() {
            @Override public void onReady(String suggestion) {
                if (getView() == null || !isAdded()) return;
                generating = false; generate.setEnabled(true);
                if (live(revision)) { input.setText(suggestion); input.setSelection(input.length()); }
                else update.setEnabled(state.canUpdate());
            }
            @Override public void onError(String message) {
                if (getView() == null || !isAdded()) return;
                generating = false; generate.setEnabled(true);
                if (live(revision)) render(message, NEUTRAL);
                update.setEnabled(state.canUpdate());
            }
        });
    }
    private void updateUsername() {
        if (saving || generating || !state.canUpdate() || session() == null) return;
        int revision = state.edit(state.username()); String requested = state.username();
        saving = true; setCancelable(false); input.setEnabled(false); generate.setEnabled(false); update.setEnabled(false);
        render(getString(R.string.username_saving), NEUTRAL);
        FirebaseUser user = session();
        user.getIdToken(false).addOnSuccessListener(token -> {
            if (!live(revision)) return;
            gateway.account("account", token.getToken(), requested, requested, new SupabaseRegistrationGateway.Result() {
                @Override public void onReady(String username) {
                    if (session() == null) return;
                    FirebaseAuthService auth = FirebaseAuthService.getInstance(appContext);
                    User cached = auth.getCachedUserProfile(uid);
                    if (cached != null) { cached.username = username; cached.displayName = username; auth.cacheUserProfile(cached.toUserProfile()); }
                    user.reload();
                    if (!live(revision)) return;
                    Bundle result = new Bundle(); result.putString("uid", uid); result.putString("username", username);
                    getParentFragmentManager().setFragmentResult(RESULT, result);
                    Toast.makeText(appContext, R.string.username_updated, Toast.LENGTH_SHORT).show();
                    saving = false; setCancelable(true); dismiss();
                }
                @Override public void onUsernameTaken() { finishError(revision, appContext.getString(R.string.username_taken), RED); }
                @Override public void onError(String message) { finishError(revision, message, NEUTRAL); }
            });
        }).addOnFailureListener(error -> finishError(revision, "No se pudo verificar la sesión. Reintenta.", NEUTRAL));
    }
    private void finishError(int revision, String message, int color) {
        if (!live(revision)) return;
        saving = false; setCancelable(true); input.setEnabled(true); generate.setEnabled(true);
        state.checked(revision, false); render(message + (color == NEUTRAL ? " Toca aquí para reintentar." : ""), color);
    }
    @Override public void onDestroyView() {
        main.removeCallbacksAndMessages(null); state.edit(""); saving = false; generating = false;
        input = null; status = null; generate = null; update = null;
        super.onDestroyView();
    }
}
