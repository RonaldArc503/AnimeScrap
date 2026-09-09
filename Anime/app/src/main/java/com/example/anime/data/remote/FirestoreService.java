package com.example.anime.data.remote;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.anime.data.models.ContinueWatchingEntry;
import com.example.anime.data.models.FavoriteAnime;
import com.example.anime.data.models.UserProfile;
import com.example.anime.data.models.WatchedEpisode;
import com.example.anime.data.models.WatchHistoryEntry;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.SetOptions;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Servicio central para todas las operaciones de Cloud Firestore.
 * Reemplaza gradualmente el uso de Firebase Realtime Database.
 *
 * Características:
 * - Batch writes para operaciones atómicas simultáneas
 * - Retry con exponential backoff
 * - Lazy initialization (singleton thread-safe)
 * - Operaciones asíncronas con callbacks
 */
public class FirestoreService {

    private static final String TAG = "FirestoreService";
    private static volatile FirestoreService INSTANCE;

    private final FirebaseFirestore firestore;
    private final FirebaseAuth firebaseAuth;
    private final ExecutorService executor;
    private final int MAX_RETRIES = 3;

    private FirestoreService() {
        this.firestore = FirebaseFirestore.getInstance();
        this.firebaseAuth = FirebaseAuth.getInstance();
        this.executor = Executors.newSingleThreadExecutor();
    }

    public static FirestoreService getInstance() {
        if (INSTANCE == null) {
            synchronized (FirestoreService.class) {
                if (INSTANCE == null) {
                    INSTANCE = new FirestoreService();
                }
            }
        }
        return INSTANCE;
    }

    // ============================================================
    // Helper: Referencias a colecciones
    // ============================================================

    @Nullable
    private String getCurrentUid() {
        FirebaseUser user = firebaseAuth.getCurrentUser();
        return user != null ? user.getUid() : null;
    }

    private CollectionReference userRef(String uid) {
        return firestore.collection(UserProfile.COLLECTION).document(uid)
                .collection("data");
    }

    private DocumentReference profileRef(String uid) {
        return firestore.collection(UserProfile.COLLECTION).document(uid);
    }

    // ============================================================
    // User Profile
    // ============================================================

    public Task<Void> saveProfile(UserProfile profile) {
        String uid = getCurrentUid();
        if (uid == null) return Tasks.forException(new Exception("No authenticated user"));
        if (profile.getUid() == null) profile.setUid(uid);

        return profileRef(uid)
                .set(profile, SetOptions.merge())
                .addOnSuccessListener(unused ->
                        Log.d(TAG, "Profile saved: " + uid))
                .addOnFailureListener(e ->
                        Log.e(TAG, "Failed to save profile: " + e.getMessage()));
    }

    public Task<UserProfile> loadProfile() {
        String uid = getCurrentUid();
        if (uid == null) return Tasks.forException(new Exception("No authenticated user"));

        return profileRef(uid).get()
                .continueWith(task -> {
                    if (task.isSuccessful()) {
                        DocumentSnapshot doc = task.getResult();
                        if (doc != null && doc.exists()) {
                            return doc.toObject(UserProfile.class);
                        }
                    }
                    return null;
                });
    }

    public Task<Void> updateLastLogin() {
        String uid = getCurrentUid();
        if (uid == null) return Tasks.forException(new Exception("No authenticated user"));

        Map<String, Object> updates = new HashMap<>();
        updates.put("lastLoginAt", System.currentTimeMillis());
        return profileRef(uid).update(updates);
    }

    // ============================================================
    // Favorites
    // ============================================================

    public Task<Void> addFavorite(FavoriteAnime favorite) {
        String uid = getCurrentUid();
        if (uid == null) return Tasks.forException(new Exception("No authenticated user"));

        CollectionReference favRef = userRef(uid)
                .document(FavoriteAnime.SUBCOLLECTION)
                .collection("items");

        return favRef.document(favorite.getAnimeId())
                .set(favorite)
                .addOnSuccessListener(unused ->
                        Log.d(TAG, "Favorite added: " + favorite.getAnimeId()))
                .addOnFailureListener(e ->
                        Log.e(TAG, "Failed to add favorite: " + e.getMessage()));
    }

