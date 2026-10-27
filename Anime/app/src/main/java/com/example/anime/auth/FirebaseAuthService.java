package com.example.anime.auth;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.annotation.NonNull;

import com.example.anime.CompletedManager;
import com.example.anime.FavoritesManager;
import com.example.anime.WatchedHistoryManager;
import com.example.anime.WatchedManager;
import com.example.anime.data.models.FavoriteAnime;
import com.example.anime.data.models.UserProfile;
import com.example.anime.data.remote.FirestoreService;
import com.example.anime.data.sync.SyncEngine;
import com.example.anime.data.sync.SyncMigrationHelper;
import com.example.anime.models.User;
import com.example.anime.utils.LocalJsonCacheManager;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;
import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GoogleAuthProvider;

import java.util.HashMap;
import java.util.Map;

/**
 * Firebase Authentication Service
 * 
 * MODIFICADO FASE 2: Ahora usa FirestoreService para persistencia en lugar de Realtime Database.
 * El auth (login/register) sigue usando Firebase Auth.
 * Los datos de usuario se guardan en Firestore (users/{uid}/profile).
 */
public class FirebaseAuthService {

    private static final String TAG = "FirebaseAuthService";
    private static volatile FirebaseAuthService INSTANCE;

    private final FirebaseAuth firebaseAuth;
    private final FirestoreService firestoreService;
    private final Context context;
    private final SupabaseRegistrationGateway registrationGateway;

    public static final long USER_PROFILE_CACHE_TTL_MS = 15 * 60 * 1000L;

    private FirebaseAuthService(Context context) {
        this.context = context.getApplicationContext();
        this.firebaseAuth = FirebaseAuth.getInstance();
        this.firestoreService = FirestoreService.getInstance();
        this.registrationGateway = new SupabaseRegistrationGateway(this.context);
    }

    public static FirebaseAuthService getInstance(Context context) {
        if (INSTANCE == null) {
            synchronized (FirebaseAuthService.class) {
                if (INSTANCE == null) {
                    INSTANCE = new FirebaseAuthService(context);
                }
            }
        }
        return INSTANCE;
    }

    // ============================================================
    // AUTH: Login / Register / Google
    // ============================================================

    public void registerWithEmail(String email, String password, String displayName,
                                   OnAuthCompleteListener listener) {
        String securePassword = AuthSecurityUtils.hashPassword(email, password);
        registrationGateway.registerEmail(email, securePassword, displayName, new SupabaseRegistrationGateway.Result() {
            @Override public void onReady() {
                firebaseAuth.signInWithEmailAndPassword(email, securePassword)
                .addOnCompleteListener(task -> {
                    if (task.isSuccessful()) {
                        FirebaseUser firebaseUser = firebaseAuth.getCurrentUser();
                        if (firebaseUser != null) {
                            User user = new User(firebaseUser.getUid(), email, displayName);
                            saveUserToFirestore(user, success -> {
                                if (success) {
                                    registrationGateway.acknowledgeEmail(email);
                                    Log.d(TAG, "User registered successfully: " + email);
                                    listener.onSuccess(user);
                                } else {
                                    listener.onError("Failed to save user data");
                                }
                            });
                        }
                    } else {
                        Exception e = task.getException();
                        String errorMsg = e != null ? e.getMessage() : "Registration failed";
                        Log.e(TAG, "Registration error: " + errorMsg);
                        listener.onError(errorMsg);
                    }
                });
            }
            @Override public void onError(String message) { listener.onError(message); }
        });
    }

