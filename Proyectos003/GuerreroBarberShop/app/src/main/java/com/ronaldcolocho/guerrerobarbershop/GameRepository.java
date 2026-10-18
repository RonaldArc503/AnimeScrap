package com.ronaldcolocho.guerrerobarbershop;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QueryDocumentSnapshot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.ronaldcolocho.guerrerobarbershop.GameModels.Level;
import com.ronaldcolocho.guerrerobarbershop.GameModels.UserPoints;
import com.ronaldcolocho.guerrerobarbershop.GameModels.PointsHistory;
import com.ronaldcolocho.guerrerobarbershop.GameModels.LoyaltySettings;

/**
 * Repository layer for the GAME loyalty system.
 * Handles all Firestore CRUD operations and exposes LiveData.
 */
public final class GameRepository {

    private final FirebaseFirestore db;
    private final FirebaseAuth auth;

    public GameRepository() {
        this.db = FirebaseFirestore.getInstance();
        this.auth = FirebaseAuth.getInstance();
    }

    // ── Levels ─────────────────────────────────────────────

    /** Fetch all levels ordered by rangoMin ascending. */
    public LiveData<List<Level>> getLevels() {
        MutableLiveData<List<Level>> result = new MutableLiveData<>();
        db.collection("levels")
                .orderBy("rangoMin", Query.Direction.ASCENDING)
                .get()
                .addOnSuccessListener(snapshot -> {
                    List<Level> levels = new ArrayList<>();
                    for (QueryDocumentSnapshot doc : snapshot) {
                        Level level = doc.toObject(Level.class);
                        level.id = doc.getId();
                        levels.add(level);
                    }
                    result.setValue(levels);
                })
                .addOnFailureListener(e -> result.setValue(Collections.emptyList()));
        return result;
    }

    /** Save / update a level document. */
    public void saveLevel(String id, Level level) {
        if (id == null || id.isEmpty()) {
            db.collection("levels").add(level);
        } else {
            db.collection("levels").document(id).set(level);
        }
    }

    // ── User Points (stored in usuarios/{uid}) ─────────────

    /** Get points and level for the current user. */
    public LiveData<UserPoints> getUserPoints() {
        MutableLiveData<UserPoints> result = new MutableLiveData<>();
        String uid = currentUid();
        if (uid == null) {
            result.setValue(new UserPoints(0, "Bronce"));
            return result;
        }
        db.collection("usuarios").document(uid)
                .get()
                .addOnSuccessListener(snapshot -> {
                    UserPoints up = new UserPoints(0, "Bronce");
                    if (snapshot.exists()) {
                        up.puntos = snapshot.getLong("puntos") != null ? snapshot.getLong("puntos").intValue() : 0;
                        up.nivel = snapshot.getString("nivel") != null ? snapshot.getString("nivel") : "Bronce";
                        up.visitasDelMes = snapshot.getLong("visitasDelMes") != null ? snapshot.getLong("visitasDelMes").intValue() : 0;
                        up.visitasTotales = snapshot.getLong("visitasTotales") != null ? snapshot.getLong("visitasTotales").intValue() : 0;
                        up.premiosCanjeados = snapshot.getLong("premiosCanjeados") != null ? snapshot.getLong("premiosCanjeados").intValue() : 0;
                    }
                    result.setValue(up);
                })
                .addOnFailureListener(e -> result.setValue(new UserPoints(0, "Bronce")));
        return result;
    }

    /** Update user points and level in Firestore. */
    public void updateUserPoints(int puntos, String nivel) {
        String uid = currentUid();
        if (uid == null) return;
        Map<String, Object> updates = new HashMap<>();
        updates.put("puntos", puntos);
        updates.put("nivel", nivel);
        db.collection("usuarios").document(uid).update(updates);
    }

    // ── Points History ─────────────────────────────────────