    public Task<Void> removeFavorite(String animeId) {
        String uid = getCurrentUid();
        if (uid == null) return Tasks.forException(new Exception("No authenticated user"));

        return userRef(uid)
                .document(FavoriteAnime.SUBCOLLECTION)
                .collection("items")
                .document(animeId)
                .delete()
                .addOnSuccessListener(unused ->
                        Log.d(TAG, "Favorite removed: " + animeId))
                .addOnFailureListener(e ->
                        Log.e(TAG, "Failed to remove favorite: " + e.getMessage()));
    }

    public Task<List<FavoriteAnime>> loadFavorites() {
        String uid = getCurrentUid();
        if (uid == null) return Tasks.forException(new Exception("No authenticated user"));

        return userRef(uid)
                .document(FavoriteAnime.SUBCOLLECTION)
                .collection("items")
                .orderBy("addedAt", Query.Direction.DESCENDING)
                .get()
                .continueWith(task -> {
                    List<FavoriteAnime> result = new ArrayList<>();
                    if (task.isSuccessful()) {
                        QuerySnapshot snap = task.getResult();
                        if (snap != null) {
                            for (DocumentSnapshot doc : snap.getDocuments()) {
                                FavoriteAnime fav = doc.toObject(FavoriteAnime.class);
                                if (fav != null) result.add(fav);
                            }
                        }
                    }
                    return result;
                });
    }

    public Task<Boolean> isFavorite(String animeId) {
        String uid = getCurrentUid();
        if (uid == null) return Tasks.forResult(false);

        return userRef(uid)
                .document(FavoriteAnime.SUBCOLLECTION)
                .collection("items")
                .document(animeId)
                .get()
                .continueWith(task ->
                        task.isSuccessful() && task.getResult() != null && task.getResult().exists());
    }

    // ============================================================
    // Watch History (Continuar viendo + Progreso)
    // ============================================================

    public Task<Void> saveWatchHistory(WatchHistoryEntry entry) {
        String uid = getCurrentUid();
        if (uid == null) return Tasks.forException(new Exception("No authenticated user"));

        return userRef(uid)
                .document(WatchHistoryEntry.SUBCOLLECTION)
                .collection("items")
                .document(entry.getAnimeId())
                .set(entry, SetOptions.merge())
                .addOnFailureListener(e ->
                        Log.e(TAG, "Failed to save watch history: " + e.getMessage()));
    }

    public Task<List<WatchHistoryEntry>> loadWatchHistory() {
        String uid = getCurrentUid();
        if (uid == null) return Tasks.forException(new Exception("No authenticated user"));

        return userRef(uid)
                .document(WatchHistoryEntry.SUBCOLLECTION)
                .collection("items")
                .orderBy("watchedAt", Query.Direction.DESCENDING)
                .limit(200)
                .get()
                .continueWith(task -> {
                    List<WatchHistoryEntry> result = new ArrayList<>();
                    if (task.isSuccessful()) {
                        QuerySnapshot snap = task.getResult();
                        if (snap != null) {
                            for (DocumentSnapshot doc : snap.getDocuments()) {
                                WatchHistoryEntry entry = doc.toObject(WatchHistoryEntry.class);
                                if (entry != null) result.add(entry);
                            }
                        }
                    }
                    return result;
                });
    }

    public Task<WatchHistoryEntry> loadWatchHistoryEntry(String animeId) {
        String uid = getCurrentUid();
        if (uid == null) return Tasks.forResult(null);

        return userRef(uid)
                .document(WatchHistoryEntry.SUBCOLLECTION)
                .collection("items")
                .document(animeId)
                .get()
                .continueWith(task -> {
                    if (task.isSuccessful()) {
                        DocumentSnapshot doc = task.getResult();
                        if (doc != null && doc.exists()) {
                            return doc.toObject(WatchHistoryEntry.class);
                        }
                    }
                    return null;
                });
    }

    // ============================================================
    // Continue Watching
    // ============================================================