    public void loginWithEmail(String email, String password,
                                OnAuthCompleteListener listener) {
        String securePassword = AuthSecurityUtils.hashPassword(email, password);
        firebaseAuth.signInWithEmailAndPassword(email, securePassword)
                .addOnCompleteListener(task -> {
                    if (task.isSuccessful()) {
                        FirebaseUser firebaseUser = firebaseAuth.getCurrentUser();
                        if (firebaseUser != null) {
                            cacheFirebaseUserFallback(firebaseUser);
                            loadUserFromFirestore(firebaseUser.getUid(), listener);
                        }
                    } else {
                        Exception firstException = task.getException();
                        if (firstException instanceof com.google.firebase.FirebaseTooManyRequestsException
                                || firstException instanceof com.google.firebase.FirebaseNetworkException
                                || firstException instanceof com.google.firebase.auth.FirebaseAuthInvalidUserException) {
                            String errorMsg = AccountModerationMonitor.signInError(context, firstException, email);
                            Log.e(TAG, "Login error (no fallback): " + errorMsg);
                            listener.onError(errorMsg);
                            return;
                        }
                        // Fallback transparente para cuentas preexistentes sin hash
                        firebaseAuth.signInWithEmailAndPassword(email, password)
                                .addOnCompleteListener(fallbackTask -> {
                                    if (fallbackTask.isSuccessful()) {
                                        FirebaseUser fallbackUser = firebaseAuth.getCurrentUser();
                                        if (fallbackUser != null) {
                                            cacheFirebaseUserFallback(fallbackUser);
                                            loadUserFromFirestore(fallbackUser.getUid(), listener);
                                        }
                                    } else {
                                        Exception e = fallbackTask.getException();
                                        String errorMsg = AccountModerationMonitor.signInError(context, e, email);
                                        Log.e(TAG, "Login error: " + errorMsg);
                                        listener.onError(errorMsg);
                                    }
                                });
                    }
                });
    }

    public void sendPasswordResetEmail(String email, OnDbOperationListener listener) {
        firebaseAuth.sendPasswordResetEmail(email)
                .addOnSuccessListener(unused -> {
                    if (listener != null) listener.onSuccess(true);
                })
                .addOnFailureListener(e -> {
                    Log.e(TAG, "Password reset error: " + e.getMessage());
                    if (listener != null) listener.onSuccess(false);
                });
    }

    public void loginWithGoogle(GoogleSignInAccount account,
                                OnAuthCompleteListener listener) {
        if (account == null) {
            listener.onError("Google sign-in failed");
            return;
        }

        String idToken = account.getIdToken();
        if (idToken == null || idToken.trim().isEmpty()) {
            listener.onError("Google ID token nulo. Verifica SHA-1/SHA-256 y cliente OAuth Web en Firebase.");
            return;
        }

        AuthCredential credential = GoogleAuthProvider.getCredential(idToken, null);
        signInGoogleCredential(credential, idToken, listener, false);
    }

    private void signInGoogleCredential(AuthCredential credential, String idToken,
                                       OnAuthCompleteListener listener, boolean gatewayRetried) {
        firebaseAuth.signInWithCredential(credential)
                .addOnCompleteListener(task -> {
                    if (task.isSuccessful()) {
                        registrationGateway.acknowledgeGoogle(idToken);
                        FirebaseUser firebaseUser = firebaseAuth.getCurrentUser();
                        if (firebaseUser != null) {
                            cacheFirebaseUserFallback(firebaseUser);
                            loadUserFromFirestore(firebaseUser.getUid(),
                                    new OnAuthCompleteListener() {
                                @Override
                                public void onSuccess(User user) {
                                    if (user == null) {
                                        User newUser = new User(
                                                firebaseUser.getUid(),
                                                firebaseUser.getEmail(),
                                                firebaseUser.getDisplayName() != null ?
                                                        firebaseUser.getDisplayName() : "Usuario"
                                        );
                                        if (firebaseUser.getPhotoUrl() != null) {
                                            newUser.profileImageUrl =
                                                    firebaseUser.getPhotoUrl().toString();
                                        }
                                        saveUserToFirestore(newUser, success -> {
                                            if (success) {
                                                Log.d(TAG, "User created from Google: "
                                                        + firebaseUser.getEmail());
                                                listener.onSuccess(newUser);
                                            } else {
                                                listener.onError("Failed to save user data");
                                            }
                                        });
                                    } else {
                                        user.lastLoginAt = System.currentTimeMillis();
                                        updateUserLastLogin(user.uid, success -> {
                                            if (success) {
                                                Log.d(TAG, "User logged in with Google: "
                                                        + user.email);
                                                listener.onSuccess(user);
                                            } else {
                                                listener.onError("Failed to update user data");
                                            }
                                        });
                                    }
                                }

                                @Override
                                public void onError(String error) {
                                    Log.e(TAG, "Failed to load user: " + error);
                                    listener.onError(error);
                                }
                            });
                        }
                    } else {
                        Exception e = task.getException();
                        if (!gatewayRetried && isSignupRestricted(e)) {
                            registrationGateway.ensureGoogleAccount(idToken, new SupabaseRegistrationGateway.Result() {
                                @Override public void onReady() {
                                    signInGoogleCredential(credential, idToken, listener, true);
                                }
                                @Override public void onError(String message) { listener.onError(message); }
                            });
                            return;
                        }
                        String errorMsg = AccountModerationMonitor.signInError(context, e, null);
                        Log.e(TAG, "Google sign-in error: " + errorMsg);
                        listener.onError(errorMsg);
                    }
                });
    }

