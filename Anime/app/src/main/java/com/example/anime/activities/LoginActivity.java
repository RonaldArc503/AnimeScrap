package com.example.anime.activities;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.method.HideReturnsTransformationMethod;
import android.text.method.PasswordTransformationMethod;
import android.util.Log;
import android.util.Patterns;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.anime.MainActivity;
import com.example.anime.R;
import com.example.anime.auth.FirebaseAuthService;
import com.example.anime.data.sync.SyncManager;
import com.example.anime.models.User;
import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;
import com.google.android.gms.auth.api.signin.GoogleSignInClient;
import com.google.android.gms.auth.api.signin.GoogleSignInOptions;
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.common.api.CommonStatusCodes;
import com.google.android.gms.tasks.Task;

public class LoginActivity extends AppCompatActivity {

    private static final String TAG = "LoginActivity";
    private static final int RC_SIGN_IN = 9001;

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

    private ImageView ivEyeLogin;
    private ImageView ivEyeReg;
    private TextView tvForgot;

    private View seg1;
    private View seg2;
    private View seg3;
    private View seg4;

    private CheckBox cbTerms;
    private Button btnLogin;
    private Button btnRegister;
    private Button btnGoogleLogin;
    private Button btnGoogleRegister;

    private GoogleSignInClient googleSignInClient;
    private FirebaseAuthService authService;