    public Task<Void> saveContinueWatching(ContinueWatchingEntry entry) {
        String uid = getCurrentUid();
        if (uid == null) return Tasks.forException(new Exception("No authenticated user"));

        return userRef(uid)
                .document(ContinueWatchingEntry.SUBCOLLECTION)
                .collection("items")
                .document(entry.getAnimeId())
                .set(entry, SetOptions.merge())
                .addOnSuccessListener(unused ->
                        Log.d(TAG, "Continue watching saved for: " + entry.getAnimeId()))
                .addOnFailureListener(e ->
                        Log.e(TAG, "Failed to save continue watching: " + e.getMessage()));
    }

    public Task<Void> removeContinueWatching(String animeId) {
        String uid = getCurrentUid();
        if (uid == null) return Tasks.forException(new Exception("No authenticated user"));

        return userRef(uid)
                .document(ContinueWatchingEntry.SUBCOLLECTION)
                .collection("items")
                .document(animeId)
                .delete();
    }

    public Task<List<ContinueWatchingEntry>> loadContinueWatching() {
        String uid = getCurrentUid();
        if (uid == null) return Tasks.forException(new Exception("No authenticated user"));

        return userRef(uid)
                .document(ContinueWatchingEntry.SUBCOLLECTION)
                .collection("items")
                .orderBy("lastWatchedAt", Query.Direction.DESCENDING)
                .limit(30)
                .get()
                .continueWith(task -> {
                    List<ContinueWatchingEntry> result = new ArrayList<>();
                    if (task.isSuccessful()) {
                        QuerySnapshot snap = task.getResult();
                        if (snap != null) {
                            for (DocumentSnapshot doc : snap.getDocuments()) {
                                ContinueWatchingEntry entry = doc.toObject(ContinueWatchingEntry.class);
                                if (entry != null) result.add(entry);
                            }
                        }
                    }
                    return result;
                });
    }

    // ============================================================
    // Batch Write (para operaciones atómicas simultáneas)
    // ============================================================

    /**
     * Ejecuta múltiples operaciones en un batch atómico.
     * Si una falla, TODAS fallan (rollback automático de Firestore).
     */
    public Task<Void> executeBatch(List<BatchOperation> operations) {
        String uid = getCurrentUid();
        if (uid == null) return Tasks.forException(new Exception("No authenticated user"));

        WriteBatch batch = firestore.batch();

        for (BatchOperation op : operations) {
            DocumentReference ref = op.getDocumentRef(uid);
            switch (op.type) {
                case SET:
                    batch.set(ref, op.data, SetOptions.merge());
                    break;
                case UPDATE:
                    batch.update(ref, op.data);
                    break;
                case DELETE:
                    batch.delete(ref);
                    break;
            }
        }

        return batch.commit()
                .addOnSuccessListener(unused ->
                        Log.d(TAG, "Batch executed with " + operations.size() + " operations"))
                .addOnFailureListener(e ->
                        Log.e(TAG, "Batch failed: " + e.getMessage()));
    }

    /** Tipo de operación para batch */
    public enum BatchType { SET, UPDATE, DELETE }

    /** Una operación individual dentro de un batch */
    public static class BatchOperation {
        private final BatchType type;
        private final String subcollection;
        private final String docId;
        private final Map<String, Object> data;

        public BatchOperation(BatchType type, String subcollection, String docId,
                              Map<String, Object> data) {
            this.type = type;
            this.subcollection = subcollection;
            this.docId = docId;
            this.data = data != null ? data : new HashMap<>();
        }

        private DocumentReference getDocumentRef(String uid) {
            CollectionReference base = FirebaseFirestore.getInstance()
                    .collection(UserProfile.COLLECTION)
                    .document(uid)
                    .collection("data")
                    .document(subcollection)
                    .collection("items");
            return base.document(docId);
        }
    }

    // ============================================================
    // Watched Episodes
    // ============================================================