    /** Get points history for current user, newest first. */
    public LiveData<List<PointsHistory>> getPointsHistory() {
        MutableLiveData<List<PointsHistory>> result = new MutableLiveData<>();
        String uid = currentUid();
        if (uid == null) {
            result.setValue(Collections.emptyList());
            return result;
        }
        db.collection("points_history")
                .whereEqualTo("uid", uid)
                .orderBy("fecha", Query.Direction.DESCENDING)
                .limit(50)
                .get()
                .addOnSuccessListener(snapshot -> {
                    List<PointsHistory> list = new ArrayList<>();
                    for (QueryDocumentSnapshot doc : snapshot) {
                        PointsHistory ph = doc.toObject(PointsHistory.class);
                        ph.id = doc.getId();
                        list.add(ph);
                    }
                    result.setValue(list);
                })
                .addOnFailureListener(e -> result.setValue(Collections.emptyList()));
        return result;
    }

    // ── Visits ─────────────────────────────────────────────

    /** Add a visit record to Firestore. */
    public void addVisit(String uid, String nombre, String fecha, String hora,
                         int puntosOtorgados, String tokenQR, Runnable onSuccess, Runnable onError) {
        Map<String, Object> data = new HashMap<>();
        data.put("uid", uid);
        data.put("nombre", nombre);
        data.put("fecha", fecha);
        data.put("hora", hora);
        data.put("puntosOtorgados", puntosOtorgados);
        data.put("tokenQR", tokenQR);
        data.put("createdAt", com.google.firebase.Timestamp.now());

        db.collection("visits").add(data)
                .addOnSuccessListener(ref -> {
                    if (onSuccess != null) onSuccess.run();
                })
                .addOnFailureListener(e -> {
                    if (onError != null) onError.run();
                });
    }

    /** Check if a QR token was already used. */
    public void isTokenUsed(String tokenQR, Callback<Boolean> callback) {
        db.collection("visits")
                .whereEqualTo("tokenQR", tokenQR)
                .limit(1)
                .get()
                .addOnSuccessListener(snapshot -> callback.onResult(!snapshot.isEmpty()))
                .addOnFailureListener(e -> callback.onResult(true)); // fail safe
    }

    /** Check if user already visited today (anti-duplicate). */
    public LiveData<Boolean> hasVisitedToday() {
        MutableLiveData<Boolean> result = new MutableLiveData<>(false);
        String uid = currentUid();
        if (uid == null) {
            result.setValue(false);
            return result;
        }
        String today = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
                .format(new java.util.Date());
        db.collection("visits")
                .whereEqualTo("uid", uid)
                .whereEqualTo("fecha", today)
                .limit(1)
                .get()
                .addOnSuccessListener(snapshot -> result.setValue(!snapshot.isEmpty()))
                .addOnFailureListener(e -> result.setValue(false));
        return result;
    }

    // ── Visits History ─────────────────────────────────────

    /** Get visit history for current user, newest first. */
    public LiveData<List<GameModels.Visit>> getVisitHistory() {
        MutableLiveData<List<GameModels.Visit>> result = new MutableLiveData<>();
        String uid = currentUid();
        if (uid == null) {
            result.setValue(Collections.emptyList());
            return result;
        }
        db.collection("visits")
                .whereEqualTo("uid", uid)
                .orderBy("fecha", Query.Direction.DESCENDING)
                .limit(30)
                .get()
                .addOnSuccessListener(snapshot -> {
                    List<GameModels.Visit> list = new ArrayList<>();
                    for (QueryDocumentSnapshot doc : snapshot) {
                        GameModels.Visit v = doc.toObject(GameModels.Visit.class);
                        v.id = doc.getId();
                        list.add(v);
                    }
                    result.setValue(list);
                })
                .addOnFailureListener(e -> result.setValue(Collections.emptyList()));
        return result;
    }

    // ── Loyalty Settings ───────────────────────────────────

