package com.example.anime.activities;

import android.animation.ValueAnimator;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Bundle;
import android.text.TextUtils;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.method.HideReturnsTransformationMethod;
import android.text.method.PasswordTransformationMethod;
import android.util.Log;
import android.util.Patterns;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ImageButton;
import androidx.core.widget.NestedScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.anime.R;
import com.example.anime.auth.FirebaseAuthService;
import com.example.anime.auth.LocalAccountData;
import com.example.anime.auth.RegistrationPolicyManager;
import com.example.anime.auth.UsernamePolicy;
import com.example.anime.auth.SupabaseRegistrationGateway;
import com.example.anime.models.User;

public class LoginActivity extends AppCompatActivity {

    private static final String TAG = "LoginActivity";

    private NestedScrollView scrollViewLogin;
    private View loginContentContainer;
    private View headerContainer;

    private View panelLogin;
    private View panelRegister;
    private TextView tabLogin;
    private TextView tabRegister;

    private EditText etLoginEmail;
    private EditText etLoginPassword;
    private EditText etRegUser;
    private EditText etRegEmail;
    private EditText etRegPassword;
    private EditText etRegConfirm;
    private ImageButton btnGenerateUsername;
    private TextView tvUsernameSuggestion;
    private SupabaseRegistrationGateway registrationGateway;
    private boolean suggestionLoading;
    private boolean registrationLoading;
    private int usernameEditVersion;

    private ImageView ivEyeLogin;
    private ImageView ivEyeReg;
    private ImageView ivEyeRegConfirm;
    private TextView tvForgot;

    private CheckBox cbTerms;
    private Button btnLogin;
    private Button btnRegister;

    private View bannerRegistrationClosed;
    private TextView tvRegistrationClosedMessage;
    private RegistrationPolicyManager policyManager;

    private FirebaseAuthService authService;

    private boolean loginPasswordVisible = false;
    private boolean regPasswordVisible = false;
    private boolean regConfirmVisible = false;
    private boolean isHeaderHidden = false;