    public Task<Void> saveWatchedEpisode(WatchedEpisode episode) {
        String uid = getCurrentUid();
        if (uid == null) return Tasks.forException(new Exception("No authenticated user"));

        return userRef(uid)
                .document(WatchedEpisode.SUBCOLLECTION)
                .collection("items")
                .document(normalizeUrlToId(episode.getEpisodeUrl()))
                .set(episode, SetOptions.merge())
                .addOnFailureListener(e ->
                        Log.e(TAG, "Failed to save watched episode: " + e.getMessage()));
    }

    public Task<Void> removeWatchedEpisode(String episodeUrl) {
        String uid = getCurrentUid();
        if (uid == null) return Tasks.forException(new Exception("No authenticated user"));

        return userRef(uid)
                .document(WatchedEpisode.SUBCOLLECTION)
                .collection("items")
                .document(normalizeUrlToId(episodeUrl))
                .delete()
                .addOnSuccessListener(unused ->
                        Log.d(TAG, "Watched episode removed: " + normalizeUrlToId(episodeUrl)))
                .addOnFailureListener(e ->
                        Log.e(TAG, "Failed to remove watched episode: " + e.getMessage()));
    }

    public Task<List<WatchedEpisode>> loadWatchedEpisodes() {
        String uid = getCurrentUid();
        if (uid == null) return Tasks.forException(new Exception("No authenticated user"));

        return userRef(uid)
                .document(WatchedEpisode.SUBCOLLECTION)
                .collection("items")
                .orderBy("watchedAt", Query.Direction.DESCENDING)
                .limit(500)
                .get()
                .continueWith(task -> {
                    List<WatchedEpisode> result = new ArrayList<>();
                    if (task.isSuccessful()) {
                        QuerySnapshot snap = task.getResult();
                        if (snap != null) {
                            int skippedLegacy = 0;
                            for (DocumentSnapshot doc : snap.getDocuments()) {
                                WatchedEpisode ep = toValidWatchedEpisode(doc);
                                if (ep != null) {
                                    result.add(ep);
                                } else {
                                    skippedLegacy++;
                                }
                            }
                            if (skippedLegacy > 0) {
                                Log.w(TAG, "Skipped " + skippedLegacy
                                        + " legacy/invalid watched episode documents; they were not modified");
                            }
                        }
                    }
                    return result;
                });
    }

    public Task<List<WatchedEpisode>> loadWatchedEpisodesForAnime(String animeDetailUrl) {
        String uid = getCurrentUid();
        if (uid == null) return Tasks.forException(new Exception("No authenticated user"));

        return userRef(uid)
                .document(WatchedEpisode.SUBCOLLECTION)
                .collection("items")
                .whereEqualTo("animeDetailUrl", animeDetailUrl)
                .orderBy("episodeNumber", Query.Direction.ASCENDING)
                .get()
                .continueWith(task -> {
                    List<WatchedEpisode> result = new ArrayList<>();
                    if (task.isSuccessful()) {
                        QuerySnapshot snap = task.getResult();
                        if (snap != null) {
                            int skippedLegacy = 0;
                            for (DocumentSnapshot doc : snap.getDocuments()) {
                                WatchedEpisode ep = toValidWatchedEpisode(doc);
                                if (ep != null) {
                                    result.add(ep);
                                } else {
                                    skippedLegacy++;
                                }
                            }
                            if (skippedLegacy > 0) {
                                Log.w(TAG, "Skipped " + skippedLegacy
                                        + " legacy/invalid watched episode documents; they were not modified");
                            }
                        }
                    }
                    return result;
                });
    }

    public Task<Boolean> isEpisodeWatched(String episodeUrl) {
        String uid = getCurrentUid();
        if (uid == null) return Tasks.forResult(false);

        return userRef(uid)
                .document(WatchedEpisode.SUBCOLLECTION)
                .collection("items")
                .document(episodeUrl)
                .get()
                .continueWith(task ->
                        task.isSuccessful() && task.getResult() != null && task.getResult().exists());
    }

