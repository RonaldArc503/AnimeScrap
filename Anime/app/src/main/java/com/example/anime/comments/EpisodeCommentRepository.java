package com.example.anime.comments;

import com.google.android.gms.tasks.Task;
import com.google.firebase.firestore.AggregateSource;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.Source;

import java.util.HashMap;
import java.util.Map;

final class EpisodeCommentRepository {
    static final int COMMENTS_PER_PAGE = 10;
    static final int REPLIES_PER_PAGE = 3;
    static final String GUEST_NAME = "Usuario";
    private final FirebaseFirestore db = FirebaseFirestore.getInstance();

    private CollectionReference comments(String episode) {
        return db.collection("episodeComments").document(episode).collection("comments");
    }

    private CollectionReference replies(String episode, String parent) {
        return comments(episode).document(parent).collection("replies");
    }

    Task<QuerySnapshot> loadComments(String episode, boolean popular, DocumentSnapshot after) {
        Query query = comments(episode).orderBy(popular ? "likes" : "createdAt", Query.Direction.DESCENDING);
        if (after != null) query = query.startAfter(after);
        return query.limit(COMMENTS_PER_PAGE + 1L).get(Source.SERVER);
    }

    Task<QuerySnapshot> loadReplies(String episode, String parent, DocumentSnapshot after) {
        Query query = replies(episode, parent).orderBy("createdAt");
        if (after != null) query = query.startAfter(after);
        return query.limit(REPLIES_PER_PAGE + 1L).get(Source.SERVER);
    }

    Task<Long> count(String episode) {
        return comments(episode).count().get(AggregateSource.SERVER).onSuccessTask(result ->
                com.google.android.gms.tasks.Tasks.forResult(result.getCount()));
    }

    Task<Void> post(String episode, String parent, String uid, String text, boolean spoiler) {
        boolean isReply = parent != null;
        DocumentReference destination = (isReply ? replies(episode, parent) : comments(episode)).document();
        return db.collection("users").document(uid).get(Source.SERVER).onSuccessTask(profile -> {
            String name = profile.getString("username");
            Map<String, Object> data = new HashMap<>();
            data.put("authorId", uid);
            data.put("authorName", name == null || name.isEmpty() ? GUEST_NAME : name);
            data.put("text", text);
            data.put("spoiler", spoiler);
            data.put("createdAt", FieldValue.serverTimestamp());
            if (!isReply) data.put("likes", 0);
            // Transactions require a server connection and will not queue a second post after retry.
            return db.runTransaction(transaction -> {
                transaction.set(destination, data);
                return null;
            });
        });
    }

    Task<Boolean> isLiked(String episode, String commentId, String uid) {
        return comments(episode).document(commentId).collection("likes").document(uid).get(Source.SERVER)
                .continueWith(task -> task.getResult().exists());
    }

    Task<Long> setLiked(String episode, String commentId, String uid, boolean value) {
        DocumentReference comment = comments(episode).document(commentId);
        DocumentReference vote = comment.collection("likes").document(uid);
        return db.runTransaction(transaction -> {
            Long count = transaction.get(comment).getLong("likes");
            boolean alreadyLiked = transaction.get(vote).exists();
            if (count == null) throw new IllegalStateException("Comment no longer exists");
            if (alreadyLiked == value) return count;
            long newCount = count + (value ? 1 : -1);
            transaction.update(comment, "likes", newCount);
            if (value) transaction.set(vote, java.util.Collections.singletonMap("createdAt", FieldValue.serverTimestamp()));
            else transaction.delete(vote);
            return newCount;
        });
    }
}