    private boolean loginPasswordVisible = false;
    private boolean regPasswordVisible = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_login);

        authService = FirebaseAuthService.getInstance(this);

        initViews();
        setupGoogleSignIn();
        setupTabs();
        setupListeners();
        showLoginPanel();
    }

    private void initViews() {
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

        ivEyeLogin = findViewById(R.id.ivEyeLogin);
        ivEyeReg = findViewById(R.id.ivEyeReg);
        tvForgot = findViewById(R.id.tvForgot);

        seg1 = findViewById(R.id.seg1);
        seg2 = findViewById(R.id.seg2);
        seg3 = findViewById(R.id.seg3);
        seg4 = findViewById(R.id.seg4);

        cbTerms = findViewById(R.id.cbTerms);

        btnLogin = findViewById(R.id.btnLogin);
        btnRegister = findViewById(R.id.btnRegister);
        btnGoogleLogin = findViewById(R.id.btnGoogleLogin);
        btnGoogleRegister = findViewById(R.id.btnGoogleRegister);
    }

    private void setupGoogleSignIn() {
        String webClientId = getString(R.string.default_web_client_id);
        GoogleSignInOptions gso = new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestIdToken(webClientId)
                .requestEmail()
                .build();

        googleSignInClient = GoogleSignIn.getClient(this, gso);
    }

    private void setupTabs() {
        tabLogin.setOnClickListener(v -> showLoginPanel());
        tabRegister.setOnClickListener(v -> showRegisterPanel());
    }

    private void setupListeners() {
        btnLogin.setOnClickListener(v -> handleLogin());
        btnRegister.setOnClickListener(v -> handleRegister());
        btnGoogleLogin.setOnClickListener(v -> handleGoogleSignIn());
        btnGoogleRegister.setOnClickListener(v -> handleGoogleSignIn());

        tvForgot.setOnClickListener(v -> handleForgotPassword());

        ivEyeLogin.setOnClickListener(v -> {
            loginPasswordVisible = !loginPasswordVisible;
            setPasswordVisibility(etLoginPassword, ivEyeLogin, loginPasswordVisible);
        });

        ivEyeReg.setOnClickListener(v -> {
            regPasswordVisible = !regPasswordVisible;
            setPasswordVisibility(etRegPassword, ivEyeReg, regPasswordVisible);
        });

        etRegPassword.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                updatePasswordStrengthSegments(s == null ? "" : s.toString());
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });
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
    }

    private void setPasswordVisibility(EditText editText, ImageView eye, boolean visible) {
        if (visible) {
            editText.setTransformationMethod(HideReturnsTransformationMethod.getInstance());
            eye.setAlpha(1f);
        } else {
            editText.setTransformationMethod(PasswordTransformationMethod.getInstance());
            eye.setAlpha(0.4f);
        }
        editText.setSelection(editText.getText() != null ? editText.getText().length() : 0);
    }

    private void updatePasswordStrengthSegments(String password) {
        int strength = 0;
        if (password.length() >= 8) strength++;
        if (password.matches(".*[A-Z].*")) strength++;
        if (password.matches(".*[0-9].*")) strength++;
        if (password.matches(".*[^A-Za-z0-9].*")) strength++;

        seg1.setBackgroundResource(strength >= 1 ? R.drawable.bg_seg_on : R.drawable.bg_seg_off);
        seg2.setBackgroundResource(strength >= 2 ? R.drawable.bg_seg_on : R.drawable.bg_seg_off);
        seg3.setBackgroundResource(strength >= 3 ? R.drawable.bg_seg_on : R.drawable.bg_seg_off);
        seg4.setBackgroundResource(strength >= 4 ? R.drawable.bg_seg_on : R.drawable.bg_seg_off);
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
        String name = etRegUser.getText().toString().trim();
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
                showLoginPanel();
            }

            @Override
            public void onError(String error) {
                setRegisterLoading(false);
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
        btnGoogleLogin.setEnabled(!loading);
        btnGoogleRegister.setEnabled(!loading);
        etLoginEmail.setEnabled(!loading);
        etLoginPassword.setEnabled(!loading);
        ivEyeLogin.setEnabled(!loading);
        btnLogin.setText(loading ? "Iniciando..." : "Iniciar Sesion");
    }

    private void setRegisterLoading(boolean loading) {
        btnRegister.setEnabled(!loading);
        btnGoogleLogin.setEnabled(!loading);
        btnGoogleRegister.setEnabled(!loading);
        etRegUser.setEnabled(!loading);
        etRegEmail.setEnabled(!loading);
        etRegPassword.setEnabled(!loading);
        etRegConfirm.setEnabled(!loading);
        ivEyeReg.setEnabled(!loading);
        cbTerms.setEnabled(!loading);
        btnRegister.setText(loading ? "Creando..." : "Crear Cuenta");
    }

    private void handleGoogleSignIn() {
        Intent signInIntent = googleSignInClient.getSignInIntent();
        startActivityForResult(signInIntent, RC_SIGN_IN);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == RC_SIGN_IN) {
            if (resultCode == RESULT_CANCELED) {
                Log.w(TAG, "Google sign-in cancelled by user");
                return;
            }
            Task<GoogleSignInAccount> task = GoogleSignIn.getSignedInAccountFromIntent(data);
            try {
                GoogleSignInAccount account = task.getResult(ApiException.class);
                Toast.makeText(this, "Iniciando sesion con Google...", Toast.LENGTH_SHORT).show();
                authService.loginWithGoogle(account, new FirebaseAuthService.OnAuthCompleteListener() {
                    @Override
                    public void onSuccess(User user) {
                        completeLogin(user);
                    }

                    @Override
                    public void onError(String error) {
                        Toast.makeText(LoginActivity.this, "Error: " + error, Toast.LENGTH_SHORT).show();
                        Log.e(TAG, "Google sign-in error: " + error);
                    }
                });
            } catch (ApiException e) {
                int statusCode = e.getStatusCode();
                Log.e(TAG, "Google sign-in failed: " + statusCode + " (" + CommonStatusCodes.getStatusCodeString(statusCode) + ")", e);

                if (statusCode == 10) {
                    Toast.makeText(this, "Google Sign-In no esta configurado (SHA-1/SHA-256).", Toast.LENGTH_LONG).show();
                } else if (statusCode == 4 || statusCode == 8 || statusCode == 12501) {
                    Log.e(TAG, "Google Sign-In: Internal GMS error likely due to package verification. Check SHA-1 in Firebase Console.");
                    Toast.makeText(this, "Error de Google Play Services. Revisa la configuracion SHA-1 en Firebase.", Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(this, "Error al iniciar sesion con Google (" + statusCode + ")", Toast.LENGTH_SHORT).show();
                }
            } catch (SecurityException e) {
                Log.e(TAG, "Google sign-in SecurityException: " + e.getMessage());
                Toast.makeText(this, "Error de seguridad en Google Sign-In. Verifica SHA-1 en Firebase Console.", Toast.LENGTH_LONG).show();
            } catch (Exception e) {
                Log.e(TAG, "Google sign-in unexpected error: " + e.getMessage(), e);
                Toast.makeText(this, "Error inesperado al iniciar sesion con Google", Toast.LENGTH_SHORT).show();
            }
        }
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
            etRegUser.setError("Por favor ingresa tu usuario");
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
        if (password.length() < 8) {
            etRegPassword.setError("La contrasena debe tener al menos 8 caracteres");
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
        updatePasswordStrengthSegments("");
    }

    private void completeLogin(User user) {
        String name = "Usuario";
        if (user != null && user.displayName != null && !user.displayName.trim().isEmpty()) {
            name = user.displayName.trim();
        }

        Toast.makeText(this, "Bienvenido, " + name, Toast.LENGTH_SHORT).show();
        syncDataAndNavigateHome();
    }

    private void syncDataAndNavigateHome() {
        SyncManager.getInstance(this).syncOnLogin(() -> navigateToHome());
    }

    private void navigateToHome() {
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }
}