    private static boolean isSignupRestricted(Exception error) {
        if (error instanceof com.google.firebase.auth.FirebaseAuthException) {
            String code = ((com.google.firebase.auth.FirebaseAuthException) error).getErrorCode();
            if ("ERROR_ADMIN_RESTRICTED_OPERATION".equals(code)) return true;
        }
        return error != null && error.getMessage() != null
                && error.getMessage().contains("ADMIN_ONLY_OPERATION");
    }

    // ============================================================
    // FIRESTORE: Perfil de usuario
    // ============================================================

    /**
     * Guarda usuario en Firestore usando FirestoreService.
     * Reemplaza el método saveUserToDatabase() que usaba Realtime Database.
     */
    private void saveUserToFirestore(User user, OnDbOperationListener listener) {
        UserProfile profile = user.toUserProfile();
        firestoreService.saveProfile(profile)
                .addOnSuccessListener(unused -> {
                    Log.d(TAG, "User saved to Firestore: " + user.uid);
                    cacheUserProfile(profile);
                    if (listener != null) listener.onSuccess(true);
                })
                .addOnFailureListener(e -> {
                    Log.e(TAG, "Failed to save user to Firestore: " + e.getMessage());
                    if (listener != null) listener.onSuccess(false);
                });
    }

    /**
     * Carga usuario desde Firestore usando FirestoreService.
     * Reemplaza loadUserFromDatabase() que usaba Realtime Database.
     */
    public void loadUserFromFirestore(String uid, OnAuthCompleteListener listener) {
        firestoreService.loadProfile()
                .addOnSuccessListener(profile -> {
                    if (profile != null) {
                        FirebaseUser current = getCurrentUser();
                        if ((profile.getEmail() == null || profile.getEmail().trim().isEmpty())
                                && current != null && current.getEmail() != null) {
                            profile.setEmail(current.getEmail());
                            firestoreService.saveProfile(profile);
                        }
                        User user = User.fromUserProfile(profile);
                        if (user != null) {
                            if ((user.email == null || user.email.trim().isEmpty())
                                    && current != null && current.getEmail() != null) {
                                user.email = current.getEmail();
                            }
                            cacheUserProfile(profile);
                            Log.d(TAG, "User loaded from Firestore: " + uid);
                            listener.onSuccess(user);
                        } else {
                            markProfileLookupAttempt(uid);
                            Log.w(TAG, "User profile null in Firestore: " + uid);
                            listener.onSuccess(null);
                        }
                    } else {
                        markProfileLookupAttempt(uid);
                        Log.w(TAG, "User not found in Firestore: " + uid);
                        listener.onSuccess(null);
                    }
                })
                .addOnFailureListener(e -> {
                    markProfileLookupAttempt(uid);
                    Log.e(TAG, "Failed to load user from Firestore: " + e.getMessage());
                    listener.onError(e.getMessage());
                });
    }

    /**
     * Mantiene compatibilidad: loadUserFromDatabase() ahora usa Firestore.
     */
    public void loadUserFromDatabase(String uid, OnAuthCompleteListener listener) {
        loadUserFromFirestore(uid, listener);
    }

    private void updateUserLastLogin(String uid, OnDbOperationListener listener) {
        firestoreService.updateLastLogin()
                .addOnSuccessListener(unused -> {
                    if (listener != null) listener.onSuccess(true);
                })
                .addOnFailureListener(e -> {
                    if (listener != null) listener.onSuccess(false);
                });
    }

