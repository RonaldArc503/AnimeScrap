package com.example.anime.activities;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.util.Patterns;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.anime.MainActivity;
import com.example.anime.R;
import com.example.anime.auth.FirebaseAuthService;
import com.example.anime.models.User;
import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;
import com.google.android.gms.auth.api.signin.GoogleSignInClient;
import com.google.android.gms.auth.api.signin.GoogleSignInOptions;
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.common.api.CommonStatusCodes;
import com.google.android.gms.tasks.Task;
import com.google.android.material.tabs.TabLayout;

/**
 * Login and Registration Activity
 * Supports email/password auth and Google Sign-In
 */
public class LoginActivity extends AppCompatActivity {
    
    private static final String TAG = "LoginActivity";
    private static final int RC_SIGN_IN = 9001;
    
    private TabLayout tabLayout;
    private View loginTabContent;
    private View signupTabContent;
    
    // Login tab views
    private EditText etLoginEmail;
    private EditText etLoginPassword;
    private Button btnLogin;
    private ProgressBar progressLogin;
    
    // Signup tab views
    private EditText etSignupName;
    private EditText etSignupEmail;
    private EditText etSignupPassword;
    private EditText etSignupConfirmPassword;
    private Button btnSignup;
    private ProgressBar progressSignup;
    
    // Google Sign-In
    private Button btnGoogleSignIn;
    private GoogleSignInClient googleSignInClient;
    