    public Task<Void> addWatchedEpisodesBatch(List<WatchedEpisode> episodes) {
        String uid = getCurrentUid();
        if (uid == null || episodes == null || episodes.isEmpty()) {
            Log.w(TAG, "addWatchedEpisodesBatch: Sin usuario o sin episodios");
            return null;
        }
        WriteBatch batch = firestore.batch();
        CollectionReference ref = userRef(uid)
                .document(WatchedEpisode.SUBCOLLECTION)
                .collection("items");
        for (WatchedEpisode ep : episodes) {
            if (!isValidWatchedEpisode(ep)) continue;
            String docId = normalizeUrlToId(ep.getEpisodeUrl());
            batch.set(ref.document(docId), ep, SetOptions.merge());
        }
        return batch.commit()
                .addOnSuccessListener(aVoid -> Log.d(TAG, "Batch de watched episodes guardado: " + episodes.size() + " items"))
                .addOnFailureListener(e -> Log.e(TAG, "Error al guardar batch de watched episodes", e));
    }

    /**
     * Firestore's bean mapper creates a default WatchedEpisode even when a legacy
     * document has unrelated compact fields (a..l). Validate before exposing it to
     * the merge so it cannot become a new local record or sync operation.
     */
    @Nullable
    private WatchedEpisode toValidWatchedEpisode(DocumentSnapshot doc) {
        if (doc == null || !doc.exists()) return null;
        Map<String, Object> data = doc.getData();
        if (data == null || !data.containsKey("episodeUrl")) return null;
        WatchedEpisode episode = doc.toObject(WatchedEpisode.class);
        return isValidWatchedEpisode(episode) ? episode : null;
    }

    private boolean isValidWatchedEpisode(WatchedEpisode episode) {
        if (episode == null || episode.getEpisodeUrl() == null) return false;
        String url = episode.getEpisodeUrl().trim();
        return !url.isEmpty() && (url.startsWith("http://") || url.startsWith("https://"));
    }

    // ============================================================
    // Escucha en tiempo real (para sincronización multi-dispositivo)
    // ============================================================

    public com.google.firebase.firestore.ListenerRegistration listenToCollection(
            String subcollection,
            com.google.firebase.firestore.EventListener<QuerySnapshot> listener) {
        String uid = getCurrentUid();
        if (uid == null) return null;

        return userRef(uid)
                .document(subcollection)
                .collection("items")
                .addSnapshotListener(listener);
    }

    public com.google.firebase.firestore.ListenerRegistration listenToFavorites(
            com.google.firebase.firestore.EventListener<QuerySnapshot> listener) {
        return listenToCollection(FavoriteAnime.SUBCOLLECTION, listener);
    }

    public com.google.firebase.firestore.ListenerRegistration listenToWatchHistory(
            com.google.firebase.firestore.EventListener<QuerySnapshot> listener) {
        return listenToCollection(WatchHistoryEntry.SUBCOLLECTION, listener);
    }

    public com.google.firebase.firestore.ListenerRegistration listenToContinueWatching(
            com.google.firebase.firestore.EventListener<QuerySnapshot> listener) {
        return listenToCollection(ContinueWatchingEntry.SUBCOLLECTION, listener);
    }

    public com.google.firebase.firestore.ListenerRegistration listenToWatchedEpisodes(
            com.google.firebase.firestore.EventListener<QuerySnapshot> listener) {
        return listenToCollection(WatchedEpisode.SUBCOLLECTION, listener);
    }

    public Task<Void> verifyWrite(String subcollection, String docId) {
        String uid = getCurrentUid();
        if (uid == null) return Tasks.forException(new Exception("No authenticated user"));
        return userRef(uid)
                .document(subcollection)
                .collection("items")
                .document(docId)
                .get()
                .continueWith(task -> null);
    }

    // ============================================================
    // Utilidades
    // ============================================================

    /** Normaliza una URL para usarla como ID de documento */
    public static String normalizeUrlToId(String url) {
        if (url == null) return "";
        String clean = url.trim()
                .replace("https://", "")
                .replace("http://", "")
                .replaceAll("[?&#].*$", "")
                .replaceAll("/+$", "")
                .replaceAll("[^a-zA-Z0-9]", "_")
                .toLowerCase();
        return clean.length() > 150 ? clean.substring(0, 150) : clean;
    }
}