    public void updateUserProfile(String uid, String displayName, String profileImageUrl,
                                   OnDbOperationListener listener) {
        UserProfile profile = new UserProfile();
        if (displayName != null) profile.setDisplayName(displayName);
        if (profileImageUrl != null) profile.setProfileImageUrl(profileImageUrl);
        firestoreService.saveProfile(profile)
                .addOnSuccessListener(unused -> {
                    if (listener != null) listener.onSuccess(true);
                })
                .addOnFailureListener(e -> {
                    if (listener != null) listener.onSuccess(false);
                });
    }

    // ============================================================
    // MÉTODOS MANTENIDOS PARA COMPATIBILIDAD (legacy)
    // ============================================================

    /**
     * @deprecated Usar FirestoreService.loadProfile() en nuevas implementaciones.
     */
    @Deprecated
    public void synchronizeUserData(OnDataSyncListener listener) {
        FirebaseUser currentUser = getCurrentUser();
        if (currentUser == null) {
            if (listener != null) listener.onComplete(false, "No authenticated user");
            return;
        }
        // Comportamiento legacy: mergea datos locales con Firestore
        // En la nueva arquitectura, SyncManager.syncOnLogin() maneja esto.
        Log.w(TAG, "synchronizeUserData() is deprecated. Use SyncManager.syncOnLogin()");
        if (listener != null) listener.onComplete(true, "OK");
    }

    /**
     * @deprecated Usar SyncManager.forceSyncAll() en nuevas implementaciones.
     */
    @Deprecated
    public void syncAppDataFromLocal() {
        Log.w(TAG, "syncAppDataFromLocal() is deprecated. Use SyncManager.enqueueXxx()");
    }

    /**
     * @deprecated Usar SyncManager.forceSyncAll() en nuevas implementaciones.
     */
    @Deprecated
    public void syncAppDataFromLocalImmediate() {
        Log.w(TAG, "syncAppDataFromLocalImmediate() is deprecated.");
    }

    /**
     * @deprecated Manejo legacy de pendientes, reemplazado por SyncManager.
     */
    @Deprecated
    public boolean hasPendingAppDataSync() {
        return false;
    }

    @Deprecated
    public long getLastSuccessfulSyncAt() {
        return SyncEngine.getInstance(context).getQueueSize();
    }

    @Deprecated
    public void retryPendingAppDataSync() {
        SyncEngine.getInstance(context).forceSyncAll();
    }

    public void updateUserBanner(String bannerUrl, OnDbOperationListener listener) {
        FirebaseUser current = getCurrentUser();
        if (current == null) {
            if (listener != null) listener.onSuccess(false);
            return;
        }
        firestoreService.updateBannerUrl(bannerUrl)
                .addOnSuccessListener(unused -> {
                    User cached = getCachedUserProfile(current.getUid());
                    if (cached != null) {
                        cached.bannerUrl = bannerUrl;
                        LocalJsonCacheManager.getInstance(context).putUserProfile(current.getUid(), cached, USER_PROFILE_CACHE_TTL_MS);
                    }
                    if (listener != null) listener.onSuccess(true);
                })
                .addOnFailureListener(e -> {
                    if (listener != null) listener.onSuccess(false);
                });
    }

    public void updateUserAvatar(String avatarUrl, OnDbOperationListener listener) {
        FirebaseUser current = getCurrentUser();
        if (current == null) {
            if (listener != null) listener.onSuccess(false);
            return;
        }
        firestoreService.updateProfileImageUrl(avatarUrl)
                .addOnSuccessListener(unused -> {
                    User cached = getCachedUserProfile(current.getUid());
                    if (cached != null) {
                        cached.profileImageUrl = avatarUrl;
                        LocalJsonCacheManager.getInstance(context).putUserProfile(current.getUid(), cached, USER_PROFILE_CACHE_TTL_MS);
                    }
                    if (listener != null) listener.onSuccess(true);
                })
                .addOnFailureListener(e -> {
                    if (listener != null) listener.onSuccess(false);
                });
    }

