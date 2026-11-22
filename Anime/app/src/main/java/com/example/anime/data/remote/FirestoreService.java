package com.example.anime.data.remote;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.anime.data.models.ContinueWatchingEntry;
import com.example.anime.data.sync.EpisodeHistoryMerge;
import com.example.anime.data.models.FavoriteAnime;
import com.example.anime.data.models.UserProfile;
import com.example.anime.data.models.WatchedEpisode;
import com.example.anime.data.models.WatchHistoryEntry;
import com.example.anime.models.CatalogAnimeMetadata;
import com.example.anime.utils.ArtworkUrls;
import com.example.anime.models.CatalogAudioInfo;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FieldPath;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.Source;
import com.google.firebase.firestore.SetOptions;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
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
    public String getCurrentUid() {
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

    private DocumentReference playbackResetRef(String uid) {
        return userRef(uid).document("playbackReset");
    }

    public com.google.firebase.firestore.ListenerRegistration listenToPlaybackReset(
            com.google.firebase.firestore.EventListener<DocumentSnapshot> listener) {
        String uid = getCurrentUid();
        if (uid == null) return null;
        return playbackResetRef(uid).addSnapshotListener(listener);
    }

    /** Uses the server so a stale Firestore cache cannot revive pre-reset playback. */
    public String loadPlaybackGenerationBlocking() throws Exception {
        String uid = getCurrentUid();
        if (uid == null) throw new IllegalStateException("No authenticated user");
        DocumentSnapshot marker = Tasks.await(playbackResetRef(uid).get(Source.SERVER), 15, TimeUnit.SECONDS);
        String generation = marker.getString("generation");
        return generation == null ? "" : generation;
    }

    /** Idempotent, paged deletion of only playback documents from older generations. */
    public void resetPlaybackCloudBlocking(String generation) throws Exception {
        String uid = getCurrentUid();
        if (uid == null || generation == null || generation.isEmpty()) {
            throw new IllegalStateException("Missing user or playback generation");
        }
        Map<String, Object> marker = new HashMap<>();
        marker.put("generation", generation);
        marker.put("updatedAt", FieldValue.serverTimestamp());
        Tasks.await(playbackResetRef(uid).set(marker), 20, TimeUnit.SECONDS);
        for (String collection : new String[] {
                WatchHistoryEntry.SUBCOLLECTION, WatchedEpisode.SUBCOLLECTION,
                ContinueWatchingEntry.SUBCOLLECTION}) {
            CollectionReference items = userRef(uid).document(collection).collection("items");
            DocumentSnapshot cursor = null;
            while (true) {
                Query page = items.orderBy(FieldPath.documentId()).limit(350);
                if (cursor != null) page = page.startAfter(cursor);
                QuerySnapshot snapshot = Tasks.await(page.get(Source.SERVER), 20, TimeUnit.SECONDS);
                if (snapshot.isEmpty()) break;
                WriteBatch batch = firestore.batch();
                int deletes = 0;
                for (DocumentSnapshot doc : snapshot.getDocuments()) {
                    if (!generation.equals(doc.getString("playbackGeneration"))) {
                        batch.delete(doc.getReference());
                        deletes++;
                    }
                }
                if (deletes > 0) Tasks.await(batch.commit(), 20, TimeUnit.SECONDS);
                cursor = snapshot.getDocuments().get(snapshot.size() - 1);
                if (snapshot.size() < 350) break;
            }
        }
    }

    // ============================================================
    // User Profile
    // ============================================================

    public Task<Void> saveProfile(UserProfile profile) {
        String uid = getCurrentUid();
        if (uid == null) return Tasks.forException(new Exception("No authenticated user"));
        if (profile.getUid() == null) profile.setUid(uid);

        Map<String, Object> data = new HashMap<>();
        data.put("uid", uid);
        if (profile.getDisplayName() != null) data.put("displayName", profile.getDisplayName());
        if (profile.getEmail() != null) data.put("email", profile.getEmail());
        if (profile.getProfileImageUrl() != null) data.put("profileImageUrl", profile.getProfileImageUrl());
        if (profile.getBannerUrl() != null) data.put("bannerUrl", profile.getBannerUrl());
        if (profile.getCreatedAt() > 0) data.put("createdAt", profile.getCreatedAt());
        if (profile.getLastLoginAt() > 0) data.put("lastLoginAt", profile.getLastLoginAt());
        data.put("preferences", profile.getPreferences());
        // Identity fields are assigned only by the registration service.
        return profileRef(uid)
                .set(data, SetOptions.merge())
                .addOnSuccessListener(unused ->
                        Log.d(TAG, "Profile saved: " + uid))
                .addOnFailureListener(e ->
                        Log.e(TAG, "Failed to save profile: " + e.getMessage()));
    }

    /** Idempotent online transaction: one report per account/version, with its account marker. */
    public Task<Void> submitAppFeedback(String expectedUid, long rating, String category, String message,
                                        String appVersion, long versionCode, String userName,
                                        String userEmail) {
        String uid = getCurrentUid();
        if (uid == null || !uid.equals(expectedUid)) return Tasks.forException(new Exception("La sesión cambió"));
        if (rating < 1 || rating > 5) return Tasks.forException(new Exception("Invalid rating"));
        if (!java.util.Arrays.asList("general", "suggestion", "bug", "playback", "login").contains(category)
                || message == null || message.trim().length() > 2000
                || (!"general".equals(category) && message.trim().length() < 8)) {
            return Tasks.forException(new Exception("Comentario inválido"));
        }
        Map<String, Object> data = new HashMap<>();
        data.put("userId", uid);
        data.put("userName", userName == null ? "" : userName.substring(0, Math.min(200, userName.length())));
        data.put("userEmail", userEmail == null ? "" : userEmail.substring(0, Math.min(320, userEmail.length())));
        data.put("rating", rating);
        data.put("category", category == null ? "general" : category);
        data.put("message", message == null ? "" : message.trim());
        data.put("appVersion", appVersion == null ? "" : appVersion);
        data.put("versionCode", versionCode);
        data.put("status", "new");
        data.put("priority", "medium");
        data.put("createdAt", FieldValue.serverTimestamp());
        data.put("updatedAt", FieldValue.serverTimestamp());
        DocumentReference report = firestore.collection("appFeedback").document(
                com.example.anime.feedback.FeedbackPolicy.documentId(uid, versionCode));
        DocumentReference state = firestore.collection("appFeedbackState").document(uid);
        return firestore.runTransaction(transaction -> {
            DocumentSnapshot existing = transaction.get(report);
            DocumentSnapshot previous = transaction.get(state);
            if (existing.exists()) return null;
            Map<String, Object> marker = new HashMap<>();
            marker.put("lastVersionCode", versionCode);
            marker.put("lastSubmittedAt", FieldValue.serverTimestamp());
            marker.put("firstSubmittedAt", previous.exists() ? previous.get("firstSubmittedAt") : FieldValue.serverTimestamp());
            transaction.set(report, data);
            transaction.set(state, marker);
            return null;
        });
    }

    public Task<Void> updateBannerUrl(String bannerUrl) {
        String uid = getCurrentUid();
        if (uid == null) return Tasks.forException(new Exception("No authenticated user"));
        java.util.Map<String, Object> updates = new java.util.HashMap<>();
        updates.put("bannerUrl", bannerUrl);
        return profileRef(uid).set(updates, com.google.firebase.firestore.SetOptions.merge());
    }

    public Task<Void> updateProfileImageUrl(String profileImageUrl) {
        String uid = getCurrentUid();
        if (uid == null) return Tasks.forException(new Exception("No authenticated user"));
        java.util.Map<String, Object> updates = new java.util.HashMap<>();
        updates.put("profileImageUrl", profileImageUrl);
        return profileRef(uid).set(updates, com.google.firebase.firestore.SetOptions.merge());
    }

    public Task<UserProfile> loadProfile() {
        String uid = getCurrentUid();
        if (uid == null) return Tasks.forException(new Exception("No authenticated user"));

        return profileRef(uid).get()
                .continueWith(task -> {
                    if (!task.isSuccessful()) throw task.getException();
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
        return loadFavoritesSince(0L);
    }

    public Task<List<FavoriteAnime>> loadFavoritesSince(long sinceTimestampMs) {
        String uid = getCurrentUid();
        if (uid == null) return Tasks.forException(new Exception("No authenticated user"));

        Query query = userRef(uid)
                .document(FavoriteAnime.SUBCOLLECTION)
                .collection("items");
        if (sinceTimestampMs > 0L) {
            query = query.whereGreaterThan("addedAt", sinceTimestampMs);
        }

        return query.get()
                .continueWith(task -> {
                    List<FavoriteAnime> result = new ArrayList<>();
                    if (task.isSuccessful()) {
                        QuerySnapshot snap = task.getResult();
                        if (snap != null) {
                            for (DocumentSnapshot doc : snap.getDocuments()) {
                                FavoriteAnime fav = doc.toObject(FavoriteAnime.class);
                                if (fav != null) result.add(fav);
                            }
                            result.sort((a, b) -> Long.compare(b.getAddedAt(), a.getAddedAt()));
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

        DocumentReference reference = userRef(uid)
                .document(WatchHistoryEntry.SUBCOLLECTION)
                .collection("items")
                .document(entry.getAnimeId());
        return firestore.<Void>runTransaction(transaction -> {
                    DocumentSnapshot remote = transaction.get(reference);
                    boolean sameGeneration = java.util.Objects.equals(
                            remote.getString("playbackGeneration"), entry.getPlaybackGeneration());
                    if (sameGeneration) {
                        WatchHistoryEntry previous = remote.toObject(WatchHistoryEntry.class);
                        if (previous != null) {
                            com.example.anime.data.local.entity.WatchHistoryEntity decision =
                                    com.example.anime.data.sync.ConflictResolver.completionDecision(entry.toEntity(), previous.toEntity());
                            entry.setCompleted(decision.isCompleted());
                            entry.setCompletedAt(decision.getCompletedAt());
                            entry.setCompletionUpdatedAt(decision.getCompletionUpdatedAt());
                            entry.setCompletionEvidenceJson(decision.getCompletionEvidenceJson());
                        }
                        entry.setTrackingStateJson(mergeTrackingJson(remote.getString("trackingStateJson"), entry.getTrackingStateJson()));
                        entry.setEpisodeHistoryJson(EpisodeHistoryMerge.mergeJson(
                                entry.getEpisodeHistoryJson(), remote.getString("episodeHistoryJson")));
                        transaction.set(reference, entry, SetOptions.merge());
                    } else {
                        transaction.set(reference, entry);
                    }
                    return null;
                })
                .addOnFailureListener(e ->
                        Log.e(TAG, "Failed to save watch history: " + e.getMessage()));
    }

    public Task<List<WatchHistoryEntry>> loadWatchHistory() {
        return loadWatchHistorySince(0L);
    }

    public Task<List<WatchHistoryEntry>> loadWatchHistorySince(long sinceTimestampMs) {
        String uid = getCurrentUid();
        if (uid == null) return Tasks.forException(new Exception("No authenticated user"));

        Query query = userRef(uid)
                .document(WatchHistoryEntry.SUBCOLLECTION)
                .collection("items");
        if (sinceTimestampMs > 0L) {
            query = query.whereGreaterThan("updatedAt", sinceTimestampMs);
        }
        query = query.orderBy("updatedAt", Query.Direction.DESCENDING).limit(200);
        return loadWatchHistoryPage(query, null, new ArrayList<>());
    }

    private Task<List<WatchHistoryEntry>> loadWatchHistoryPage(Query query,
            DocumentSnapshot after, List<WatchHistoryEntry> result) {
        Query page = after == null ? query : query.startAfter(after);
        return page.get().continueWithTask(task -> {
            if (!task.isSuccessful()) {
                Exception error = task.getException();
                return Tasks.forException(error != null ? error : new Exception("Watch history download failed"));
            }
            QuerySnapshot snapshot = task.getResult();
            if (snapshot == null) return Tasks.forResult(result);
            List<DocumentSnapshot> documents = snapshot.getDocuments();
            for (DocumentSnapshot doc : documents) {
                WatchHistoryEntry entry = doc.toObject(WatchHistoryEntry.class);
                if (entry != null) result.add(entry);
            }
            return documents.size() < 200 ? Tasks.forResult(result)
                    : loadWatchHistoryPage(query, documents.get(documents.size() - 1), result);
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

    static String mergeTrackingJson(String remote, String local) {
        com.example.anime.tracking.WatchTrackingState state =
                com.example.anime.tracking.WatchTrackingRepository.decode(remote);
        state.merge(com.example.anime.tracking.WatchTrackingRepository.decode(local));
        return com.example.anime.utils.GsonInstance.getInstance().toJson(state);
    }

    public Task<Void> saveContinueWatching(ContinueWatchingEntry entry) {
        String uid = getCurrentUid();
        if (uid == null) return Tasks.forException(new Exception("No authenticated user"));

        DocumentReference reference = userRef(uid)
                .document(ContinueWatchingEntry.SUBCOLLECTION)
                .collection("items")
                .document(entry.getAnimeId());
        DocumentReference history = userRef(uid).document(WatchHistoryEntry.SUBCOLLECTION)
                .collection("items").document(entry.getAnimeId());
        return firestore.<Void>runTransaction(transaction -> {
                    DocumentSnapshot remote = transaction.get(reference);
                    DocumentSnapshot remoteHistory = transaction.get(history);
                    boolean sameGeneration = java.util.Objects.equals(
                            remote.getString("playbackGeneration"), entry.getPlaybackGeneration());
                    if (sameGeneration) {
                        ContinueWatchingEntry existing = remote.toObject(ContinueWatchingEntry.class);
                        if (existing != null && (existing.getReplayStartedAt() > 0L || entry.getReplayStartedAt() > 0L)
                                && (existing.getLastWatchedAt() != entry.getLastWatchedAt()
                                    || existing.getReplayStartedAt() != entry.getReplayStartedAt())
                                && com.example.anime.data.sync.ConflictResolver
                                    .resolveContinueWatching(entry.toEntity(), existing.toEntity()).cloudWins) return null;
                        entry.setTrackingStateJson(mergeTrackingJson(remote.getString("trackingStateJson"), entry.getTrackingStateJson()));
                    }
                    if (java.util.Objects.equals(remoteHistory.getString("playbackGeneration"), entry.getPlaybackGeneration())) {
                        entry.setTrackingStateJson(mergeTrackingJson(remoteHistory.getString("trackingStateJson"), entry.getTrackingStateJson()));
                    }
                    com.example.anime.tracking.WatchTrackingState state =
                            com.example.anime.tracking.WatchTrackingRepository.decode(entry.getTrackingStateJson());
                    entry.setHasNewEpisode(entry.getReplayStartedAt() <= 0L
                            && state.isNew(entry.getEpisodeNumber(), entry.getProgressMs(), false, System.currentTimeMillis()));
                    if (sameGeneration) transaction.set(reference, entry, SetOptions.merge());
                    else transaction.set(reference, entry);
                    return null;
                })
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
        return loadContinueWatchingSince(0L);
    }

    public Task<List<ContinueWatchingEntry>> loadContinueWatchingSince(long sinceTimestampMs) {
        String uid = getCurrentUid();
        if (uid == null) return Tasks.forException(new Exception("No authenticated user"));

        Query query = userRef(uid)
                .document(ContinueWatchingEntry.SUBCOLLECTION)
                .collection("items");
        if (sinceTimestampMs > 0L) {
            query = query.whereGreaterThan("lastWatchedAt", sinceTimestampMs);
        }
        query = query.orderBy("lastWatchedAt", Query.Direction.DESCENDING).limit(30);

        return query.get()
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
                .set(episode)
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
        return loadWatchedEpisodesSince(0L);
    }

    public Task<List<WatchedEpisode>> loadWatchedEpisodesSince(long sinceTimestampMs) {
        String uid = getCurrentUid();
        if (uid == null) return Tasks.forException(new Exception("No authenticated user"));

        Query query = userRef(uid)
                .document(WatchedEpisode.SUBCOLLECTION)
                .collection("items");
        if (sinceTimestampMs > 0L) {
            query = query.whereGreaterThan("watchedAt", sinceTimestampMs);
        }
        query = query.orderBy("watchedAt", Query.Direction.DESCENDING).limit(500);

        return query.get()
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

    // ============================================================
    // Catálogo Colaborativo de Audio (catalogo_audio)
    // ============================================================

    public static final String COLLECTION_CATALOGO_AUDIO = "catalogo_audio";
    private static final long CATALOG_MEMORY_CACHE_TTL_MS = 30 * 60 * 1000L; // 30 minutos
    private static final long SUB_RECENT_VERIFIED_TTL_MS = 6 * 60 * 60 * 1000L; // 6 horas
    private final Map<String, CatalogAudioInfo> catalogAudioCache = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<String, Long> catalogAudioCacheAtMs = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Set<String> catalogAudioWritesInFlight = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final Map<String, Long> catalogAudioWriteRetryAtMs = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<String, CatalogAnimeMetadata> catalogMetadataCache = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<String, Long> catalogMetadataCacheAtMs = new java.util.concurrent.ConcurrentHashMap<>();

    public interface CatalogAudioCallback {
        void onResult(@Nullable CatalogAudioInfo info);
    }

    private void cacheCatalogAudio(String docId, CatalogAudioInfo info) {
        if (docId == null || docId.isEmpty() || info == null) return;
        catalogAudioCache.put(docId, info);
        catalogAudioCacheAtMs.put(docId, System.currentTimeMillis());
    }

    @Nullable
    private CatalogAudioInfo getCachedCatalogAudio(String docId) {
        if (docId == null || docId.isEmpty()) return null;
        Long cachedAt = catalogAudioCacheAtMs.get(docId);
        if (cachedAt == null || (System.currentTimeMillis() - cachedAt) > CATALOG_MEMORY_CACHE_TTL_MS) {
            return null;
        }
        return catalogAudioCache.get(docId);
    }

    private void cacheCatalogMetadata(String docId, CatalogAnimeMetadata info) {
        if (docId == null || docId.isEmpty() || info == null) return;
        catalogMetadataCache.put(docId, info);
        catalogMetadataCacheAtMs.put(docId, System.currentTimeMillis());
    }

    @Nullable
    private CatalogAnimeMetadata getCachedCatalogMetadata(String docId) {
        if (docId == null || docId.isEmpty()) return null;
        Long cachedAt = catalogMetadataCacheAtMs.get(docId);
        if (cachedAt == null || (System.currentTimeMillis() - cachedAt) > CATALOG_MEMORY_CACHE_TTL_MS) {
            return null;
        }
        return catalogMetadataCache.get(docId);
    }

    /**
     * Obtiene los metadatos de audio de un anime desde la colección compartida 'catalogo_audio'.
     */
    public void getCatalogAudio(String slugOrId, CatalogAudioCallback callback) {
        if (slugOrId == null || slugOrId.trim().isEmpty()) {
            if (callback != null) callback.onResult(null);
            return;
        }
        getCatalogAudio(Collections.singletonList(slugOrId), callback);
    }

    /**
     * Obtiene los metadatos de audio consultando múltiples claves candidatas (ID canónico, slug de URL, título normalizado, etc.).
     * Si encuentra una clave con "Dob | Sub", la retorna de inmediato.
     */
    public void getCatalogAudio(List<String> candidateKeys, CatalogAudioCallback callback) {
        if (candidateKeys == null || candidateKeys.isEmpty()) {
            if (callback != null) callback.onResult(null);
            return;
        }

        List<String> cleanKeys = new ArrayList<>();
        for (String k : candidateKeys) {
            if (k != null && !k.trim().isEmpty()) {
                String id = normalizeUrlToId(k);
                if (!id.isEmpty() && !cleanKeys.contains(id)) {
                    cleanKeys.add(id);
                }
            }
        }

        if (cleanKeys.isEmpty()) {
            if (callback != null) callback.onResult(null);
            return;
        }

        // Revisar caché L1 en memoria antes de golpear Firestore
        for (String key : cleanKeys) {
            CatalogAudioInfo cached = getCachedCatalogAudio(key);
            if (cached != null) {
                if (callback != null) callback.onResult(cached);
                return;
            }
        }

        queryCandidateKeysRecursively(cleanKeys, 0, callback);
    }

    private void queryCandidateKeysRecursively(List<String> keys, int index, CatalogAudioCallback callback) {
        if (index >= keys.size()) {
            if (callback != null) callback.onResult(null);
            return;
        }

        String docId = keys.get(index);
        CatalogAudioInfo memCached = getCachedCatalogAudio(docId);
        if (memCached != null) {
            if (callback != null) callback.onResult(memCached);
            return;
        }

        firestore.collection(COLLECTION_CATALOGO_AUDIO).document(docId).get()
                .addOnSuccessListener(snapshot -> {
                    if (snapshot != null && snapshot.exists()) {
                        try {
                            CatalogAudioInfo info = new CatalogAudioInfo();
                            info.setSlug(snapshot.getString("slug"));
                            info.setTitle(snapshot.getString("title"));
                            info.setAudioBadgeText(snapshot.getString("audioBadgeText"));
                            Boolean hasDub = snapshot.getBoolean("hasDub");
                            Boolean hasSub = snapshot.getBoolean("hasSub");
                            info.setHasDub(hasDub != null && hasDub);
                            info.setHasSub(hasSub == null || hasSub);
                            info.setSource(snapshot.getString("source"));
                            info.setDetailUrl(snapshot.getString("detailUrl"));
                            info.setPoster(snapshot.getString("poster"));
                            Long updated = snapshot.getLong("updatedAt");
                            if (updated != null) info.setUpdatedAt(updated);

                            for (String k : keys) {
                                cacheCatalogAudio(k, info);
                            }

                            // Si tiene doblaje confirmado ("Dob | Sub" o "Dob"), es resultado final definitivo
                            if (info.isHasDub() || "Dob | Sub".equals(info.getAudioBadgeText()) || "Dob".equals(info.getAudioBadgeText())) {
                                if (callback != null) callback.onResult(info);
                                return;
                            }

                            // Si es "Sub" y fue verificado recientemente (< 6h), evitar gastar lecturas extra en claves alias
                            if (info.getUpdatedAt() > 0L && (System.currentTimeMillis() - info.getUpdatedAt()) < SUB_RECENT_VERIFIED_TTL_MS) {
                                if (callback != null) callback.onResult(info);
                                return;
                            }

                            // Si es solo "Sub" antiguo y quedan otras claves candidatas, revisar solo la siguiente clave principal
                            if (index == 0 && index + 1 < keys.size()) {
                                queryCandidateKeysRecursively(keys.subList(0, Math.min(2, keys.size())), index + 1, nextInfo -> {
                                    if (nextInfo != null && (nextInfo.isHasDub() || "Dob | Sub".equals(nextInfo.getAudioBadgeText()))) {
                                        if (callback != null) callback.onResult(nextInfo);
                                    } else {
                                        if (callback != null) callback.onResult(info);
                                    }
                                });
                                return;
                            }

                            if (callback != null) callback.onResult(info);
                            return;
                        } catch (Exception e) {
                            Log.w(TAG, "Error deserializing CatalogAudioInfo for " + docId + ": " + e.getMessage());
                        }
                    }
                    // Limitar búsqueda recursiva a máximo 2 claves candidatas para evitar ráfagas de lecturas en animes nuevos
                    if (index + 1 < Math.min(2, keys.size())) {
                        queryCandidateKeysRecursively(keys, index + 1, callback);
                    } else {
                        if (callback != null) callback.onResult(null);
                    }
                })
                .addOnFailureListener(e -> {
                    if (index + 1 < Math.min(2, keys.size())) {
                        queryCandidateKeysRecursively(keys, index + 1, callback);
                    } else {
                        if (callback != null) callback.onResult(null);
                    }
                });
    }

    /**
     * Guarda o actualiza los metadatos de audio en 'catalogo_audio' con validaciones anti-sobrescritura.
     * Solo escribe en la clave primaria y un máximo de 1 alias si realmente hubo cambio respecto a caché.
     */
    public void saveCatalogAudioIfAbsent(CatalogAudioInfo info, @Nullable List<String> additionalKeys) {
        if (info == null) return;
        saveCatalogAudioIfAbsent(info);
        if (additionalKeys != null && !additionalKeys.isEmpty()) {
            String primaryId = normalizeUrlToId(info.getSlug());
            for (String key : additionalKeys) {
                if (key != null && !key.trim().isEmpty()) {
                    String aliasId = normalizeUrlToId(key);
                    if (!aliasId.isEmpty() && !aliasId.equals(primaryId)) {
                        CatalogAudioInfo aliasInfo = new CatalogAudioInfo(
                                key,
                                info.getTitle(),
                                info.getAudioBadgeText(),
                                info.isHasDub(),
                                info.isHasSub(),
                                info.getSource()
                        );
                        aliasInfo.setDiscoveredBy(info.getDiscoveredBy());
                        aliasInfo.setDetailUrl(info.getDetailUrl());
                        aliasInfo.setPoster(info.getPoster());
                        saveCatalogAudioIfAbsent(aliasInfo);
                        break; // Máximo 1 clave alias adicional para no multiplicar escrituras x4
                    }
                }
            }
        }
    }

    /**
     * Guarda o actualiza los metadatos de audio en 'catalogo_audio' con validaciones anti-sobrescritura:
     * Omite datos ya conocidos en memoria y combina descubrimientos dentro de una transacción.
     * Solo crea, promueve a doblaje o completa campos de la tarjeta que faltan; nunca degrada a Sub.
     */
    public void saveCatalogAudioIfAbsent(CatalogAudioInfo info) {
        if (info == null || info.getSlug() == null || info.getSlug().trim().isEmpty()) return;
        String docId = normalizeUrlToId(info.getSlug());

        Long retryAt = catalogAudioWriteRetryAtMs.get(docId);
        if (retryAt != null && retryAt > System.currentTimeMillis()) return;
        CatalogAudioInfo cached = getCachedCatalogAudio(docId);
        if (cached != null && CatalogAudioMerge.updates(cached.toMap(), info.toMap()).isEmpty()) return;
        if (!catalogAudioWritesInFlight.add(docId)) return;

        String currentUid = getCurrentUid();
        if (currentUid != null) info.setDiscoveredBy(currentUid);

        DocumentReference docRef = firestore.collection(COLLECTION_CATALOGO_AUDIO).document(docId);
        Map<String, Object> incoming = info.toMap();
        firestore.runTransaction(transaction -> {
            DocumentSnapshot snapshot = transaction.get(docRef);
            Map<String, Object> existing = snapshot.exists() ? snapshot.getData() : null;
            Map<String, Object> changes = CatalogAudioMerge.updates(existing, incoming);
            if (!changes.isEmpty()) transaction.set(docRef, changes, SetOptions.merge());
            Map<String, Object> actual = existing == null ? new HashMap<>() : new HashMap<>(existing);
            actual.putAll(changes);
            return actual;
        }).addOnSuccessListener(actual -> {
            CatalogAudioInfo saved = new CatalogAudioInfo();
            saved.setSlug(catalogString(actual, "slug"));
            saved.setTitle(catalogString(actual, "title"));
            saved.setAudioBadgeText(catalogString(actual, "audioBadgeText"));
            saved.setHasDub(Boolean.TRUE.equals(actual.get("hasDub")));
            saved.setHasSub(Boolean.TRUE.equals(actual.get("hasSub")));
            saved.setSource(catalogString(actual, "source"));
            saved.setDetailUrl(catalogString(actual, "detailUrl"));
            saved.setPoster(catalogString(actual, "poster"));
            Object updated = actual.get("updatedAt");
            if (updated instanceof Number) saved.setUpdatedAt(((Number) updated).longValue());
            cacheCatalogAudio(docId, saved);
            catalogAudioWriteRetryAtMs.remove(docId);
        }).addOnFailureListener(e -> {
            catalogAudioWriteRetryAtMs.put(docId, System.currentTimeMillis() + 5 * 60_000L
                    + java.util.concurrent.ThreadLocalRandom.current().nextInt(30_000));
            Log.w(TAG, "Error guardando catálogo de audio: " + docId, e);
        })
                .addOnCompleteListener(task -> catalogAudioWritesInFlight.remove(docId));
    }

    private static String catalogString(Map<String, Object> data, String key) {
        Object value = data.get(key);
        return value instanceof String ? (String) value : "";
    }

    // ============================================================
    // Catálogo Colaborativo de Metadata (catalogo_metadata)
    // ============================================================

    public static final String COLLECTION_CATALOGO_METADATA = "catalogo_metadata";

    public interface CatalogMetadataCallback {
        void onResult(@Nullable CatalogAnimeMetadata info);
    }

    public void getCatalogMetadata(@Nullable String slugOrId, @Nullable CatalogMetadataCallback callback) {
        if (slugOrId == null || slugOrId.trim().isEmpty()) {
            if (callback != null) callback.onResult(null);
            return;
        }
        getCatalogMetadata(Collections.singletonList(slugOrId), callback);
    }

    public void getCatalogMetadata(@Nullable List<String> candidateKeys, @Nullable CatalogMetadataCallback callback) {
        if (candidateKeys == null || candidateKeys.isEmpty()) {
            if (callback != null) callback.onResult(null);
            return;
        }

        List<String> cleanKeys = new ArrayList<>();
        for (String k : candidateKeys) {
            if (k != null && !k.trim().isEmpty()) {
                String id = normalizeUrlToId(k);
                if (!id.isEmpty() && !cleanKeys.contains(id)) {
                    cleanKeys.add(id);
                }
            }
        }

        if (cleanKeys.isEmpty()) {
            if (callback != null) callback.onResult(null);
            return;
        }

        for (String key : cleanKeys) {
            CatalogAnimeMetadata cached = getCachedCatalogMetadata(key);
            if (cached != null) {
                if (callback != null) callback.onResult(cached);
                return;
            }
        }

        queryCatalogMetadataRecursively(cleanKeys, 0, callback);
    }

    private void queryCatalogMetadataRecursively(List<String> keys, int index, CatalogMetadataCallback callback) {
        if (index >= keys.size()) {
            if (callback != null) callback.onResult(null);
            return;
        }

        String docId = keys.get(index);
        CatalogAnimeMetadata memCached = getCachedCatalogMetadata(docId);
        if (memCached != null) {
            if (callback != null) callback.onResult(memCached);
            return;
        }

        firestore.collection(COLLECTION_CATALOGO_METADATA).document(docId).get()
                .addOnSuccessListener(snapshot -> {
                    if (snapshot != null && snapshot.exists()) {
                        try {
                            CatalogAnimeMetadata info = new CatalogAnimeMetadata();
                            info.setSlug(snapshot.getString("slug"));
                            info.setTitle(snapshot.getString("title"));
                            info.setStatus(snapshot.getString("status"));
                            Long total = snapshot.getLong("totalEpisodes");
                            if (total != null) info.setTotalEpisodes(total.intValue());
                            Long lastEp = snapshot.getLong("lastEpisodeNumber");
                            if (lastEp != null) info.setLastEpisodeNumber(lastEp.intValue());
                            info.setPoster(snapshot.getString("poster"));
                            info.setCover(snapshot.getString("cover"));
                            info.setEpisodeThumbTemplate(snapshot.getString("episodeThumbTemplate"));
                            Object previewsObj = snapshot.get("episodePreviews");
                            if (previewsObj instanceof Map) {
                                Map<?, ?> rawMap = (Map<?, ?>) previewsObj;
                                Map<String, String> previews = new HashMap<>();
                                for (Map.Entry<?, ?> entry : rawMap.entrySet()) {
                                    if (entry.getKey() != null && entry.getValue() != null) {
                                        previews.put(entry.getKey().toString(), entry.getValue().toString());
                                    }
                                }
                                info.setEpisodePreviews(previews);
                            }
                            info.setSource(snapshot.getString("source"));
                            info.setBroadcastDay(snapshot.getString("broadcastDay"));
                            Long updated = snapshot.getLong("updatedAt");
                            if (updated != null) info.setUpdatedAt(updated);

                            for (String k : keys) {
                                cacheCatalogMetadata(k, info);
                            }

                            if (callback != null) callback.onResult(info);
                            return;
                        } catch (Exception e) {
                            Log.w(TAG, "Error deserializing CatalogAnimeMetadata for " + docId + ": " + e.getMessage());
                        }
                    }
                    if (index + 1 < Math.min(2, keys.size())) {
                        queryCatalogMetadataRecursively(keys, index + 1, callback);
                    } else {
                        if (callback != null) callback.onResult(null);
                    }
                })
                .addOnFailureListener(e -> {
                    if (index + 1 < Math.min(2, keys.size())) {
                        queryCatalogMetadataRecursively(keys, index + 1, callback);
                    } else {
                        if (callback != null) callback.onResult(null);
                    }
                });
    }

    private boolean isMetadataAlreadyUpToDate(CatalogAnimeMetadata existing, CatalogAnimeMetadata incoming) {
        if (existing == null || incoming == null) return false;
        boolean existingIsFinalizado = existing.isFinalizado();
        boolean becomingFinalizado = incoming.isFinalizado() && !existingIsFinalizado;
        boolean becomingEnEmision = incoming.isEnEmision() && existingIsFinalizado;
        boolean hasMoreEpisodes = incoming.getTotalEpisodes() > existing.getTotalEpisodes()
                || incoming.getLastEpisodeNumber() > existing.getLastEpisodeNumber();
        boolean needsPoster = ArtworkUrls.needsPermanentReplacement(existing.getPoster(), incoming.getPoster());
        boolean needsCover = ArtworkUrls.needsPermanentReplacement(existing.getCover(), incoming.getCover());
        boolean needsPreviews = (existing.getEpisodePreviews() == null || existing.getEpisodePreviews().isEmpty())
                && (incoming.getEpisodePreviews() != null && !incoming.getEpisodePreviews().isEmpty());
        boolean needsBroadcastDay = (existing.getBroadcastDay() == null || existing.getBroadcastDay().isEmpty())
                && (incoming.getBroadcastDay() != null && !incoming.getBroadcastDay().isEmpty());

        return !becomingFinalizado && !becomingEnEmision && !hasMoreEpisodes
                && !needsPoster && !needsCover && !needsPreviews && !needsBroadcastDay;
    }

    public void saveCatalogMetadataIfEligible(@Nullable CatalogAnimeMetadata info, @Nullable List<String> additionalKeys) {
        if (info == null) return;
        String primaryDocId = normalizeUrlToId(info.getSlug());
        CatalogAnimeMetadata cached = getCachedCatalogMetadata(primaryDocId);
        if (cached != null && isMetadataAlreadyUpToDate(cached, info)) {
            Log.d(TAG, "Catalog metadata en memoria ya está actualizado (" + primaryDocId + "), omitiendo lecturas/escrituras.");
            return;
        }
        saveCatalogMetadataIfEligible(info);
        if (additionalKeys != null && !additionalKeys.isEmpty()) {
            for (String key : additionalKeys) {
                if (key != null && !key.trim().isEmpty()) {
                    String aliasId = normalizeUrlToId(key);
                    if (!aliasId.isEmpty() && !aliasId.equals(primaryDocId)) {
                        CatalogAnimeMetadata alias = new CatalogAnimeMetadata(
                                key,
                                info.getTitle(),
                                info.getStatus(),
                                info.getTotalEpisodes(),
                                info.getLastEpisodeNumber(),
                                info.getPoster(),
                                info.getSource()
                        );
                        alias.setBroadcastDay(info.getBroadcastDay());
                        alias.setDiscoveredBy(info.getDiscoveredBy());
                        saveCatalogMetadataIfEligible(alias);
                        break; // Guardar como máximo 1 alias para evitar multiplicar escrituras
                    }
                }
            }
        }
    }

    public void saveCatalogMetadataIfEligible(@Nullable CatalogAnimeMetadata info) {
        if (info == null || info.getSlug() == null || info.getSlug().trim().isEmpty()) return;
        String docId = normalizeUrlToId(info.getSlug());
        CatalogAnimeMetadata cached = getCachedCatalogMetadata(docId);
        if (cached != null && isMetadataAlreadyUpToDate(cached, info)) {
            return;
        }

        String currentUid = getCurrentUid();
        if (currentUid != null) info.setDiscoveredBy(currentUid);

        DocumentReference docRef = firestore.collection(COLLECTION_CATALOGO_METADATA).document(docId);
        docRef.get().addOnSuccessListener(snapshot -> {
            if (snapshot == null || !snapshot.exists()) {
                cacheCatalogMetadata(docId, info);
                docRef.set(info.toMap(), SetOptions.merge())
                        .addOnSuccessListener(aVoid -> Log.d(TAG, "Catalog metadata registrado: " + docId + " -> " + info.getStatus()))
                        .addOnFailureListener(e -> Log.w(TAG, "Error saving catalog metadata: " + e.getMessage()));
            } else {
                String existingStatus = snapshot.getString("status");
                Long existingEpsLong = snapshot.getLong("totalEpisodes");
                int existingEps = existingEpsLong != null ? existingEpsLong.intValue() : 0;
                Long existingLastEpLong = snapshot.getLong("lastEpisodeNumber");
                int existingLastEp = existingLastEpLong != null ? existingLastEpLong.intValue() : 0;

                boolean existingIsFinalizado = existingStatus != null &&
                        (existingStatus.toLowerCase().contains("finalizado")
                                || existingStatus.toLowerCase().contains("terminado")
                                || existingStatus.toLowerCase().contains("concluido"));

                // Si pasa de emisión a finalizado, o si se corrige a "En emisión" (ej. nueva temporada o corrección), o hay nuevos episodios:
                boolean becomingFinalizado = info.isFinalizado() && !existingIsFinalizado;
                boolean becomingEnEmision = info.isEnEmision() && existingIsFinalizado;
                boolean hasMoreEpisodes = info.getTotalEpisodes() > existingEps || info.getLastEpisodeNumber() > existingLastEp;

                String existingPoster = snapshot.getString("poster");
                boolean needsPoster = ArtworkUrls.needsPermanentReplacement(existingPoster, info.getPoster());
                String existingCover = snapshot.getString("cover");
                boolean needsCover = ArtworkUrls.needsPermanentReplacement(existingCover, info.getCover());
                boolean needsPreviews = !snapshot.contains("episodePreviews")
                        && (info.getEpisodePreviews() != null && !info.getEpisodePreviews().isEmpty());
                String existingDay = snapshot.getString("broadcastDay");
                boolean needsBroadcastDay = (existingDay == null || existingDay.isEmpty())
                        && (info.getBroadcastDay() != null && !info.getBroadcastDay().isEmpty());

                cacheCatalogMetadata(docId, info);

                // Si ya estaba finalizado y no hay corrección, ni más episodios, ni nuevo contenido visual, ni día de emisión: omitir escritura
                if (existingIsFinalizado && !becomingEnEmision && !hasMoreEpisodes && !needsPoster && !needsCover && !needsPreviews && !needsBroadcastDay) {
                    Log.d(TAG, "Catalog metadata ya está Finalizado (" + docId + "), omitiendo escritura.");
                    return;
                }

                if (becomingFinalizado || becomingEnEmision || hasMoreEpisodes || needsPoster || needsCover || needsPreviews || needsBroadcastDay) {
                    docRef.set(info.toMap(), SetOptions.merge())
                            .addOnSuccessListener(aVoid -> Log.d(TAG, "Catalog metadata actualizado (" + docId + "): eps=" + info.getTotalEpisodes() + ", status=" + info.getStatus() + ", day=" + info.getBroadcastDay()))
                            .addOnFailureListener(e -> Log.w(TAG, "Error updating catalog metadata: " + e.getMessage()));
                } else {
                    Log.d(TAG, "Catalog metadata sin cambios necesarios (" + docId + "), omitiendo escritura redundante.");
                }
            }
        }).addOnFailureListener(e -> {
            Log.w(TAG, "Error checking catalog metadata before saving: " + e.getMessage());
        });
    }
}