    private FirebaseAuthService authService;
    
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_login);
        
        authService = FirebaseAuthService.getInstance(this);
        
        // Redirect to home if already logged in
        if (authService.isLoggedIn()) {
            syncDataAndNavigateHome();
            return;
        }
        
        initViews();
        setupGoogleSignIn();
        setupTabLayout();
        setupListeners();
    }
    
    private void initViews() {
        tabLayout = findViewById(R.id.tabLayout);
        loginTabContent = findViewById(R.id.loginTabContent);
        signupTabContent = findViewById(R.id.signupTabContent);
        
        // Login views
        etLoginEmail = findViewById(R.id.etLoginEmail);
        etLoginPassword = findViewById(R.id.etLoginPassword);
        btnLogin = findViewById(R.id.btnLogin);
        progressLogin = findViewById(R.id.progressLogin);
        
        // Signup views
        etSignupName = findViewById(R.id.etSignupName);
        etSignupEmail = findViewById(R.id.etSignupEmail);
        etSignupPassword = findViewById(R.id.etSignupPassword);
        etSignupConfirmPassword = findViewById(R.id.etSignupConfirmPassword);
        btnSignup = findViewById(R.id.btnSignup);
        progressSignup = findViewById(R.id.progressSignup);
        
        // Google Sign-In button
        btnGoogleSignIn = findViewById(R.id.btnGoogleSignIn);
    }
    
    private void setupGoogleSignIn() {
        String webClientId = getString(R.string.default_web_client_id);
        GoogleSignInOptions gso = new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(webClientId)
                .requestEmail()
                .build();
        
        googleSignInClient = GoogleSignIn.getClient(this, gso);
    }
    
    private void setupTabLayout() {
        showAuthPanel(true);

        tabLayout.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                showAuthPanel(tab.getPosition() == 0);
            }
            
            @Override
            public void onTabUnselected(TabLayout.Tab tab) {}
            
            @Override
            public void onTabReselected(TabLayout.Tab tab) {}
        });
    }
    
    private void setupListeners() {
        btnLogin.setOnClickListener(v -> handleLogin());
        btnSignup.setOnClickListener(v -> handleSignup());
        btnGoogleSignIn.setOnClickListener(v -> handleGoogleSignIn());
    }

    private void showAuthPanel(boolean showLogin) {
        loginTabContent.setVisibility(showLogin ? View.VISIBLE : View.GONE);
        signupTabContent.setVisibility(showLogin ? View.GONE : View.VISIBLE);
    }
    
    private void handleLogin() {
        String email = etLoginEmail.getText().toString().trim();
        String password = etLoginPassword.getText().toString().trim();

        clearAuthErrors();
        
        if (!validateLoginInput(email, password)) {
            return;
        }
        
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
    
    private void handleSignup() {
        String name = etSignupName.getText().toString().trim();
        String email = etSignupEmail.getText().toString().trim();
        String password = etSignupPassword.getText().toString().trim();
        String confirmPassword = etSignupConfirmPassword.getText().toString().trim();

        clearAuthErrors();
        
        if (!validateSignupInput(name, email, password, confirmPassword)) {
            return;
        }
        
        setSignupLoading(true);
        
        authService.registerWithEmail(email, password, name, new FirebaseAuthService.OnAuthCompleteListener() {
            @Override
            public void onSuccess(User user) {
                setSignupLoading(false);
                Toast.makeText(LoginActivity.this, "Cuenta creada exitosamente", Toast.LENGTH_SHORT).show();
                clearSignupFields();
                tabLayout.selectTab(tabLayout.getTabAt(0));
            }
            
            @Override
            public void onError(String error) {
                setSignupLoading(false);
                Toast.makeText(LoginActivity.this, "Error: " + error, Toast.LENGTH_SHORT).show();
                Log.e(TAG, "Signup error: " + error);
            }
        });
    }

    private void setLoginLoading(boolean loading) {
        progressLogin.setVisibility(loading ? View.VISIBLE : View.GONE);
        btnLogin.setEnabled(!loading);
        etLoginEmail.setEnabled(!loading);
        etLoginPassword.setEnabled(!loading);
    }

    private void setSignupLoading(boolean loading) {
        progressSignup.setVisibility(loading ? View.VISIBLE : View.GONE);
        btnSignup.setEnabled(!loading);
        etSignupName.setEnabled(!loading);
        etSignupEmail.setEnabled(!loading);
        etSignupPassword.setEnabled(!loading);
        etSignupConfirmPassword.setEnabled(!loading);
    }

    private void clearAuthErrors() {
        etLoginEmail.setError(null);
        etLoginPassword.setError(null);
        etSignupName.setError(null);
        etSignupEmail.setError(null);
        etSignupPassword.setError(null);
        etSignupConfirmPassword.setError(null);
    }
    
    private void handleGoogleSignIn() {
        Intent signInIntent = googleSignInClient.getSignInIntent();
        startActivityForResult(signInIntent, RC_SIGN_IN);
    }
    
    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        
        if (requestCode == RC_SIGN_IN) {
            Task<GoogleSignInAccount> task = GoogleSignIn.getSignedInAccountFromIntent(data);
            try {
                GoogleSignInAccount account = task.getResult(ApiException.class);
                Toast.makeText(this, "Iniciando sesión con Google...", Toast.LENGTH_SHORT).show();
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
                } else {
                    Toast.makeText(this, "Error al iniciar sesión con Google", Toast.LENGTH_SHORT).show();
                }
            }
        }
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
            etLoginPassword.setError("Por favor ingresa tu contraseña");
            return false;
        }
        if (password.length() < 6) {
            etLoginPassword.setError("La contraseña debe tener al menos 6 caracteres");
            return false;
        }
        return true;
    }
    
    private boolean validateSignupInput(String name, String email, String password, String confirmPassword) {
        if (TextUtils.isEmpty(name)) {
            etSignupName.setError("Por favor ingresa tu nombre");
            return false;
        }
        if (TextUtils.isEmpty(email)) {
            etSignupEmail.setError("Por favor ingresa tu email");
            return false;
        }
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            etSignupEmail.setError("Ingresa un email valido");
            return false;
        }
        if (TextUtils.isEmpty(password)) {
            etSignupPassword.setError("Por favor ingresa tu contraseña");
            return false;
        }
        if (password.length() < 6) {
            etSignupPassword.setError("La contraseña debe tener al menos 6 caracteres");
            return false;
        }
        if (!password.equals(confirmPassword)) {
            etSignupConfirmPassword.setError("Las contraseñas no coinciden");
            return false;
        }
        return true;
    }
    
    private void clearSignupFields() {
        etSignupName.setText("");
        etSignupEmail.setText("");
        etSignupPassword.setText("");
        etSignupConfirmPassword.setText("");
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
        authService.synchronizeUserData((success, message) -> {
            if (!success && message != null && !message.isEmpty()) {
                Log.w(TAG, "App data sync warning: " + message);
            }
            navigateToHome();
        });
    }
    
    private void navigateToHome() {
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }
}