    private ViewTreeObserver.OnGlobalLayoutListener keyboardLayoutListener;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_login);

        authService = FirebaseAuthService.getInstance(this);
        registrationGateway = new SupabaseRegistrationGateway(this);
        policyManager = RegistrationPolicyManager.getInstance();

        initViews();
        setupTabs();
        setupKeyboardFocusInteractions();
        LocalAccountData.whenReady(this, () -> {
            if (!isFinishing() && !isDestroyed()) setupListeners();
        });
        if (savedInstanceState != null) {
            etRegUser.setText(savedInstanceState.getString("registration_username", ""));
        }
        if (savedInstanceState != null && savedInstanceState.getBoolean("register_panel", false)) {
            showRegisterPanel();
        } else {
            showLoginPanel();
        }
    }

    private void initViews() {
        scrollViewLogin = findViewById(R.id.scrollViewLogin);
        loginContentContainer = findViewById(R.id.loginContentContainer);
        headerContainer = findViewById(R.id.headerContainer);

        panelLogin = findViewById(R.id.panelLogin);
        panelRegister = findViewById(R.id.panelRegister);
        tabLogin = findViewById(R.id.tabLogin);
        tabRegister = findViewById(R.id.tabRegister);

        etLoginEmail = findViewById(R.id.etLoginEmail);
        etLoginPassword = findViewById(R.id.etLoginPassword);
        etRegUser = findViewById(R.id.etRegUser);
        etRegEmail = findViewById(R.id.etRegEmail);
        etRegPassword = findViewById(R.id.etRegPassword);
        etRegConfirm = findViewById(R.id.etRegConfirm);
        btnGenerateUsername = findViewById(R.id.btnGenerateUsername);
        tvUsernameSuggestion = findViewById(R.id.tvUsernameSuggestion);

        ivEyeLogin = findViewById(R.id.ivEyeLogin);
        ivEyeReg = findViewById(R.id.ivEyeReg);
        ivEyeRegConfirm = findViewById(R.id.ivEyeRegConfirm);
        ivEyeLogin.setContentDescription(getString(R.string.show_password));
        ivEyeReg.setContentDescription(getString(R.string.show_password));
        tvForgot = findViewById(R.id.tvForgot);

        cbTerms = findViewById(R.id.cbTerms);

        btnLogin = findViewById(R.id.btnLogin);
        btnRegister = findViewById(R.id.btnRegister);

        bannerRegistrationClosed = findViewById(R.id.bannerRegistrationClosed);
        tvRegistrationClosedMessage = findViewById(R.id.tvRegistrationClosedMessage);
    }

    private void setupTabs() {
        tabLogin.setOnClickListener(v -> showLoginPanel());
        tabRegister.setOnClickListener(v -> {
            showRegisterPanel();
            if (!policyManager.isRegistrationAllowed()) {
                Toast.makeText(LoginActivity.this, policyManager.getDisplayMessage(), Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void setupListeners() {
        btnLogin.setOnClickListener(v -> handleLogin());
        btnRegister.setOnClickListener(v -> handleRegister());
        btnGenerateUsername.setOnClickListener(v -> generateUsername());
        etRegUser.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                usernameEditVersion++;
                tvUsernameSuggestion.setText(R.string.registration_username_help);
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        tvForgot.setOnClickListener(v -> handleForgotPassword());
        findViewById(R.id.tvTermsPrivacy).setOnClickListener(v ->
                startActivity(new Intent(this, TermsPrivacyActivity.class)));

        ivEyeLogin.setOnClickListener(v -> {
            loginPasswordVisible = !loginPasswordVisible;
            setPasswordVisibility(etLoginPassword, ivEyeLogin, loginPasswordVisible);
        });

        ivEyeReg.setOnClickListener(v -> {
            regPasswordVisible = !regPasswordVisible;
            setPasswordVisibility(etRegPassword, ivEyeReg, regPasswordVisible);
        });

        ivEyeRegConfirm.setOnClickListener(v -> {
            regConfirmVisible = !regConfirmVisible;
            setPasswordVisibility(etRegConfirm, ivEyeRegConfirm, regConfirmVisible);
        });

        // Al presionar la acción "Done" en el teclado, enviar directamente
        etLoginPassword.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) {
                handleLogin();
                return true;
            }
            return false;
        });

        etRegConfirm.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) {
                handleRegister();
                return true;
            }
            return false;
        });
    }

    /**
     * Al tocar un input o abrir el teclado:
     * El logo, título "ANIME RC" y subtítulo se desvanecen y colapsan con animación fluida,
     * permitiendo que el bloque de inputs suba hasta la parte superior de la pantalla.
     * De esta forma el teclado nunca tapa lo que el usuario está escribiendo.
     */
    private void setupKeyboardFocusInteractions() {
        View.OnFocusChangeListener focusListener = (v, hasFocus) -> {
            if (hasFocus) {
                hideHeaderWithAnimation(v);
            }
        };

        etLoginEmail.setOnFocusChangeListener(focusListener);
        etLoginPassword.setOnFocusChangeListener(focusListener);
        etRegUser.setOnFocusChangeListener(focusListener);
        etRegEmail.setOnFocusChangeListener(focusListener);
        etRegPassword.setOnFocusChangeListener(focusListener);
        etRegConfirm.setOnFocusChangeListener(focusListener);

        // Detectar apertura y cierre del teclado del sistema
        View decorView = getWindow().getDecorView();
        keyboardLayoutListener = () -> {
            Rect r = new Rect();
            decorView.getWindowVisibleDisplayFrame(r);
            int screenHeight = decorView.getRootView().getHeight();
            int keypadHeight = screenHeight - r.bottom;

            boolean isKeyboardOpen = keypadHeight > screenHeight * 0.15;
            if (isKeyboardOpen) {
                hideHeaderWithAnimation(getCurrentFocus());
            } else {
                View focused = getCurrentFocus();
                if (focused == null || !(focused instanceof EditText)) {
                    showHeaderWithAnimation();
                }
            }
        };
        decorView.getViewTreeObserver().addOnGlobalLayoutListener(keyboardLayoutListener);
    }

    private void hideHeaderWithAnimation(View focusedView) {
        if (headerContainer == null) return;
        if (isHeaderHidden) {
            scrollInputIntoView(focusedView);
            return;
        }
        isHeaderHidden = true;

        headerContainer.animate()
                .alpha(0f)
                .scaleX(0.85f)
                .scaleY(0.85f)
                .translationY(-40f)
                .setDuration(220)
                .setInterpolator(new AccelerateDecelerateInterpolator())
                .withEndAction(() -> {
                    headerContainer.setVisibility(View.GONE);
                    if (loginContentContainer != null) {
                        float density = getResources().getDisplayMetrics().density;
                        loginContentContainer.setPadding(
                                loginContentContainer.getPaddingLeft(),
                                (int) (12 * density),
                                loginContentContainer.getPaddingRight(),
                                loginContentContainer.getPaddingBottom()
                        );
                    }
                    scrollInputIntoView(focusedView);
                })
                .start();
    }

    private void showHeaderWithAnimation() {
        if (headerContainer == null || !isHeaderHidden) return;
        isHeaderHidden = false;

        if (loginContentContainer != null) {
            float density = getResources().getDisplayMetrics().density;
            loginContentContainer.setPadding(
                    loginContentContainer.getPaddingLeft(),
                    (int) (64 * density),
                    loginContentContainer.getPaddingRight(),
                    loginContentContainer.getPaddingBottom()
            );
        }

        headerContainer.setVisibility(View.VISIBLE);
        headerContainer.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .translationY(0f)
                .setDuration(260)
                .setInterpolator(new DecelerateInterpolator())
                .start();
    }

    private void scrollInputIntoView(View focusedView) {
        if (focusedView == null || scrollViewLogin == null) return;
        scrollViewLogin.postDelayed(() -> {
            int[] location = new int[2];
            focusedView.getLocationOnScreen(location);
            int[] scrollLocation = new int[2];
            scrollViewLogin.getLocationOnScreen(scrollLocation);

            int relativeTop = location[1] - scrollLocation[1] + scrollViewLogin.getScrollY();
            int offset = (int) (60 * getResources().getDisplayMetrics().density);
            scrollViewLogin.smoothScrollTo(0, Math.max(0, relativeTop - offset));
        }, 60);
    }

    private void showLoginPanel() {
        panelLogin.setVisibility(View.VISIBLE);
        panelRegister.setVisibility(View.GONE);
        tabLogin.setBackgroundResource(R.drawable.bg_tab_active);
        tabLogin.setTextColor(getColor(R.color.auth_white));
        tabRegister.setBackground(null);
        tabRegister.setTextColor(getColor(R.color.auth_tab_inactive));
    }

    private void showRegisterPanel() {
        panelLogin.setVisibility(View.GONE);
        panelRegister.setVisibility(View.VISIBLE);
        tabRegister.setBackgroundResource(R.drawable.bg_tab_active);
        tabRegister.setTextColor(getColor(R.color.auth_white));
        tabLogin.setBackground(null);
        tabLogin.setTextColor(getColor(R.color.auth_tab_inactive));
        etRegUser.post(() -> { if (etRegUser.length() == 0) generateUsername(); });
    }

    private void generateUsername() {
        if (suggestionLoading || registrationLoading || !policyManager.isRegistrationAllowed()) return;
        suggestionLoading = true;
        btnGenerateUsername.setEnabled(false);
        tvUsernameSuggestion.setText(R.string.registration_username_loading);
        int requestedAtVersion = usernameEditVersion;
        registrationGateway.suggestUsername(etRegUser.getText().toString(), new SupabaseRegistrationGateway.Result() {
            @Override public void onReady(String username) {
                if (isFinishing() || isDestroyed()) return;
                suggestionLoading = false;
                setRegisterLoading(registrationLoading);
                // Keep edits made while the network request was in flight.
                if (usernameEditVersion != requestedAtVersion || registrationLoading) return;
                etRegUser.setText(username);
                etRegUser.setSelection(username.length());
                etRegUser.setError(null);
                tvUsernameSuggestion.setText(R.string.registration_username_available);
            }
            @Override public void onError(String error) {
                if (isFinishing() || isDestroyed()) return;
                suggestionLoading = false;
                setRegisterLoading(registrationLoading);
                if (usernameEditVersion == requestedAtVersion) tvUsernameSuggestion.setText(error);
            }
        });
    }

    private void setPasswordVisibility(EditText editText, ImageView eye, boolean visible) {
        int selectionStart = editText.getSelectionStart();
        int selectionEnd = editText.getSelectionEnd();
        if (visible) {
            editText.setTransformationMethod(HideReturnsTransformationMethod.getInstance());
            eye.setAlpha(1f);
        } else {
            editText.setTransformationMethod(PasswordTransformationMethod.getInstance());
            eye.setAlpha(0.4f);
        }
        int length = editText.length();
        editText.setSelection(Math.max(0, Math.min(selectionStart, length)),
                Math.max(0, Math.min(selectionEnd, length)));
        eye.setContentDescription(getString(visible
                ? R.string.hide_password : R.string.show_password));
        if (eye == ivEyeRegConfirm) {
            eye.setImageResource(visible ? R.drawable.ic_eye_off : R.drawable.ic_eye);
        }
    }

    private void handleLogin() {
        String email = etLoginEmail.getText().toString().trim();
        String password = etLoginPassword.getText().toString().trim();

        clearAuthErrors();
        if (!validateLoginInput(email, password)) return;

        setLoginLoading(true);
        authService.loginWithEmail(email, password, new FirebaseAuthService.OnAuthCompleteListener() {
            @Override
            public void onSuccess(User user) {
                setLoginLoading(false);
                completeLogin(user);
            }

            @Override
            public void onError(String error) {
                setLoginLoading(false);
                Toast.makeText(LoginActivity.this, "Error: " + error, Toast.LENGTH_SHORT).show();
                Log.e(TAG, "Login error: " + error);
            }
        });
    }

    private void handleRegister() {
        if (!policyManager.isRegistrationAllowed()) {
            Toast.makeText(this, policyManager.getDisplayMessage(), Toast.LENGTH_LONG).show();
            return;
        }

        String name = etRegUser.getText().toString();
        String email = etRegEmail.getText().toString().trim();
        String password = etRegPassword.getText().toString().trim();
        String confirmPassword = etRegConfirm.getText().toString().trim();

        clearAuthErrors();
        if (!validateRegisterInput(name, email, password, confirmPassword)) return;

        setRegisterLoading(true);
        authService.registerWithEmail(email, password, name, new FirebaseAuthService.OnAuthCompleteListener() {
            @Override
            public void onSuccess(User user) {
                setRegisterLoading(false);
                Toast.makeText(LoginActivity.this, "Cuenta creada exitosamente", Toast.LENGTH_SHORT).show();
                clearRegisterFields();
                cbTerms.setChecked(false);
                completeLogin(user);
            }

            @Override
            public void onError(String error) {
                setRegisterLoading(false);
                if (error != null && error.toLowerCase(java.util.Locale.ROOT).contains("usuario")) {
                    etRegUser.setError(error);
                }
                Toast.makeText(LoginActivity.this, "Error: " + error, Toast.LENGTH_SHORT).show();
                Log.e(TAG, "Signup error: " + error);
            }
        });
    }

    private void handleForgotPassword() {
        String email = etLoginEmail.getText().toString().trim();
        if (TextUtils.isEmpty(email) || !Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            etLoginEmail.setError("Ingresa tu correo para recuperar la contrasena");
            return;
        }

        authService.sendPasswordResetEmail(email, success -> {
            if (success) {
                Toast.makeText(this, "Te enviamos un correo para recuperar tu contrasena", Toast.LENGTH_LONG).show();
            } else {
                Toast.makeText(this, "No se pudo enviar el correo de recuperacion", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void setLoginLoading(boolean loading) {
        btnLogin.setEnabled(!loading);
        etLoginEmail.setEnabled(!loading);
        etLoginPassword.setEnabled(!loading);
        ivEyeLogin.setEnabled(!loading);
        btnLogin.setText(loading ? "Iniciando..." : "Iniciar Sesion");
    }

    private void setRegisterLoading(boolean loading) {
        registrationLoading = loading;
        boolean canRegister = policyManager.isRegistrationAllowed();
        btnRegister.setEnabled(!loading && canRegister);
        btnRegister.setAlpha((!loading && !canRegister) ? 0.45f : 1.0f);
        setRegisterInputsEnabled(!loading && canRegister);
        if (loading) {
            btnRegister.setText("Creando...");
        } else if (!canRegister) {
            btnRegister.setText(policyManager.isCapacityReached() ? "Cupos Llenos" : "Registro Cerrado");
        } else {
            btnRegister.setText("Crear Cuenta");
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        policyManager.startListening(this::applyRegistrationPolicy);
    }

    @Override
    protected void onStop() {
        super.onStop();
        policyManager.stopListening();
    }

    private void applyRegistrationPolicy(boolean allowed, boolean capacityReached, boolean disabledByAdmin, String message) {
        if (isFinishing() || isDestroyed()) return;

        if (allowed) {
            if (bannerRegistrationClosed != null) {
                bannerRegistrationClosed.setVisibility(View.GONE);
            }
        } else {
            if (bannerRegistrationClosed != null) {
                bannerRegistrationClosed.setVisibility(View.VISIBLE);
                if (tvRegistrationClosedMessage != null) {
                    tvRegistrationClosedMessage.setText(message);
                }
            }
        }
        setRegisterLoading(registrationLoading);
        if (allowed && panelRegister.getVisibility() == View.VISIBLE && etRegUser.length() == 0) generateUsername();
    }

    private void setRegisterInputsEnabled(boolean enabled) {
        etRegUser.setEnabled(enabled);
        etRegEmail.setEnabled(enabled);
        etRegPassword.setEnabled(enabled);
        etRegConfirm.setEnabled(enabled);
        ivEyeReg.setEnabled(enabled);
        ivEyeRegConfirm.setEnabled(enabled);
        cbTerms.setEnabled(enabled);
        btnGenerateUsername.setEnabled(enabled && !suggestionLoading);
    }

    private void clearAuthErrors() {
        etLoginEmail.setError(null);
        etLoginPassword.setError(null);
        etRegUser.setError(null);
        etRegEmail.setError(null);
        etRegPassword.setError(null);
        etRegConfirm.setError(null);
    }

    private boolean validateLoginInput(String email, String password) {
        if (TextUtils.isEmpty(email)) {
            etLoginEmail.setError("Por favor ingresa tu email");
            return false;
        }
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            etLoginEmail.setError("Ingresa un email valido");
            return false;
        }
        if (TextUtils.isEmpty(password)) {
            etLoginPassword.setError("Por favor ingresa tu contrasena");
            return false;
        }
        if (password.length() < 6) {
            etLoginPassword.setError("La contrasena debe tener al menos 6 caracteres");
            return false;
        }
        return true;
    }

    private boolean validateRegisterInput(String name, String email, String password, String confirmPassword) {
        if (TextUtils.isEmpty(name)) {
            etRegUser.setError(getString(R.string.registration_username_required));
            etRegUser.requestFocus();
            return false;
        }
        if (!UsernamePolicy.isValid(name)) {
            etRegUser.setError(UsernamePolicy.ERROR);
            etRegUser.requestFocus();
            return false;
        }
        if (TextUtils.isEmpty(email)) {
            etRegEmail.setError("Por favor ingresa tu email");
            return false;
        }
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            etRegEmail.setError("Ingresa un email valido");
            return false;
        }
        if (TextUtils.isEmpty(password)) {
            etRegPassword.setError("Por favor ingresa tu contrasena");
            return false;
        }
        if (password.length() < 6) {
            etRegPassword.setError("La contrasena debe tener al menos 6 caracteres");
            return false;
        }
        if (!password.equals(confirmPassword)) {
            etRegConfirm.setError("Las contrasenas no coinciden");
            return false;
        }
        if (!cbTerms.isChecked()) {
            Toast.makeText(this, "Debes aceptar los terminos y privacidad", Toast.LENGTH_SHORT).show();
            return false;
        }
        return true;
    }

    private void clearRegisterFields() {
        etRegUser.setText("");
        etRegEmail.setText("");
        etRegPassword.setText("");
        etRegConfirm.setText("");
    }

    private void completeLogin(User user) {
        com.google.firebase.auth.FirebaseUser authenticated = authService.getCurrentUser();
        if (authenticated == null) return;
        String uid = authenticated.getUid();
        LocalAccountData.whenReady(this, () -> openSignedInApp(user, uid));
    }

    private void openSignedInApp(User user, String uid) {
        // A moderation event can sign out while the profile request is still completing.
        if (isFinishing() || isDestroyed() || !authService.isLoggedIn()
                || !uid.equals(LocalAccountData.currentUid())
                || com.example.anime.auth.AccountModerationMonitor.notice(this).getBoolean("pending", false)) return;
        String name = "Usuario";
        if (user != null && user.displayName != null && !user.displayName.trim().isEmpty()) {
            name = user.displayName.trim();
        }

        Toast.makeText(this, "Bienvenido, " + name, Toast.LENGTH_SHORT).show();
        startActivity(new Intent(this, BootstrapLoadingActivity.class));
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putBoolean("register_panel", panelRegister.getVisibility() == View.VISIBLE);
        outState.putString("registration_username", etRegUser.getText().toString());
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onDestroy() {
        if (keyboardLayoutListener != null) {
            getWindow().getDecorView().getViewTreeObserver().removeOnGlobalLayoutListener(keyboardLayoutListener);
        }
        super.onDestroy();
    }
}