    // ============================================================
    // CACHE LOCAL (se mantiene)
    // ============================================================

    public User getCachedUserProfile(String uid) {
        if (uid == null || uid.trim().isEmpty()) return null;
        User cachedUser = LocalJsonCacheManager.getInstance(context)
                .getUserProfileAllowStale(uid);
        if (cachedUser != null && (cachedUser.email == null || cachedUser.email.trim().isEmpty())) {
            FirebaseUser current = getCurrentUser();
            if (current != null && current.getUid().equals(uid) && current.getEmail() != null) {
                cachedUser.email = current.getEmail();
                LocalJsonCacheManager.getInstance(context).putUserProfile(uid, cachedUser, USER_PROFILE_CACHE_TTL_MS);
            }
        }
        return cachedUser;
    }

    public boolean isUserProfileCacheFresh(String uid, long maxAgeMs) {
        if (uid == null || uid.trim().isEmpty()) return false;
        LocalJsonCacheManager cache = LocalJsonCacheManager.getInstance(context);
        if (cache.isFresh(profileLookupKey(uid))) return true;
        com.example.anime.utils.LocalJsonCacheManager.CacheEntry entry =
                cache.getEntry(LocalJsonCacheManager.profileUserKey(uid));
        if (entry == null || entry.savedAtMs <= 0L || entry.ttlMs <= 0L) return false;
        long ttlToUse = maxAgeMs > 0L ? maxAgeMs : USER_PROFILE_CACHE_TTL_MS;
        return (System.currentTimeMillis() - entry.savedAtMs) <= ttlToUse;
    }

    public void cacheUserProfile(UserProfile profile) {
        if (profile == null || profile.getUid() == null
                || profile.getUid().trim().isEmpty()) return;
        // Convertir UserProfile a User antes de cachear (compatibilidad legacy)
        User legacyUser = User.fromUserProfile(profile);
        if (legacyUser != null) {
            if (legacyUser.email == null || legacyUser.email.trim().isEmpty()) {
                FirebaseUser current = getCurrentUser();
                if (current != null && current.getUid().equals(profile.getUid()) && current.getEmail() != null) {
                    legacyUser.email = current.getEmail();
                }
            }
            LocalJsonCacheManager cache = LocalJsonCacheManager.getInstance(context);
            cache.putUserProfile(profile.getUid(), legacyUser, USER_PROFILE_CACHE_TTL_MS);
            cache.invalidate(profileLookupKey(profile.getUid()));
        }
    }

    private static String profileLookupKey(String uid) {
        return "profile_lookup_" + uid;
    }

    private void markProfileLookupAttempt(String uid) {
        if (uid != null && !uid.trim().isEmpty()) {
            LocalJsonCacheManager.getInstance(context).put(profileLookupKey(uid), true, 5 * 60 * 1000L);
        }
    }

    private void cacheFirebaseUserFallback(FirebaseUser firebaseUser) {
        if (firebaseUser == null || getCachedUserProfile(firebaseUser.getUid()) != null) return;
        String name = firebaseUser.getDisplayName();
        User fallback = new User(firebaseUser.getUid(), firebaseUser.getEmail(),
                name == null || name.trim().isEmpty() ? "Usuario" : name);
        LocalJsonCacheManager.getInstance(context).putUserProfile(firebaseUser.getUid(), fallback, 0L);
    }

    // ============================================================
    // UTILIDADES
    // ============================================================

    public FirebaseUser getCurrentUser() {
        return firebaseAuth.getCurrentUser();
    }

    public boolean isLoggedIn() {
        return getCurrentUser() != null;
    }

    public void logout() {
        AccountModerationMonitor.beforeSignOut();
        firebaseAuth.signOut();
        Log.d(TAG, "User logged out");
    }

    // ============================================================
    // CALLBACKS
    // ============================================================

    public interface OnAuthCompleteListener {
        void onSuccess(User user);
        void onError(String error);
    }

    public interface OnDbOperationListener {
        void onSuccess(boolean success);
    }

    public interface OnDataSyncListener {
        void onComplete(boolean success, String message);
    }
}
