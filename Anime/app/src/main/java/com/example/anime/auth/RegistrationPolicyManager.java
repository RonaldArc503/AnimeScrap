package com.example.anime.auth;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;

import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;

/**
 * Gestor dinámico de la política de registros y cupos.
 * Escucha en tiempo real adminConfig/registration y adminRuntime/registration
 * para determinar si se permite la creación de nuevas cuentas.
 */
public final class RegistrationPolicyManager {

    private static final String TAG = "RegPolicyManager";
    private static volatile RegistrationPolicyManager INSTANCE;

    public interface PolicyListener {
        void onPolicyUpdated(boolean allowed, boolean capacityReached, boolean disabledByAdmin, String message);
    }

    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private ListenerRegistration configListener;
    private ListenerRegistration runtimeListener;

    private boolean enabled = true;
    private boolean capacityEnabled = false;
    private long maxUsers = 0;
    private String customMessage = "";
    private long userCount = 0;

    private boolean configLoaded = false;
    private boolean runtimeLoaded = false;

    private PolicyListener activeListener;

    private RegistrationPolicyManager() {}

    public static RegistrationPolicyManager getInstance() {
        if (INSTANCE == null) {
            synchronized (RegistrationPolicyManager.class) {
                if (INSTANCE == null) {
                    INSTANCE = new RegistrationPolicyManager();
                }
            }
        }
        return INSTANCE;
    }

    /**
     * Inicia la escucha en tiempo real de la configuración y contador de cupos.
     */
    public synchronized void startListening(@NonNull PolicyListener listener) {
        this.activeListener = listener;

        // Si ya teníamos datos en caché, notificar de inmediato
        if (configLoaded || runtimeLoaded) {
            notifyListener();
        }

        if (configListener == null) {
            configListener = db.document("adminConfig/registration")
                    .addSnapshotListener((snapshot, error) -> {
                        if (error != null) {
                            Log.w(TAG, "Error escuchando adminConfig/registration: " + error.getMessage());
                            return;
                        }
                        if (snapshot != null && snapshot.exists()) {
                            Boolean en = snapshot.getBoolean("enabled");
                            enabled = en != null ? en : true;

                            Boolean cap = snapshot.getBoolean("capacityEnabled");
                            capacityEnabled = cap != null ? cap : false;

                            Long max = snapshot.getLong("maxUsers");
                            maxUsers = max != null ? max : 0;

                            String msg = snapshot.getString("message");
                            customMessage = msg != null ? msg : "";

                            configLoaded = true;
                            notifyListener();
                        }
                    });
        }

        if (runtimeListener == null) {
            runtimeListener = db.document("adminRuntime/registration")
                    .addSnapshotListener((snapshot, error) -> {
                        if (error != null) {
                            Log.w(TAG, "Error escuchando adminRuntime/registration: " + error.getMessage());
                            return;
                        }
                        if (snapshot != null && snapshot.exists()) {
                            Long cnt = snapshot.getLong("count");
                            userCount = cnt != null ? cnt : 0;

                            runtimeLoaded = true;
                            notifyListener();
                        }
                    });
        }
    }

    /**
     * Detiene los listeners cuando la Activity se destruye o pasa a segundo plano.
     */
    public synchronized void stopListening() {
        this.activeListener = null;
        if (configListener != null) {
            configListener.remove();
            configListener = null;
        }
        if (runtimeListener != null) {
            runtimeListener.remove();
            runtimeListener = null;
        }
    }

    /**
     * Retorna true única y exclusivamente si el registro está habilitado
     * y no se ha alcanzado el límite máximo de cupos.
     */
    public boolean isRegistrationAllowed() {
        if (!configLoaded && !runtimeLoaded) {
            return true; // Asumir permitido por defecto mientras cargan los datos iniciales
        }
        if (!enabled) {
            return false;
        }
        if (capacityEnabled && maxUsers > 0 && userCount >= maxUsers) {
            return false;
        }
        return true;
    }

    public boolean isCapacityReached() {
        return capacityEnabled && maxUsers > 0 && userCount >= maxUsers;
    }

    public boolean isDisabledByAdmin() {
        return !enabled;
    }

    public long getUserCount() {
        return userCount;
    }

    public long getMaxUsers() {
        return maxUsers;
    }

    public String getDisplayMessage() {
        if (customMessage != null && !customMessage.trim().isEmpty()) {
            return customMessage.trim();
        }
        if (isCapacityReached()) {
            return "Se ha alcanzado el límite máximo de usuarios.";
        }
        return "El registro de nuevos usuarios está deshabilitado temporalmente.";
    }

    private synchronized void notifyListener() {
        PolicyListener listener = this.activeListener;
        if (listener == null) return;

        boolean allowed = isRegistrationAllowed();
        boolean capacityReached = isCapacityReached();
        boolean disabledByAdmin = isDisabledByAdmin();
        String msg = getDisplayMessage();

        mainHandler.post(() -> {
            if (activeListener == listener) {
                listener.onPolicyUpdated(allowed, capacityReached, disabledByAdmin, msg);
            }
        });
    }
}