    /** Get loyalty settings (single document "default"). */
    public LiveData<LoyaltySettings> getLoyaltySettings() {
        MutableLiveData<LoyaltySettings> result = new MutableLiveData<>();
        db.collection("settings_loyalty").document("default")
                .get()
                .addOnSuccessListener(snapshot -> {
                    if (snapshot.exists()) {
                        result.setValue(snapshot.toObject(LoyaltySettings.class));
                    } else {
                        // Return defaults
                        LoyaltySettings defaults = new LoyaltySettings();
                        defaults.visitas = new LoyaltySettings.VisitPoints();
                        defaults.visitas.primera = 10;
                        defaults.visitas.segundaDelMes = 15;
                        defaults.visitas.terceraDelMes = 20;
                        defaults.bonificaciones = new LoyaltySettings.BonusPoints();
                        defaults.bonificaciones._2visitas = 5;
                        defaults.bonificaciones._4visitas = 15;
                        defaults.bonificaciones._8visitas = 30;
                        defaults.eventos = new LoyaltySettings.EventPoints();
                        defaults.eventos.cumpleaños = 50;
                        defaults.eventos.promociones = 25;
                        defaults.ruleta = new LoyaltySettings.RouletteLimits();
                        defaults.ruleta.girosPorDia = 1;
                        defaults.ruleta.girosPorSemana = 3;
                        defaults.ruleta.girosPorMes = 10;
                        result.setValue(defaults);
                    }
                })
                .addOnFailureListener(e -> result.setValue(null));
        return result;
    }

    /** Save loyalty settings. */
    public void saveLoyaltySettings(LoyaltySettings settings) {
        db.collection("settings_loyalty").document("default").set(settings);
    }

    // ── Ranking ────────────────────────────────────────────

    /** Get top 20 users by points. */
    public LiveData<List<GameModels.RankingEntry>> getRanking() {
        MutableLiveData<List<GameModels.RankingEntry>> result = new MutableLiveData<>();
        db.collection("usuarios")
                .orderBy("puntos", Query.Direction.DESCENDING)
                .limit(20)
                .get()
                .addOnSuccessListener(snapshot -> {
                    List<GameModels.RankingEntry> list = new ArrayList<>();
                    for (QueryDocumentSnapshot doc : snapshot) {
                        GameModels.RankingEntry entry = new GameModels.RankingEntry();
                        entry.uid = doc.getId();
                        entry.nombre = doc.getString("nombre");
                        entry.foto = doc.getString("foto");
                        entry.nivel = doc.getString("nivel");
                        entry.puntos = doc.getLong("puntos") != null ? doc.getLong("puntos").intValue() : 0;
                        list.add(entry);
                    }
                    result.setValue(list);
                })
                .addOnFailureListener(e -> result.setValue(Collections.emptyList()));
        return result;
    }

    // ── Rewards ────────────────────────────────────────────

    /** Get all active rewards. */
    public LiveData<List<GameModels.Reward>> getRewards() {
        MutableLiveData<List<GameModels.Reward>> result = new MutableLiveData<>();
        db.collection("rewards")
                .whereEqualTo("activo", true)
                .orderBy("puntosRequeridos", Query.Direction.ASCENDING)
                .get()
                .addOnSuccessListener(snapshot -> {
                    List<GameModels.Reward> list = new ArrayList<>();
                    for (QueryDocumentSnapshot doc : snapshot) {
                        GameModels.Reward r = doc.toObject(GameModels.Reward.class);
                        r.id = doc.getId();
                        list.add(r);
                    }
                    result.setValue(list);
                })
                .addOnFailureListener(e -> result.setValue(Collections.emptyList()));
        return result;
    }

    // ── Redeem Reward ──────────────────────────────────────

    /** Redeem a reward: subtract points, add redemption record. */
    public void redeemReward(String rewardId, String nombrePremio, int puntosGastados,
                             Runnable onSuccess, Runnable onError) {
        String uid = currentUid();
        if (uid == null) {
            if (onError != null) onError.run();
            return;
        }
        Map<String, Object> redemption = new HashMap<>();
        redemption.put("uid", uid);
        redemption.put("rewardId", rewardId);
        redemption.put("nombrePremio", nombrePremio);
        redemption.put("puntosGastados", puntosGastados);
        redemption.put("fecha", new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
                .format(new java.util.Date()));

        db.collection("reward_redemptions").add(redemption)
                .addOnSuccessListener(ref -> {
                    if (onSuccess != null) onSuccess.run();
                })
                .addOnFailureListener(e -> {
                    if (onError != null) onError.run();
                });
    }

    // ── Helpers ────────────────────────────────────────────

    private String currentUid() {
        return auth.getCurrentUser() != null ? auth.getCurrentUser().getUid() : null;
    }

    public interface Callback<T> {
        void onResult(T value);
    }
}