package com.example.anime.auth;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import androidx.annotation.NonNull;
import org.json.JSONObject;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/** Admission is checked remotely before Admin creates a Firebase account. */
public final class SupabaseRegistrationGateway {
    private static final String BASE_URL = "https://xqschticrucpmzlydrbt.supabase.co/functions/v1/animerx-registration/";
    // Supabase publishable key identifies the project; it grants no admin access.
    private static final String PUBLISHABLE_KEY = "sb_publishable_jxIfOFQiOS2PqRZaVL2HFA_IuRg9HYE";
    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");
    // Do not reuse the scraper client: it intentionally bypasses TLS validation.
    // Registration credentials require the platform's normal certificate checks.
    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(40, TimeUnit.SECONDS)
            .build();
    private final SharedPreferences pending;
    private final Handler main = new Handler(Looper.getMainLooper());

    public SupabaseRegistrationGateway(Context context) {
        pending = context.getApplicationContext().getSharedPreferences("registration_gateway", Context.MODE_PRIVATE);
    }

    public interface Result {
        void onReady(String username);
        void onError(String message);
        default void onUsernameTaken() { onError("Este usuario ya está en uso. Elige otro."); }
    }

    public interface JsonResult {
        void onReady(JSONObject data);
        void onError(String message);
    }

    public void loadCommunityComments(String idToken, String cursor, JsonResult result) {
        try {
            JSONObject body = new JSONObject().put("idToken", idToken).put("cursor", cursor);
            request("community-comments", body, new JsonResult() {
                @Override public void onReady(JSONObject data) { result.onReady(data); }
                @Override public void onError(String message) {
                    result.onError("No se pudieron cargar los comentarios de la comunidad.");
                }
            });
        } catch (org.json.JSONException invalid) {
            result.onError("No se pudieron cargar los comentarios de la comunidad.");
        }
    }

    public void account(String path, String idToken, String username, String displayName, Result result) {
        try {
            JSONObject body = new JSONObject();
            body.put("idToken", idToken);
            if (username != null) body.put("username", username);
            if (displayName != null) body.put("displayName", displayName);
            post(path, body, result);
        } catch (Exception error) { result.onError("No se pudo preparar la operación de cuenta."); }
    }

    public void deleteEpisodeThread(String idToken, String episode, String comment, Result result) {
        try {
            JSONObject body = new JSONObject();
            body.put("idToken", idToken);
            body.put("episode", episode);
            body.put("comment", comment);
            post("delete-episode-thread", body, result);
        } catch (Exception ignored) {
            result.onError("No se pudo preparar la eliminación del comentario.");
        }
    }

    public void suggestUsername(String exclude, Result result) {
        try {
            JSONObject body = new JSONObject();
            body.put("exclude", exclude);
            post("suggest-username", body, result);
        } catch (Exception ignored) {
            result.onError("No se pudo generar un usuario. Vuelve a intentarlo.");
        }
    }

    private String pendingKey(String email) {
        return "email_" + AuthSecurityUtils.hashPassword(email, email.trim().toLowerCase(java.util.Locale.ROOT));
    }

    public void registerEmail(String email, String authPassword, String displayName, Result result) {
        try {
            String key = pendingKey(email);
            String requestId = pending.getString(key, null);
            if (requestId == null) {
                requestId = UUID.randomUUID().toString();
                pending.edit().putString(key, requestId).apply();
            }
            JSONObject body = new JSONObject();
            body.put("email", email.trim());
            body.put("authPassword", authPassword);
            body.put("displayName", displayName);
            body.put("requestId", requestId);
            post("email", body, result);
        } catch (Exception ignored) {
            result.onError("No se pudo preparar el registro. Revisa tus datos.");
        }
    }

    public void acknowledgeEmail(String email) {
        pending.edit().remove(pendingKey(email)).apply();
    }

    public void ensureUsername(String firebaseIdToken, Result result) {
        try {
            JSONObject body = new JSONObject();
            body.put("idToken", firebaseIdToken);
            post("profile", body, result);
        } catch (Exception ignored) {
            result.onError("No se pudo comprobar tu identificador de usuario.");
        }
    }

    public void ensureGoogleAccount(String idToken, Result result) {
        try {
            String key = "google_" + AuthSecurityUtils.hashPassword("google", idToken);
            String requestId = pending.getString(key, null);
            if (requestId == null) {
                requestId = UUID.randomUUID().toString();
                pending.edit().putString(key, requestId).apply();
            }
            JSONObject body = new JSONObject();
            body.put("idToken", idToken);
            body.put("requestId", requestId);
            post("google", body, result);
        } catch (Exception ignored) {
            result.onError("No se pudo preparar el registro con Google.");
        }
    }

    public void acknowledgeGoogle(String idToken) {
        pending.edit().remove("google_" + AuthSecurityUtils.hashPassword("google", idToken)).apply();
    }

    private void post(String path, JSONObject body, Result result) {
        request(path, body, new JsonResult() {
            @Override public void onReady(JSONObject data) {
                if ("USERNAME_TAKEN".equals(data.optString("code"))) {
                    result.onUsernameTaken();
                    return;
                }
                if ("username-available".equals(path) && !data.optBoolean("available", false)) {
                    result.onUsernameTaken();
                    return;
                }
                String username = data.optString("username", "");
                if ("suggest-username".equals(path) && !UsernamePolicy.isValid(username)) {
                    result.onError("El servicio de registro no está disponible. Inténtalo más tarde.");
                    return;
                }
                result.onReady(username);
            }

            @Override public void onError(String message) { result.onError(message); }
        });
    }

    private void request(String path, JSONObject body, JsonResult result) {
        Request request = new Request.Builder().url(BASE_URL + path)
                .header("apikey", PUBLISHABLE_KEY)
                .post(RequestBody.create(body.toString(), JSON)).build();
        CLIENT.newCall(request).enqueue(new Callback() {
            @Override public void onFailure(@NonNull Call call, @NonNull IOException error) {
                main.post(() -> result.onError("suggest-username".equals(path)
                        ? "No se pudo generar un usuario. Revisa tu conexión y vuelve a intentarlo."
                        : "No se pudo confirmar la operación. Revisa tu conexión y vuelve a intentarlo."));
            }
            @Override public void onResponse(@NonNull Call call, @NonNull Response response) {
                try (Response safeResponse = response) {
                    ResponseBody responseBody = safeResponse.body();
                    JSONObject data = new JSONObject(responseBody != null ? responseBody.string() : "{}");
                    if ((safeResponse.isSuccessful() && data.optBoolean("ok", false))
                            || "USERNAME_TAKEN".equals(data.optString("code"))) {
                        main.post(() -> result.onReady(data));
                    } else {
                        String message = data.optString("error", "No se pudo completar el registro. Inténtalo más tarde.");
                        main.post(() -> result.onError(message));
                    }
                } catch (Exception ignored) {
                    main.post(() -> result.onError("El servicio de registro no está disponible. Inténtalo más tarde."));
                }
            }
        });
    }
}
